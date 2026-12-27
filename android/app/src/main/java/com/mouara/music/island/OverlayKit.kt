package com.mouara.music.island

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared parts of the two overlay windows Mouara draws over other apps: the Dynamic Island and the driving bar.
 *
 * Two rules here come from a real crash (1.7.2 and 1.8 died on every close of the island):
 *  1. Springs overshoot, so any value they drive may go below 0 or above 1. Colours and alphas are only ever made
 *     through [fade], which clamps. (ColorUtils.setAlphaComponent throws outside 0..255.)
 *  2. Everything the system calls back (draw, touch, frames, clicks) runs inside [OverlayGuard.run], so a mistake
 *     here closes the overlay and is written to the crash log; it can never take the music down.
 */
internal object OverlayGuard {
    /** Set by the owner of a window: how to close it when something inside failed. */
    inline fun <T> run(owner: OverlayOwner, fallback: T, block: () -> T): T =
        try { block() } catch (t: Throwable) { owner.fail(t); fallback }
}

internal interface OverlayOwner { fun fail(t: Throwable) }

/** [color] at opacity [a] (0..1, clamped: spring values may overshoot). */
internal fun fade(color: Int, a: Float): Int {
    val v = if (a.isNaN()) 0 else (a.coerceIn(0f, 1f) * 255f).toInt()
    return (color and 0x00FFFFFF) or (v shl 24)
}

internal fun blend(a: Int, b: Int, f: Float): Int = ColorUtils.blendARGB(a, b, f.coerceIn(0f, 1f))
internal fun mix(a: Float, b: Float, f: Float) = a + (b - a) * f
internal fun unit(x: Float) = if (x.isNaN()) 0f else x.coerceIn(0f, 1f)

/**
 * A physical spring that can be re-aimed at any moment without a jump: it keeps its speed when the target changes,
 * which is what makes an interrupted open/close look continuous.
 */
internal class Spring(start: Float, var stiffness: Float, var ratio: Float) {
    var value = start
    var target = start
    var velocity = 0f

    val resting get() = value == target && velocity == 0f

    fun snap(v: Float) { value = v; target = v; velocity = 0f }

    fun aim(t: Float, stiffness: Float = this.stiffness, ratio: Float = this.ratio) { target = t; this.stiffness = stiffness; this.ratio = ratio }

    /** Advances by [dt] seconds. Returns true while still moving. */
    fun step(dt: Float): Boolean {
        if (resting) return false
        val c = 2f * ratio * sqrt(stiffness)
        var left = dt.coerceIn(0f, 0.064f)
        while (left > 0f) {
            val h = minOf(left, 0.004f)
            velocity += (-stiffness * (value - target) - c * velocity) * h
            value += velocity * h
            left -= h
        }
        if (value.isNaN() || velocity.isNaN()) snap(target)
        if (abs(value - target) < 0.0015f && abs(velocity) < 0.02f) snap(target)
        return !resting
    }
}

