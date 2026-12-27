package com.mouara.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.PlayEvent
import com.mouara.music.lyrics.LyricLine
import com.mouara.music.lyrics.LyricWord
import com.mouara.music.lyrics.Lyrics
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.player.visualiserKinds
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Every effect on, everything moving, under a real finger. What fails here would close the app on a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-port-mdpi")
abstract class Touch33 {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    protected val songs = (1..80).map { Song("s$it", "Lagu nombor $it", listOf(ArtistRef("Artis ${it % 7}")), durationSec = 200) }
    private val out = File(System.getenv("LOCALAPPDATA") + "/MuaraTools/build-mouara/shots/touch33").apply { mkdirs() }

    @Before fun state() {
        rule.mainClock.autoAdvance = false
        Prefs.language.value = "ms"; com.mouara.music.core.Lang.load(); Fx.apply("max"); Fx.offlineNote.value = false; Fx.newsSeen.value = 999
        val now = System.currentTimeMillis()
        Library.replaceAll(LibraryData(liked = songs, likedAt = songs.associate { it.id to 1L }, history = songs.take(30).mapIndexed { i, s -> PlayEvent(s, now - i * 5 * 3600_000L, 100_000) }))
        NowPlaying.song.value = songs[0]; NowPlaying.duration.value = 200_000; NowPlaying.position.value = 50_000; NowPlaying.playing.value = true
        NowPlaying.art.value = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(0xFF8855CC.toInt()) }
        NowPlaying.lyrics.value = Lyrics(listOf(LyricLine(1000, 5000, "Satu dua", listOf(LyricWord(1000, 2500, "Satu "), LyricWord(2500, 5000, "dua"))), LyricLine(40_000, 52_000, "Tiga empat", listOf(LyricWord(40_000, 46_000, "Tiga "), LyricWord(46_000, 52_000, "empat"))), LyricLine(80_000, 90_000, "Lima")), true, "ujian")
        PlayerConn.queue.value = songs.take(12); PlayerConn.index.value = 0
        rule.setContent { MouaraTheme { MainShell() } }; go()
        ui { Nav.playerOpen = false; Nav.queueOpen = false; Nav.lyricsOpen = false; com.mouara.music.ui.shell.Chrome.collapsed = false; Overlay.entries.clear(); Overlay.toast = null; Nav.select(Tab.Library); while (Nav.depth > 1) Nav.pop() }
    }

    /** Frame by frame, and drawn, because most of this happens while drawing. */
    protected fun go(ms: Int = 640) { var t = 0; while (t < ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32)); rule.mainClock.advanceTimeBy(32); t += 32; if (t % 96 == 0) draw() } }
    protected fun draw(name: String? = null) {
        val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b).also { it.drawColor(Color.BLACK) })
        if (name != null) File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    protected fun ui(ms: Int = 480, f: () -> Unit) { rule.runOnUiThread(f); go(ms) }
    protected fun touch(ms: Int = 480, f: TouchInjectionScope.() -> Unit) { rule.onRoot().performTouchInput(f); go(ms) }
    protected fun seen(t: String) = rule.onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty()
    protected val row = 891f - 8f - 32f
    protected fun tab(i: Int) = 14f + 4f + (411f - 28f - 74f - 8f) / 4f * (i + 0.5f)
}

class Touch33BarTest : Touch33() {
    @Test fun theChosenTabFeelsTapAndHold() {
        ui { Nav.push(Route.LibraryList("liked")) }; assertEquals(2, Nav.depth)
        touch { click(Offset(tab(3), row)) }; assertEquals("a tap on the open tab closes its page", 1, Nav.depth)
        val before = Nav.reselect; touch { click(Offset(tab(3), row)) }; assertEquals("and then goes to the top", before + 1, Nav.reselect)
        touch(900) { longClick(Offset(tab(3), row), 700) }; assertTrue("held: shortcuts", Overlay.entries.isNotEmpty()); assertEquals("no tap as well", before + 1, Nav.reselect); draw("tab-hold")
        // Pulled down it closes.
        touch(900) { swipe(Offset(200f, 640f), Offset(200f, 880f), 160) }; assertTrue("sheet pulled away", Overlay.entries.none { it.state.targetState })
        touch(900) { longClick(Offset(tab(1), row), 700) }; assertTrue("another tab held", Overlay.entries.any { it.state.targetState }); assertEquals(Tab.Library, Nav.tab)
    }

    @Test fun rowsAreSwipedAndChosen() {
        ui { Nav.push(Route.LibraryList("liked")) }; draw("liked")
        touch(200) { swipe(Offset(120f, 420f), Offset(330f, 420f), 220) }; assertTrue("play next", Overlay.toast?.text == "Dimain seterusnya"); draw("toast")
        ui { com.mouara.music.ui.components.Pick.start(null) }; touch { click(Offset(200f, 420f)) }; touch { click(Offset(200f, 480f)) }
        assertEquals("two chosen", 2, com.mouara.music.ui.components.Pick.songs.size); draw("pick"); touch { click(Offset(14f + 31f, row)) }; assertFalse(com.mouara.music.ui.components.Pick.open)
    }

