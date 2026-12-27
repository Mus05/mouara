package com.mouara.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mouara.music.core.Prefs
import com.mouara.music.data.Mix
import com.mouara.music.lyrics.LyricLine
import com.mouara.music.lyrics.Lyrics
import com.mouara.music.playback.AudioFx
import com.mouara.music.playback.HdLink
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.VideoMode
import com.mouara.music.ui.alive.TapFx
import com.mouara.music.ui.alive.TapFxHost
import com.mouara.music.ui.components.OverlayHost
import com.mouara.music.ui.desk.DeskScreen
import com.mouara.music.ui.player.NowPlayingScreen
import com.mouara.music.ui.player.VideoFullscreenHost
import com.mouara.music.ui.player.qualitySheet
import com.mouara.music.ui.player.videoQualitySheet
import com.mouara.music.ui.screens.EqualizerScreen
import com.mouara.music.ui.screens.MixRow
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.MouaraTheme
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.ResolvedStream
import com.mouara.music.yt.Song
import com.mouara.music.yt.VideoMatch
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The player and the sound studio, drawn on the PC. API 30: the PC cannot compile the glass shaders of API 33+. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30])
class PlayerScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val out = File(System.getenv("LOCALAPPDATA") + "/MuaraTools/build-mouara/shots").apply { mkdirs() }

    @Before fun state() {
        rule.mainClock.autoAdvance = false
        Prefs.language.value = "ms"; com.mouara.music.core.Lang.load()
        NowPlaying.song.value = Song("demo", "Langit Malam di Lebuh Raya", listOf(ArtistRef("Mouara Band", null)), durationSec = 214)
        NowPlaying.duration.value = 214_000; NowPlaying.position.value = 83_000; NowPlaying.playing.value = true
        NowPlaying.palette.value = listOf(0xFFFF7A59.toInt(), 0xFF5B3BE8.toInt()); NowPlaying.surface.value = 0xFF2B1B3D.toInt()
        NowPlaying.art.value = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawRect(0f, 0f, 600f, 600f, Paint().apply { shader = LinearGradient(0f, 0f, 600f, 600f, 0xFFFF7A59.toInt(), 0xFF5B3BE8.toInt(), Shader.TileMode.CLAMP) })
        }
        val s = ResolvedStream("demo", "https://x", emptyMap(), 1, "audio/webm", "opus", 156_000, 48000, 251, 0.0, Long.MAX_VALUE, 1, "x")
        NowPlaying.stream.value = s; NowPlaying.badge.value = s.badge
        Prefs.playerStyle.reset()
    }

    @After fun clean() { while (com.mouara.music.ui.components.Overlay.dismissTop()) Unit; VideoMode.wanted.value = false; VideoMode.state.value = VideoMode.State.Off; VideoMode.ready.value = false; VideoMode.full.value = false; HdLink.stage.value = HdLink.Stage.Off; HdLink.shown.value = false; HdLink.height.value = 0; NowPlaying.lyrics.value = null; Prefs.deskFace.reset(); Prefs.playerStyle.reset() }

    private fun shot(name: String, after: () -> Unit = {}, content: @Composable () -> Unit) {
        rule.setContent { CompositionLocalProvider(LocalInspectionMode provides true) { MouaraTheme { Box(Modifier.fillMaxSize().background(M.c.bg)) { content(); OverlayHost() } } } }
        rule.mainClock.advanceTimeBy(300); after()
        rule.mainClock.advanceTimeBy(1500)
        shadowOf(Looper.getMainLooper()).idle()
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b).also { it.drawColor(Color.BLACK) })
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun video() {
        VideoMode.wanted.value = true; VideoMode.state.value = VideoMode.State.On; VideoMode.ready.value = true
        VideoMode.match.value = VideoMatch("clip", emptyList(), true)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun portrait() = shot("player-portrait") { NowPlayingScreen {} }
    /** A short title keeps all its letters: the fade at the end of the line once washed out the last one (2.3). */
    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun shortTitleIsNotFaded() {
        Prefs.theme.value = "dark"; Prefs.playerBackground.value = "solid"; NowPlaying.surface.value = Color.BLACK; NowPlaying.palette.value = listOf(Color.BLACK)
        NowPlaying.song.value = Song("short", "IIIIIIII", listOf(ArtistRef("A", null)), durationSec = 214)
        shot("player-short-title") { NowPlayingScreen {} }
        val b = android.graphics.BitmapFactory.decodeFile(File(out, "player-short-title.png").path)
        // Eight equal strokes in the title line: the brightest pixel of each column, first stroke against last.
        val rows = (b.height * 0.62f).toInt() until (b.height * 0.70f).toInt() // name and artist; the line of time lies just below
        val lit = (40 until b.width / 2).map { x -> rows.maxOf { y -> Color.red(b.getPixel(x, y)) } }
        val first = lit.take(60).max(); val lastAt = lit.indexOfLast { it > 40 }
        org.junit.Assert.assertTrue("title not found", first > 180 && lastAt > 60)
        org.junit.Assert.assertTrue("last letter is faded: ${lit.subList(lastAt - 6, lastAt + 1).max()} against $first", lit.subList(lastAt - 6, lastAt + 1).max() > first * 0.85f)
        Prefs.playerBackground.reset(); Prefs.theme.reset()
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun portraitVideo() { video(); shot("player-video") { NowPlayingScreen {} } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun card() { Prefs.playerStyle.value = "card"; shot("player-card") { NowPlayingScreen {} } }
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun cardSmallVideo() { Prefs.playerStyle.value = "card"; video(); shot("player-card-small-video") { NowPlayingScreen {} } }
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun small() = shot("player-small") { NowPlayingScreen {} }
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun landscape() = shot("player-landscape") { NowPlayingScreen {} }
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun landscapeVideo() { video(); shot("player-landscape-video") { NowPlayingScreen {} } }
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun fullscreen() { video(); VideoMode.full.value = true; shot("video-full") { VideoFullscreenHost() } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun quality() = shot("quality-sheet", { qualitySheet() }) { NowPlayingScreen {} }
    @Test @Config(qualifiers = "w411dp-h1900dp-port-hdpi") fun studio() { AudioFx.setStyle("Spatial"); AudioFx.applyPreset("Rock"); shot("sound-studio") { EqualizerScreen() } }
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun studioWide() = shot("sound-studio-wide") { EqualizerScreen() }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun sharpVideo() { video(); HdLink.stage.value = HdLink.Stage.On; HdLink.shown.value = true; HdLink.height.value = 1080; shot("player-video-hd") { NowPlayingScreen {} } }
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun sharpFullscreen() { video(); HdLink.stage.value = HdLink.Stage.On; HdLink.shown.value = true; HdLink.height.value = 1080; VideoMode.full.value = true; shot("video-full-hd") { VideoFullscreenHost() } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun videoQuality() { video(); shot("video-quality", { videoQualitySheet() }) { NowPlayingScreen {} } }

    private fun lyrics() { NowPlaying.lyrics.value = Lyrics(listOf(LyricLine(0, 4000, "Di bawah lampu jalan yang malap"), LyricLine(4000, 9000, "Kita kejar pagi yang belum tiba")), true, "x"); NowPlaying.line.value = 0 }
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun deskClock() { Prefs.deskFace.value = 0; shot("desk-clock") { DeskScreen {} } }
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun deskRecord() { Prefs.deskFace.value = 1; shot("desk-record") { DeskScreen {} } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun deskRecordPortrait() { Prefs.deskFace.value = 1; shot("desk-record-portrait") { DeskScreen {} } }
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun deskLyrics() { lyrics(); Prefs.deskFace.value = 2; shot("desk-lyrics") { DeskScreen {} } }

    @Test @Config(qualifiers = "w411dp-h420dp-port-xhdpi") fun mixes() {
        fun s(i: Int) = Song("m$i", "Lagu", listOf(ArtistRef("A")), thumbnail = null)
        shot("home-mixes") { MixRow(listOf(
            Mix("a", "Teman Malam", "Lagu yang selalu kau main waktu begini", com.mouara.music.R.drawable.ic_clock, listOf(s(1), s(2)), emptyList()),
            Mix("b", "Mix Harian 1", "Sheila On 7, Nadhif Basalamah dan lagi", com.mouara.music.R.drawable.ic_sparkles, listOf(s(3)), emptyList()),
            Mix("c", "Penemuan", "Belum pernah kau dengar", com.mouara.music.R.drawable.ic_navigation, emptyList(), listOf(s(4))),
        )) }
    }

    /** The tap animation at five moments, in its three styles. */
    @Test @Config(qualifiers = "w411dp-h700dp-port-mdpi") fun tapAnimation() {
        rule.setContent { MouaraTheme { Box(Modifier.fillMaxSize().background(M.c.bg)) { TapFxHost() } } }
        val all = Bitmap.createBitmap(411 * 5 + 40, 700 * 3 + 20, Bitmap.Config.ARGB_8888); val c = Canvas(all).also { it.drawColor(Color.DKGRAY) }
        TapFx.target = androidx.compose.ui.geometry.Offset(46f, 560f)
        listOf("drop", "vinyl", "notes").forEachIndexed { row, style ->
            Prefs.tapFx.value = style
            rule.runOnUiThread { TapFx.touched(androidx.compose.ui.geometry.Offset(270f, 250f)); TapFx.launch(NowPlaying.song.value!!) }
            var at = 0L
            listOf(120L, 300L, 540L, 760L, 960L).forEachIndexed { col, t ->
                rule.mainClock.advanceTimeBy(t - at); at = t; shadowOf(Looper.getMainLooper()).idle()
                val v = rule.activity.window.decorView
                val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); c.drawBitmap(b, col * 421f, row * 710f, null)
            }
            rule.mainClock.advanceTimeBy(1200)
            org.junit.Assert.assertTrue("the animation cleans up after itself", TapFx.flights.isEmpty())
        }
        File(out, "tap-fx.png").outputStream().use { all.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Prefs.tapFx.reset()
    }
}
