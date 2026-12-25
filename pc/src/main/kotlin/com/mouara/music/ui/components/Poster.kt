package com.mouara.music.ui.components

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import com.mouara.music.R
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface
import org.jetbrains.skia.paragraph.FontCollection
import org.jetbrains.skia.paragraph.ParagraphBuilder
import org.jetbrains.skia.paragraph.ParagraphStyle
import org.jetbrains.skia.paragraph.TextStyle
import org.jetbrains.skia.paragraph.TypefaceFontProvider

/** Draws the 1080×1920 share poster with Skia and returns it as PNG bytes. */
object Poster {
    fun render(title: String, artist: String, art: ImageBitmap?, lyric: String, palette: List<Int>): ByteArray {
        val w = 1080; val h = 1920
        val surface = Surface.makeRasterN32Premul(w, h)
        val c = surface.canvas
        val cols = (palette + palette).take(3).toIntArray()
        c.drawRect(Rect.makeWH(w.toFloat(), h.toFloat()), Paint().apply {
            shader = Shader.makeLinearGradient(0f, 0f, w.toFloat(), h.toFloat(), cols)
        })
        c.drawRect(Rect.makeWH(w.toFloat(), h.toFloat()), Paint().apply { color = 0x55000000 })
        val size = 800f
        val left = (w - size) / 2f
        val top = 300f
        if (art != null) {
            c.save()
            c.clipRRect(RRect.makeXYWH(left, top, size, size, 56f), true)
            c.drawImageRect(Image.makeFromBitmap(art.asSkiaBitmap()), Rect.makeXYWH(left, top, size, size))
            c.restore()
        }
        val provider = TypefaceFontProvider()
        val family = "Plus Jakarta Sans"
        runCatching {
            val bytes = Poster::class.java.classLoader.getResourceAsStream(R.path(R.font.plus_jakarta_sans))!!.readBytes()
            provider.registerTypeface(FontMgr.default.makeFromData(Data.makeFromBytes(bytes)), family)
        }
        val fonts = FontCollection().apply { setDefaultFontManager(FontMgr.default); setAssetFontManager(provider) }
        fun draw(text: String, px: Float, argb: Int, bold: Boolean, y: Float): Float {
            val style = TextStyle().setColor(argb).setFontSize(px).setFontFamilies(arrayOf(family, "Segoe UI"))
                .setFontStyle(if (bold) org.jetbrains.skia.FontStyle.BOLD else org.jetbrains.skia.FontStyle.NORMAL)
            val p = ParagraphBuilder(ParagraphStyle().apply { maxLinesCount = 3; ellipsis = "…" }, fonts).pushStyle(style).addText(text).build()
            p.layout(w - 160f)
            p.paint(c, 80f, y)
            return y + p.height
        }
        var y = top + size + 80f
        y = draw(title, 64f, -0x1, true, y) + 10f
        y = draw(artist, 42f, 0xCCFFFFFF.toInt(), false, y) + 70f
        if (lyric.isNotBlank()) draw("“$lyric”", 58f, -0x1, true, y)
        draw("Mouara", 40f, 0x99FFFFFF.toInt(), true, h - 150f)
        return surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes
    }
}