    @Test fun smallPlayer() {
        touch(120) { down(Offset(150f, row - 74f)); repeat(6) { moveBy(Offset(-12f, 0f)) } }; draw("mini-drag"); touch { up() }; assertFalse(Nav.playerOpen)
        val h = Offset(411f - 14f - 8f - 42f - 44f - 20f, row - 74f)
        touch { click(h) }; assertFalse(Library.isLiked("s1")); touch(220) { click(h) }; draw("heart"); assertTrue(Library.isLiked("s1"))
        ui { NowPlaying.playing.value = false }; ui { NowPlaying.song.value = songs[4]; NowPlaying.playing.value = true }
    }

    @Test fun homeIsPulledAndDressed() {
        ui { Nav.select(Tab.Home) }
        listOf("both", "aurora", "bubbles", "stars", "off").forEach { k -> ui(120) { Fx.homeSky.value = k }; draw("sky-$k") }
        ui { Fx.homeSky.value = "stars" }
        touch(60) { down(Offset(200f, 200f)); repeat(14) { moveBy(Offset(0f, 22f)) } }; draw("pull"); touch(900) { up() }
        ui { Fx.homeHidden.value = "greet,vibes,quick"; Fx.homeFab.value = false }
        listOf("fade", "zoom", "slide").forEach { k -> ui { Fx.pageMotion.value = k; Nav.push(Route.Settings) }; ui { Nav.pop() } }
    }
}

class Touch33PlayerTest : Touch33() {
    @Test fun coverUnderTheFinger() {
        ui(900) { Nav.playerOpen = true }; draw("player")
        ui { Library.setLiked(songs[0], false) }
        touch(260) { doubleClick(Offset(200f, 300f)) }; draw("double"); assertTrue("double tap likes", Library.isLiked("s1")); touch { doubleClick(Offset(200f, 300f)) }; assertTrue("and never unlikes", Library.isLiked("s1"))
        touch(60) { down(Offset(300f, 300f)); repeat(8) { moveBy(Offset(-14f, 0f)) } }; draw("cover-drag"); touch(1200) { up() }
        touch(700) { longClick(Offset(200f, 300f), 700) }; assertTrue("the cover alone", seen("Simpan ke galeri")); draw("cover"); touch(1000) { click(Offset(200f, 120f)) }; assertFalse(seen("Simpan ke galeri"))
        touch(700) { swipe(Offset(200f, 420f), Offset(200f, 180f), 200) }; assertTrue("up: the queue", Nav.queueOpen); draw("queue")
        assertTrue(Nav.playerOpen); ui { Nav.queueOpen = false; Nav.lyricsOpen = true }; go(1200); draw("lyrics")
        listOf("fade", "bounce").forEach { k -> ui { Fx.lyricsFlow.value = k; NowPlaying.position.value = 60_000 } }; ui { Fx.lyricsColor.value = "song"; Fx.lyricsWeight.value = 600 }
        ui { Nav.lyricsOpen = false }
    }

    @Test fun everyDress() {
        ui(900) { Nav.playerOpen = true }
        visualiserKinds.forEach { k -> ui(200) { Prefs.visualizer.value = k }; draw("vis-$k") }
        listOf("plain", "wavy", "wave").forEach { k -> ui(160) { Fx.scrubStyle.value = k }; draw("line-$k") }
        ui { Fx.jumpButtons.value = true; Fx.bigControls.value = true; Prefs.speed.value = 1.25f; com.mouara.music.playback.Loop.mark(20_000); com.mouara.music.playback.Loop.mark(70_000); Library.mark("s1", 90_000); Fx.privateSession.value = true; NowPlaying.sleepAt.value = System.currentTimeMillis() + 300_000 }; draw("full")
        ui { NowPlaying.position.value = 190_000 }; ui { Prefs.playerStyle.value = "card" }
        listOf("square", "circle", "vinyl").forEach { k -> ui { Fx.coverShape.value = k }; draw("shape-$k") }
        ui { NowPlaying.palette.value = listOf(0xFF112233.toInt(), 0xFF445566.toInt()); NowPlaying.art.value = null; NowPlaying.song.value = songs[7] }
        Fx.privateSession.value = false; Prefs.speed.value = 1f; com.mouara.music.playback.Loop.clear(); NowPlaying.sleepAt.value = 0; Prefs.visualizer.reset(); Prefs.playerStyle.reset()
    }

    @Test fun focusSleepsAndWakes() {
        ui(900) { Nav.playerOpen = true; Fx.focusMode.value = true }; go(9000); draw("rest")
        touch { click(Offset(205f, 760f)) }; assertTrue("the first touch only wakes it", Nav.playerOpen && !Nav.lyricsOpen && !Nav.queueOpen); draw("awake"); Fx.focusMode.value = false
    }

