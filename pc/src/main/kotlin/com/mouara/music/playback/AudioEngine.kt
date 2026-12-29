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
    /** Effects. One instance for all songs, so a room keeps ringing from one into the next. */
    val sound = SoundEngine(RATE)
    /** Faster, slower, higher, lower. One instance for all songs, like the effects. */
    val tempo = Tempo(RATE)
    /** Songs melt into each other over this many seconds (0 = off). */
    @Volatile var fadeSecs = 0
    /** User volume 0..1. */
    @Volatile var volume = 1f
    /** Loudness-normalisation gain. */
    @Volatile var gain = 1f
    /** Keeps time without being heard, while a video window gives the sound (playback/VideoMode.kt). */
    @Volatile var silent = false
    /** Level of what was just sent to the speakers (0..1), for visual effects. */
    @Volatile var level = 0f; private set

    private val format = AudioFormat(RATE.toFloat(), 16, 2, true, false)
    private var line: SourceDataLine? = null
    @Volatile private var session: Session? = null
    @Volatile private var playing = false
    /** On the way to a pause: the sound sinks, then the line stops. */
    @Volatile var sinking = false; private set
    /** 1 normally; 0 where a soft pause ended, from where playing rises again. */
    @Volatile private var hush = 1f

    @Synchronized
    private fun line(): SourceDataLine {
        line?.takeIf { it.isOpen }?.let { return it }
        val l = AudioSystem.getLine(DataLine.Info(SourceDataLine::class.java, format)) as SourceDataLine
        l.open(format, RATE * 4 / 4)   // 250 ms
        line = l
        return l
    }

    val isPlaying: Boolean get() = playing && !sinking && session != null
    private val gate = Any()
    /** Bytes the speakers have not played yet. */
    private val queued: Int get() = line?.let { if (it.isOpen) it.bufferSize - it.available() else 0 } ?: 0
    /** Milliseconds of the song that pass in one of the clock. */
    val pace: Float get() = session?.pace ?: 1f
    val hasSession: Boolean get() = session != null
    val durationMs: Long get() = session?.durationMs ?: 0L
    /** The current song cannot be fetched to its end. */
    val failed: java.io.IOException? get() = session?.source?.failed
    val buffered: Float get() = session?.source?.buffered ?: 0f

    val positionMs: Long
        get() {
            val s = session ?: return 0L
            val pending = s.seekTo
            if (pending >= 0) return pending
            val l = line ?: return s.writtenMs
            val queued = if (l.isOpen) (l.bufferSize - l.available()) / 4 * 1000L / RATE else 0L
            return (s.writtenMs - (queued * s.pace).toLong()).coerceAtLeast(s.floorMs)
        }

    /** Starts a new song. With [flush] false, audio already queued keeps playing (gapless hand-over). */
    fun start(token: Int, startMs: Long, play: Boolean, flush: Boolean, open: () -> ByteSource) {
        val rises = !flush && startMs == 0L
        val old = session
        session = null
        old?.close()
        if (flush) runCatching { line?.flush() }
        playing = play; sinking = false; hush = 1f
        val s = Session(token, startMs, rises, open)
        session = s
        s.thread.start()
    }

    /** [soft]: the sound sinks before it stops, and rises again from silence. */
    fun setPlaying(on: Boolean, soft: Boolean = false) {
        synchronized(gate) {
            if (soft && !on && playing && session?.heard == true && queued > 4000) { sinking = true; return }
            if (on && sinking) { sinking = false; return } // had not stopped yet: it simply rises again
            sinking = false
            if (on) hush = if (soft) 0f else 1f
            playing = on
        }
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
        playing = false; sinking = false
        old?.close()
        runCatching { line?.stop(); line?.flush() }
    }

    fun release() {
        stop()
        runCatching { line?.close() }
        line = null
    }

    private inner class Session(val token: Int, startMs: Long, val rises: Boolean, val open: () -> ByteSource) {
        @Volatile var source: ByteSource? = null
        @Volatile var closed = false
        @Volatile var seekTo = if (startMs > 0) startMs else -1L
        @Volatile var writtenMs = startMs
        @Volatile var floorMs = startMs
        @Volatile var durationMs = 0L
        /** Milliseconds of the song in one of the clock. */
        @Volatile var pace = 1f
        /** Something of it has reached the speakers. */
        @Volatile var heard = false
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

        /** 1 in the middle of a song; sinks before its end and, after another song, rises from its start. */
        private fun fade(ms: Long): Float {
            val f = fadeSecs * 1000f
            if (f <= 0f || durationMs < f * 3) return 1f
            val out = ((durationMs - ms) / f).coerceIn(0f, 1f)
            val up = if (rises) (ms / f).coerceIn(0f, 1f) else 1f
            return (out * up).let { it * it * (3 - 2 * it) }
        }

        /** Silence has been written: once it is heard the line stops. Pressing play meanwhile goes on instead. */
        private fun settle(l: SourceDataLine) {
            val until = System.nanoTime() + 700_000_000L
            while (!closed && sinking && seekTo < 0 && queued > 800 && System.nanoTime() < until) Thread.sleep(8)
            synchronized(gate) {
                if (closed || !sinking) return
                playing = false; sinking = false
                runCatching { l.stop() }
            }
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
                var out = ByteArray(5760 * 4)
                var skip = demux.preSkip
                var dropUntil = -1L
                var buffering = true
                var loud = -1f
                var seed = 0x1234567
                fun noise(): Float { seed = seed * 1103515245 + 12345; return ((seed ushr 16) and 0x7fff) / 32768f }
                val l = line()
                if (!rises) { sound.reset(); tempo.reset(); Spectrum.reset() }

                while (!closed) {
                    val target = seekTo
                    if (target >= 0) {
                        demux.seek(target)
                        dec.resetState()
                        l.flush(); sound.reset(); tempo.reset(); Spectrum.reset()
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
                    sound.process(fl, frames)
                    val fromMs = endMs - frames * 1000L / RATE
                    Spectrum.feed(fl, frames, fromMs * 1000)
                    // Another tempo or pitch changes how many samples there are; at 1x they pass by untouched.
                    val turned = tempo.process(fl, frames)
                    var a = fl
                    if (turned >= 0) { a = tempo.out; frames = turned; if (out.size < frames * 4) out = ByteArray(frames * 6) }
                    pace = if (tempo.active) tempo.speed else 1f
                    if (frames == 0) { writtenMs = (endMs - tempo.pendingMs).coerceAtLeast(floorMs); continue }
                    // Volume comes last and glides, so neither the slider nor a fade ever clicks.
                    hush = if (sinking) (hush - 0.2f).coerceAtLeast(0f) else (hush + 0.1f).coerceAtMost(1f)
                    val want = if (silent) 0f else gain * volume * fade(endMs) * hush
                    if (loud < 0f) loud = if (rises) 0f else want * (if (hush < 1f) 0f else 1f)
                    val step = (want - loud) / frames
                    for (i in 0 until frames) { loud += step; a[i * 2] *= loud; a[i * 2 + 1] *= loud }
                    loud = want
                    var peak = 0f
                    for (i in 0 until frames * 2) {
                        val v = a[i]
                        if (v > peak) peak = v else if (-v > peak) peak = -v
                        // Rounding to 16 bits with a touch of noise (TPDF dither) instead of distortion; digital silence stays silent.
                        val s = if (v == 0f) 0 else Math.round(v * 32767f + noise() - noise()).coerceIn(-32768, 32767)
                        out[i * 2] = s.toByte(); out[i * 2 + 1] = (s shr 8).toByte()
                    }
                    level = level * 0.8f + peak * 0.2f
                    if (closed || seekTo >= 0) continue
                    if (!l.isRunning && playing) l.start()
                    l.write(out, 0, frames * 4)
                    writtenMs = (endMs - tempo.pendingMs).coerceAtLeast(floorMs)
                    heard = true
                    if (sinking && hush <= 0f) settle(l)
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
