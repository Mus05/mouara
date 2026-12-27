package com.mouara.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import com.mouara.music.ui.components.ArtPlaceholder
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.theme.MouaraTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** The covers must come as soon as they did with the older, heavier image component, and be there at once the second time. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-port-mdpi")
class CoverSpeedTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir = File(System.getProperty("java.io.tmpdir"), "mouara-covers").apply { mkdirs() }
    private fun files(set: String) = (0 until 20).map { i ->
        val f = File(dir, "$set$i.png")
        val b = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFF0000.toInt()) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; f.toURI().toString()
    }

    @Composable private fun Old(url: String, m: Modifier) {
        val ctx = LocalContext.current
        SubcomposeAsyncImage(remember(url) { ImageRequest.Builder(ctx).data(url).crossfade(220).build() }, null, m, contentScale = ContentScale.Crop,
            loading = { ArtPlaceholder() }, success = { SubcomposeAsyncImageContent() })
    }

    /** Frames of 16 ms until every cover is fully red. */
    private fun frames(): Int {
        for (n in 1..200) {
            Thread.sleep(6); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); rule.mainClock.advanceTimeByFrame()
            val v = rule.activity.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
            if ((0 until 20).all { b.getPixel(40 + (it % 4) * 80, 40 + (it / 4) * 80) == 0xFFFF0000.toInt() }) return n
        }
        return 999
    }

    @Test fun asFastAsBefore() {
        rule.mainClock.autoAdvance = false
        val what = androidx.compose.runtime.mutableStateOf(0)
        val sets = listOf(files("a"), files("b"))
        rule.setContent { MouaraTheme { Column(Modifier.fillMaxSize()) {
            val k = what.value
            if (k in 1..4) (0 until 5).forEach { r -> Row { (0 until 4).forEach { c ->
                val u = sets[(k - 1) % 2][r * 4 + c]
                androidx.compose.runtime.key(k) { if (k % 2 == 1) Old(u, Modifier.size(80.dp)) else Artwork(u, Modifier.size(80.dp), androidx.compose.ui.graphics.RectangleShape) }
            } } }
        } } }
        val out = (1..4).map { k -> rule.runOnUiThread { what.value = k }; frames().also { rule.runOnUiThread { what.value = 0 }; rule.mainClock.advanceTimeByFrame() } }
        println("COVERS first time: old ${out[0]} frames, new ${out[1]} frames; from memory: old ${out[2]}, new ${out[3]}")
        assertTrue("$out", out[1] <= out[0] + 6 && out[3] <= out[2] + 1)
    }
}
