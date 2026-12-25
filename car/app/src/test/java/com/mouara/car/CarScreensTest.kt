package com.mouara.car

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.mouara.car.playback.NowPlaying
import com.mouara.car.ui.car.DriveMode
import com.mouara.car.ui.nav.Nav
import com.mouara.car.ui.nav.Route
import com.mouara.car.ui.nav.Tab
import com.mouara.car.ui.shell.MainShell
import com.mouara.car.ui.theme.MouaraTheme
import com.mouara.car.yt.ArtistRef
import com.mouara.car.yt.Song
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the car layouts to PNG on the PC (there is no emulator on this machine).
 * Output: the car-shots folder in the build directory. Run: gradlew testDebugUnitTest --tests CarScreensTest
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1024dp-h600dp-land-mdpi")
class CarScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val out = File(System.getProperty("car.shots") ?: (System.getenv("LOCALAPPDATA") + "/MuaraTools/build-mouara-car/car-shots")).apply { mkdirs() }

    private fun shot(name: String) {
        rule.mainClock.advanceTimeBy(1500)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        // Draw the window ourselves: captureToImage waits for a hardware frame that never comes here.
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @org.junit.Before fun frozenClock() { rule.mainClock.autoAdvance = false }

    private fun fakeSong() {
        NowPlaying.song.value = Song("demo", "Langit Malam di Lebuh Raya", listOf(ArtistRef("Mouara Band", null)), durationSec = 214)
        NowPlaying.duration.value = 214_000
        NowPlaying.position.value = 83_000
        NowPlaying.playing.value = true
    }

    @Test fun settings() {
        fakeSong()
        Nav.select(Tab.Home); Nav.push(Route.Settings)
        rule.setContent { MouaraTheme { MainShell() } }
        shot("01-settings")
    }

    @Test fun library() {
        fakeSong()
        Nav.select(Tab.Library)
        rule.setContent { MouaraTheme { MainShell() } }
        shot("02-library")
    }

    @Test fun player() {
        fakeSong()
        Nav.playerOpen = true
        rule.setContent { MouaraTheme { MainShell() } }
        shot("03-player")
        Nav.playerOpen = false
    }

    @Test fun drive() {
        fakeSong()
        rule.setContent { MouaraTheme { DriveMode(onClose = {}) } }
        shot("04-drive")
    }

    @Test fun empty() {
        NowPlaying.song.value = null
        Nav.select(Tab.Search)
        rule.setContent { MouaraTheme { MainShell() } }
        shot("05-search-empty")
    }

    @Test fun carSettings() {
        fakeSong()
        Nav.select(Tab.Home); Nav.push(Route.SettingsPage("car"))
        rule.setContent { MouaraTheme { MainShell() } }
        shot("06-car-settings")
    }

    @Test fun transfer() {
        fakeSong()
        Nav.select(Tab.Home); Nav.push(Route.SyncPc)
        rule.setContent { MouaraTheme { MainShell() } }
        shot("07-transfer")
    }

    @Test fun lyricsPlayer() {
        fakeSong()
        Nav.lyricsOpen = true; Nav.playerOpen = true
        rule.setContent { MouaraTheme { MainShell() } }
        shot("08-player-lyrics")
        Nav.lyricsOpen = false; Nav.playerOpen = false
    }
}
