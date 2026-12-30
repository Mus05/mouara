package com.mouara.music.playback

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/**
 * Puts [SoundEngine] between the decoder and the phone. Samples become 32-bit floats once and stay that way up to the
 * speaker (when [hiFi]), so equalizing and mixing never round them back to 16 bits.
 */
class SoundProcessor : BaseAudioProcessor() {
    @Volatile var params = SoundParams()
        set(v) { field = v; engine?.target = v }
    /** 32-bit output. Read when the sink is (re)configured. */
    @Volatile var hiFi = true

    private var engine: SoundEngine? = null
    private var engineRate = 0
    private var work = FloatArray(0)
    private var seed = 0x1234567

    override fun onConfigure(f: AudioFormat): AudioFormat {
        if (f.encoding != C.ENCODING_PCM_16BIT && f.encoding != C.ENCODING_PCM_FLOAT) throw UnhandledAudioFormatException(f)
        val channels = if (f.channelCount == 1) 2 else f.channelCount
        return AudioFormat(f.sampleRate, channels, if (hiFi) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT)
    }

    override fun onFlush() {
        if (engine == null || engineRate != inputAudioFormat.sampleRate) {
            engineRate = inputAudioFormat.sampleRate
            engine = if (engineRate > 0) SoundEngine(engineRate).also { it.target = params } else null
        } else engine?.reset()
        Spectrum.reset(engineRate)
    }

    override fun onReset() { engine = null; engineRate = 0; work = FloatArray(0) }

    override fun queueInput(input: ByteBuffer) {
        val chIn = inputAudioFormat.channelCount
        val chOut = outputAudioFormat.channelCount
        val floatIn = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val frames = input.remaining() / inputAudioFormat.bytesPerFrame
        if (frames == 0) return
        val n = frames * chOut
        if (work.size < n) work = FloatArray(n)
        val x = work
        if (chIn == 1) for (i in 0 until frames) { val v = if (floatIn) input.float else input.short / 32768f; x[i * 2] = v; x[i * 2 + 1] = v }
        else for (i in 0 until n) x[i] = if (floatIn) input.float else input.short / 32768f

        if (chOut == 2) {
            engine?.process(x, frames)
            Spectrum.feed(x, frames)
            if (Meter.watching > 0) Meter.feed(x, frames)
        }

        val floatOut = outputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val out = replaceOutputBuffer(n * (if (floatOut) 4 else 2))
        if (floatOut) for (i in 0 until n) out.putFloat(x[i])
        else for (i in 0 until n) {
            // Rounding to 16 bits: a touch of noise (TPDF dither) instead of distortion, only when something was changed.
            val v = x[i] * 32768f
            val exact = v == v.toInt().toFloat()
            val d = if (exact) 0f else noise() - noise()
            out.putShort(Math.round(v + d).coerceIn(-32768, 32767).toShort())
        }
        out.flip()
    }

    private fun noise(): Float { seed = seed * 1103515245 + 12345; return ((seed ushr 16) and 0x7fff) / 32768f }
}

/** Skip-silence and tempo first (they need 16 bits), Mouara's engine last. */
private class SoundChain(private val sound: SoundProcessor) : AudioProcessorChain {
    private val silence = SilenceSkippingAudioProcessor()
    private val sonic = SonicAudioProcessor()
    private val all = arrayOf<AudioProcessor>(silence, sonic, sound)
    override fun getAudioProcessors() = all
    override fun applyPlaybackParameters(p: PlaybackParameters): PlaybackParameters { sonic.setSpeed(p.speed); sonic.setPitch(p.pitch); return p }
    override fun applySkipSilenceEnabled(on: Boolean): Boolean { silence.setEnabled(on); return on }
    override fun getMediaDuration(playout: Long) = if (sonic.isActive) sonic.getMediaDuration(playout) else playout
    override fun getSkippedOutputFrameCount() = silence.skippedFrames
}

/** Tells [Spectrum] which moment is being prepared and which one is being heard. */
private class TimedSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        Spectrum.writingUs = presentationTimeUs
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long = super.getCurrentPositionUs(sourceEnded).also {
        if (it != AudioSink.CURRENT_POSITION_NOT_SET) Spectrum.heard(it)
    }
}

open class SoundRenderersFactory(ctx: Context, private val sound: SoundProcessor) : DefaultRenderersFactory(ctx) {
    init { setEnableDecoderFallback(true) }
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
        TimedSink(DefaultAudioSink.Builder(context).setAudioProcessorChain(SoundChain(sound)).build())
}

