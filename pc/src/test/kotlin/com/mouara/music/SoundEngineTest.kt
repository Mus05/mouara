package com.mouara.music

import com.mouara.music.playback.EQ_BANDS
import com.mouara.music.playback.SPACES
import com.mouara.music.playback.SoundEngine
import com.mouara.music.playback.SoundParams
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class SoundEngineTest {
    private val fs = 48000

    private fun tone(hz: Double, secs: Float, amp: Float = 0.1f, side: Boolean = false) = FloatArray((fs * secs).toInt() * 2).also { a ->
        for (i in 0 until a.size / 2) { val v = (amp * sin(2 * PI * hz * i / fs)).toFloat(); a[i * 2] = v; a[i * 2 + 1] = if (side) -v else v }
    }

    private fun run(e: SoundEngine, x: FloatArray, chunk: Int = 977) = x.copyOf().also { y ->
        var i = 0
        while (i < y.size / 2) { val n = minOf(chunk, y.size / 2 - i); val b = y.copyOfRange(i * 2, (i + n) * 2); e.process(b, n); b.copyInto(y, i * 2); i += n }
    }

    /** Level of the second half, so filters and glides have settled. */
    private fun db(x: FloatArray): Double { var s = 0.0; val h = x.size / 2; for (i in h until x.size) s += x[i] * x[i].toDouble(); return 10 * log10(s / (x.size - h) + 1e-20) }
    private fun engine(p: SoundParams) = SoundEngine(fs).also { it.target = p }

    private fun everything(space: String) = SoundParams(true, FloatArray(10) { 12f }, 1f, 1f, 1f, 1f, 1f, space, 1f, 1f, 1f, true)

    @Test fun offMeansUntouched() {
        val x = tone(440.0, 0.5f, 0.99f)
        assertArrayEquals(x, run(engine(SoundParams(on = false, bands = FloatArray(10) { 6f })), x), 0f)
        assertArrayEquals(x, run(engine(SoundParams(on = true)), x), 0f)
    }

    @Test fun equalizerHitsItsMarks() {
        for (i in EQ_BANDS.indices) {
            val b = FloatArray(10); b[i] = -6f // a cut leaves the pre-gain alone
            val hz = EQ_BANDS[i].toDouble().coerceAtLeast(24.0)
            val x = tone(hz, 1f)
            val got = db(run(engine(SoundParams(true, b)), x)) - db(x)
            println("EQ ${EQ_BANDS[i]} Hz: wanted -6.0 dB, got ${"%.2f".format(got)}")
            assertTrue("${EQ_BANDS[i]} Hz: $got", got in -6.8..-4.4)
        }
        val b = FloatArray(10); b[5] = -12f
        val far = tone(62.0, 1f)
        assertEquals("other bands stay", 0.0, db(run(engine(SoundParams(true, b)), far)) - db(far), 0.4)
    }

    /** Loud noise through every effect at full: never above the ceiling, never NaN. */
    @Test fun neverClips() {
        val rnd = Random(4)
        val noise = FloatArray(fs * 2) { rnd.nextFloat() * 2f - 1f }
        for (s in SPACES) {
            val y = run(engine(everything(s.key)), noise)
            val peak = y.maxOf { abs(it) }
            println("space ${s.key}: peak $peak")
            assertTrue("NaN in ${s.key}", y.none { it.isNaN() || it.isInfinite() })
            assertTrue("peak $peak in ${s.key}", peak <= 1.0f)
        }
    }

    @Test fun karaokeTakesTheVoiceAndKeepsTheBand() {
        val p = SoundParams(true, vocal = -1f)
        val voice = tone(1000.0, 1f); val band = tone(1000.0, 1f, side = true); val drum = tone(60.0, 1f)
        val v = db(run(engine(p), voice)) - db(voice); val b = db(run(engine(p), band)) - db(band); val d = db(run(engine(p), drum)) - db(drum)
        println("karaoke: centre voice $v dB, sides $b dB, low drum $d dB")
        assertTrue(v < -14); assertEquals(0.0, b, 0.5); assertTrue(d > -3)
    }

    @Test fun effectsAreHeard() {
        val rnd = Random(1)
        val x = FloatArray(fs * 3) { (rnd.nextGaussian() * 0.05).toFloat() }
        val low = tone(60.0, 1f, 0.05f); val high = tone(12000.0, 1f, 0.02f)
        val bass = db(run(engine(SoundParams(true, bass = 1f)), low)) - db(low)
        val clear = db(run(engine(SoundParams(true, clarity = 1f)), high)) - db(high)
        println("bass $bass dB, clarity $clear dB")
        assertTrue(bass > 3); assertTrue(clear > 2)
        val quiet = tone(500.0, 2f, 0.01f); val loud = tone(500.0, 2f, 0.7f)
        val nq = db(run(engine(SoundParams(true, night = 1f)), quiet)); val nl = db(run(engine(SoundParams(true, night = 1f)), loud))
        println("night: ${"%.1f".format(db(loud) - db(quiet))} dB apart before, ${"%.1f".format(nl - nq)} after")
        assertTrue(nl - nq < (db(loud) - db(quiet)) * 0.7)
        for (s in SPACES.drop(1)) {
            // A room keeps sounding after the music stops, then dies away.
            val click = FloatArray(fs * 2 * 8); for (i in 0 until 400) { click[i * 2] = 0.5f; click[i * 2 + 1] = -0.2f }
            val y = run(engine(SoundParams(true, space = s.key, spaceAmount = 1f)), click)
            fun e(a: Float, b: Float): Double { var t = 0.0; for (i in (a * fs).toInt() * 2 until (b * fs).toInt() * 2) t += y[i] * y[i].toDouble(); return sqrt(t) }
            println("room ${s.key}: 0.1 s ${e(0.1f, 0.2f)}, 7 s ${e(7f, 7.9f)}")
            assertTrue(e(0.1f, 0.2f) > 1e-4); assertTrue("${s.key} rings for ever", e(7f, 7.9f) < e(0.1f, 0.2f) * 0.05)
        }
        val diff = run(engine(SoundParams(true, orbit = 1f)), x)
        var most = 0.0
        for (w in 0 until 14) { var l = 0.0; var r = 0.0; for (i in w * 4800 until (w + 1) * 4800) { l += diff[i * 2] * diff[i * 2]; r += diff[i * 2 + 1] * diff[i * 2 + 1] }; most = maxOf(most, abs(10 * log10(l / r))) }
        println("8D: up to ${"%.1f".format(most)} dB between the ears"); assertTrue(most > 4)
    }

    /** Flipping between scenes and off, in the middle of a pure tone, must not click. */
    @Test fun switchingDoesNotClick() {
        val e = SoundEngine(fs)
        val x = tone(200.0, 4f, 0.25f)
        val scenes = listOf(SoundParams(), everything("cinema"), SoundParams(true, vocal = 0.5f), SoundParams(true, space = "concert", spaceAmount = 0.8f), SoundParams(true, FloatArray(10) { if (it < 4) 9f else -9f }), SoundParams())
        val y = x.copyOf(); var i = 0; var n = 0
        while (i < y.size / 2) { e.target = scenes[(n++ / 40) % scenes.size]; val m = minOf(480, y.size / 2 - i); val b = y.copyOfRange(i * 2, (i + m) * 2); e.process(b, m); b.copyInto(y, i * 2); i += m }
        var jump = 0f; var where = 0
        for (k in 1 until y.size / 2) { val j = abs(y[k * 2] - y[k * 2 - 2]); if (j > jump) { jump = j; where = k } }
        println("biggest step between two samples: $jump at ${where / 48} ms (the tone itself: ${0.25 * 2 * PI * 200 / fs})")
        assertTrue("click of $jump", jump < 0.16f)
    }

    @Test fun fastEnough() {
        val x = tone(300.0, 4f); val e = engine(everything("concert"))
        run(e, x)
        val t = System.nanoTime(); run(e, x); val ms = (System.nanoTime() - t) / 1e6
        println("4 s of music with every effect on: ${"%.0f".format(ms)} ms (${"%.0f".format(4000 / ms)}x real time)")
        assertTrue(ms < 1000)
    }
}
