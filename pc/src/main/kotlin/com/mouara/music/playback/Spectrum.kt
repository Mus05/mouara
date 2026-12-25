package com.mouara.music.playback

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/**
 * The music as light: [BARS] levels (0..1, low to high) for the moment that is being heard right now. The engine works
 * ahead of the speakers, so every frame carries its time in the song. Costs nothing while nobody is [watching].
 */
object Spectrum {
    const val BARS = 32
    private const val N = 1024
    private const val KEEP = 256
    private const val RATE = AudioEngine.RATE
    @Volatile var watching = 0

    private val times = LongArray(KEEP) { Long.MIN_VALUE }
    private val frames = Array(KEEP) { FloatArray(BARS) }
    private var head = 0
    private val ring = FloatArray(N); private var rp = 0; private var since = 0
    private val re = FloatArray(N); private val im = FloatArray(N)
    private val window = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }
    private val cosT = FloatArray(N / 2) { cos(2 * PI * it / N).toFloat() }
    private val sinT = FloatArray(N / 2) { sin(2 * PI * it / N).toFloat() }
    private val edges = IntArray(BARS + 1) { ((45.0 * (15000.0 / 45.0).pow(it.toDouble() / BARS)) * N / RATE).toInt().coerceIn(1, N / 2 - 1) }

    @Synchronized internal fun reset() { times.fill(Long.MIN_VALUE); ring.fill(0f); since = 0 }

    /** Audio thread: collects the finished sound, which starts at [atUs] in the song, about sixty times a second. */
    internal fun feed(x: FloatArray, count: Int, atUs: Long) {
        if (watching <= 0) return
        for (i in 0 until count) {
            ring[rp] = (x[i * 2] + x[i * 2 + 1]) * 0.5f
            rp = (rp + 1) and (N - 1)
            if (++since >= RATE / 60) { since = 0; measure(atUs + i * 1_000_000L / RATE) }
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
                for (k in edges[b] until maxOf(edges[b] + 1, edges[b + 1])) { val m = re[k] * re[k] + im[k] * im[k]; if (m > p) p = m }
                // Highs carry less energy: lift them so the whole row dances.
                f[b] = ((10f * log10(p / (N * N / 16f) + 1e-9f) + b * 0.75f + 58f) / 52f).coerceIn(0f, 1f)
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
    fun read(into: FloatArray, playing: Boolean): Boolean = read(into, playing, PlayerConn.engine.positionMs * 1000)

    @Synchronized internal fun read(into: FloatArray, playing: Boolean, nowUs: Long): Boolean {
        var best = -1; var gap = 120_000L
        if (playing) for (i in 0 until KEEP) {
            if (times[i] == Long.MIN_VALUE) continue
            val d = kotlin.math.abs(times[i] - nowUs)
            if (d < gap) { gap = d; best = i }
        }
        if (best < 0) { into.fill(0f); return false }
        frames[best].copyInto(into)
        return true
    }
}
