package com.mouara.music

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.mouara.music.core.Prefs
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.shell.Chrome
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private val words = listOf("Kota dah tidur, kita belum", "Di bawah lampu jalan yang malap", "Kau kira bintang, aku kira detik", "Kita kejar pagi yang belum tiba", "Biar jauh, biar perlahan", "Lebuh raya ini milik kita", "Radio lama nyanyi lagu kita", "Dan malam pun ikut sama", "Kita kejar pagi yang belum tiba", "Sampai lampu terakhir padam", "Kota dah tidur, kita belum", "Kita belum")

/** The look of 6.0 (that of Mouara on the PC), to look at and to touch. */
class Look60HomeTest : LookTest() {
    private fun start() { play(); PlayerConn.queue.value = songs.take(8); PlayerConn.index.value = 0; rule.setContent { MouaraTheme { MainShell() } }; ui { Nav.playerOpen = false; Nav.lyricsOpen = false; Nav.queueOpen = false; Chrome.collapsed = false; Nav.select(Tab.Home); while (Nav.depth > 1) Nav.pop() } }

    @Test fun home() {
        start(); snap("60-home")
        // The shelf is pulled along: another record stands open, and the page has not moved.
        rule.onRoot().performTouchInput { down(Offset(width * 0.7f, height * 0.72f)); repeat(8) { moveBy(Offset(-width * 0.05f, 0f)); advanceEventTime(16) }; advanceEventTime(200); up() }; go(); snap("60-home-pulled")
        rule.onRoot().performTouchInput { down(Offset(width * 0.5f, height * 0.6f)); repeat(9) { moveBy(Offset(0f, -height * 0.05f)); advanceEventTime(30) }; advanceEventTime(300); up() }; go(); snap("60-home-down"); assertTrue(Chrome.collapsed)
        ui { Nav.push(Route.Shelves) }; snap("60-shelves"); ui { Nav.pop() }
    }

    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun small() { start(); snap("60-home-small"); ui { Nav.playerOpen = true }; snap("60-player-small") }
    @Test fun names() { Prefs.navLabels.value = true; start(); snap("60-names"); Prefs.navLabels.reset() }
}

class Look60PlayerTest : LookTest() {
    private fun start() { play(); PlayerConn.queue.value = songs.take(8); PlayerConn.index.value = 2; NowPlaying.song.value = songs[2]; rule.setContent { MouaraTheme { MainShell() } }; ui { Nav.playerOpen = false; Nav.lyricsOpen = false; Nav.queueOpen = false; Chrome.collapsed = false; Nav.select(Tab.Home); while (Nav.depth > 1) Nav.pop() } }

    @Test fun player() {
        NowPlaying.lyrics.value = com.mouara.music.lyrics.LyricsParser.parseLrc(words.mapIndexed { i, t -> "[01:%02d.00]%s".format(10 + i * 4, t) }.joinToString("\n"), "ujian"); NowPlaying.line.value = 3
        start(); ui { Nav.playerOpen = true }; snap("60-player")
        ui { Nav.lyricsOpen = true }; snap("60-words"); ui { Nav.lyricsOpen = false; Nav.queueOpen = true }; snap("60-queue"); ui { Nav.queueOpen = false }
        rule.onRoot().performTouchInput { down(Offset(width * 0.5f, height * 0.3f)); repeat(10) { moveBy(Offset(0f, height * 0.03f)); advanceEventTime(16) } }
        repeat(3) { rule.mainClock.advanceTimeByFrame(); shadowOf(Looper.getMainLooper()).idle() }; save("60-player-pulled"); rule.onRoot().performTouchInput { up() }; go(); assertTrue("pulled down it closes", !Nav.playerOpen)
    }

    @Test fun longTitle() { start(); ui { NowPlaying.song.value = songs[2].copy(title = "Menjaga Jodoh Orang Lain (feat. Nadia Rahman) [Versi Akustik Langsung]"); Nav.playerOpen = true }; snap("60-player-long") }
}

/** The phone on its side has to look as Mouara does on the PC. */
@Config(sdk = [30], qualifiers = "w891dp-h411dp-land-xhdpi")
class Look60DeskTest : LookTest() {
    private fun start() { play(); PlayerConn.queue.value = songs.take(8); PlayerConn.index.value = 0; rule.setContent { MouaraTheme { MainShell() } }; ui { Nav.playerOpen = false; Nav.lyricsOpen = false; Nav.queueOpen = false; Nav.select(Tab.Home); while (Nav.depth > 1) Nav.pop() } }

    @Test fun homeAndPlayer() {
        NowPlaying.lyrics.value = com.mouara.music.lyrics.LyricsParser.parseLrc(words.mapIndexed { i, t -> "[01:%02d.00]%s".format(10 + i * 4, t) }.joinToString("\n"), "ujian"); NowPlaying.line.value = 3
        start(); snap("60-desk-home"); ui { Nav.push(Route.Shelves) }; snap("60-desk-shelves"); ui { Nav.pop(); Nav.playerOpen = true }; snap("60-desk-player")
        ui { Nav.lyricsOpen = true }; snap("60-desk-words"); ui { Nav.lyricsOpen = false; Nav.queueOpen = true }; snap("60-desk-queue"); ui { Nav.queueOpen = false; Nav.playerOpen = false }
    }

