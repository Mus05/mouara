package com.mouara.music

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.PlayEvent
import com.mouara.music.drive.Drive
import com.mouara.music.drive.DriveScreen
import com.mouara.music.island.Island
import com.mouara.music.island.IslandView
import com.mouara.music.island.OverlayOwner
import com.mouara.music.lyrics.LyricLine
import com.mouara.music.lyrics.Lyrics
import com.mouara.music.playback.AudioFx
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.desk.DeskScreen
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.player.NowPlayingScreen
import com.mouara.music.ui.screens.EqualizerScreen
import com.mouara.music.ui.screens.PageCache
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.DarkStage
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.MouaraTheme
import com.mouara.music.yt.Album
import com.mouara.music.yt.AlbumPage
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Mood
import com.mouara.music.yt.Page
import com.mouara.music.yt.Shelf
import com.mouara.music.yt.ShelfStyle
import com.mouara.music.yt.Song
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.Duration

/**
 * Pictures of the real app for the website. Skipped unless the made-up covers exist:
 * `python tools/site/covers.py %LOCALAPPDATA%\MuaraTools\build-mouara\site-covers`. Output: build-mouara/site.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-port-xxhdpi")
class SitePicturesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val root = File(System.getenv("LOCALAPPDATA") + "/MuaraTools/build-mouara")
    private val covers = File(root, "site-covers")
    private val out = File(root, "site").apply { mkdirs() }
    private val titles = listOf("Langit Malam", "Kabus Pagi", "Bukit Lembayung", "Senja Gangsa", "Hujan di Kaca", "Arus Perlahan", "Rimba", "Orbit")
    private val bands = listOf("Mouara Band", "Akar & Angin", "Nadia Rahman", "Kota Senja")
    private fun url(i: Int) = File(covers, "c${i % 8}.png").toURI().toString()
    private fun art(i: Int): Bitmap = BitmapFactory.decodeFile(File(covers, "c$i.png").path)
    private fun song(i: Int) = Song("d$i", titles[i % 8], listOf(ArtistRef(bands[i % 4])), thumbnail = url(i), durationSec = 190 + i * 7)
    private val songs = (0..15).map { song(it) }

    @Before fun state() {
        assumeTrue("no covers", File(covers, "c7.png").exists())
        rule.mainClock.autoAdvance = false
        Prefs.motion.value = "reduced"; Prefs.language.value = "ms"; com.mouara.music.core.Lang.load(); Prefs.theme.value = "dark"; Prefs.visualizer.value = "off"
        val now = System.currentTimeMillis()
        Library.replaceAll(LibraryData(liked = songs.take(9), likedAt = songs.take(9).associate { it.id to 1L }, history = (0..60).map { PlayEvent(songs[it % 16], now - it * 7 * 3600_000L, 190_000) }))
        val albums = (0..5).map { Album("al$it", titles[(it + 1) % 8], listOf(ArtistRef(bands[(it + 1) % 4])), "2026", url(it + 1)) }
        val moods = listOf("Santai", "Fokus", "Jiwang", "Parti", "Senaman", "Perjalanan", "Tidur", "Nostalgia").map { Mood(it, "x$it", null) }
        PageCache.put("home:null", Page(listOf(Shelf("Pilihan pantas", songs.drop(1).take(12), style = ShelfStyle.QuickPicks), Shelf("Album untuk kau", albums))))
        PageCache.put("moods", Page(listOf(Shelf("Rasa dan genre", moods, style = ShelfStyle.Moods))))
        PageCache.put("album:al0", AlbumPage(albums[0], songs.drop(1).take(8)))
        NowPlaying.song.value = songs[0]; NowPlaying.playing.value = true; NowPlaying.duration.value = 214_000; NowPlaying.position.value = 83_000; NowPlaying.badge.value = "Opus · 156 kbps"
        NowPlaying.lyrics.value = null; NowPlaying.art.value = art(0); NowPlaying.surface.value = 0xFF4A1826.toInt(); NowPlaying.accent.value = 0xFFC97F82.toInt()
        NowPlaying.palette.value = listOf(0xFF9A4350.toInt(), 0xFF5B2030.toInt(), 0xFFC97F82.toInt())
    }

    private fun go(n: Int) = repeat(n) { Thread.sleep(70); shadowOf(Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(300) }
    private fun snap(name: String, v: View = rule.activity.window.decorView) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b).also { it.drawColor(Color.BLACK) })
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun show(name: String, content: @Composable () -> Unit) { rule.setContent { MouaraTheme { Box(Modifier.fillMaxSize().background(M.c.bg)) { content() } } }; go(9); snap(name) }

    @Test fun playerDark() = show("player-dark") { NowPlayingScreen {} }
    @Test fun playerLight() { Prefs.theme.value = "light"; show("player-light") { NowPlayingScreen {} } }
    @Test fun homeLight() { Prefs.theme.value = "light"; home("home-light") }
    @Test fun homeDark() = home("home-dark")
    private fun home(name: String) { rule.setContent { MouaraTheme { MainShell() } }; rule.runOnUiThread { Nav.select(Tab.Home) }; go(12); snap(name) }
    @Test fun others() {
        rule.setContent { MouaraTheme { MainShell() } }; rule.runOnUiThread { Nav.select(Tab.Radio) }; go(9); snap("radio-dark")
        rule.runOnUiThread { Nav.select(Tab.Library); Nav.push(Route.AlbumPage("al0", null)) }; go(20); snap("album-dark")
    }
    @Test @Config(qualifiers = "w411dp-h1000dp-port-xxhdpi") fun studio() { AudioFx.setStyle("Spatial"); AudioFx.applyPreset("Rock"); Prefs.eqEnabled.value = true; show("studio-dark") { EqualizerScreen() } }
    @Test @Config(qualifiers = "w891dp-h411dp-land-xxhdpi") fun drive() { Drive.panel = Drive.Panel.Map; show("drive-land") { DarkStage { DriveScreen {} } } }
    @Test @Config(qualifiers = "w891dp-h411dp-land-xxhdpi") fun desk() { Prefs.deskFace.value = 1; show("desk-record") { DarkStage { DeskScreen {} } } }
    @Test fun lyrics() {
        val words = listOf("Di bawah lampu jalan yang malap", "Kita kejar pagi yang belum tiba", "Radio perlahan, tingkap terbuka", "Biar lagu ini bawa kita pulang")
        NowPlaying.lyrics.value = Lyrics(words.mapIndexed { i, w -> LyricLine(i * 4000L, i * 4000L + 4000, w) }, true, "LRCLIB")
        NowPlaying.position.value = 83_000; Nav.lyricsOpen = true; show("lyrics-dark") { NowPlayingScreen {} }; go(8); snap("lyrics-dark"); Nav.lyricsOpen = false; NowPlaying.lyrics.value = null
    }

    @Test fun island() {
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(8))
        val at = Island.plan(3f, 1233, 96, 100, null, 6, false)
        val v = IslandView(rule.activity, at.geo, true, object : OverlayOwner { override fun fail(t: Throwable) = throw AssertionError(t) })
        v.bindSong(); v.bindArt(com.mouara.music.island.prepareArt(art(0))); v.bindColours(0xFFC97F82.toInt(), 0xFF4A1826.toInt()); v.bindPlaying(true)
        val w = at.geo.windowW(true); val h = at.geo.windowH(true)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, h)
        v.reset(); v.visibility = View.VISIBLE; v.open(0f)
        repeat(130) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(8)) }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(out, "island.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
