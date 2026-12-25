package com.mouara.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.os.Looper
import android.view.View
import com.mouara.music.drive.DriveBar
import com.mouara.music.drive.DriveBarView
import com.mouara.music.drive.GoogleMaps
import com.mouara.music.island.Island
import com.mouara.music.island.IslandView
import com.mouara.music.island.OverlayOwner
import com.mouara.music.island.Spring
import com.mouara.music.island.fade
import com.mouara.music.island.prepareArt
import com.mouara.music.playback.NowPlaying
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.Duration

/**
 * The island and the driving bar, drawn frame by frame on the PC. The guard is replaced by one that rethrows, so
 * anything the real app would contain and log fails the test. 1.8 failed here on the 6th frame of every close.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class IslandTest {
    private val ctx get() = RuntimeEnvironment.getApplication() as Context
    private val strict = object : OverlayOwner { override fun fail(t: Throwable) { throw AssertionError("overlay failed", t) } }
    private val out = File(System.getenv("LOCALAPPDATA") + "/MuaraTools/build-mouara/shots").apply { mkdirs() }

    private val cover: Bitmap by lazy {
        Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawRect(0f, 0f, 300f, 300f, Paint().apply { shader = LinearGradient(0f, 0f, 300f, 300f, 0xFFFF7A59.toInt(), 0xFF5B3BE8.toInt(), Shader.TileMode.CLAMP) })
        }
    }

    @Before fun song() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(8))
        NowPlaying.song.value = Song("demo", "Langit Malam di Lebuh Raya", listOf(ArtistRef("Mouara Band", null)), durationSec = 214)
    }

    private fun plan(size: Int = 100, camera: Rect? = null, screenW: Int = 1233, edge: Boolean = false) = Island.plan(3f, screenW, if (edge) 72 else 96, size, camera, 6, edge)

    private fun view(card: Boolean, at: Island.Place = plan()): IslandView = IslandView(ctx, at.geo, card, strict).apply {
        bindSong(); bindArt(prepareArt(cover)); bindColours(0xFFFF7A59.toInt(), Color.WHITE); bindPlaying(true)
        lay(this, at.geo.windowW(card), at.geo.windowH(card))
    }

    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    private fun wallpaper(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFFB9D7EA.toInt(), 0xFF86A788.toInt(), Shader.TileMode.CLAMP) })
    }

    private fun frame(v: View): Bitmap {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(8))
        return wallpaper(v.width, v.height).also { v.draw(Canvas(it)) }
    }

    private fun glass(v: IslandView) = v.getChildAt(0)

    @Test fun openAndCloseEveryFrame() {
        val v = view(card = true)
        v.reset(); v.visibility = View.VISIBLE
        val shots = ArrayList<Bitmap>()
        v.open(3f)
        repeat(110) { i -> val b = frame(v); if (i in intArrayOf(0, 6, 12, 18, 26, 109)) shots += b }
        var closed = false
        v.close(-8f) { closed = true }
        repeat(110) { i -> val b = frame(v); if (i in intArrayOf(5, 12, 20, 109)) shots += b }
        assertTrue("close never settled", closed)
        sheet("island-morph", shots, 2)
    }

    @Test fun interruptedManyTimes() {
        val v = view(card = true)
        v.reset(); v.visibility = View.VISIBLE
        var open = false
        for (n in listOf(3, 7, 2, 11, 5, 1, 19, 4, 26, 9, 14, 6)) {
            open = !open
            if (open) v.open(14f) else v.close(-14f) {}
            repeat(n) { frame(v) }
        }
    }

    /** The hand-over between the two windows is invisible only if both draw the same closed pill in the same place. */
    @Test fun closedCardLooksLikeThePill() {
        for (at in listOf(plan(), plan(camera = Rect(90, 20, 160, 90)), plan(size = 130), plan(size = 80), plan(edge = true), plan(size = 120, edge = true))) {
            val pill = view(false, at).apply { appear() }
            repeat(140) { frame(pill) }
            val card = view(true, at).apply { reset(); visibility = View.VISIBLE }
            NowPlaying.playing.value = false
            pill.bindPlaying(false); card.bindPlaying(false)
            repeat(80) { frame(pill); frame(card) }
            val a = Bitmap.createBitmap(pill.width, pill.height, Bitmap.Config.ARGB_8888).also { pill.draw(Canvas(it)) }
            val b = Bitmap.createBitmap(card.width, card.height, Bitmap.Config.ARGB_8888).also { card.draw(Canvas(it)) }
            // Same screen point in both windows: centres differ by pillDx, tops are equal.
            val dx = (card.width / 2f + at.geo.pillDx - pill.width / 2f).toInt()
            var worst = 0
            val y = (at.geo.padTop + at.geo.head + at.geo.ph / 2f).toInt()
            for (x in (at.geo.padX + 6).toInt() until (at.geo.padX + at.geo.pw - 6).toInt()) {
                val p = a.getPixel(x, y); val q = b.getPixel(x + dx, y)
                worst = maxOf(worst, Math.abs(Color.red(p) - Color.red(q)), Math.abs(Color.green(p) - Color.green(q)), Math.abs(Color.blue(p) - Color.blue(q)), Math.abs(Color.alpha(p) - Color.alpha(q)))
            }
            println("pill vs closed card, size k=${at.geo.k} dx=${at.geo.pillDx}: worst channel difference $worst")
            assertTrue("pill and closed card differ by $worst", worst <= 40)
        }
    }

    /** Attached to the top edge, for phones without a punch-hole: grows out of the bezel and never comes loose. */
    @Test fun attachedToTheEdge() {
        val at = plan(edge = true)
        val pill = view(false, at)
        val shots = ArrayList<Bitmap>()
        fun keep(b: Bitmap) { shots += wallpaper(at.geo.windowW(true), at.geo.windowH(true)).also { Canvas(it).drawBitmap(b, (it.width - b.width) / 2f, 0f, null) } }
        pill.appear(); repeat(140) { i -> val b = frame(pill); if (i == 7 || i == 139) keep(b) }
        val v = view(true, at)
        v.reset(); v.visibility = View.VISIBLE; v.open(3f)
        repeat(120) { i ->
            val b = frame(v); if (i in intArrayOf(5, 12, 119)) keep(b)
            // The middle of the very first row stays black in every frame: no gap to the edge of the screen.
            val c = b.getPixel(b.width / 2, 0)
            assertTrue("gap at the edge in frame $i: ${Integer.toHexString(c)}", Color.red(c) < 12 && Color.green(c) < 12 && Color.blue(c) < 12)
        }
        var closed = false
        v.close(-8f) { closed = true }
        repeat(110) { i -> val b = frame(v); if (i == 10) keep(b) }
        assertTrue(closed)
        sheet("island-edge", shots, 2)
    }

    @Test fun staysOnScreen() {
        for (size in 80..130 step 10) for (w in listOf(1080, 1233, 2670)) for (cam in listOf(null, Rect(0, 0, 90, 90), Rect(w / 2 - 40, 10, w / 2 + 40, 90), Rect(w - 100, 8, w - 10, 98))) {
            val at = plan(size, cam, w)
            val cardLeft = w / 2f + at.cardX - at.geo.cw / 2f
            val pillLeft = w / 2f + at.pillX - at.geo.pw / 2f
            assertTrue("card off screen: $size $w $cam", cardLeft >= 23f && cardLeft + at.geo.cw <= w - 23f)
            assertTrue("pill outside the card: $size $w $cam", pillLeft >= cardLeft - 1f && pillLeft + at.geo.pw <= cardLeft + at.geo.cw + 1f)
        }
    }

    @Test fun coloursNeverThrow() {
        for (a in listOf(-5f, -0.04f, 0f, 0.5f, 1f, 1.05f, 40f, Float.NaN)) assertTrue(Color.alpha(fade(Color.WHITE, a)) in 0..255)
        val s = Spring(0f, 900f, 0.2f)
        s.aim(1f)
        var n = 0
        while (s.step(0.3f) && n < 5000) n++ // even after a long stall it must settle, not explode
        assertEquals(1f, s.value, 0f)
    }

    @Test fun drivingBar() {
        val v = DriveBarView(ctx, strict)
        v.bindArt(prepareArt(cover)); v.bindPlaying(true); v.bindColour(0xFF5B3BE8.toInt())
        lay(v, v.barW, v.barH)
        sheet("drive-bar", listOf(frame(v)), 1)
        assertEquals(false, DriveBar.showing)
    }

    @Test fun mapsLinks() {
        assertEquals("google.navigation:q=Jalan%20Ampang%2050%2C%20KL&mode=d", GoogleMaps.navigationUri("Jalan Ampang 50, KL"))
        assertEquals("google.navigation:q=KLCC%20%26%20Suria&mode=l&avoid=t", GoogleMaps.navigationUri("KLCC & Suria", "l", true))
    }

    private fun sheet(name: String, shots: List<Bitmap>, cols: Int) {
        val w = shots.maxOf { it.width }; val h = shots.maxOf { it.height }
        val rows = (shots.size + cols - 1) / cols
        val all = Bitmap.createBitmap(w * cols + 12 * (cols - 1), h * rows + 12 * (rows - 1), Bitmap.Config.ARGB_8888)
        val c = Canvas(all)
        shots.forEachIndexed { i, b -> c.drawBitmap(b, ((w + 12) * (i % cols)).toFloat(), ((h + 12) * (i / cols)).toFloat(), null) }
        File(out, "$name.png").outputStream().use { all.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