/**
 * The music as light: [BARS] levels (0..1, low to high) for the moment that is being heard right now. The player
 * works ahead of the speaker, so every frame carries its time. Costs nothing while nobody is [watching].
 */
object Spectrum {
    const val BARS = 32
    private const val N = 1024
    private const val KEEP = 256
    @Volatile var watching = 0
    @Volatile internal var writingUs = 0L

    private val times = LongArray(KEEP) { Long.MIN_VALUE }
    private val frames = Array(KEEP) { FloatArray(BARS) }
    private var head = 0
    private var rate = 48000
    @Volatile private var heardUs = Long.MIN_VALUE
    @Volatile private var heardAt = 0L

    private val ring = FloatArray(N); private var rp = 0; private var since = 0
    private val re = FloatArray(N); private val im = FloatArray(N)
    private val window = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }
    private val cosT = FloatArray(N / 2) { cos(2 * PI * it / N).toFloat() }
    private val sinT = FloatArray(N / 2) { sin(2 * PI * it / N).toFloat() }
    private var edges = IntArray(BARS + 1)

    internal fun heard(us: Long) { heardUs = us; heardAt = SystemClock.elapsedRealtime() }

    @Synchronized internal fun reset(fs: Int) {
        if (fs > 0) rate = fs
        times.fill(Long.MIN_VALUE); ring.fill(0f); since = 0
        val lo = 45.0; val hi = 15000.0
        edges = IntArray(BARS + 1) { ((lo * (hi / lo).pow(it.toDouble() / BARS)) * N / rate).toInt().coerceIn(1, N / 2 - 1) }
    }

    /** Audio thread: collects the finished sound and measures it about sixty times a second. */
    internal fun feed(x: FloatArray, count: Int) {
        if (watching <= 0) return
        val hop = rate / 60
        for (i in 0 until count) {
            ring[rp] = (x[i * 2] + x[i * 2 + 1]) * 0.5f
            rp = (rp + 1) and (N - 1)
            if (++since >= hop) { since = 0; measure(writingUs + i * 1_000_000L / rate) }
        }
    }

    private fun measure(us: Long) {
        for (i in 0 until N) { re[i] = ring[(rp + i) and (N - 1)] * window[i]; im[i] = 0f }
        fft()
        synchronized(this) {
            head = (head + 1) % KEEP
            val f = frames[head]
            for (b in 0 until BARS) {
                var p = 0f
                val from = edges[b]; val to = maxOf(from + 1, edges[b + 1])
                for (k in from until to) { val m = re[k] * re[k] + im[k] * im[k]; if (m > p) p = m }
                // Highs carry less energy: lift them so the whole row dances.
                val db = 10f * log10(p / (N * N / 16f) + 1e-9f) + b * 0.75f
                f[b] = ((db + 58f) / 52f).coerceIn(0f, 1f)
            }
            times[head] = us
        }
    }

    private fun fft() {
        var j = 0
        for (i in 1 until N) {
            var bit = N shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val t = re[i]; re[i] = re[j]; re[j] = t }
        }
        var len = 2
        while (len <= N) {
            val step = N / len; val half = len / 2
            var i = 0
            while (i < N) {
                for (k in 0 until half) {
                    val c = cosT[k * step]; val s = sinT[k * step]
                    val a = i + k; val b = a + half
                    val xr = re[b] * c + im[b] * s; val xi = im[b] * c - re[b] * s
                    re[b] = re[a] - xr; im[b] = im[a] - xi; re[a] += xr; im[a] += xi
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** Copies the levels being heard now into [into]; silence when nothing matches. */
    @Synchronized fun read(into: FloatArray, playing: Boolean): Boolean {
        val h = heardUs
        if (!playing || h == Long.MIN_VALUE) { into.fill(0f); return false }
        val now = h + (SystemClock.elapsedRealtime() - heardAt).coerceIn(0, 200) * 1000
        var best = -1; var gap = 120_000L
        for (i in 0 until KEEP) {
            val t = times[i]
            if (t == Long.MIN_VALUE) continue
            val d = kotlin.math.abs(t - now)
            if (d < gap) { gap = d; best = i }
        }
        if (best < 0) { into.fill(0f); return false }
        frames[best].copyInto(into)
        return true
    }
}