    @Test fun pages() {
        start(); ui { Nav.push(Route.AlbumPage("al0", null)) }; snap("60-desk-album"); ui { Nav.pop(); Nav.select(Tab.Library) }; snap("60-desk-library"); ui { Nav.push(Route.Settings) }; snap("60-desk-settings"); ui { Nav.swap(Route.SettingsPage("appearance")) }; snap("60-desk-appearance"); ui { Nav.pop() }
        ui { Nav.select(Tab.Search) }; snap("60-desk-search"); ui { Nav.select(Tab.Explore) }; snap("60-desk-explore"); ui { Nav.select(Tab.Radio) }; snap("60-desk-radio"); ui { Nav.push(Route.Equalizer) }; snap("60-desk-sound"); ui { Nav.pop(); Nav.select(Tab.Geng) }; snap("60-desk-geng")
    }

    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun smallest() { start(); snap("60-desk-small-home"); ui { Nav.playerOpen = true }; snap("60-desk-small-player") }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-hdpi") fun tablet() { start(); snap("60-desk-tablet-home"); ui { Nav.playerOpen = true }; snap("60-desk-tablet-player") }
}

class Look60PagesTest : LookTest() {
    @Test fun pages() {
        play(); rule.setContent { MouaraTheme { MainShell() } }; ui { Nav.playerOpen = false; Chrome.collapsed = false; Nav.select(Tab.Library); while (Nav.depth > 1) Nav.pop() }
        snap("60-library"); ui { Nav.push(Route.AlbumPage("al0", null)) }; snap("60-album"); ui { Nav.pop(); Nav.push(Route.Settings) }; snap("60-settings"); ui { Nav.push(Route.SettingsPage("appearance")) }; snap("60-appearance"); ui { Nav.pop(); Nav.pop(); Nav.push(Route.Equalizer) }; snap("60-sound"); ui { Nav.pop() }
        ui { Nav.select(Tab.Search) }; snap("60-search"); ui { Nav.select(Tab.Explore) }; snap("60-explore"); ui { Nav.select(Tab.Radio) }; snap("60-radio"); ui { Nav.select(Tab.Library); com.mouara.music.ui.components.Actions.songMenu(songs[1]) }; snap("60-menu")
    }
}

/** The phone on its side under a real finger: menu, records, player and the way back. */
@Config(sdk = [30], qualifiers = "w891dp-h411dp-land-mdpi")
class Desk60Test : LookTest() {
    private fun on(name: String) = rule.onAllNodes(hasContentDescription(name))
    private fun tap(name: String, at: Int = 0) { on(name)[at].performClick(); go(4) }
    /** In the open player: the pill of the page beneath it has buttons of the same name, and lies first. */
    private fun tapAbove(name: String) { val all = on(name); all[all.fetchSemanticsNodes().lastIndex].performClick(); go(4) }

    @Test fun menuPlayerAndBack() {
        play(); PlayerConn.queue.value = songs.take(8); PlayerConn.index.value = 0; rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.playerOpen = false; Nav.lyricsOpen = false; Nav.queueOpen = false; Nav.select(Tab.Home); while (Nav.depth > 1) Nav.pop() }
        listOf("Cari" to Tab.Search, "Pustaka" to Tab.Library, "Teroka" to Tab.Explore, "Radio" to Tab.Radio, "Geng" to Tab.Geng).forEach { (n, t) -> tap(n); assertEquals(t, Nav.tab) }
        // Settings stand in two parts: another one takes the place of the first, and one step leads back.
        tap("Tetapan"); assertEquals(Route.Settings, Nav.current); val deep = Nav.depth; rule.onAllNodes(hasText("Rupa"))[0].performClick(); go(4); assertEquals(Route.SettingsPage("appearance"), Nav.current); assertEquals(deep, Nav.depth)
        tap("Balik"); assertEquals(Route.Geng, Nav.current); tap("Utama"); assertEquals(Tab.Home, Nav.tab)
        // The shelf follows the finger, and the song under the pill opens the player.
        rule.onRoot().performTouchInput { down(Offset(width * 0.6f, height * 0.72f)); repeat(8) { moveBy(Offset(-width * 0.03f, 0f)); advanceEventTime(16) }; advanceEventTime(200); up() }; go(4); assertEquals("nothing was opened", Route.Home, Nav.current)
        tap("Buka pemain"); assertTrue(Nav.playerOpen); tapAbove("Lirik"); assertTrue(Nav.lyricsOpen); tapAbove("Barisan"); assertTrue(Nav.queueOpen && !Nav.lyricsOpen); tapAbove("Tutup"); assertTrue(!Nav.queueOpen && Nav.playerOpen)
        tapAbove("Tutup pemain"); assertTrue(!Nav.playerOpen)
        ui { Nav.select(Tab.Library) }; snap("60-desk-touched")
        ui { com.mouara.music.ui.components.Actions.songMenu(songs[1]) }; snap("60-desk-menu"); ui { com.mouara.music.ui.components.Overlay.dismissTop() }; go(4)
        ui { Nav.playerOpen = true }; ui { com.mouara.music.ui.player.playerMenu(songs[0], androidx.compose.ui.geometry.Rect(250f, 300f, 290f, 340f)) }; snap("60-desk-player-menu"); ui { com.mouara.music.ui.components.Overlay.dismissTop(); Nav.playerOpen = false }
    }
}
