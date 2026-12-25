package com.mouara.music.playback

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import com.mouara.music.core.Net
import okhttp3.Request
import org.jetbrains.skia.Image
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Artwork download plus a small palette extractor (the desktop stand-in for androidx.palette). */
object ArtColors {
    class Swatch(val rgb: Int, val h: Float, val s: Float, val l: Float, val population: Int)

    fun load(url: String): ImageBitmap? = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", Net.BROWSER_UA).build()
        Net.okHttp.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            Image.makeFromEncoded(r.body.bytes()).toComposeImageBitmap()
        }
    }.getOrNull()

    private fun hsl(rgb: Int): FloatArray {
        val r = (rgb shr 16 and 255) / 255f; val g = (rgb shr 8 and 255) / 255f; val b = (rgb and 255) / 255f
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val l = (mx + mn) / 2f
        if (mx == mn) return floatArrayOf(0f, 0f, l)
        val d = mx - mn
        val s = d / (1f - abs(2f * l - 1f))
        val h = when (mx) { r -> ((g - b) / d + 6f) % 6f; g -> (b - r) / d + 2f; else -> (r - g) / d + 4f } * 60f
        return floatArrayOf(h, s.coerceIn(0f, 1f), l)
    }

    /** Colour buckets of the picture (or of its lower part when [fromY] > 0), most common first. */
    fun swatches(bmp: ImageBitmap, fromY: Float = 0f): List<Swatch> {
        val px = bmp.toPixelMap()
        val step = max(1, max(px.width, px.height) / 96)
        val count = HashMap<Int, IntArray>()
        var y = (px.height * fromY).toInt()
        while (y < px.height) {
            var x = 0
            while (x < px.width) {
                val c = px[x, y]
                val r = (c.red * 255).toInt(); val g = (c.green * 255).toInt(); val b = (c.blue * 255).toInt()
                val key = (r shr 4 shl 8) or (g shr 4 shl 4) or (b shr 4)
                val a = count.getOrPut(key) { IntArray(4) }
                a[0]++; a[1] += r; a[2] += g; a[3] += b
                x += step
            }
            y += step
        }
        return count.values.sortedByDescending { it[0] }.take(48).map { a ->
            val rgb = (0xFF shl 24) or (a[1] / a[0] shl 16) or (a[2] / a[0] shl 8) or (a[3] / a[0])
            val h = hsl(rgb)
            Swatch(rgb, h[0], h[1], h[2], a[0])
        }
    }

    fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = ((a shr shift and 255) * (1 - t) + (b shr shift and 255) * t).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    fun luminance(rgb: Int): Float {
        fun lin(c: Int): Double { val v = c / 255.0; return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4) }
        return (0.2126 * lin(rgb shr 16 and 255) + 0.7152 * lin(rgb shr 8 and 255) + 0.0722 * lin(rgb and 255)).toFloat()
    }

    private fun List<Swatch>.pick(l: ClosedFloatingPointRange<Float>, s: ClosedFloatingPointRange<Float>, targetL: Float, targetS: Float): Swatch? {
        val total = sumOf { it.population }.toFloat().coerceAtLeast(1f)
        return filter { it.l in l && it.s in s }.maxByOrNull {
            (1f - abs(it.s - targetS)) * 3f + (1f - abs(it.l - targetL)) * 6f + it.population / total * 1.5f
        }
    }

    /** Fills NowPlaying's colours from the artwork, mirroring what the phone app derives with Palette. */
    fun apply(bmp: ImageBitmap) {
        val all = swatches(bmp)
        if (all.isEmpty()) return
        val dominant = all.first().rgb
        val vibrant = all.pick(0.3f..0.7f, 0.35f..1f, 0.5f, 1f)
        val lightVibrant = all.pick(0.55f..1f, 0.35f..1f, 0.74f, 1f)
        val darkVibrant = all.pick(0f..0.45f, 0.35f..1f, 0.26f, 1f)
        val muted = all.pick(0.3f..0.7f, 0f..0.4f, 0.5f, 0.3f)
        val darkMuted = all.pick(0f..0.45f, 0f..0.4f, 0.26f, 0.3f)
        val lightMuted = all.pick(0.55f..1f, 0f..0.4f, 0.74f, 0.3f)
        NowPlaying.accent.value = (vibrant ?: lightVibrant)?.rgb ?: dominant
        NowPlaying.accentDark.value = (darkMuted ?: darkVibrant)?.rgb ?: blend(dominant, 0xFF000000.toInt(), 0.55f)
        NowPlaying.surface.value = swatches(bmp, 0.6f).firstOrNull()?.rgb ?: NowPlaying.accentDark.value
        NowPlaying.palette.value = listOfNotNull(vibrant?.rgb, muted?.rgb, darkVibrant?.rgb, lightMuted?.rgb, dominant)
            .distinct().let { if (it.size == 1) it + blend(it[0], 0xFF000000.toInt(), 0.4f) else it }
        NowPlaying.lightArt.value = luminance(NowPlaying.surface.value) > 0.6f
    }
}
