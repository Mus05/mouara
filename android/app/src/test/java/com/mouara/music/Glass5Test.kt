package com.mouara.music

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.mouara.music.core.Prefs
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.player.PlayerOpen
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** The glass player of 5.0: the disc at rest, turning under a real finger, and growing out of the small cover. */
class Glass5PlayerTest : LookTest() {
    private fun start() { play(); PlayerConn.queue.value = songs.take(8); PlayerConn.index.value = 0; rule.setContent { MouaraTheme { MainShell() } }; ui { Nav.select(Tab.Home) } }
    private fun frames(n: Int) = repeat(n) { rule.mainClock.advanceTimeByFrame(); shadowOf(Looper.getMainLooper()).idle() }

    @Test fun rest() {
        start(); PlayerConn.index.value = 2; com.mouara.music.playback.NowPlaying.song.value = songs[2]
        ui { Nav.playerOpen = true }; snap("5-player")
        assertEquals(1f, PlayerOpen.p.value, 0.001f)
        ui { Nav.lyricsOpen = true }; snap("5-lyrics")
        ui { Nav.lyricsOpen = false; Nav.queueOpen = true }; snap("5-queue"); ui { Nav.queueOpen = false }
        ui { Nav.playerOpen = false }; go(); assertEquals(0f, PlayerOpen.p.value, 0.001f)
    }

    @Test fun turns() {
        Prefs.motion.value = "full"; start(); ui { PlayerConn.index.value = 2 }; ui { Nav.playerOpen = true }; go(8)
        rule.onRoot().performTouchInput { down(Offset(width * 0.6f, height * 0.42f)); repeat(12) { moveBy(Offset(-width * 0.028f, 0f)); advanceEventTime(16) } }
        frames(3); save("5-turning")
        rule.onRoot().performTouchInput { up() }; go()
        // Pulled down it shrinks towards the bar, and let go far enough it closes.
        rule.onRoot().performTouchInput { down(Offset(width * 0.5f, height * 0.42f)); repeat(10) { moveBy(Offset(0f, height * 0.03f)); advanceEventTime(16) } }
        frames(3); assertTrue("pulled: ${PlayerOpen.p.value}", PlayerOpen.p.value < 0.9f); save("5-pulled")
        rule.onRoot().performTouchInput { up() }; go(); assertFalse(Nav.playerOpen)
    }

    @Test fun grows() {
        Prefs.motion.value = "full"; start(); go()
        rule.runOnUiThread { Nav.playerOpen = true }; shadowOf(Looper.getMainLooper()).idle()
        listOf(5, 6, 8).forEachIndexed { i, n -> frames(n); save("5-grow-$i") }
        go(); assertEquals(1f, PlayerOpen.p.value, 0.01f)
    }
}

/** The pages of 5.0, to look at. In two classes, so they are drawn side by side. */
class Glass5HomeTest : LookTest() {
    @Test fun home() {
        play(); rule.setContent { MouaraTheme { MainShell() } }; ui { Nav.select(Tab.Home) }; snap("5-home")
        listOf(3, 5, 7).forEachIndexed { i, at -> scrollTo(at); snap("5-home${i + 2}") }
        ui { Nav.push(com.mouara.music.ui.nav.Route.AlbumPage("al0", null)) }; snap("5-album"); ui { Nav.pop() }
    }
}

class Glass5PagesTest : LookTest() {
    @Test fun pages() {
        play(); rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Explore) }; snap("5-explore"); ui { Nav.select(Tab.Radio) }; snap("5-radio")
        ui { Nav.select(Tab.Library) }; snap("5-library"); ui { Nav.push(com.mouara.music.ui.nav.Route.SettingsPage("appearance")) }; snap("5-appearance"); scrollTo(1); rule.onRoot().performTouchInput { repeat(3) { down(Offset(width * 0.5f, height * 0.7f)); repeat(8) { moveBy(Offset(0f, -height * 0.07f)); advanceEventTime(30) }; advanceEventTime(300); up() } }; snap("5-icons"); ui { Nav.pop(); Nav.push(com.mouara.music.ui.nav.Route.Settings) }; snap("5-settings"); ui { Nav.pop() }
    }
}

