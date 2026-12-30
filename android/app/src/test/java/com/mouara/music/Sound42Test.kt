package com.mouara.music

import com.mouara.music.core.Opt
import com.mouara.music.core.Prefs
import com.mouara.music.playback.Ambience
import com.mouara.music.playback.AudioFx
import com.mouara.music.playback.AutoEq
import com.mouara.music.playback.Compare
import com.mouara.music.playback.Devices
import com.mouara.music.playback.EQ_BANDS
import com.mouara.music.playback.EqPoint
import com.mouara.music.playback.Hearing
import com.mouara.music.playback.Meter
import com.mouara.music.playback.Noise
import com.mouara.music.playback.SoundEngine
import com.mouara.music.playback.SoundParams
import com.mouara.music.playback.SoundShot
import com.mouara.music.ui.screens.gainAt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin

/** Features 336-348. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Sound42Test {
    private val fs = 48_000
    @After fun clean() { (Opt.shared + Opt.privateToPhone).forEach { it.reset() }; AudioFx.voice.value = null; AudioFx.bypass.value = false; AudioFx.resetAll(); Prefs.fxOutput.reset(); Compare.clear() }

    private fun tone(hz: Double, l: Float, r: Float, secs: Float = 1f) = FloatArray((fs * secs).toInt() * 2).also { a -> for (i in 0 until a.size / 2) { val v = (0.1 * sin(2 * PI * hz * i / fs)).toFloat(); a[i * 2] = v * l; a[i * 2 + 1] = v * r } }
    private fun run(p: SoundParams, x: FloatArray) = x.copyOf().also { SoundEngine(fs).apply { target = p }.process(it, it.size / 2) }
    private fun db(x: FloatArray, side: Int): Double { var s = 0.0; for (i in x.size / 4 until x.size / 2) s += x[i * 2 + side] * x[i * 2 + side].toDouble(); return 10 * log10(s / (x.size / 4) + 1e-20) }

    @Test fun freeFilters() {
        for ((kind, at, away) in listOf(Triple(0, 1000.0, 60.0), Triple(1, 40.0, 4000.0), Triple(2, 15_000.0, 200.0))) {
            val p = EqPoint(kind, if (kind == 0) 1000f else if (kind == 1) 150f else 6000f, -9f, 1.5f); val s = SoundParams(true, points = floatArrayOf(kind.toFloat(), p.hz, p.db, p.q))
            listOf(at, away).forEach { hz -> val x = tone(hz, 1f, 1f); assertEquals("kind $kind at $hz: as drawn", gainAt(p, hz.toFloat()).toDouble(), db(run(s, x), 0) - db(x, 0), 0.5) }
        }
        assertTrue(SoundParams(true, points = floatArrayOf(0f, 1000f, 0f, 1f)).neutral); assertFalse(SoundParams(true, points = floatArrayOf(0f, 1000f, 3f, 1f)).neutral)
        // Everything moved about while it plays: no click, nothing broken.
        val e = SoundEngine(fs); val x = tone(300.0, 1f, 1f, 2f); var last = 0f; var jump = 0f; var i = 0
        while (i < x.size / 2) { e.target = SoundParams(true, points = floatArrayOf((i / 4800 % 3).toFloat(), 100f + i % 9000, if (i / 2400 % 2 == 0) 8f else -8f, 0.5f + i % 7)); val b = x.copyOfRange(i * 2, (i + 480) * 2); e.process(b, 480); for (k in 0 until 480) { assertTrue(b[k * 2].isFinite()); jump = maxOf(jump, abs(b[k * 2] - last)); last = b[k * 2] }; i += 480 }
        assertTrue("largest step $jump", jump < 0.08f)
    }

    @Test fun ears() {
        val left = tone(500.0, 1f, 0f)
        val m = run(SoundParams(true, mono = true), left); assertEquals("mono: the same in both", db(m, 0), db(m, 1), 0.05); assertEquals(-6.0, db(m, 0) - db(left, 0), 0.2)
        val b = run(SoundParams(true, balance = 0.5f), tone(500.0, 1f, 1f)); assertEquals("right is favoured", 6.0, db(b, 1) - db(b, 0), 0.2)
        val c = run(SoundParams(true, cross = 1f), left); assertTrue("the other ear hears some", db(c, 1) in db(c, 0) - 14..db(c, 0) - 3); val high = run(SoundParams(true, cross = 1f), tone(8000.0, 1f, 0f)); assertTrue("but hardly the high notes", db(high, 1) < db(high, 0) - 20)
        assertEquals("not from a speaker", -200.0, db(run(SoundParams(true, cross = 1f, mono = false, balance = 0.01f, headphones = false), left), 1), 1.0)
    }

    @Test fun earsStayWhenEffectsAreOff() {
        Prefs.fxOutput.value = "head"; Opt.mono.value = true; Prefs.fxClarity.value = 50; AudioFx.apply(); assertTrue(AudioFx.processor.params.clarity > 0)
        AudioFx.compare(true); assertTrue(AudioFx.processor.params.mono); assertEquals(0f, AudioFx.processor.params.clarity); AudioFx.compare(false); Prefs.fxOn.value = false; AudioFx.apply(); assertTrue(AudioFx.processor.params.mono)
        Opt.mono.value = false; AudioFx.apply(); assertTrue("nothing left: untouched", AudioFx.processor.params.neutral); AudioFx.voice.value = -100; AudioFx.apply(); assertEquals("karaoke works with the effects off", -1f, AudioFx.processor.params.vocal)
    }

    @Test fun eachDeviceItsSound() {
        Opt.soundByDevice.value = true; SoundShot.moved(null, "speaker"); AudioFx.applyPreset("Bass"); SoundShot.moved("speaker", "wire"); assertEquals("new: as before", "Bass", Prefs.eqPreset.value)
        AudioFx.applyPreset("Vocal"); Opt.balance.value = 30; SoundShot.moved("wire", "speaker"); assertEquals("Bass", Prefs.eqPreset.value); assertEquals(0, Opt.balance.value); assertEquals(AudioFx.presets["Bass"]!!.toList(), AudioFx.levels.value)
        SoundShot.moved("speaker", "wire"); assertEquals("Vocal", Prefs.eqPreset.value); assertEquals(30, Opt.balance.value)
        Opt.soundByDevice.value = false; AudioFx.applyPreset("Flat"); SoundShot.moved("wire", "speaker"); assertEquals("Flat", Prefs.eqPreset.value); assertEquals("speaker", Opt.lastDevice.value)
    }

    @Test fun comparing() {
        AudioFx.applyPreset("Bass"); Compare.tap(0); AudioFx.applyPreset("Treble"); Compare.tap(1); assertEquals("B is what is heard now", "Treble", Prefs.eqPreset.value)
        // What was changed while A was on stays with A.
        Compare.tap(0); assertEquals("Treble", Prefs.eqPreset.value); AudioFx.applyPreset("Vocal"); Compare.tap(1); assertEquals("Treble", Prefs.eqPreset.value); Compare.tap(0); assertEquals("Vocal", Prefs.eqPreset.value)
    }

    @Test fun autoEq() {
        val p = AutoEq.read("Preamp: -6.4 dB\nFilter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.70\nFilter 2: ON PK Fc 2.1 Hz Gain 1 dB Q 1\nFilter 3: ON PK Fc 3200 Hz Gain -4,2 dB Q 1.41\nFilter 4: OFF PK Fc 9 Hz Gain 1 dB Q 1\nFilter 5: ON HSC Fc 10000 Hz Gain -2.0 dB Q 0.70")!!
        assertEquals(listOf(1, 0, 2), p.points.map { it.kind }); assertEquals(-4.2f, p.points[1].db); assertNull(p.bands)
        val g = AutoEq.read("GraphicEQ: 20 -1.0; 31 -2.0; 62 -4; 125 -6; 250 -6; 500 -6; 1000 -6; 2000 -6; 4000 -3; 8000 -6; 16000 -9; 20000 -9")!!; assertEquals(10, g.bands!!.size); assertEquals(4f, g.bands!![0]); assertEquals(0f, g.bands!![5]); assertEquals(3f, g.bands!![7]); assertEquals(-3f, g.bands!![9])
        assertNull(AutoEq.read("hello")); assertNull(AutoEq.read("GraphicEQ: a b; c"))
    }

    @Test fun ownPresetsBringTheirFilters() {
        AudioFx.setPoints(listOf(EqPoint(0, 900f, 4f))); AudioFx.savePreset("Aku"); AudioFx.applyPreset("Flat"); assertTrue(AudioFx.points.value.isEmpty()); AudioFx.applyPreset("Aku"); assertEquals(900f, AudioFx.points.value.single().hz); AudioFx.reload(); assertEquals(4f, AudioFx.points.value.single().db)
        assertTrue(EqPoint.read("nonsense").isEmpty()); assertEquals(SoundEngine.MAX_POINTS, EqPoint.read(EqPoint.write(List(30) { EqPoint() })).size); AudioFx.deletePreset("Aku")
    }

    @Test fun hearing() {
        val usual = listOf(19.7f, 8.8f, 2.0f, 0f, -3.7f, -7.8f, 10.2f, 9.8f).map { it - 60 }; assertTrue("an ordinary ear needs nothing", Hearing.bands(usual).all { it == 0f })
        val worse = usual.mapIndexed { i, v -> if (i >= 5) v + 16 else v }; val b = Hearing.bands(worse); assertEquals(0f, b[EQ_BANDS.indexOf(500)]); assertTrue(b[EQ_BANDS.indexOf(4000)] in 7f..9f); assertTrue(Hearing.bands(List(8) { null }).all { it.isFinite() && abs(it) <= 9f })
    }

    @Test fun limit() {
        assertNull(Devices.most(15, 100, false, "wire")); assertEquals(9, Devices.most(15, 60, true, "wire")); assertNull(Devices.most(15, 60, true, "speaker")); assertEquals(9, Devices.most(15, 60, false, "speaker")); assertNull(Devices.most(15, 60, true, null)); assertEquals(1, Devices.most(15, 1, false, null))
    }

    @Test fun rainWavesFan() {
        val x = FloatArray(2048 * 2); fun level(r: Float, w: Float, f: Float, secs: Int = 14): Double { val n = Noise(44_100); var s = 0.0; var k = 0L; repeat(44_100 * secs / 2048) { t -> n.fill(x, 2048, r, w, f); if (t > 40) { x.forEach { s += it * it; assertTrue(it.isFinite() && abs(it) <= 1f) }; k += x.size } }; return 10 * log10(s / k + 1e-12) }
        listOf(level(1f, 0f, 0f), level(0f, 1f, 0f), level(0f, 0f, 1f)).also { println("AMBIENCE $it") }.forEach { assertTrue("$it", it in -34.0..-10.0) }; level(1f, 1f, 1f, 4)
        val n = Noise(44_100); n.fill(x, 2048, 0f, 0f, 0f); assertTrue(x.all { it == 0f } && n.silent)
        Ambience.set("rain", 40); Ambience.set("fan", 10); assertEquals(mapOf("rain" to 40, "fan" to 10), Ambience.mix()); Ambience.set("rain", 0); assertEquals("fan=10", Opt.ambience.value); assertTrue(Ambience.mix("x=1,rain=,fan=-3").isEmpty())
    }

    @Test fun meter() { repeat(60) { Meter.feed(tone(1000.0, 1f, 1f, 0.02f), 960) }; assertEquals(-23.0, Meter.level.toDouble(), 0.6); assertEquals(-20.0, Meter.peak.toDouble(), 0.5); assertNotNull(Meter) }
}
