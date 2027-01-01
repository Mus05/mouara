package com.mouara.music.ui.glass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil.Coil
import coil.request.ImageRequest
import com.mouara.music.App
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.yt.hdArt
import com.mouara.music.yt.ytThumbFallback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/*
 * The picture behind everything (6.0), as on the PC: the cover of what plays. On a phone held upright it fills the upper part of
 * the screen and runs out into the dark below, where the words stand; lying on its side it comes from the right.
 *
 * It is put together once for each cover and screen size, away from the screen, and then only copied. That costs less than the
 * moving light of 5.0, and it needs no shader, so it looks the same on every Android.
 */
object Hero {
    /** Pages with a picture of their own (an album, an artist) lay it over the one of the song; the newest wins. */
    internal val own = mutableStateListOf<Pair<Any, String>>()
    fun set(key: Any, url: String) { own.removeAll { it.first == key }; own.add(key to url) }
    fun drop(key: Any) { own.removeAll { it.first == key } }
    /** How far the picture has stepped back behind a page that is scrolled, 0..1. */
    var veil by mutableFloatStateOf(0f)
    /** How far the picture of an artist is pulled down, in pixels. */
    var pull by mutableFloatStateOf(0f)

    class Plate(val key: String, val picture: ImageBitmap, val base: Color)
    private val kept = object : LinkedHashMap<String, Plate>(6, 0.75f, true) { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Plate>?) = size > 3 }
    internal fun ready(key: String): Plate? = synchronized(kept) { kept[key] }

    private suspend fun cover(url: String): Bitmap? {
        val ctx = App.ctx; val big = hdArt(url, 1000)
        suspend fun get(u: String?): Bitmap? = u?.let { (Coil.imageLoader(ctx).execute(ImageRequest.Builder(ctx).data(it).size(1000).allowHardware(false).build()).drawable as? BitmapDrawable)?.bitmap }
        return get(big) ?: get(ytThumbFallback(big)) ?: if (big != url) get(url) else null
    }

    /** Everything that does not change while the cover and the screen stay the same. Runs on a worker thread. */
    internal suspend fun make(url: String, key: String, w: Int, h: Int): Plate? = ready(key) ?: try {
        cover(url)?.let { art -> bake(art, key, w, h).also { p -> synchronized(kept) { kept[key] = p } } }
    } catch (e: CancellationException) { throw e } catch (_: Throwable) { null } // also when memory runs out: the page then stands on plain dark

    internal fun bake(art: Bitmap, key: String, w: Int, h: Int): Plate {
        // Old video pictures are 4:3 with black bars above and below.
        val src = if (art.width == 480 && art.height == 360) Rect(0, 45, 480, 315) else Rect(0, 0, art.width, art.height)
        val seen = Palette.from(art).maximumColorCount(16).generate().swatches
        val tone = seen.filter { it.hsl[2] in 0.08f..0.6f }.maxByOrNull { it.population * (0.4f + it.hsl[1]) }?.rgb ?: seen.maxByOrNull { it.population }?.rgb ?: 0xFF101217.toInt()
        val base = lerp(Color(0xFF06080B), Color(tone), 0.085f); val dark = base.toArgb() and 0xFFFFFF
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(out); val fw = w.toFloat(); val fh = h.toFloat()
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        c.drawColor(base.toArgb())
        // The colours of the cover, far out of focus: a few pixels of it, blurred and drawn large.
        smooth.alpha = 78; c.drawBitmap(haze(art, src), null, RectF(0f, 0f, fw, fh), smooth); smooth.alpha = 255
        val upright = h >= w; val a = src.width() / src.height().toFloat()
        val box: RectF; val edge: LinearGradient
        if (upright) {
            var bh = max(fh * 0.62f, fw / a); var bw = bh * a
            if (bw < fw) { bw = fw; bh = bw / a }
            box = RectF((fw - bw) / 2f, 0f, (fw + bw) / 2f, bh)
            // It runs out downwards: an eased edge, not a line.
            edge = LinearGradient(0f, bh * 0.34f, 0f, bh, intArrayOf(0xFF000000.toInt(), 0xC4000000.toInt(), 0x5E000000, 0x18000000, 0), floatArrayOf(0f, 0.30f, 0.58f, 0.82f, 1f), Shader.TileMode.CLAMP)
        } else {
            var bw = max(fw * 0.60f, min(fw, fh * a)); var bh = bw / a
            if (bh < fh) { bh = fh; bw = bh * a }
            val y = (fh - bh) * 0.28f; box = RectF(fw - bw, y, fw, y + bh); val from = max(fw - bw, 0f)
            edge = LinearGradient(from, 0f, from + (fw - from) * 0.66f, 0f, intArrayOf(0, 0x10000000, 0x4D000000, 0xB8000000.toInt(), 0xFF000000.toInt()), floatArrayOf(0f, 0.18f, 0.45f, 0.75f, 1f), Shader.TileMode.CLAMP)
        }
        val layer = c.saveLayer(0f, 0f, fw, fh, null)
        c.drawBitmap(art, src, box, smooth)
        c.drawRect(0f, 0f, fw, fh, Paint(Paint.DITHER_FLAG).apply { shader = edge; xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        c.restoreToCount(layer)
        // A white cover would drown the white words and the glass: the brighter it is, the more it is dimmed.
        val all = seen.sumOf { it.population }.coerceAtLeast(1); val light = (seen.sumOf { ColorUtils.calculateLuminance(it.rgb) * it.population } / all).toFloat()
        val dim = ((light - 0.16f) / 0.6f).coerceIn(0f, 1f) * 0.46f
        if (dim > 0.01f) c.drawColor(((dim * 255).toInt() shl 24) or dark)
        fun shade(x1: Float, y1: Float, from: Int, to: Int) = c.drawRect(0f, 0f, fw, fh, Paint(Paint.DITHER_FLAG).apply { shader = LinearGradient(0f, 0f, x1, y1, from, to, Shader.TileMode.CLAMP) })
        if (!upright) shade(fw * 0.56f, 0f, dark or (0x9E shl 24), dark)
        // A little behind the clock and the buttons at the very top.
        shade(0f, fh * 0.15f, 0x66000000, 0)
        // A breath of grain: long dark fades show steps on most screens without it.
        c.drawRect(0f, 0f, fw, fh, Paint().apply { shader = BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT); alpha = 16 })
        out.prepareToDraw() // sent to the graphics chip now and not in the first frame that shows it
        return Plate(key, out.asImageBitmap(), base)
    }

    /** The cover as 36 x 64 pixels, blurred twice. */
    private fun haze(art: Bitmap, src: Rect): Bitmap {
        val w = 36; val h = 64; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(b).drawBitmap(Bitmap.createScaledBitmap(Bitmap.createBitmap(art, src.left, src.top, src.width(), src.height()), 12, 12, true), null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        var px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        fun pass(dx: Int, dy: Int, r: Int) {
            val to = IntArray(px.size)
            for (y in 0 until h) for (x in 0 until w) {
                var red = 0; var green = 0; var blue = 0
                for (k in -r..r) { val p = px[(y + k * dy).coerceIn(0, h - 1) * w + (x + k * dx).coerceIn(0, w - 1)]; red += p shr 16 and 255; green += p shr 8 and 255; blue += p and 255 }
                val n = r * 2 + 1; to[y * w + x] = (0xFF shl 24) or (red / n shl 16) or (green / n shl 8) or (blue / n)
            }
            px = to
        }
        repeat(2) { pass(1, 0, 5); pass(0, 1, 8) }
        b.setPixels(px, 0, w, 0, 0, w, h); return b
    }

    private val grain: Bitmap by lazy { val n = 128; val r = Random(7); Bitmap.createBitmap(IntArray(n * n) { val v = r.nextInt(256); (r.nextInt(90) shl 24) or (v shl 16) or (v shl 8) or v }, n, n, Bitmap.Config.ARGB_8888) }
}

/** A page's own picture, for as long as the page is there. */
@Composable
fun HeroPicture(url: String?) {
    val key = remember { Any() }
    DisposableEffect(url) { if (!url.isNullOrBlank()) Hero.set(key, url); onDispose { Hero.drop(key) } }
}

/** What lies behind the pages: the cover (6.0), or the moving light of 5.0. */
@Composable
fun Behind(full: Boolean, modifier: Modifier = Modifier) { if (Prefs.backdropKind.now() == "cover") HeroLight(full, modifier) else LightField(modifier) }

/** [full]: the picture reaches far down, as on Home; otherwise it is only there behind the title of a page. [open]: behind the open player. */
@Composable
fun HeroLight(full: Boolean, modifier: Modifier = Modifier, url: String? = null, open: Boolean = false) {
    val song by NowPlaying.song.collectAsState(); val lib by Library.data.collectAsState()
    val given = url
    @Suppress("NAME_SHADOWING") val url = given ?: Hero.own.lastOrNull()?.second ?: song?.thumbnail ?: lib.history.firstOrNull()?.song?.thumbnail
    val moves = Fx.moves()
    val reach = animateFloatAsState(if (full) 1f else 0f, if (moves) tween(620, easing = FastOutSlowInEasing) else tween(0), label = "reach")
    if (url == null) { LightField(modifier.fillMaxSize()); return }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val d = LocalDensity.current; val w = with(d) { maxWidth.roundToPx() }; val h = with(d) { maxHeight.roundToPx() }
        // More than 1080 points across nobody sees here; the picture is soft anyway.
        val k = min(1f, 1080f / min(w, h).coerceAtLeast(1)); val bw = (w * k).toInt().coerceAtLeast(48); val bh = (h * k).toInt().coerceAtLeast(48); val key = "$url|$bw|$bh"
        var now by remember { mutableStateOf(Hero.ready(key)) }; var old by remember { mutableStateOf<Hero.Plate?>(null) }; val melt = remember { Animatable(1f) }
        LaunchedEffect(key) {
            val there = Hero.ready(key)
            if (there == null) delay(40)
            val next = there ?: withContext(Dispatchers.Default) { Hero.make(url, key, bw, bh) } ?: return@LaunchedEffect
            if (next === now) return@LaunchedEffect
            val same = now?.key?.substringBefore('|') == url
            old = if (same || now == null) null else now; now = next
            if (same || !moves) melt.snapTo(1f) else { melt.snapTo(0f); melt.animateTo(1f, tween(760, easing = FastOutSlowInEasing)) }
            old = null
        }
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val p = now
            if (p == null) { drawRect(Color(0xFF06080B)); return@Canvas }
            old?.let { plate(it, 1f) }
            plate(p, if (old == null) 1f else melt.value)
            val base = old?.let { lerp(it.base, p.base, melt.value) } ?: p.base
            val r = reach.value; fun at(home: Float, page: Float) = page + (home - page) * r
            if (size.height >= size.width) {
                // On Home it grows dark under the greeting; on other pages soon after the title.
                if (open) drawRect(Brush.verticalGradient(0f to base.copy(alpha = 0f), 0.34f to base.copy(alpha = 0f), 0.56f to base.copy(alpha = 0.42f), 0.76f to base.copy(alpha = 0.66f), 1f to base.copy(alpha = 0.84f)))
                else drawRect(Brush.verticalGradient(0f to base.copy(alpha = at(0f, 0.22f)), at(0.14f, 0.10f) to base.copy(alpha = at(0.06f, 0.40f)), at(0.34f, 0.34f) to base.copy(alpha = at(0.50f, 0.94f)), at(0.60f, 0.50f) to base.copy(alpha = at(0.82f, 0.98f)), 1f to base.copy(alpha = at(0.96f, 1f))))
            } else drawRect(Brush.verticalGradient(0f to base.copy(alpha = at(0f, 0.16f)), at(0.50f, 0.14f) to base.copy(alpha = at(0f, 0.34f)), at(0.80f, 0.46f) to base.copy(alpha = at(if (open) 0.40f else 0.72f, 0.97f)), 1f to base.copy(alpha = at(if (open) 0.86f else 0.92f, 1f))))
            if (!open && Hero.veil > 0f) drawRect(base.copy(alpha = Hero.veil))
        }
    }
}

private fun DrawScope.plate(p: Hero.Plate, alpha: Float) {
    val k = max(size.width / p.picture.width, size.height / p.picture.height) * (1f + (Hero.pull / 1600f).coerceIn(0f, 0.4f)); val w = (p.picture.width * k + 0.5f).toInt(); val h = (p.picture.height * k + 0.5f).toInt()
    drawImage(p.picture, dstOffset = IntOffset(((size.width - w) / 2f).toInt(), 0), dstSize = IntSize(w, h), alpha = alpha, filterQuality = FilterQuality.Low)
}