/** Search, menus, messages, the artist and the opening. */
class Glass5PanelsTest : LookTest() {
    @Test fun panels() {
        play(); rule.setContent { MouaraTheme { MainShell() } }
        ui { com.mouara.music.data.Library.addSearch("hujan"); com.mouara.music.data.Library.addSearch("kota senja"); Nav.select(Tab.Search) }; snap("5-search")
        ui { Nav.select(Tab.Library); com.mouara.music.ui.components.Actions.songMenu(songs[1]) }; snap("5-menu"); ui { com.mouara.music.ui.components.Overlay.dismissTop() }; go()
        ui { com.mouara.music.ui.components.Overlay.toast("Ditambah ke Lagu disukai", com.mouara.music.R.drawable.ic_heart) }; save("5-toast"); go(8)
        ui { Nav.playerOpen = true }; go(); ui { com.mouara.music.ui.player.playerMenu(songs[0], androidx.compose.ui.geometry.Rect(700f, 60f, 800f, 160f)) }; snap("5-popover")
        ui { com.mouara.music.ui.components.Overlay.dismissTop(); Nav.playerOpen = false }; go()
        com.mouara.music.ui.screens.PageCache.put("artist:ar0", com.mouara.music.yt.ArtistPage(com.mouara.music.yt.Artist("ar0", "Nadia Rahman", songs[2].thumbnail), null, null, "1.2 juta pendengar", shelves = listOf(com.mouara.music.yt.Shelf("Lagu popular", songs.take(6), style = com.mouara.music.yt.ShelfStyle.List))))
        ui { Nav.push(com.mouara.music.ui.nav.Route.ArtistPage("ar0", com.mouara.music.yt.Artist("ar0", "Nadia Rahman", songs[2].thumbnail))) }; snap("5-artist")
        rule.onRoot().performTouchInput { down(Offset(width * 0.5f, height * 0.7f)); repeat(9) { moveBy(Offset(0f, -30f)); advanceEventTime(40) }; advanceEventTime(400); up() }; go(1); save("5-artist-melts"); go()
        ui { com.mouara.music.ui.nav.Nav.pop() }
    }
}

class Glass5OpeningTest : LookTest() {
    @Test fun opening() {
        play(); Prefs.introSound.value = false; Prefs.motion.value = "full"
        rule.setContent { MouaraTheme { androidx.compose.foundation.layout.Box { MainShell(); com.mouara.music.ui.MouaraSplash {} } } }
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame(); var at = 0L
        listOf(500L, 1300L, 2150L, 2700L).forEachIndexed { i, t -> rule.mainClock.advanceTimeBy(t - at); at = t; shadowOf(Looper.getMainLooper()).idle(); save("5-opening-$i") }
    }
}

/** The light must have colours whatever the cover is, and never blind the words on it. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class Glass5LightTest {
    @Test fun everyCoverGivesLight() {
        listOf(listOf(0xFFFF7A59.toInt(), 0xFF5B3BE8.toInt()), listOf(0xFF808080.toInt()), listOf(0xFF000000.toInt()), listOf(0xFFFFFFFF.toInt()), listOf(0xFF102010.toInt(), 0xFF203020.toInt())).forEach { p ->
            val l = com.mouara.music.ui.glass.Light.of(p, p[0]); val c = FloatArray(3)
            listOf(false, true).forEach { player ->
                var most = 0f; var middle = 0f; var n = 0
                for (y in 0 until 60) for (x in 0 until 27) {
                    com.mouara.music.ui.glass.LightMath.at((x + 0.5f) / 27, (y + 0.5f) / 60, 0.45f, l, player, 1f, 4f, c)
                    assertTrue(c.all { it.isFinite() && it >= 0f }); val lum = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]; most = maxOf(most, lum)
                    if (y in 15..42) { middle += lum; n++ }
                }
                assertTrue("light is there: $most", most > 0.1f); assertTrue("dark enough to read on: ${middle / n}", middle / n < 0.22f)
            }
        }
    }
}

/** What moves in 5.0, caught on the way: cards standing in a curve, a tab filling like a drop, the rainbow on the disc. */
class Glass5MotionTest : LookTest() {
    @Test fun moving() {
        Prefs.motion.value = "full"; play(); PlayerConn.queue.value = songs.take(8); PlayerConn.index.value = 1
        rule.setContent { MouaraTheme { MainShell() } }; ui { Nav.select(Tab.Home) }; go(6)
        rule.onRoot().performTouchInput { down(Offset(width * 0.8f, height * 0.4f)); repeat(6) { moveBy(Offset(-width * 0.06f, 0f)); advanceEventTime(30) }; advanceEventTime(300); up() }; go(2); save("5-curve")
        rule.runOnUiThread { Nav.select(Tab.Library) }; shadowOf(Looper.getMainLooper()).idle()
        listOf(7, 9).forEachIndexed { i, n -> repeat(n) { rule.mainClock.advanceTimeByFrame(); shadowOf(Looper.getMainLooper()).idle() }; save("5-tab-$i") }
        ui { Nav.playerOpen = true }; go(8); save("5-prism")
    }
}
