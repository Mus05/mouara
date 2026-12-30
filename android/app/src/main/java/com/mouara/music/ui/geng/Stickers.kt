package com.mouara.music.ui.geng

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mouara.music.core.Haptic
import com.mouara.music.core.tr
import com.mouara.music.geng.Room
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M

internal enum class Eyes { Open, Happy, Closed, Wink, Hearts, Big, Sad, Shades, Cross }
internal enum class Mouth { Smile, Grin, O, Flat, Frown, Sing, Tongue }
internal enum class Prop { None, Phones, Heart, Note, Sleep, Tear, Star, Fire, Question, Hands, Crown, Rain }

/** One of Mouara's drops. [face] stands for it on a phone that has no stickers. */
internal class Sticker(private val ms: String, private val en: String, val face: String, private val a: Long, private val b: Long, private val eyes: Eyes, private val mouth: Mouth, private val prop: Prop) {
    val words get() = tr(ms, en)

    fun draw(d: DrawScope) = with(d) {
        val w = size.width; val h = size.height; 
        fun x(v: Float) = w * v
        fun y(v: Float) = h * v
        // Below: a little puddle of shadow. Then the drop, like the one on the app's icon.
        drawOval(Color.Black.copy(alpha = 0.14f), Offset(x(0.25f), y(0.90f)), Size(x(0.5f), y(0.07f)))
        val p = Path().apply { moveTo(x(0.5f), y(0.05f)); cubicTo(x(0.60f), y(0.25f), x(0.86f), y(0.42f), x(0.86f), y(0.63f)); cubicTo(x(0.86f), y(0.82f), x(0.70f), y(0.94f), x(0.5f), y(0.94f)); cubicTo(x(0.30f), y(0.94f), x(0.14f), y(0.82f), x(0.14f), y(0.63f)); cubicTo(x(0.14f), y(0.42f), x(0.40f), y(0.25f), x(0.5f), y(0.05f)); close() }
        drawPath(p, Brush.linearGradient(listOf(Color(a), Color(b)), Offset(0f, 0f), Offset(w, h))); drawPath(p, Color.White.copy(alpha = 0.55f), style = Stroke(w * 0.018f))
        rotate(28f, Offset(x(0.33f), y(0.46f))) { drawOval(Color.White.copy(alpha = 0.55f), Offset(x(0.29f), y(0.36f)), Size(x(0.075f), y(0.19f))) }
        val ink = Color(0xFF20141F); val line = Stroke(w * 0.034f, cap = StrokeCap.Round); val l = Offset(x(0.37f), y(0.60f)); val r = Offset(x(0.63f), y(0.60f)); val e = w * 0.05f
        fun arc(c: Offset, s: Float, from: Float, sweep: Float) = drawArc(ink, from, sweep, false, Offset(c.x - s, c.y - s), Size(s * 2, s * 2), style = line)
        fun dot(c: Offset, k: Float = 1f) { drawCircle(ink, e * k, c); drawCircle(Color.White, e * k * 0.36f, c + Offset(-e * k * 0.3f, -e * k * 0.35f)) }
        fun heart(c: Offset, s: Float, tone: Color) { val q = Path().apply { moveTo(c.x, c.y + s * 0.9f); cubicTo(c.x - s * 1.7f, c.y - s * 0.2f, c.x - s * 0.8f, c.y - s * 1.4f, c.x, c.y - s * 0.4f); cubicTo(c.x + s * 0.8f, c.y - s * 1.4f, c.x + s * 1.7f, c.y - s * 0.2f, c.x, c.y + s * 0.9f); close() }; drawPath(q, tone) }
        when (eyes) {
            Eyes.Open -> { dot(l); dot(r) }; Eyes.Big -> { dot(l, 1.35f); dot(r, 1.35f) }
            Eyes.Happy -> { arc(l + Offset(0f, e * 0.4f), e * 1.1f, 200f, 140f); arc(r + Offset(0f, e * 0.4f), e * 1.1f, 200f, 140f) }
            Eyes.Closed -> { arc(l - Offset(0f, e * 0.4f), e * 1.1f, 20f, 140f); arc(r - Offset(0f, e * 0.4f), e * 1.1f, 20f, 140f) }
            Eyes.Wink -> { dot(l); arc(r + Offset(0f, e * 0.4f), e * 1.1f, 200f, 140f) }
            Eyes.Hearts -> { heart(l, e * 1.1f, Color(0xFFFF2D55)); heart(r, e * 1.1f, Color(0xFFFF2D55)) }
            Eyes.Sad -> { dot(l); dot(r); drawLine(ink, l + Offset(-e * 1.3f, -e * 1.5f), l + Offset(e, -e * 2.2f), line.width * 0.8f, StrokeCap.Round); drawLine(ink, r + Offset(e * 1.3f, -e * 1.5f), r + Offset(-e, -e * 2.2f), line.width * 0.8f, StrokeCap.Round) }
            Eyes.Shades -> { drawRoundRect(ink, l - Offset(e * 1.9f, e * 1.1f), Size(e * 3.8f, e * 2.4f), CornerRadius(e)); drawRoundRect(ink, r - Offset(e * 1.9f, e * 1.1f), Size(e * 3.8f, e * 2.4f), CornerRadius(e)); drawLine(ink, l, r, line.width) }
            Eyes.Cross -> listOf(l, r).forEach { c -> drawLine(ink, c - Offset(e, e), c + Offset(e, e), line.width, StrokeCap.Round); drawLine(ink, c + Offset(e, -e), c + Offset(-e, e), line.width, StrokeCap.Round) }
        }
        if (eyes == Eyes.Happy || eyes == Eyes.Hearts || eyes == Eyes.Wink) { drawCircle(Color(0x55FF5C8A), e * 1.1f, Offset(x(0.27f), y(0.70f))); drawCircle(Color(0x55FF5C8A), e * 1.1f, Offset(x(0.73f), y(0.70f))) }
        val m = Offset(x(0.5f), y(0.70f))
        when (mouth) {
            Mouth.Smile -> arc(m - Offset(0f, w * 0.03f), w * 0.075f, 25f, 130f); Mouth.Frown -> arc(m + Offset(0f, w * 0.10f), w * 0.07f, 205f, 130f); Mouth.Flat -> drawLine(ink, m + Offset(-w * 0.06f, w * 0.03f), m + Offset(w * 0.06f, w * 0.03f), line.width, StrokeCap.Round)
            Mouth.O -> drawOval(ink, m - Offset(w * 0.035f, w * 0.01f), Size(w * 0.07f, w * 0.09f)); Mouth.Sing -> { drawOval(ink, m - Offset(w * 0.06f, w * 0.02f), Size(w * 0.12f, w * 0.13f)); drawOval(Color(0xFFFF6B81), m + Offset(-w * 0.035f, w * 0.055f), Size(w * 0.07f, w * 0.045f)) }
            Mouth.Grin, Mouth.Tongue -> { val q = Path().apply { moveTo(m.x - w * 0.09f, m.y); lineTo(m.x + w * 0.09f, m.y); cubicTo(m.x + w * 0.08f, m.y + w * 0.13f, m.x - w * 0.08f, m.y + w * 0.13f, m.x - w * 0.09f, m.y); close() }; drawPath(q, ink); if (mouth == Mouth.Tongue) drawOval(Color(0xFFFF6B81), m + Offset(-w * 0.04f, w * 0.05f), Size(w * 0.08f, w * 0.09f)) }
        }
        val gold = Color(0xFFFFC93C)
        fun note(c: Offset, s: Float, tone: Color) { drawOval(tone, c - Offset(s, s * 0.7f), Size(s * 2, s * 1.4f)); drawLine(tone, c + Offset(s * 0.85f, 0f), c + Offset(s * 0.85f, -s * 3.2f), s * 0.4f); drawLine(tone, c + Offset(s * 0.85f, -s * 3.2f), c + Offset(s * 2.1f, -s * 2.5f), s * 0.55f, StrokeCap.Round) }
        when (prop) {
            Prop.None -> {}
            Prop.Phones -> { drawArc(Color(0xFF2B2B33), 195f, 150f, false, Offset(x(0.10f), y(0.30f)), Size(x(0.80f), y(0.62f)), style = Stroke(w * 0.055f, cap = StrokeCap.Round)); listOf(0.07f, 0.81f).forEach { drawRoundRect(Color(0xFF2B2B33), Offset(x(it), y(0.52f)), Size(x(0.12f), y(0.19f)), CornerRadius(w * 0.05f)) } }
            Prop.Heart -> { heart(Offset(x(0.84f), y(0.24f)), w * 0.085f, Color(0xFFFF2D55)); heart(Offset(x(0.17f), y(0.34f)), w * 0.05f, Color(0xFFFF6B8B)) }
            Prop.Note -> { note(Offset(x(0.83f), y(0.32f)), w * 0.048f, Color(0xFF7A5CFF)); note(Offset(x(0.13f), y(0.40f)), w * 0.036f, Color(0xFFFF5C8A)) }
            Prop.Sleep -> listOf(Triple(0.74f, 0.30f, 0.05f), Triple(0.84f, 0.18f, 0.07f)).forEach { (a, b, s) -> val c = Offset(x(a), y(b)); val k = w * s; val z = Path().apply { moveTo(c.x - k, c.y - k); lineTo(c.x + k, c.y - k); lineTo(c.x - k, c.y + k); lineTo(c.x + k, c.y + k) }; drawPath(z, Color(0xFF6E7BFF), style = Stroke(w * 0.026f, cap = StrokeCap.Round)) }
            Prop.Tear -> listOf(0.33f, 0.67f).forEach { drawOval(Color(0xFF5AC8FA), Offset(x(it) - w * 0.026f, y(0.655f)), Size(w * 0.052f, w * 0.10f)) }
            Prop.Star -> listOf(Triple(0.85f, 0.26f, 0.09f), Triple(0.15f, 0.36f, 0.06f)).forEach { (a, b, s) -> val c = Offset(x(a), y(b)); val q = Path(); for (i in 0 until 10) { val t = Math.PI * i / 5 - Math.PI / 2; val k = w * s * if (i % 2 == 0) 1f else 0.45f; val o = Offset(c.x + (Math.cos(t) * k).toFloat(), c.y + (Math.sin(t) * k).toFloat()); if (i == 0) q.moveTo(o.x, o.y) else q.lineTo(o.x, o.y) }; q.close(); drawPath(q, gold) }
            Prop.Fire -> { val c = Offset(x(0.84f), y(0.27f)); val k = w * 0.10f; fun flame(s: Float, t: Color) { val q = Path().apply { moveTo(c.x, c.y - k * 1.5f * s); cubicTo(c.x + k * 1.4f * s, c.y - k * 0.2f, c.x + k * s, c.y + k, c.x, c.y + k); cubicTo(c.x - k * s, c.y + k, c.x - k * 1.4f * s, c.y - k * 0.1f, c.x, c.y - k * 1.5f * s); close() }; drawPath(q, t) }; flame(1f, Color(0xFFFF7A2F)); flame(0.55f, gold) }
            Prop.Question -> { val c = Offset(x(0.83f), y(0.24f)); val k = w * 0.065f; drawArc(Color(0xFF7A5CFF), 180f, 230f, false, c - Offset(k, k), Size(k * 2, k * 2), style = Stroke(w * 0.034f, cap = StrokeCap.Round)); drawLine(Color(0xFF7A5CFF), c + Offset(0f, k), c + Offset(0f, k * 1.7f), w * 0.034f, StrokeCap.Round); drawCircle(Color(0xFF7A5CFF), w * 0.021f, c + Offset(0f, k * 2.5f)) }
            Prop.Hands -> listOf(0.12f to -28f, 0.88f to 28f).forEach { (a, t) -> rotate(t, Offset(x(a), y(0.56f))) { drawRoundRect(Color(this@Sticker.b), Offset(x(a) - w * 0.045f, y(0.42f)), Size(w * 0.09f, y(0.22f)), CornerRadius(w * 0.045f)); drawRoundRect(Color.White.copy(alpha = 0.5f), Offset(x(a) - w * 0.045f, y(0.42f)), Size(w * 0.09f, y(0.22f)), CornerRadius(w * 0.045f), style = Stroke(w * 0.014f)) } }
            Prop.Crown -> { val q = Path().apply { moveTo(x(0.33f), y(0.30f)); lineTo(x(0.30f), y(0.10f)); lineTo(x(0.42f), y(0.20f)); lineTo(x(0.5f), y(0.05f)); lineTo(x(0.58f), y(0.20f)); lineTo(x(0.70f), y(0.10f)); lineTo(x(0.67f), y(0.30f)); close() }; drawPath(q, gold); drawPath(q, Color(0xFFE09A00), style = Stroke(w * 0.014f)) }
            Prop.Rain -> { drawOval(Color(0xFFB8C2D6), Offset(x(0.22f), y(0.04f)), Size(x(0.56f), y(0.15f))); drawCircle(Color(0xFFB8C2D6), w * 0.10f, Offset(x(0.44f), y(0.09f))); listOf(0.12f to 0.36f, 0.88f to 0.34f, 0.24f to 0.25f, 0.78f to 0.24f).forEach { (a, b) -> drawLine(Color(0xFF5AC8FA), Offset(x(a), y(b)), Offset(x(a - 0.015f), y(b + 0.07f)), w * 0.022f, StrokeCap.Round) } }
        }
    }

