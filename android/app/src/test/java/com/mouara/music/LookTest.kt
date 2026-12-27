package com.mouara.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import com.mouara.music.ui.alive.Recap
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.screens.PageCache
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

/** The whole app drawn on the PC with made-up songs and covers, dark and light, to look at before the phone sees it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-port-xhdpi")
class LookTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val out = File(System.getenv("LOCALAPPDATA") + "/MuaraTools/build-mouara/shots").apply { mkdirs() }

    // Mouara's own scenes stand in for artwork.
    private val scenes = listOf(R.drawable.scene_lampu, R.drawable.scene_teh, R.drawable.scene_bukit, R.drawable.scene_kait, R.drawable.scene_ombak, R.drawable.scene_bulan, R.drawable.scene_dakwat, R.drawable.scene_tingkap)
    private fun cover(i: Int): Bitmap = android.graphics.BitmapFactory.decodeResource(org.robolectric.RuntimeEnvironment.getApplication().resources, scenes[i % 8])
    private fun file(i: Int): String { val f = File(out, "covers/s${i % 8}.png"); if (!f.exists()) { f.parentFile!!.mkdirs(); f.outputStream().use { cover(i).compress(Bitmap.CompressFormat.PNG, 100, it) } }; return f.toURI().toString() }
    private val names = listOf("Langit Malam di Lebuh Raya", "Penjaga Hati", "Seribu Tahun Lagi", "Hujan di Tepi Jendela", "Rindu", "Sampai Pagi", "Bulan Separuh", "Ombak Terakhir")
    private val bands = listOf("Mouara Band", "Nadia Rahman", "Kota Senja", "Akar & Angin")
    private fun song(i: Int) = Song("d$i", names[i % 8], listOf(ArtistRef(bands[i % 4])), thumbnail = file(i), durationSec = 190 + i * 7)
    private val songs = (0..15).map { song(it) }

    @Before fun state() {
        rule.mainClock.autoAdvance = false
        Prefs.motion.value = "reduced"; Prefs.language.value = "ms"; com.mouara.music.core.Lang.load()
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

    private fun go(n: Int = 5) = repeat(n) { Thread.sleep(90); shadowOf(Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(400) }
    private fun snap(name: String) {
        go()
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b).also { it.drawColor(Color.BLACK) })
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun ui(f: () -> Unit) { rule.runOnUiThread(f); go(3) }
    private fun play() { NowPlaying.song.value = songs[0]; NowPlaying.playing.value = true; NowPlaying.duration.value = 214_000; NowPlaying.position.value = 83_000; NowPlaying.badge.value = "Opus · 156 kbps"
        NowPlaying.art.value = cover(0); NowPlaying.palette.value = listOf(0xFFC98A52.toInt(), 0xFF8A5E3E.toInt(), 0xFF3A2A20.toInt(), 0xFFF2C68E.toInt()) }

    private fun tour(theme: String) {
        Prefs.theme.value = theme; play()
        rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Home) }; snap("look-$theme-home")
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(5); snap("look-$theme-home2")
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(8); snap("look-$theme-home3")
        ui { Nav.select(Tab.Explore) }; snap("look-$theme-explore")
        ui { Nav.select(Tab.Radio) }; snap("look-$theme-radio")
        ui { Nav.select(Tab.Library); while (Nav.depth > 1) Nav.pop() }; snap("look-$theme-library")
        ui { Nav.push(Route.AlbumPage("al0", null)) }; snap("look-$theme-album")
        ui { Nav.pop(); Nav.push(Route.Settings) }; snap("look-$theme-settings")
        ui { Nav.push(Route.SettingsPage("appearance")) }; snap("look-$theme-appearance"); ui { Nav.pop(); Nav.push(Route.SettingsPage("playback")) }; snap("look-$theme-playback")
        ui { Nav.pop(); Nav.push(Route.Stats) }; snap("look-$theme-stats"); ui { Nav.pop(); Nav.push(Route.Identify) }; snap("look-$theme-identify")
        ui { Nav.pop(); Nav.select(Tab.Search) }; snap("look-$theme-search")
        ui { Nav.playerOpen = true }; snap("look-$theme-player")
        ui { Prefs.playerStyle.value = "card" }; snap("look-$theme-card"); ui { Prefs.playerStyle.value = "immersive" }
        ui { com.mouara.music.ui.player.playerMenu(songs[0], null) }; snap("look-$theme-menu")
        ui { com.mouara.music.ui.components.Overlay.dismissTop(); com.mouara.music.playback.PlayerConn.queue.value = songs.take(8); Nav.queueOpen = true }; snap("look-$theme-queue")
        ui { Nav.queueOpen = false; Nav.playerOpen = false; Recap.open = true }; snap("look-$theme-recap")
        ui { Recap.open = false }
        assertTrue(File(out, "look-$theme-recap.png").length() > 20_000)
    }

    /** The movements, caught at moments on the way: the leap to another tab, the bar folding, the player growing and handing its cover to the lyrics. */
    @Test fun motion() {
        Prefs.theme.value = "light"; Prefs.motion.value = "full"; play()
        val words = listOf("Di bawah lampu jalan yang malap", "Kita kejar pagi yang belum tiba", "Angin bawa pulang nama kau", "Dan langit pun menjawab")
        NowPlaying.lyrics.value = com.mouara.music.lyrics.Lyrics(words.mapIndexed { i, w -> com.mouara.music.lyrics.LyricLine(i * 30_000L, i * 30_000L + 30_000, w) }, true, "LRCLIB")
        rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Home) }; go()
        fun frames(name: String, vararg at: Int, act: () -> Unit) {
            rule.runOnUiThread(act); shadowOf(Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeByFrame()
            var t = 0
            at.forEach { ms ->
                while (t < ms) { rule.mainClock.advanceTimeByFrame(); t += 16; shadowOf(Looper.getMainLooper()).idle() }
                val v = rule.activity.window.decorView
                val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b).also { it.drawColor(Color.BLACK) })
                File(out, "move-$name-$ms.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            go(3)
        }
        frames("leap", 96, 192, 288, 384, 480, 560) { Nav.select(Tab.Radio) }
        frames("fold", 64, 128, 192, 288, 480) { com.mouara.music.ui.shell.Chrome.collapsed = true }
        frames("grow", 48, 112, 176, 256, 368, 640) { com.mouara.music.ui.shell.Chrome.collapsed = false; Nav.playerOpen = true }
        frames("lyrics", 64, 144, 240, 640) { Nav.lyricsOpen = true }
        frames("close", 80, 176, 288, 640) { Nav.lyricsOpen = false; Nav.playerOpen = false }
        org.junit.Assert.assertEquals(0f, com.mouara.music.ui.player.PlayerMorph.f, 0.002f)
        assertTrue(!com.mouara.music.ui.player.PlayerMorph.cover.isEmpty)
    }

    /** The words, and the opening at four moments. */
    @Test fun lyricsAndOpening() {
        Prefs.theme.value = "dark"; play(); Prefs.introSound.value = false
        val words = listOf("Di bawah lampu jalan yang malap", "Kita kejar pagi yang belum tiba", "Angin bawa pulang nama kau", "Dan langit pun menjawab", "Perlahan, perlahan")
        NowPlaying.lyrics.value = com.mouara.music.lyrics.Lyrics(words.mapIndexed { i, w -> com.mouara.music.lyrics.LyricLine(i * 4000L, i * 4000L + 4000, w) }, true, "LRCLIB")
        val opening = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent { MouaraTheme { if (opening.value) com.mouara.music.ui.MouaraSplash {} else MainShell() } }
        ui { Nav.playerOpen = true; Nav.lyricsOpen = true }; snap("look-dark-lyrics")
        ui { Nav.lyricsOpen = false; Nav.playerOpen = false }
        rule.runOnUiThread { opening.value = true }
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame()
        var at = 0L
        listOf(600L, 1000L, 1500L, 2400L).forEachIndexed { i, t ->
            rule.mainClock.advanceTimeBy(t - at); at = t; shadowOf(Looper.getMainLooper()).idle()
            val v = rule.activity.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
            File(out, "look-opening-$i.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** The home screen widgets with their real layouts and plates. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun widgets() = drawWidgets("look-widgets")
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xhdpi") fun widgetsAtNight() = drawWidgets("look-widgets-night")

    private fun drawWidgets(name: String) {
        val a = rule.activity
        val col = android.widget.LinearLayout(a).apply { orientation = android.widget.LinearLayout.VERTICAL; setBackgroundColor(0xFF7A8794.toInt()); setPadding(30, 60, 30, 30) }
        val d = a.resources.displayMetrics.density
        fun put(layout: Int, bg: Int, art: Int, title: Int, artist: Int, h: Int, w: Int, ph: Int, cover: Int) {
            val v = android.view.LayoutInflater.from(a).inflate(layout, col, false)
            v.findViewById<android.widget.ImageView>(bg).setImageBitmap(com.mouara.music.widget.Plate.make(cover(cover), w, ph, "glass"))
            v.findViewById<android.widget.ImageView>(art).setImageBitmap(com.mouara.music.widget.Plate.rounded(cover(cover), 300, 54f))
            v.findViewById<android.widget.TextView>(title).text = names[cover]; v.findViewById<android.widget.TextView>(artist).text = bands[cover]
            col.addView(v, android.widget.LinearLayout.LayoutParams(-1, (h * d).toInt()).apply { bottomMargin = 40 })
        }
        rule.runOnUiThread {
            put(R.layout.widget_now, R.id.w_bg, R.id.w_art, R.id.w_title, R.id.w_artist, 170, 900, 400, 0)
            put(R.layout.widget_lyric, R.id.l_bg, R.id.l_art, R.id.l_title, R.id.l_artist, 190, 900, 400, 1)
            put(R.layout.widget_pill, R.id.p_bg, R.id.p_art, R.id.p_title, R.id.p_artist, 72, 760, 160, 2)
            a.setContentView(col)
        }
        snap(name)
    }

    @Test fun dark() = tour("dark")
    @Test fun light() = tour("light")
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun wide() {
        Prefs.theme.value = "dark"; play(); rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Home) }; snap("look-wide-home"); ui { Nav.playerOpen = true }; snap("look-wide-player"); ui { Nav.playerOpen = false }
    }
}
