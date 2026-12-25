package com.mouara.music.playback

import io.github.jaredmdobson.concentus.OpusDecoder
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine

/**
 * Plays Opus audio from a [ByteSource]: demux → decode (pure-JVM Concentus) → effects → Windows audio.
 * One decoding thread per song; the output line stays open so songs follow each other without a gap.
 */
class AudioEngine {
    interface Listener {
        fun onReady(token: Int, durationMs: Long) {}
        fun onBuffering(token: Int, buffering: Boolean) {}
        fun onEnded(token: Int) {}
        fun onError(token: Int, error: Throwable) {}
    }

    var listener: Listener? = null
    val dsp = Dsp()
    /** User volume 0..1. */
    @Volatile var volume = 1f
    /** Loudness-normalisation gain. */
    @Volatile var gain = 1f
    /** Level of what was just sent to the speakers (0..1), for visual effects. */
    @Volatile var level = 0f; private set

    private val format = AudioFormat(RATE.toFloat(), 16, 2, true, false)
    private var line: SourceDataLine? = null
    @Volatile private var session: Session? = null
    @Volatile private var playing = false

    @Synchronized
    private fun line(): SourceDataLine {
        line?.takeIf { it.isOpen }?.let { return it }
        val l = AudioSystem.getLine(DataLine.Info(SourceDataLine::class.java, format)) as SourceDataLine
        l.open(format, RATE * 4 / 4)   // 250 ms
        line = l
        return l
    }

    val isPlaying: Boolean get() = playing && session != null
    val hasSession: Boolean get() = session != null
    val durationMs: Long get() = session?.durationMs ?: 0L
    val buffered: Float get() = session?.source?.buffered ?: 0f

    val positionMs: Long
        get() {
            val s = session ?: return 0L
            val pending = s.seekTo
            if (pending >= 0) return pending
            val l = line ?: return s.writtenMs
            val queued = if (l.isOpen) (l.bufferSize - l.available()) / 4 * 1000L / RATE else 0L
            return (s.writtenMs - queued).coerceAtLeast(s.floorMs)
        }

    /** Starts a new song. With [flush] false, audio already queued keeps playing (gapless hand-over). */
    fun start(token: Int, startMs: Long, play: Boolean, flush: Boolean, open: () -> ByteSource) {
        val old = session
        session = null
        old?.close()
        if (flush) runCatching { line?.flush() }
        playing = play
        val s = Session(token, startMs, open)
        session = s
        s.thread.start()
    }

    fun setPlaying(on: Boolean) {
        playing = on
        val l = line
        if (l != null && l.isOpen) runCatching { if (on) l.start() else l.stop() }
        session?.wake()
    }

    fun seek(ms: Long) {
        val s = session ?: return
        s.seekTo = ms.coerceAtLeast(0)
        runCatching { line?.flush() }
        s.wake()
    }

    fun stop() {
        val old = session
        session = null
        playing = false
        old?.close()
        runCatching { line?.stop(); line?.flush() }
    }

    fun release() {
        stop()
        runCatching { line?.close() }
        line = null
    }

    private inner class Session(val token: Int, startMs: Long, val open: () -> ByteSource) {
        @Volatile var source: ByteSource? = null
        @Volatile var closed = false
        @Volatile var seekTo = if (startMs > 0) startMs else -1L
        @Volatile var writtenMs = startMs
        @Volatile var floorMs = startMs
        @Volatile var durationMs = 0L
        private val lock = Object()
        val thread = Thread({ run() }, "mouara-audio").apply { isDaemon = true; priority = Thread.MAX_PRIORITY - 1 }

        fun wake() = synchronized(lock) { lock.notifyAll() }

        fun close() {
            closed = true
            runCatching { source?.close() }
            thread.interrupt()
            wake()
            if (Thread.currentThread() !== thread) runCatching { thread.join(400) }
        }

        private fun run() {
            try {
                listener?.onBuffering(token, true)
                val src = open()
                source = src
                if (closed) { src.close(); return }
                val demux = WebmOpus(src)
                demux.open()
                durationMs = demux.durationMs
                listener?.onReady(token, durationMs)
                val dec = OpusDecoder(RATE, 2)
                val pcm = ShortArray(5760 * 2)
                val fl = FloatArray(5760 * 2)
                val out = ByteArray(5760 * 4)
                var skip = demux.preSkip
                var dropUntil = -1L
                var buffering = true
                val l = line()

                while (!closed) {
                    val target = seekTo
                    if (target >= 0) {
                        demux.seek(target)
                        dec.resetState()
                        l.flush()
                        skip = if (target == 0L) demux.preSkip else 0
                        dropUntil = target
                        writtenMs = target; floorMs = target
                        if (seekTo == target) seekTo = -1
                        if (!buffering) { buffering = true; listener?.onBuffering(token, true) }
                        continue
                    }
                    if (!playing) {
                        synchronized(lock) { if (!playing && !closed && seekTo < 0) lock.wait(250) }
                        continue
                    }
                    val p = demux.next() ?: break
                    var frames = dec.decode(p.data, 0, p.data.size, pcm, 0, 5760, false)
                    if (frames <= 0) continue
                    val endMs = p.timeMs + frames * 1000L / RATE
                    if (endMs <= dropUntil) continue
                    var from = 0
                    if (skip > 0) {
                        val s = minOf(skip, frames)
                        skip -= s; from = s; frames -= s
                        if (frames == 0) continue
                    }
                    for (i in 0 until frames * 2) fl[i] = pcm[from * 2 + i] / 32768f
                    dsp.process(fl, frames, gain * volume)
                    var peak = 0f
                    for (i in 0 until frames * 2) {
                        val v = fl[i]
                        if (v > peak) peak = v else if (-v > peak) peak = -v
                        val s = (v * 32767f).toInt().coerceIn(-32768, 32767)
                        out[i * 2] = s.toByte(); out[i * 2 + 1] = (s shr 8).toByte()
                    }
                    level = level * 0.8f + peak * 0.2f
                    if (closed || seekTo >= 0) continue
                    if (!l.isRunning && playing) l.start()
                    l.write(out, 0, frames * 4)
                    writtenMs = endMs
                    if (buffering) { buffering = false; listener?.onBuffering(token, false) }
                }
                if (!closed) listener?.onEnded(token)
            } catch (_: InterruptedException) {
            } catch (e: Throwable) {
                if (!closed) listener?.onError(token, e)
            } finally {
                runCatching { source?.close() }
            }
        }
    }

    companion object { const val RATE = 48_000 }
}