    companion object {
        val all = listOf(
            Sticker("Hai!", "Hi!", "👋", 0xFFFF8FB1, 0xFFB56BFF, Eyes.Happy, Mouth.Grin, Prop.Hands), Sticker("Layan", "Vibing", "🎧", 0xFF7ED7FF, 0xFF5B7CFF, Eyes.Closed, Mouth.Smile, Prop.Phones),
            Sticker("Sayang lagu ni", "Love this one", "😍", 0xFFFFB3C7, 0xFFFF5C8A, Eyes.Hearts, Mouth.Grin, Prop.Heart), Sticker("Padu!", "Fire!", "🔥", 0xFFFFC27A, 0xFFFF6A3D, Eyes.Shades, Mouth.Grin, Prop.Fire),
            Sticker("Haha", "Haha", "😂", 0xFFFFE27A, 0xFFFFA726, Eyes.Happy, Mouth.Tongue, Prop.Tear), Sticker("Jom nyanyi", "Sing along", "🎤", 0xFFC9A7FF, 0xFF7A5CFF, Eyes.Happy, Mouth.Sing, Prop.Note),
            Sticker("Jom dengar", "Let's listen", "🎶", 0xFF9BF0D1, 0xFF21B892, Eyes.Open, Mouth.Smile, Prop.Note), Sticker("Tidur dulu", "Off to bed", "😴", 0xFF9FB4FF, 0xFF4757C9, Eyes.Closed, Mouth.Flat, Prop.Sleep),
            Sticker("Sedihnya", "So sad", "😢", 0xFFA9D6FF, 0xFF4A90D9, Eyes.Sad, Mouth.Frown, Prop.Tear), Sticker("Jiwang", "In my feelings", "🌧️", 0xFFB7C6E6, 0xFF6C7FB5, Eyes.Closed, Mouth.Frown, Prop.Rain),
            Sticker("Wah!", "Wow!", "😮", 0xFFFFD1A6, 0xFFFF8A65, Eyes.Big, Mouth.O, Prop.Star), Sticker("Lagu apa ni?", "What song is this?", "🤔", 0xFFD6C7FF, 0xFF9A7BFF, Eyes.Big, Mouth.Flat, Prop.Question),
            Sticker("Terbaik", "The best", "👏", 0xFFFFE08A, 0xFFFFB300, Eyes.Wink, Mouth.Grin, Prop.Star), Sticker("Raja lagu", "King of songs", "👑", 0xFFFFB3D9, 0xFFE0569B, Eyes.Shades, Mouth.Smile, Prop.Crown),
            Sticker("Okey", "Okay", "👍", 0xFFA8F0B0, 0xFF3DBE5B, Eyes.Wink, Mouth.Smile, Prop.None), Sticker("Tak nak", "Nope", "🙅", 0xFFFFA8A0, 0xFFE5483B, Eyes.Closed, Mouth.Frown, Prop.Hands),
            Sticker("Terima kasih", "Thank you", "🙏", 0xFFFFC9DE, 0xFFFF7AA8, Eyes.Happy, Mouth.Smile, Prop.Heart), Sticker("Maaf", "Sorry", "🥺", 0xFFCDE4FF, 0xFF7FA8E0, Eyes.Sad, Mouth.Flat, Prop.None),
            Sticker("Tunggu aku", "Wait for me", "⏳", 0xFFFFDDA8, 0xFFF29F3D, Eyes.Big, Mouth.O, Prop.Hands), Sticker("Skip", "Skip", "⏭️", 0xFFD9D9E3, 0xFF8E8E9C, Eyes.Closed, Mouth.Flat, Prop.None),
            Sticker("Ulang lagi", "Once more", "🔁", 0xFF9CEBFF, 0xFF1FA2B8, Eyes.Hearts, Mouth.Smile, Prop.Phones), Sticker("Penat", "Worn out", "😵", 0xFFD8CFC4, 0xFF9C8672, Eyes.Cross, Mouth.Flat, Prop.None),
            Sticker("Selamat pagi", "Good morning", "🌅", 0xFFFFE9A8, 0xFFFF9E7A, Eyes.Happy, Mouth.Smile, Prop.Star), Sticker("Selamat malam", "Good night", "🌙", 0xFF8C9BFF, 0xFF2F2A6B, Eyes.Closed, Mouth.Smile, Prop.Sleep),
        )
    }
}

@Composable
internal fun StickerView(n: Int, size: Dp, words: Boolean = true) {
    val s = Sticker.all.getOrNull(n - 1) ?: return
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(size)) { s.draw(this) }
        if (words) Text(s.words, style = M.t.footnote.copy(fontWeight = FontWeight.ExtraBold), color = M.c.text)
    }
}

internal fun stickerSheet(room: Room, re: String, done: () -> Unit) = Overlay.sheet { dismiss ->
    SheetTitle(tr("Stiker", "Stickers"))
    Sticker.all.chunked(4).forEachIndexed { r, row -> Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceAround) {
        row.forEachIndexed { i, s -> Box(Modifier.pressable({ Haptic.tap(); dismiss(); done(); attempt { room.stick(r * 4 + i + 1, s.face, re) } })) { StickerView(r * 4 + i + 1, 66.dp) } }
    } }
    Spacer(Modifier.height(8.dp))
}