/** Draws the liquid-glass body and rim into a rounded rectangle. Shaders are built once and only re-scaled. */
internal class GlassPainter(private val d: Float) {
    var tint = Color.BLACK
    var accent = Color.WHITE
        set(v) { if (field != v) { field = v; glow = vertical(0x00FFFFFF and v, v or 0xFF000000.toInt()) } }
    var frosted: Bitmap? = null
        set(v) { field = v; frostShader = v?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) } }
    private var frostShader: BitmapShader? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val image = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.1f * d }
    private val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * d; color = 0x14FFFFFF }
    private val m = Matrix()

    private fun vertical(from: Int, to: Int) = LinearGradient(0f, 0f, 0f, 1f, from, to, Shader.TileMode.CLAMP)
    private val sheen = vertical(Color.WHITE, 0x00FFFFFF)
    private var glow = vertical(0x00FFFFFF, Color.WHITE)
    private val rimShader = LinearGradient(0f, 0f, 1f, 1f, intArrayOf(0x66FFFFFF, 0x12FFFFFF, 0x0AFFFFFF, 0x33FFFFFF),
        floatArrayOf(0f, 0.38f, 0.62f, 1f), Shader.TileMode.CLAMP)
    private val spot = RadialGradient(0f, 0f, 1f, Color.WHITE, 0x00FFFFFF, Shader.TileMode.CLAMP)

    private fun paint(c: Canvas, s: RectF, r: Float, sh: Shader, alpha: Float, sx: Float, sy: Float, x: Float, y: Float) {
        val a = (unit(alpha) * 255f).toInt()
        if (a == 0) return
        m.setScale(sx, sy); m.postTranslate(x, y)
        sh.setLocalMatrix(m)
        shade.shader = sh; shade.alpha = a
        c.drawRoundRect(s, r, r, shade)
    }

    /** [open] 0 = pill (dark, neutral) … 1 = card (tinted, frosted artwork). Clamped here. */
    fun body(c: Canvas, s: RectF, r: Float, open: Float) {
        val o = unit(open)
        fill.color = blend(0xF00B0A0C.toInt(), fade(tint, 0.86f), o * 0.85f)
        c.drawRoundRect(s, r, r, fill)
        val art = frosted
        val sh = frostShader
        if (art != null && sh != null && !art.isRecycled && o > 0f) {
            m.setScale(s.width() / art.width, s.height() / art.height); m.postTranslate(s.left, s.top)
            sh.setLocalMatrix(m)
            image.shader = sh; image.alpha = (150 * o).toInt()
            c.drawRoundRect(s, r, r, image)
            fill.color = fade(Color.BLACK, 0.37f * o)
            c.drawRoundRect(s, r, r, fill)
        }
        paint(c, s, r, sheen, 0.095f + 0.1f * o, 1f, (s.height() * 0.55f).coerceAtLeast(1f), 0f, s.top)
        paint(c, s, r, glow, 0.16f * o, 1f, (s.height() * 0.25f).coerceAtLeast(1f), 0f, s.bottom - s.height() * 0.25f)
    }

    /** Attached island: solid black where it meets the edge of the screen, melting into the glass below. */
    fun bezel(c: Canvas, s: RectF, r: Float, y: Float, open: Float) {
        val o = unit(open)
        // Closed it is as black as the frame of the phone; open, only the part behind the status bar is.
        fill.color = fade(Color.BLACK, 1f - o)
        if (o < 1f) c.drawRoundRect(s, r, r, fill)
        val reach = (y - s.top).coerceAtLeast(1f)
        paint(c, s, r, bezel, 1f, 1f, reach * 1.35f, 0f, s.top)
    }
    private val bezel = LinearGradient(0f, 0f, 0f, 1f, intArrayOf(Color.BLACK, Color.BLACK, 0x00000000), floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP)

    /** Soft light under the finger. */
    fun touch(c: Canvas, s: RectF, r: Float, x: Float, y: Float, reach: Float, amount: Float) = paint(c, s, r, spot, 0.18f * unit(amount), reach, reach, x, y)

    fun rim(c: Canvas, s: RectF, r: Float) {
        m.setScale(s.width().coerceAtLeast(1f), s.height().coerceAtLeast(1f)); m.postTranslate(s.left, s.top)
        rimShader.setLocalMatrix(m)
        rim.shader = rimShader
        val i = rim.strokeWidth / 2f
        c.drawRoundRect(s.left + i, s.top + i, s.right - i, s.bottom - i, (r - i).coerceAtLeast(0f), (r - i).coerceAtLeast(0f), rim)
        val i2 = 2.2f * d
        c.drawRoundRect(s.left + i2, s.top + i2, s.right - i2, s.bottom - i2, (r - i2).coerceAtLeast(0f), (r - i2).coerceAtLeast(0f), inner)
    }
}

/** Artwork prepared once per song, off the main thread: a small cover and a frosted backdrop. */
internal class OverlayArt(val cover: Bitmap, val frosted: Bitmap?)

internal fun prepareArt(src: Bitmap?): OverlayArt? = runCatching {
    if (src == null || src.isRecycled) return null
    val side = minOf(src.width, src.height)
    val sq = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
    val cover = if (side > 256) Bitmap.createScaledBitmap(sq, 256, 256, true) else sq
    val tiny = Bitmap.createScaledBitmap(cover, 12, 12, true)
    val frosted = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(tiny, 48, 48, true), 160, 90, true)
    OverlayArt(cover, frosted)
}.getOrNull()

/** Flags every Mouara overlay window shares. */
@SuppressLint("WrongConstant")
internal fun overlayParams(w: Int, h: Int, extraFlags: Int = 0) = WindowManager.LayoutParams(
    w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or extraFlags,
    PixelFormat.TRANSLUCENT,
).apply {
    if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    windowAnimations = 0
    // The system otherwise slides a window from its old place to its new one.
    if (Build.VERSION.SDK_INT >= 34) setCanPlayMoveAnimation(false)
}

internal fun roundImage(ctx: Context, radius: () -> Float) = ImageView(ctx).apply {
    scaleType = ImageView.ScaleType.CENTER_CROP
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radius().coerceIn(0f, minOf(view.width, view.height) / 2f))
        }
    }
    clipToOutline = true
    setBackgroundColor(0x33FFFFFF)
}

