package com.mouara.music.ui.player

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Opt
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.SoftChip
import com.mouara.music.yt.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A few lines of a song as a picture to share, in four styles. */
object LyricCards {
    const val W = 1080; const val H = 1350
    val styles get() = listOf("cover" to tr("Cover", "Cover"), "colour" to tr("Warna", "Colour"), "paper" to tr("Kertas", "Paper"), "night" to tr("Malam", "Night"))

    fun render(song: Song, lines: List<String>, art: Bitmap?, palette: List<Int>, style: String): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val c = Canvas(b); val main = palette.firstOrNull() ?: 0xFF6D5BD0.toInt(); val two = palette.getOrNull(1) ?: ColorUtils.blendARGB(main, 0xFF000000.toInt(), 0.45f)
        val w = W.toFloat(); val h = H.toFloat(); val m = 90f
        val face = runCatching { androidx.core.content.res.ResourcesCompat.getFont(App.ctx, R.font.plus_jakarta_sans) }.getOrNull() ?: Typeface.DEFAULT
        val ink = when (style) { "paper" -> 0xFF2B2622.toInt(); else -> 0xFFFFFFFF.toInt() }
        when (style) {
            "colour" -> { val deep = dark(main); c.drawColor(deep); c.drawCircle(w * 0.92f, h * 0.05f, 420f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(dark(two, 0.30), 150); maskFilter = BlurMaskFilter(160f, BlurMaskFilter.Blur.NORMAL) }) }
            "paper" -> { c.drawColor(0xFFF4EEE3.toInt()); c.drawRect(m, h - 330f, w - m, h - 328f, Paint().apply { color = 0x332B2622 }) }
            "night" -> { c.drawColor(0xFF08080B.toInt()); c.drawCircle(w * 0.2f, h, 620f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(main, 90); maskFilter = BlurMaskFilter(300f, BlurMaskFilter.Blur.NORMAL) }) }
            else -> {
                if (art != null) {
                    val tiny = soft(Bitmap.createScaledBitmap(art, 90, 90, true).copy(Bitmap.Config.ARGB_8888, true), 9)
                    c.drawBitmap(tiny, null, RectF(-(h - w) / 2 - 40, -40f, w + (h - w) / 2 + 40, h + 40), Paint(Paint.FILTER_BITMAP_FLAG))
                } else c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, w, h, main, two, Shader.TileMode.CLAMP) })
                c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, 0x66000000, 0xA6000000.toInt(), Shader.TileMode.CLAMP) })
            }
        }
        fun paint(size: Float, bold: Boolean, alpha: Int = 255) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(ink, alpha); textSize = size; typeface = if (bold) Typeface.create(face, Typeface.BOLD) else face }
        fun block(t: String, p: TextPaint, width: Int, most: Int, space: Float = 1f) = StaticLayout.Builder.obtain(t, 0, t.length, p, width).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, space).setMaxLines(most).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        // The words as large as they fit.
        val room = h - 330f - 2 * m; val text = lines.joinToString("\n"); var size = 104f; var l = block(text, paint(size, true), (w - 2 * m).toInt(), 40, 1.16f)
        while (size > 38f && l.height > room) { size -= 4f; l = block(text, paint(size, true), (w - 2 * m).toInt(), 40, 1.16f) }
        val top = if (style == "paper" || style == "night") m + 60f + (room - 60f - l.height).coerceAtLeast(0f) / 2 else m + (room - l.height).coerceAtLeast(0f)
        if (style == "paper") c.drawText("\u201C", m - 8f, m + 150f, paint(220f, true, 60))
        c.save(); c.translate(m, top); l.draw(c); c.restore()
        // Which song it is.
        val y = h - 260f; val side = 150f; var x = m
        if (art != null) { val r = RectF(m, y, m + side, y + side); c.save(); c.clipPath(Path().apply { addRoundRect(r, 26f, 26f, Path.Direction.CW) }); c.drawBitmap(art, null, r, Paint(Paint.FILTER_BITMAP_FLAG)); c.restore(); x = m + side + 34f }
        val wide = (w - m - x - 190f).toInt(); val t = block(song.title, paint(44f, true), wide, 1); val a = block(song.artistText, paint(36f, false, 190), wide, 1)
        c.save(); c.translate(x, y + (side - t.height - a.height - 6f) / 2); t.draw(c); c.translate(0f, t.height + 6f); a.draw(c); c.restore()
        val brand = paint(32f, true, 130); c.drawText("Mouara", w - m - brand.measureText("Mouara"), y + side / 2 + 11f, brand)
        return b
    }

    /** A blur every phone can do: the average of the neighbours, three times each way. */
    private fun soft(b: Bitmap, r: Int): Bitmap {
        val n = b.width; val h = b.height; var a = IntArray(n * h).also { b.getPixels(it, 0, n, 0, 0, n, h) }
        repeat(6) { turn ->
            val out = IntArray(a.size); val across = turn % 2 == 0
            for (y in 0 until h) for (x in 0 until n) {
                var red = 0; var green = 0; var blue = 0
                for (k in -r..r) { val p = if (across) a[y * n + (x + k).coerceIn(0, n - 1)] else a[(y + k).coerceIn(0, h - 1) * n + x]; red += p shr 16 and 255; green += p shr 8 and 255; blue += p and 255 }
                val c = 2 * r + 1; out[y * n + x] = (255 shl 24) or (red / c shl 16) or (green / c shl 8) or (blue / c)
            }
            a = out
        }
        b.setPixels(a, 0, n, 0, 0, n, h); return b
    }

    /** White has to stand on it. */
    internal fun dark(c: Int, light: Double = 0.18): Int { var x = c; var n = 0; while (ColorUtils.calculateLuminance(x) > light && n++ < 20) x = ColorUtils.blendARGB(x, 0xFF000000.toInt(), 0.12f); return x }
}