    @Test fun menusAndSheets() {
        ui(900) { Nav.playerOpen = true }
        listOf<() -> Unit>({ com.mouara.music.ui.player.playerMenu(songs[0], null) }, { com.mouara.music.ui.player.marksSheet(songs[0]) }, { com.mouara.music.ui.player.songInfoSheet(songs[0]) }, { com.mouara.music.ui.components.Actions.blockSheet(songs[0]) },
            { com.mouara.music.ui.components.Actions.sleepTimer() }, { com.mouara.music.ui.components.Actions.tempoPitch() }, { com.mouara.music.ui.components.Actions.songMenu(songs[3]) }, { com.mouara.music.ui.settings.newsSheet() }, { com.mouara.music.ui.settings.accentSheet() }, { com.mouara.music.ui.settings.homePartsSheet() }, { com.mouara.music.ui.settings.localBackupsSheet() })
            .forEachIndexed { i, f -> ui(500, f); draw("sheet-$i"); assertTrue(Overlay.entries.isNotEmpty()); ui(500) { Overlay.dismissTop() } }
        ui(300) { Overlay.toast("Dibuang", R.drawable.ic_trash, "Batal") {} }; draw("undo")
    }
}

class Touch33PagesTest : Touch33() {
    @Test fun everySettingsPage() {
        listOf("general", "playback", "appearance", "effects", "performance", "lyrics", "widgets", "data", "about", "blocked", "desk", "account").forEach { p ->
            ui(380) { Nav.push(Route.SettingsPage(p)) }; draw("set-$p"); touch(300) { swipe(Offset(200f, 700f), Offset(200f, 150f), 180) }; touch(300) { swipe(Offset(200f, 700f), Offset(200f, 100f), 180) }; draw("set-$p-2"); ui(300) { Nav.pop() }
        }
    }

    @Test fun libraryPages() {
        val p = Library.createPlaylist("Senarai", songs.take(20)); Library.togglePin("playlist:${p.id}")
        ui { }; draw("library"); listOf("playlists", "history", "downloads", "smart-top", "smart-lost", "smart-new", "identified", "albums", "local").forEach { k -> ui(380) { Nav.push(Route.LibraryList(k)) }; draw("list-$k"); ui(300) { Nav.pop() } }
        ui { Fx.listGrid.value = true; Nav.push(Route.LibraryList("playlists")) }; draw("grid"); ui { Nav.pop(); Nav.push(Route.LocalPlaylistPage(p.id)) }; draw("own"); touch { swipe(Offset(200f, 700f), Offset(200f, 200f), 200) }; draw("own-2")
        ui { Nav.pop(); Nav.push(Route.Rearrange(p.id)) }; draw("rearrange")
        val first = Library.playlist(p.id)!!.songs.first().id
        val y = rule.onAllNodes(hasText("Lagu nombor 1")).fetchSemanticsNodes().map { it.boundsInRoot }.first { it.top < 780f }.center.y
        touch(200) { down(Offset(411f - 38f, y)); advanceEventTime(700); repeat(10) { moveBy(Offset(0f, 13f)) } }; draw("carry"); touch(700) { up() }
        assertEquals("two places further down", 2, Library.playlist(p.id)!!.songs.indexOfFirst { it.id == first })
        ui { Nav.pop(); Nav.push(Route.Stats) }; draw("stats"); touch { swipe(Offset(200f, 700f), Offset(200f, 100f), 200) }; draw("stats-2"); Fx.listGrid.value = false
        ui { Nav.pop(); Nav.select(Tab.Search) }; ui { com.mouara.music.ui.screens.SearchState.source = 1; com.mouara.music.ui.screens.SearchState.query = "nombor 1" }; draw("search-lib"); ui { com.mouara.music.ui.screens.SearchState.query = "" ; com.mouara.music.ui.screens.SearchState.source = 0 }
    }

    @Test fun deskFaces() {
        (0..3).forEach { f -> Prefs.deskFace.value = f; ui(700) { Fx.deskSeconds.value = f % 2 == 1; Fx.deskNight.value = true; com.mouara.music.ui.desk.Desk.open = true }; draw("desk-$f"); ui(500) { com.mouara.music.ui.desk.Desk.open = false } }
    }

    @Test fun access() {
        ui { Fx.boldText.value = true; Fx.highContrast.value = true; Fx.textScale.value = 130; Prefs.cornerScale.value = 170; Prefs.theme.value = "schedule"; Prefs.accent.value = "custom" }; draw("access"); ui(700) { Nav.playerOpen = true }; draw("access-player")
        ui { Nav.playerOpen = false; Fx.boldText.reset(); Fx.highContrast.reset(); Fx.textScale.reset(); Prefs.cornerScale.reset(); Prefs.theme.reset(); Prefs.accent.reset() }
    }
}
