package com.mouara.music.ui

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

/**
 * Light on-device artwork enhancement ("HD premium" look) used when a cover comes in small:
 * a filtered 2× upscale followed by an unsharp mask and a gentle vibrance lift.
 * Big covers are already fetched at full resolution from YouTube's image CDN, so they pass through.
 */
object ArtEnhancer {
    private const val TARGET = 960

    fun enhance(src: Bitmap): Bitmap {
        if (src.width >= 700 && src.height >= 700) return src
        val scale = TARGET.toFloat() / max(src.width, src.height)
        val up = if (scale > 1.05f) Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true) else src
        return runCatching { sharpen(up) }.getOrDefault(up)
    }

    private fun sharpen(b: Bitmap): Bitmap {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)
        val amount = 0.55f
        for (y in 0 until h) {
            val y0 = max(0, y - 1)
            val y1 = min(h - 1, y + 1)
            for (x in 0 until w) {
                val x0 = max(0, x - 1)
                val x1 = min(w - 1, x + 1)
                val c = px[y * w + x]
                // 3x3 box blur for the mask.
                var sr = 0; var sg = 0; var sb = 0
                for (yy in intArrayOf(y0, y, y1)) for (xx in intArrayOf(x0, x, x1)) {
                    val p = px[yy * w + xx]
                    sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF
                }
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val bl = c and 0xFF
                var nr = r + amount * (r - sr / 9f)
                var ng = g + amount * (g - sg / 9f)
                var nb = bl + amount * (bl - sb / 9f)
                // Vibrance: push less saturated pixels a little more than saturated ones.
                val mx = max(nr, max(ng, nb)); val mn = min(nr, min(ng, nb))
                val sat = if (mx <= 0f) 0f else (mx - mn) / mx
                val boost = 0.10f * (1f - sat)
                val avg = (nr + ng + nb) / 3f
                nr += (nr - avg) * boost; ng += (ng - avg) * boost; nb += (nb - avg) * boost
                out[y * w + x] = (c and -0x1000000) or (nr.toInt().coerceIn(0, 255) shl 16) or (ng.toInt().coerceIn(0, 255) shl 8) or nb.toInt().coerceIn(0, 255)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }
}
