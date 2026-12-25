package com.mouara.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mouara.music.core.Prefs
import com.mouara.music.drive.Drive
import com.mouara.music.drive.DrivePrefs
import com.mouara.music.drive.DriveScreen
import com.mouara.music.lyrics.LyricLine
import com.mouara.music.lyrics.Lyrics
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.components.OverlayHost
import com.mouara.music.ui.theme.MouaraTheme
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws driving mode at the sizes it has to survive (there is no emulator on this PC). Output: build-mouara/shots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val out = File(System.getenv("LOCALAPPDATA") + "/MuaraTools/build-mouara/shots").apply { mkdirs() }

    @Before fun state() {
        rule.mainClock.autoAdvance = false
        Prefs.language.value = "ms"; com.mouara.music.core.Lang.load()
        NowPlaying.song.value = Song("demo", "Langit Malam di Lebuh Raya", listOf(ArtistRef("Mouara Band", null)), durationSec = 214)
        NowPlaying.duration.value = 214_000; NowPlaying.position.value = 83_000; NowPlaying.playing.value = true
        NowPlaying.palette.value = listOf(0xFFFF7A59.toInt(), 0xFF5B3BE8.toInt())
        DrivePrefs.home.value = "Taman Melati, Kuala Lumpur"
        DrivePrefs.remember("KLIA Terminal 1"); DrivePrefs.remember("Pavilion Bukit Jalil")
    }

    private fun shot(name: String) {
        rule.setContent { MouaraTheme { DriveScreen {}; OverlayHost() } }
        rule.mainClock.advanceTimeBy(1500)
        shadowOf(Looper.getMainLooper()).idle()
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun landscape() { Drive.panel = Drive.Panel.Map; shot("drive-landscape") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun portrait() { Drive.panel = Drive.Panel.Map; shot("drive-portrait") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun portraitMusic() { Drive.panel = Drive.Panel.Music; shot("drive-portrait-music") }
    @Test @Config(qualifiers = "w411dp-h420dp-xhdpi") fun splitTopHalf() = shot("drive-split-portrait")
    @Test @Config(qualifiers = "w411dp-h270dp-land-xhdpi") fun splitThird() = shot("drive-split-third")
    @Test @Config(qualifiers = "w440dp-h411dp-xhdpi") fun splitLandscapeHalf() = shot("drive-split-landscape")
    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi") fun tablet() { Drive.panel = Drive.Panel.Map; shot("drive-tablet") }
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun smallPhone() { NowPlaying.song.value = null; shot("drive-small-empty") }
}
