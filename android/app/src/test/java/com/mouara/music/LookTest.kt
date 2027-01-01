package com.mouara.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToIndex
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.PlayEvent
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.screens.PageCache
import com.mouara.music.ui.shell.Chrome
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import com.mouara.music.yt.Album
import com.mouara.music.yt.AlbumPage
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Chip
import com.mouara.music.yt.Mood
import com.mouara.music.yt.Page
import com.mouara.music.yt.Shelf
import com.mouara.music.yt.ShelfStyle
import com.mouara.music.yt.Song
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

/**
 * The whole app drawn on the PC with made-up songs and covers, dark and light, to look at before the phone sees it.
 * Output: build-mouara/shots/<MOUARA_SHOTS or "look">. API 30: the PC cannot compile the glass shaders of API 33+.
 * In several classes, because classes run side by side.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-port-xhdpi")
abstract class LookTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val shots = File(System.getenv("LOCALAPPDATA") + "/MuaraTools/build-mouara/shots")
    protected val out = File(shots, System.getenv("MOUARA_SHOTS") ?: "look").apply { mkdirs() }

    private val tones = listOf(
        0xFFFF7A59 to 0xFF5B3BE8, 0xFF11998E to 0xFF38EF7D, 0xFFDA4453 to 0xFF89216B, 0xFFFFB347 to 0xFFFF5E62,
        0xFF283C86 to 0xFF45A247, 0xFF4776E6 to 0xFF8E54E9, 0xFFEC008C to 0xFFFC6767, 0xFF2C3E50 to 0xFF4CA1AF,
    )
    private fun cover(i: Int): Bitmap = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).also {
        val (a, b) = tones[i % 8]; val c = Canvas(it); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 600f, 600f, a.toInt(), b.toInt(), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 600f, 600f, p)
        p.shader = null; p.color = 0x55FFFFFF; c.drawCircle(130f + i * 45f, 420f - i * 30f, 150f, p); p.color = 0x33000000; c.drawCircle(430f - i * 20f, 200f + i * 25f, 110f, p)
    }
    private fun file(i: Int): String {
        val f = File(shots, "look-covers/c${i % 8}.png")
        if (!f.exists()) { f.parentFile!!.mkdirs(); val t = File.createTempFile("cover", ".png", f.parentFile); t.outputStream().use { cover(i % 8).compress(Bitmap.CompressFormat.PNG, 100, it) }; t.renameTo(f) }
        return f.toURI().toString()
    }
    private val names = listOf("Langit Malam di Lebuh Raya", "Penjaga Hati", "Seribu Tahun Lagi", "Hujan di Tepi Jendela", "Rindu", "Sampai Pagi", "Bulan Separuh", "Ombak Terakhir")
    private val bands = listOf("Mouara Band", "Nadia Rahman", "Kota Senja", "Akar & Angin")
    private fun song(i: Int) = Song("d$i", names[i % 8], listOf(ArtistRef(bands[i % 4])), thumbnail = file(i), durationSec = 190 + i * 7)
    protected val songs = (0..15).map { song(it) }

    @Before fun state() {
        rule.mainClock.autoAdvance = false
        Prefs.motion.value = "reduced"; Prefs.language.value = "ms"; com.mouara.music.core.Lang.load()
        com.mouara.music.core.Fx.apply(System.getenv("MOUARA_LEVEL") ?: "premium"); com.mouara.music.core.Fx.newsSeen.value = 999; com.mouara.music.core.Fx.offlineNote.value = false
        Prefs.lyricsPreviewInPlayer.value = true
        val now = System.currentTimeMillis()
        val events = (0..60).map { PlayEvent(songs[it % 16], now - it * 7 * 3600_000L, 190_000) }
        Library.replaceAll(LibraryData(liked = songs.take(9), likedAt = songs.take(9).associate { it.id to 1L }, history = events))
        val albums = (0..5).map { Album("al$it", names[(it + 3) % 8], listOf(ArtistRef(bands[it % 4])), "2024", file(it + 2)) }
        val moods = listOf("Santai", "Fokus", "Jiwang", "Parti", "Senaman", "Perjalanan", "Tidur", "Nostalgia").map { Mood(it, "x$it", null) }
        val home = Page(listOf(Shelf("Pilihan pantas", songs.take(12), style = ShelfStyle.QuickPicks), Shelf("Album untuk kau", albums), Shelf("Lagu hangat", songs.takeLast(6), style = ShelfStyle.List)),
            listOf(Chip("Santai", "a"), Chip("Fokus", "b"), Chip("Jiwang", "c"), Chip("Parti", "d")), null)
        PageCache.put("home:null", home)
        PageCache.put("moods", Page(listOf(Shelf("Rasa dan genre", moods, style = ShelfStyle.Moods)), emptyList(), null))
        PageCache.put("explore", Page(listOf(Shelf("", moods.take(3), style = ShelfStyle.Moods), Shelf("Album baharu", albums), Shelf("Rasa dan genre", moods, style = ShelfStyle.Moods)), emptyList(), null))
        PageCache.put("album:al0", AlbumPage(albums[0], songs.take(8)))
    }

    protected fun go(n: Int = 5) = repeat(n) { Thread.sleep(60); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(120)); rule.mainClock.advanceTimeBy(400) }
    protected fun save(name: String) {
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b).also { it.drawColor(Color.BLACK) })
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    /** Covers fade in from the moment they are first drawn, so everything is drawn once before the picture is taken. */
    protected fun snap(name: String) {
        go(); val v = rule.activity.window.decorView
        repeat(2) { v.draw(Canvas(Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888))); go(2) }
        save(name)
    }
    protected fun ui(f: () -> Unit) { rule.runOnUiThread(f); go(3) }
    protected fun scrollTo(i: Int) { rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(i) }
    protected fun play() {
        NowPlaying.song.value = songs[0]; NowPlaying.playing.value = true; NowPlaying.duration.value = 214_000; NowPlaying.position.value = 83_000; NowPlaying.badge.value = "Opus · 156 kbps"
        NowPlaying.art.value = cover(0); NowPlaying.palette.value = listOf(0xFFFF7A59.toInt(), 0xFF5B3BE8.toInt(), 0xFF2B1B3D.toInt(), 0xFFE0569B.toInt()); NowPlaying.surface.value = 0xFF2B1B3D.toInt()
        NowPlaying.accent.value = 0xFFE8604A.toInt()
    }

    protected fun tour(theme: String) {
        Prefs.theme.value = theme; play()
        rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Home) }; snap("$theme-home")
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(1); snap("$theme-home2")
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(2); snap("$theme-home3")
        ui { Chrome.collapsed = true }; snap("$theme-home-small-bar"); ui { Chrome.collapsed = false }
        ui { Nav.select(Tab.Explore) }; snap("$theme-explore")
        ui { Nav.select(Tab.Radio) }; snap("$theme-radio")
        ui { Nav.select(Tab.Library); while (Nav.depth > 1) Nav.pop() }; snap("$theme-library")
        ui { Nav.push(Route.AlbumPage("al0", null)) }; snap("$theme-album")
        ui { Nav.pop(); Nav.push(Route.Settings) }; snap("$theme-settings")
        ui { Nav.push(Route.SettingsPage("appearance")) }; snap("$theme-appearance"); ui { Nav.pop(); Nav.pop(); Nav.push(Route.Stats) }; snap("$theme-stats")
        ui { Nav.pop(); Nav.push(Route.Identify) }; snap("$theme-identify")
        ui { Nav.pop(); Nav.select(Tab.Search) }; snap("$theme-search")
        ui { Nav.playerOpen = true }; snap("$theme-player")
        ui { Prefs.playerStyle.value = "card" }; snap("$theme-card"); ui { Prefs.playerStyle.reset() }
        ui { com.mouara.music.playback.PlayerConn.queue.value = songs.take(8); Nav.queueOpen = true }; snap("$theme-queue")
        ui { Nav.queueOpen = false; Nav.playerOpen = false }; snap("$theme-closed")
        ui { Nav.select(Tab.Library); while (Nav.depth > 1) Nav.pop(); Nav.push(Route.SettingsPage("effects")) }; snap("$theme-effects")
        ui { Nav.pop(); Nav.push(Route.LibraryList("liked")) }; snap("$theme-liked")
        ui { com.mouara.music.ui.components.Pick.start(songs[0]); com.mouara.music.ui.components.Pick.toggle(songs[2]) }; snap("$theme-pick"); ui { com.mouara.music.ui.components.Pick.close(); Nav.pop(); Nav.push(Route.LibraryList("history")) }; snap("$theme-history")
        ui { Nav.pop(); Nav.push(Route.SettingsPage("data")) }; snap("$theme-data"); ui { Nav.pop() }
        ui { com.mouara.music.ui.settings.newsSheet() }; snap("$theme-news"); ui { com.mouara.music.ui.components.Overlay.dismissTop() }
        assertTrue(File(out, "$theme-closed.png").length() > 20_000)
    }

}

