package com.mouara.music

import android.content.Context
import android.os.Looper
import android.view.View
import com.mouara.music.core.CrashLog
import com.mouara.music.core.Prefs
import com.mouara.music.drive.Drive
import com.mouara.music.drive.DriveBar
import com.mouara.music.island.Island
import com.mouara.music.island.IslandPrefs
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSettings
import java.time.Duration

/** The island and driving bar inside the real player service, with real windows. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class OverlayServiceTest {
    private lateinit var svc: ServiceController<PlaybackService>
    private val ctx get() = RuntimeEnvironment.getApplication() as Context

    private fun view(name: String) = Island::class.java.getDeclaredField(name).apply { isAccessible = true }.get(Island) as View?
    private val pill get() = view("pill")
    private val card get() = view("card")

    private fun ms(n: Long) { var left = n; while (left > 0) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); left -= 16 } }

    @Before fun start() {
        // Real windows need the automatic frame clock (IslandTest steps the frames by hand).
        ShadowChoreographer.setPaused(false)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        ShadowSettings.setCanDrawOverlays(true)
        CrashLog.clear()
        IslandPrefs.on.value = true
        svc = Robolectric.buildService(PlaybackService::class.java).create()
        NowPlaying.song.value = Song("a", "Lagu Satu", listOf(ArtistRef("Artis", null)), durationSec = 200)
        svc.get().player.playWhenReady = true
        Island.refresh()
        ms(800)
    }

    @After fun stop() { Drive.stop(); runCatching { svc.destroy() }; ms(50) }

    private fun clean() = assertEquals("something was contained and logged", "", CrashLog.read())

    @Test fun opensClosesAndHandsOver() {
        assertEquals(View.VISIBLE, pill!!.visibility)
        assertEquals("card must take no touches while closed", View.GONE, card!!.visibility)
        val size = pill!!.layoutParams.width to pill!!.layoutParams.height
        repeat(25) {
            Island.expand(); ms(900)
            assertTrue(Island.isExpanded()); assertEquals(View.VISIBLE, card!!.visibility)
            Island.collapse(); ms(1100)
            assertFalse(Island.isExpanded()); assertEquals(View.GONE, card!!.visibility); assertEquals(View.VISIBLE, pill!!.visibility)
        }
        assertEquals("the pill window was resized", size, pill!!.layoutParams.width to pill!!.layoutParams.height)
        // Impatient fingers: open/close at every possible moment of the animation.
        repeat(20) { Island.expand(9f); Island.collapse(-9f); Island.expand(); if (it % 3 == 0) ms(16); Island.collapse() }
        for (n in 1..60) { if (n % 2 == 0) Island.collapse(-9f) else Island.expand(9f); ms((n * 37L) % 400) }
        Island.collapse(); ms(1200)
        assertEquals(View.GONE, card!!.visibility); assertEquals(View.VISIBLE, pill!!.visibility)
        clean()
    }

    @Test fun closesByItself() {
        Island.expand(); ms(900)
        ms(IslandPrefs.collapseAfter.value * 1000L + 1500)
        assertFalse(Island.isExpanded()); assertEquals(View.GONE, card!!.visibility)
        clean()
    }

    @Test fun songsChangeRotationAndSettings() {
        Island.expand(); ms(200)
        NowPlaying.song.value = Song("b", "Lagu Dua", listOf(ArtistRef("Artis", null)), durationSec = 100)
        ms(300)
        RuntimeEnvironment.setQualifiers("+land")
        svc.get().onConfigurationChanged(ctx.resources.configuration); ms(900)
        assertNotNull(pill); assertFalse(Island.isExpanded())
        IslandPrefs.size.value = 130; Island.settingsChanged(); ms(700)
        assertEquals(View.VISIBLE, pill!!.visibility)
        Island.hideUntilNextSong(); ms(900)
        assertEquals("swiped away", View.GONE, pill!!.visibility)
        NowPlaying.song.value = Song("c", "Lagu Tiga", listOf(ArtistRef("Artis", null)), durationSec = 100); ms(900)
        assertEquals("back for the next song", View.VISIBLE, pill!!.visibility)
        IslandPrefs.size.reset()
        clean()
    }

    @Test fun staysAMomentAfterPause() {
        svc.get().player.playWhenReady = false; Island.refresh(); ms(3000)
        assertEquals(View.VISIBLE, pill!!.visibility)
        ms(7000)
        assertEquals(View.GONE, pill!!.visibility)
        clean()
    }

    /** What "force close" was: an error inside the island. Now it is written down, the island goes, the player stays. */
    @Test fun anErrorInsideNeverReachesThePlayer() {
        Island.fail(IllegalArgumentException("alpha must be between 0 and 255.")); ms(100)
        assertNull(pill); assertNull(card)
        assertTrue(svc.get().player.playWhenReady); assertNotNull(PlaybackService.instance)
        assertTrue(CrashLog.read().contains("Dynamic Island (contained)"))
        ms(3500)
        assertNotNull("comes back after a moment", pill)
    }

    @Test fun drivingBarReplacesTheIsland() {
        Drive.start(); ms(900)
        assertTrue(DriveBar.showing)
        assertEquals(View.GONE, pill?.visibility ?: View.GONE)
        Drive.stop(); ms(900)
        assertFalse(DriveBar.showing)
        assertEquals(View.VISIBLE, pill!!.visibility)
        clean()
    }

    @Test fun reducedMotion() {
        Prefs.motion.value = "reduced"
        Island.expand(); ms(400); assertEquals(View.VISIBLE, card!!.visibility)
        Island.collapse(); ms(400); assertEquals(View.GONE, card!!.visibility)
        Prefs.motion.reset()
        clean()
    }
}