internal fun overlayText(ctx: Context, font: Typeface, sp: Float, bold: Boolean) = TextView(ctx).apply {
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    typeface = if (Build.VERSION.SDK_INT >= 28) Typeface.create(font, if (bold) 500 else 400, false) else Typeface.create(font, if (bold) Typeface.BOLD else Typeface.NORMAL)
    setTextColor(if (bold) 0xFFF3EFF1.toInt() else 0xB3F3EFF1.toInt())
    maxLines = 1; isSingleLine = true
    ellipsize = TextUtils.TruncateAt.END
    includeFontPadding = false
}

/** Round glass bubble button: translucent fill, sheen and a bright top rim. */
@SuppressLint("ViewConstructor")
internal class GlassButton(ctx: Context, icon: Int, private val iconPx: Float, private val primary: Boolean) : ImageView(ctx) {
    private val d = resources.displayMetrics.density

    init {
        setImageResource(icon)
        setColorFilter(Color.WHITE)
        scaleType = ScaleType.FIT_CENTER
        isClickable = true
        background = Bubble()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val p = ((w - iconPx) / 2f).toInt().coerceAtLeast(0)
        setPadding(p, p, p, p)
    }

    /** Sinks under the finger and pops back. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> animate().scaleX(0.88f).scaleY(0.88f).setDuration(90).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(android.view.animation.OvershootInterpolator(2.4f)).start()
        }
        return super.onTouchEvent(e)
    }

    private inner class Bubble : Drawable() {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = d }
        override fun onBoundsChange(b: android.graphics.Rect) {
            fill.shader = LinearGradient(0f, b.top.toFloat(), 0f, b.bottom.toFloat(),
                if (primary) 0x38FFFFFF else 0x1AFFFFFF, if (primary) 0x24FFFFFF else 0x10FFFFFF, Shader.TileMode.CLAMP)
            rim.shader = LinearGradient(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
                0x4DFFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP)
        }
        override fun draw(canvas: Canvas) {
            val b = bounds
            val r = minOf(b.width(), b.height()) / 2f - d
            if (r <= 0f) return
            canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, fill)
            canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, rim)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}

/** Four bouncing bars while music plays; settles flat when paused. */
internal class EqBars(ctx: Context) : View(ctx) {
    var color = Color.WHITE; set(v) { field = v; paint.color = v; invalidate() }
    var playing = false; set(v) { if (field != v) { field = v; invalidate() } }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private var level = 0f

    override fun onDraw(canvas: Canvas) {
        level += ((if (playing) 1f else 0f) - level) * 0.12f
        // Keep the time small: a Float of the full uptime loses the precision the wave needs.
        val t = (android.os.SystemClock.uptimeMillis() % 600_000L) / 1000f
        val n = 4
        val gap = width / (n * 2f - 1f)
        for (i in 0 until n) {
            val wave = 0.5f + 0.5f * sin(t * (5.2f + i * 1.7f) + i * 1.3f)
            val h = height * (0.22f + 0.78f * wave * level).coerceIn(0.18f, 1f)
            val x = i * gap * 2f
            canvas.drawRoundRect(x, (height - h) / 2f, x + gap, (height + h) / 2f, gap / 2f, gap / 2f, paint)
        }
        if (playing || level > 0.02f) postInvalidateOnAnimation()
    }
}

/** Glass progress track; swells while dragging; tap or drag to seek. */
internal class ProgressLine(ctx: Context) : View(ctx) {
    var fraction = 0f; set(v) { if (!dragging) { field = unit(v); invalidate() } }
    var onSeek: ((Float) -> Unit)? = null
    var enabledTouch = true
    var dragging = false
        private set
    private var dragF = 0f
    private var grow = 0f
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x3DFFFFFF }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val d = resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        grow += ((if (dragging) 1f else 0f) - grow) * 0.25f
        val h = (4.5f + 3.5f * grow) * d
        val cy = height / 2f
        canvas.drawRoundRect(0f, cy - h / 2, width.toFloat(), cy + h / 2, h / 2, h / 2, track)
        canvas.drawRoundRect(0f, cy - h / 2, (width * (if (dragging) dragF else fraction)).coerceAtLeast(h), cy + h / 2, h / 2, h / 2, fill)
        if (grow in 0.01f..0.99f) postInvalidateOnAnimation()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!enabledTouch || width == 0) return false
        dragF = unit(e.x / width)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dragging = true; parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_UP -> { dragging = false; fraction = dragF; onSeek?.invoke(dragF) }
            MotionEvent.ACTION_CANCEL -> dragging = false
        }
        invalidate()
        return true
    }
}