/** Chooses lines and style, shows the picture as it will be, and shares it. */
fun lyricCardSheet(s: Song, lines: List<String>, first: Int) = Overlay.sheet { _ ->
    val style = Opt.cardStyle.now(); var n by remember { mutableIntStateOf(1) }; var pic by remember { mutableStateOf<Bitmap?>(null) }
    val here = NowPlaying.song.value?.id == s.id; val part = lines.drop(first).take(n)
    var art by remember { mutableStateOf(if (here) NowPlaying.art.value else null) }
    LaunchedEffect(Unit) { if (art == null) art = runCatching { (coil.Coil.imageLoader(App.ctx).execute(coil.request.ImageRequest.Builder(App.ctx).data(com.mouara.music.yt.hdArt(s.thumbnail, 700)).allowHardware(false).build()).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap }.getOrNull() }
    LaunchedEffect(style, n, art) { val a = art; pic = withContext(Dispatchers.Default) { runCatching { LyricCards.render(s, part, a, if (here) NowPlaying.palette.value else colours(a), style) }.getOrNull() } }
    SheetTitle(tr("Kad lirik", "Lyrics card"))
    pic?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp).height(330.dp).clip(RoundedRectangle(18.dp))) } ?: Spacer(Modifier.height(346.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { LyricCards.styles.forEach { (k, name) -> SoftChip(name, k == style) { Opt.cardStyle.value = k; Haptic.tick() } } }
    val most = (lines.size - first).coerceIn(1, 6)
    if (most > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { (1..most).forEach { k -> SoftChip(if (k == 1) tr("1 baris", "1 line") else tr("$k baris", "$k lines"), k == n) { n = k; Haptic.tick() } } }
    Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { AccentButton(tr("Kongsi", "Share"), R.drawable.ic_share, { pic?.let { p -> App.scope.launch { Actions.shareImage(p, "mouara_lirik.png") } } }, Modifier.weight(1f)) }
}

private fun colours(b: Bitmap?): List<Int> = if (b == null) emptyList() else runCatching { androidx.palette.graphics.Palette.from(b).maximumColorCount(16).generate().let { p -> listOfNotNull(p.vibrantSwatch?.rgb, p.dominantSwatch?.rgb, p.mutedSwatch?.rgb) } }.getOrDefault(emptyList())