class LookDarkTest : LookTest() { @Test fun dark() = tour("dark") }
class LookLightTest : LookTest() { @Test fun light() = tour("light") }

class LookWideTest : LookTest() {
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun wide() {
        Prefs.theme.value = "dark"; play(); rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Home) }; snap("wide-home"); ui { Chrome.collapsed = true }; snap("wide-home-small-bar")
        ui { Chrome.collapsed = false; Nav.playerOpen = true }; snap("wide-player"); ui { Nav.playerOpen = false }
    }

    @Test fun withoutSong() {
        Prefs.theme.value = "light"; NowPlaying.song.value = null; rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Home) }; snap("light-no-song")
    }

}

class LookMoveTest : LookTest() {
    /** The bar folding under the finger and opening again, caught on the way. */
    @Test fun fold() {
        Prefs.theme.value = "light"; Prefs.motion.value = "full"; play()
        rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Library) }; go()
        fun frames(name: String, vararg at: Int, act: () -> Unit) {
            rule.runOnUiThread(act); shadowOf(Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeByFrame()
            var t = 0
            at.forEach { ms ->
                while (t < ms) { rule.mainClock.advanceTimeByFrame(); t += 16; shadowOf(Looper.getMainLooper()).idle() }
                save("move-$name-${"%03d".format(ms)}")
            }
            go(3)
        }
        frames("down", 32, 64, 96, 144, 208, 304, 640) { Chrome.collapsed = true }
        frames("up", 32, 64, 96, 144, 208, 304, 640) { Chrome.collapsed = false }
    }

    /** The opening at four moments. */
    @Test fun opening() {
        Prefs.theme.value = "dark"; Prefs.introSound.value = false
        rule.setContent { MouaraTheme { com.mouara.music.ui.MouaraSplash {} } }
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame()
        var at = 0L
        listOf(600L, 1000L, 1500L, 2400L).forEachIndexed { i, t ->
            rule.mainClock.advanceTimeBy(t - at); at = t; shadowOf(Looper.getMainLooper()).idle(); save("opening-$i")
        }
    }
}
