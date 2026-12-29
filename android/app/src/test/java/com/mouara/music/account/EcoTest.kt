package com.mouara.music.account

import androidx.media3.common.PlaybackParameters
import com.mouara.music.core.Eco
import com.mouara.music.core.EcoMeter
import com.mouara.music.geng.Line
import com.mouara.music.playback.ChipSound
import com.mouara.music.playback.SoundParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When battery is saved, and what that means for the line and the sound. */
class EcoTest {
    @Test fun whenToSave() {
        fun d(mode: String, battery: Int, charging: Boolean = false, saver: Boolean = false) = Eco.decide(mode, 20, battery, charging, saver)
        assertTrue(d("auto", 20)); assertFalse(d("auto", 21)); assertFalse("charging", d("auto", 5, charging = true)); assertTrue("the phone saves too", d("auto", 90, saver = true)); assertFalse(d("auto", 90, charging = true, saver = true))
        assertFalse("not known yet", d("auto", -1)); assertTrue(d("on", 100, charging = true)); assertFalse(d("off", 1, saver = true))
    }

    @Test fun theLineIsOnlyOpenWhileItIsOfUse() {
        val n = Line.Need(signedIn = true)
        assertFalse("nobody without a gang takes a place", n.copy(front = true, seen = true).wanted); assertTrue("to make or join one", n.copy(front = true, gengScreen = true).wanted); assertFalse("the screen is off", n.copy(gengScreen = true).wanted)
        val m = n.copy(member = true); assertFalse("music off, app away", m.wanted); assertTrue(m.copy(front = true).wanted); assertTrue("friends see the song", m.copy(seen = true).wanted)
        val e = m.copy(eco = true); assertFalse(e.copy(front = true, seen = true).wanted); assertTrue(e.copy(front = true, gengScreen = true).wanted); assertTrue("together", e.copy(jam = true).wanted); assertTrue(e.copy(held = true).wanted)
        assertFalse("signed out", m.copy(signedIn = false, front = true, seen = true, jam = true, held = true, gengScreen = true).wanted)
    }

    @Test fun theChipOnlyPlaysWhatItCan() {
        fun p(s: SoundParams = SoundParams(on = true), speed: Float = 1f, skip: Boolean = false, fades: Boolean = false, loop: Boolean = false, jam: Boolean = false) = ChipSound.possible(s, PlaybackParameters(speed), skip, fades, loop, jam)
        assertTrue(p()); assertFalse(p(SoundParams(on = true, bass = 0.2f))); assertTrue("effects off", p(SoundParams(on = false, bass = 0.2f))); assertFalse(p(speed = 1.25f)); assertFalse(p(skip = true)); assertFalse(p(fades = true)); assertFalse(p(loop = true)); assertFalse(p(jam = true))
    }

    @Test fun theMeterOnlyCountsWhatItSaw() {
        EcoMeter.forget(); val min = 60_000L; var t = 0L
        fun f(level: Int, after: Long = 0, eco: Boolean = false, charging: Boolean = false, playing: Boolean = true) { t += after * min; EcoMeter.feed(level, charging, playing, eco, t) }
        f(80); f(79, 10); assertNull(EcoMeter.rate(false)) // the first one had begun earlier
        f(78, 30); f(77, 30); assertEquals("two percent in an hour", 2f, EcoMeter.rate(false)!!, 0.01f); assertNull(EcoMeter.rate(true))
        f(77, 100, playing = false); f(70, 100, playing = false); f(70, 1); f(69, 5); f(68, 30); assertEquals("silence is left out", 2f, EcoMeter.rate(false)!!, 0.01f)
        f(68, 1, eco = true); f(67, 40, eco = true); f(66, 60, eco = true); f(65, 60, eco = true); assertEquals("one an hour", 1f, EcoMeter.rate(true)!!, 0.01f)
        f(66, 5, eco = true, charging = true); f(90, 60, eco = true, charging = true); f(90, 1, eco = true); f(89, 3, eco = true); f(88, 60, eco = true); assertEquals("charging is left out", 1f, EcoMeter.rate(true)!!, 0.01f)
        EcoMeter.forget(); assertNull(EcoMeter.rate(true))
    }
}
