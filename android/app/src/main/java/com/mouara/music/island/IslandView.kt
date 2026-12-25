package com.mouara.music.island

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.core.content.res.ResourcesCompat
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.formatTime
import com.mouara.music.playback.NowPlaying
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.round

/** Every size of the island in pixels. Both windows are built from the same numbers, so they line up exactly. */
internal class IslandGeo(
    val pw: Float, val ph: Float, val cw: Float, val ch: Float,
    val padX: Float, val padTop: Float, val padBottom: Float,
    /** Pill centre minus card centre (0 unless the camera sits off-centre). */
    val pillDx: Float,
    val k: Float,
    /** Attached to the top edge of the screen: black flows out of the bezel, like a notch that comes alive. */
    val edge: Boolean = false,
    /** Attached only: the part behind the status bar, above everything the island shows. */
    val head: Float = 0f,
) {
    fun windowW(card: Boolean) = ((if (card) cw else pw) + padX * 2).toInt()
    fun windowH(card: Boolean) = ((if (card) ch else ph) + head + padTop + (if (card) padBottom * 2 else padBottom)).toInt()
}

/**
 * The island's glass, used by both windows: the small one draws only the pill; the large one starts as exactly the
 * same pill and pours open into the card. No window ever changes size or place while something moves, which is what
 * used to flicker. All motion comes from [Spring]s stepped on one frame clock.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class IslandView(
    ctx: Context,
    private val g: IslandGeo,
    private val card: Boolean,
    private val owner: OverlayOwner,
) : FrameLayout(ctx), Choreographer.FrameCallback {
    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = v * d
    private val k = g.k
    private val winW = g.windowW(card).toFloat()
    private val font: Typeface = runCatching { ResourcesCompat.getFont(ctx, R.font.plus_jakarta_sans) }.getOrNull() ?: Typeface.DEFAULT_BOLD

    private val openW = Spring(0f, 330f, 0.74f)
    private val openH = Spring(0f, 250f, 0.80f)
    private val shown = Spring(if (card) 1f else 0f, 300f, 0.68f)
    private val press = Spring(0f, 520f, 0.55f)
    private val shift = Spring(0f, 340f, 0.62f) // in pill heights
    private val springs = arrayOf(openW, openH, shown, press, shift)

    private val painter = GlassPainter(d)
    private val shape = RectF()
    private var radius = g.ph / 2f
    private var touchX = 0f; private var touchY = 0f

    /** The large window has taken over drawing the pill: this one goes blank without losing its surface. */
    var handedOver = false
        set(v) { field = v; apply() }

    private inline fun <T> guard(fallback: T, block: () -> T): T = OverlayGuard.run(owner, fallback, block)

    /** The glass itself; everything inside is clipped to the moving outline. */
    private val glass = object : FrameLayout(ctx) {
        override fun dispatchDraw(canvas: Canvas) {
            guard(Unit) {
                painter.body(canvas, shape, radius, openH.value)
                if (g.edge) painter.bezel(canvas, shape, radius, g.padTop + g.head, openH.value)
                painter.touch(canvas, shape, radius, touchX, touchY, dp(90f) * k, press.value)
            }
            super.dispatchDraw(canvas)
            guard(Unit) {
                if (g.edge) {
                    // The glass edge begins where the curve out of the bezel ends.
                    canvas.save(); canvas.clipRect(0f, g.padTop + ear * 1.3f, width.toFloat(), height.toFloat())
                    painter.rim(canvas, shape, radius)
                    canvas.restore()
                } else painter.rim(canvas, shape, radius)
            }
        }
    }

    // One artwork for both states: it travels from the pill into the card.
    private val artPill = round(g.ph - dp(9f) * k)
    private val artCard = round(dp(58f) * k)
    private val margin = dp(18f) * k
    private var artRadius = artPill / 2f
    private val art = roundImage(ctx) { artRadius }
    private val eq = EqBars(ctx)
    private val eqW = round(dp(22f) * k)
    private val eqH = round(dp(16f) * k)

    private val title = overlayText(ctx, font, 15.5f * k, true)
    private val artist = overlayText(ctx, font, 13f * k, false)
    private val progress = ProgressLine(ctx)
    private val timeL = overlayText(ctx, font, 11f * k, false)
    private val timeR = overlayText(ctx, font, 11f * k, false)
    private val btnPrev = GlassButton(ctx, R.drawable.io_play_skip_back, dp(22f) * k, false)
    private val btnPlay = GlassButton(ctx, R.drawable.io_play, dp(26f) * k, true)
    private val btnNext = GlassButton(ctx, R.drawable.io_play_skip_forward, dp(22f) * k, false)
    private val rows: List<Pair<View, Int>> =
        if (!card) emptyList() else listOf(title to 0, artist to 1, progress to 2, timeL to 3, timeR to 3, btnPrev to 4, btnPlay to 4, btnNext to 4)

    private val ticker = object : Runnable {
        override fun run() {
            guard(Unit) {
                val (pos, dur) = Island.positionFraction()
                progress.fraction = if (dur > 0) pos.toFloat() / dur else 0f
                timeL.text = formatTime(pos)
                timeR.text = if (dur > 0) "-" + formatTime((dur - pos).coerceAtLeast(0)) else ""
            }
            if (visibility == VISIBLE) postDelayed(this, 250)
        }
    }

    init {
        clipChildren = false
        clipToPadding = false
        visibility = GONE
        glass.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(shape.left.toInt(), shape.top.toInt(), shape.right.toInt(), shape.bottom.toInt(), radius)
                outline.alpha = 0.9f
            }
        }
        glass.clipToOutline = true
        glass.elevation = dp(6f)
        addView(glass, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val artPx = (if (card) artCard else artPill).toInt()
        glass.addView(art, LayoutParams(artPx, artPx))
        glass.addView(eq, LayoutParams(eqW.toInt(), eqH.toInt()))
        if (card) buildCard()
        apply()
    }

    private fun buildCard() {
        val left = (winW - g.cw) / 2f
        val top = g.padTop + g.head
        fun put(v: View, w: Float, h: Float, x: Float, y: Float) = glass.addView(v, LayoutParams(
            if (w < 0) LayoutParams.WRAP_CONTENT else w.toInt(), if (h < 0) LayoutParams.WRAP_CONTENT else h.toInt(), Gravity.TOP or Gravity.START,
        ).apply { leftMargin = (left + x).toInt(); topMargin = (top + y).toInt() })

        val textLeft = margin + artCard + dp(14f) * k
        put(title, g.cw - textLeft - margin, -1f, textLeft, margin + dp(9f) * k)
        put(artist, g.cw - textLeft - margin, -1f, textLeft, margin + dp(33f) * k)
        title.ellipsize = TextUtils.TruncateAt.MARQUEE
        title.marqueeRepeatLimit = -1
        val barTop = margin + artCard + dp(10f) * k
        put(progress, g.cw - margin * 2, dp(20f) * k, margin, barTop)
        put(timeL, dp(70f) * k, -1f, margin, barTop + dp(19f) * k)
        put(timeR, dp(70f) * k, -1f, g.cw - margin - dp(70f) * k, barTop + dp(19f) * k)
        timeR.gravity = Gravity.END
        val small = dp(44f) * k
        val big = dp(54f) * k
        val btnTop = g.ch - dp(12f) * k - big
        val gap = dp(66f) * k
        put(btnPlay, big, big, (g.cw - big) / 2f, btnTop)
        put(btnPrev, small, small, (g.cw - small) / 2f - gap, btnTop + (big - small) / 2f)
        put(btnNext, small, small, (g.cw - small) / 2f + gap, btnTop + (big - small) / 2f)

        fun click(v: View, act: () -> Unit) = v.setOnClickListener { guard(Unit) { if (Island.isExpanded()) { buzz(); Island.touched(); act() } } }
        click(btnPrev) { Island.prev() }
        click(btnNext) { Island.next() }
        click(btnPlay) { Island.toggle() }
        click(art) { Island.openApp() }
        click(title) { Island.openApp() }
        progress.onSeek = { f -> guard(Unit) { Island.touched(); Island.seekTo(f) } }
    }

    // ------------------------------------------------------------------ springs → pixels

    private fun apply() {
        val w = openW.value
        val h = openH.value
        val o = unit(h)
        val sw = mix(g.pw, g.cw, w).coerceIn(g.pw * 0.92f, winW)
        val sh = mix(g.ph, g.ch, h).coerceAtLeast(g.ph * 0.92f)
        val cx = winW / 2f + if (card) g.pillDx * (1f - unit(w)) else 0f
        val s = shown.value
        val p = press.value
        val slide = (s - 1f) * (if (g.edge) g.head + g.ph else g.ph * 0.9f) + shift.value * g.ph
        val top = g.padTop + g.head
        // Attached: it can never come loose from the edge, so a pull down stretches it. Its top corners lie off screen.
        if (g.edge) shape.set(cx - sw / 2f, g.padTop - dp(48f) * k, cx + sw / 2f, top + sh + slide.coerceAtLeast(0f))
        else shape.set(cx - sw / 2f, g.padTop, cx + sw / 2f, g.padTop + sh)
        radius = mix(g.ph / 2f, dp(34f) * k, o).coerceAtMost(minOf(sw, sh) / 2f)

        // Artwork: pill corner → card corner, growing and squaring off on the way.
        val size = mix(artPill, artCard, o)
        val base = if (card) artCard else artPill
        val inset = (g.ph - artPill) / 2f
        art.pivotX = 0f; art.pivotY = 0f
        art.scaleX = size / base; art.scaleY = size / base
        art.translationX = shape.left + mix(inset + dp(1f), margin, o)
        art.translationY = top + mix(inset, margin, o)
        val r = mix(base / 2f, dp(15f) * k, o)
        if (r != artRadius) { artRadius = r; art.invalidateOutline() }

        eq.translationX = shape.right - eqW - g.ph / 2.4f
        eq.translationY = top + (g.ph - eqH) / 2f
        eq.alpha = unit(1f - h * 3.2f)
        eq.visibility = if (eq.alpha > 0f) VISIBLE else INVISIBLE // stops its frame loop while the card is open

        for ((v, i) in rows) {
            // Each row arrives a beat after the one above it.
            val f = unit((h - 0.36f - i * 0.05f) / 0.42f)
            v.alpha = f
            v.translationY = (1f - f) * dp(12f + i * 2f)
        }
        progress.enabledTouch = h > 0.7f

        // Appear / leave like a drop from the top edge; squash under the finger.
        glass.pivotX = cx
        glass.pivotY = g.padTop
        glass.scaleX = (0.4f + 0.6f * s).coerceAtLeast(0f) * (1f + (if (o > 0.5f) 0.015f else 0.05f) * p)
        glass.scaleY = (0.6f + 0.4f * s).coerceAtLeast(0f) * (1f - (if (o > 0.5f) 0.012f else 0.05f) * p)
        glass.alpha = if (handedOver) 0f else unit(s * 1.4f)
        glass.translationY = slide
        if (g.edge) {
            glass.scaleX = (0.82f + 0.18f * s).coerceIn(0f, 1.04f) * (1f + (if (o > 0.5f) 0.012f else 0.04f) * p)
            glass.scaleY = 1f
            glass.alpha = if (handedOver || s <= 0.01f) 0f else 1f // slides back into the bezel instead of fading
            glass.translationY = slide.coerceAtMost(0f)
            ear = mix(dp(9f), dp(15f), o) * k
            invalidate()
        }
        glass.invalidateOutline()
        glass.invalidate()
    }

    // ------------------------------------------------------------------ frame clock

    private var running = false
    private var last = 0L
    private var atRest: (() -> Unit)? = null

    private fun still() = !ValueAnimator.areAnimatorsEnabled() || Prefs.motion.value == "reduced"

    private fun kick() {
        if (still()) springs.forEach { it.snap(it.target) }
        if (running) return
        running = true; last = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun doFrame(now: Long) {
        if (!running) return
        guard(Unit) {
            val dt = if (last == 0L) 0.008f else (now - last) / 1e9f
            last = now
            var moving = false
            for (s in springs) if (s.step(dt)) moving = true
            apply()
            if (moving) Choreographer.getInstance().postFrameCallback(this)
            else { running = false; atRest?.let { atRest = null; it() } }
        }
    }

    /** Runs [then] once this window has really put a frame on screen (or after 200 ms, whichever is first). */
    fun whenDrawn(then: () -> Unit) {
        var done = false
        val once = Runnable { guard(Unit) { if (!done) { done = true; then() } } }
        onDrawn = { postOnAnimation(once) }
        postDelayed(once, 200)
        invalidate(); glass.invalidate()
    }

    private var onDrawn: (() -> Unit)? = null

    private var ear = 0f
    private val earPath = android.graphics.Path()
    private val earPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }

    /** The two small inward curves where the island meets the edge of the screen. */
    private fun drawEars(c: Canvas) {
        c.save()
        c.concat(glass.matrix)
        val y = g.padTop
        for (side in intArrayOf(-1, 1)) {
            val x = if (side < 0) shape.left else shape.right
            earPath.rewind()
            earPath.moveTo(x + side * ear, y)
            earPath.quadTo(x, y, x, y + ear)
            earPath.lineTo(x - side * d, y + ear); earPath.lineTo(x - side * d, y - ear); earPath.lineTo(x + side * ear, y - ear)
            earPath.close()
            c.drawPath(earPath, earPaint)
        }
        c.restore()
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (g.edge && glass.alpha > 0f) guard(Unit) { drawEars(canvas) }
        super.dispatchDraw(canvas)
        onDrawn?.let { onDrawn = null; it() }
    }

    // ------------------------------------------------------------------ states

    /** Pill: slides in from the top edge. */
    fun appear() {
        if (visibility == VISIBLE && shown.target == 1f) return
        visibility = VISIBLE
        atRest = null
        shown.aim(1f, 300f, 0.62f); shift.aim(0f)
        kick()
    }

    /** Slides out, then gives the space back to the app below. */
    fun leave(then: () -> Unit = {}) {
        if (visibility != VISIBLE) { then(); return }
        if (shown.target == 0f && running) return
        shown.aim(0f, 420f, 1f)
        atRest = { visibility = GONE; if (card) reset(); then() }
        kick()
    }

    /** Large window: exactly the closed pill, ready to pour open. Small window: gone, ready to appear. */
    fun reset() {
        atRest = null
        springs.forEach { it.snap(0f) }
        if (card) shown.snap(1f)
        dragging = false; longDone = false
        title.isSelected = false
        apply()
    }

    fun open(speed: Float = 0f) {
        atRest = { title.isSelected = true }
        shown.aim(1f); shift.aim(0f)
        // Width leads and height follows, so the shape pours instead of scaling.
        openW.aim(1f, 340f, 0.72f); openH.aim(1f, 250f, 0.76f)
        openH.velocity += speed
        removeCallbacks(ticker); post(ticker)
        kick()
    }

    fun close(speed: Float = 0f, then: () -> Unit) {
        title.isSelected = false
        atRest = then
        shift.aim(0f); press.aim(0f)
        openH.aim(0f, 330f, 0.82f); openW.aim(0f, 270f, 0.80f)
        openH.velocity += speed
        kick()
    }

    // ------------------------------------------------------------------ data

    fun bindSong() {
        val s = NowPlaying.song.value
        val t = s?.title.orEmpty()
        if (!card && visibility == VISIBLE && !handedOver && title.text?.toString() != t) { press.velocity += 9f; kick() } // a small jelly blink
        title.text = t
        artist.text = s?.artistText.orEmpty()
    }

    fun bindArt(a: OverlayArt?) {
        if (a != null) { art.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP; art.setImageBitmap(a.cover) }
        else { art.scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE; art.setImageResource(R.drawable.io_musical_note) }
        painter.frosted = a?.frosted
        glass.invalidate()
    }

    fun bindColours(a: Int, surface: Int) {
        painter.accent = a
        painter.tint = if (IslandPrefs.colourful.value) blend(Color.BLACK, surface, 0.5f) else Color.BLACK
        eq.color = a or 0xFF000000.toInt()
        glass.invalidate()
    }

    fun bindPlaying(p: Boolean) {
        eq.playing = p
        btnPlay.setImageResource(if (p) R.drawable.io_pause else R.drawable.io_play)
    }

    fun release() {
        running = false; atRest = null; onDrawn = null
        Choreographer.getInstance().removeFrameCallback(this)
        removeCallbacks(ticker); removeCallbacks(longPress)
        tracker?.recycle(); tracker = null
        eq.playing = false
    }

    private fun buzz() { if (IslandPrefs.haptics.value) performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) }

    // ------------------------------------------------------------------ touch

    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private var downX = 0f; private var downY = 0f
    private var moved = false; private var longDone = false; private var spent = false
    private var dragging = false
    private var fromW = 0f; private var fromH = 0f
    private var tracker: VelocityTracker? = null
    private val longPress = Runnable { guard(Unit) { longDone = true; buzz(); press.aim(0f); kick(); Island.openApp() } }

    /** True while a finger is moving the card, so it does not close by itself under it. */
    val busy get() = dragging || progress.dragging

    private fun begin(e: MotionEvent) {
        downX = e.rawX; downY = e.rawY
        moved = false; longDone = false; spent = false; dragging = false
        tracker?.recycle()
        tracker = VelocityTracker.obtain().also { it.addMovement(e) }
    }

    private fun startDrag() {
        dragging = true; moved = true
        removeCallbacks(longPress)
        atRest = null
        fromW = openW.value; fromH = openH.value
        press.aim(0f)
        Island.touched()
    }

    /** On the card, a vertical drag is taken from the buttons, so it can be slid up from anywhere. */
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = guard(false) {
        if (!card) return@guard true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> begin(e)
            MotionEvent.ACTION_MOVE -> {
                tracker?.addMovement(e)
                val dy = e.rawY - downY
                if (Island.isExpanded() && abs(dy) > slop * 1.3f && abs(dy) > abs(e.rawX - downX)) { startDrag(); return@guard true }
            }
        }
        false
    }

    override fun onTouchEvent(e: MotionEvent): Boolean = guard(true) {
        when (e.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> { if (Island.isExpanded()) Island.collapse(); return@guard true }
            MotionEvent.ACTION_DOWN -> {
                if (!shape.contains(e.x, e.y)) {
                    // Around the card: closes it. Around the pill: a little slack for the finger, otherwise ignored.
                    if (card) { if (Island.isExpanded()) Island.collapse(); return@guard card }
                    val m = dp(8f)
                    if (e.x < shape.left - m || e.x > shape.right + m || e.y < shape.top - m || e.y > shape.bottom + m) return@guard false
                }
                begin(e)
                touchX = e.x; touchY = e.y
                Island.touched()
                press.aim(1f, 620f, 0.9f); kick()
                postDelayed(longPress, 520)
            }
            MotionEvent.ACTION_MOVE -> {
                tracker?.addMovement(e)
                touchX = e.x; touchY = e.y
                val dy = e.rawY - downY
                if (!moved && (abs(dy) > slop || abs(e.rawX - downX) > slop)) {
                    moved = true; removeCallbacks(longPress)
                    if (card && Island.isExpanded() && abs(dy) > abs(e.rawX - downX)) startDrag()
                }
                if (spent || longDone) return@guard true
                if (card && dragging) {
                    // The card follows the finger: up drains it back into the pill, down stretches it a little.
                    if (dy < 0) {
                        val f = unit(-dy / (g.ch * 0.8f))
                        openH.snap(mix(fromH, 0f, f)); openW.snap(mix(fromW, 0f, f * 0.75f)); shift.snap(0f)
                    } else {
                        val pull = 1f - exp(-dy / dp(140f))
                        openH.snap(mix(fromH, 1.05f, pull)); openW.snap(fromW); shift.snap(0.2f * pull)
                    }
                    apply()
                } else if (!card && moved) {
                    if (dy > dp(22f)) { spent = true; press.aim(0f); shift.aim(0f); kick(); buzz(); Island.expand(3f) }
                    else {
                        shift.snap(if (dy > 0) 0.3f * unit(dy / dp(30f)) else -0.7f * unit(-dy / g.ph))
                        shown.snap(1f - 0.45f * unit(-dy / g.ph))
                        apply()
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                val up = e.actionMasked == MotionEvent.ACTION_UP
                val dy = e.rawY - downY
                val vy = tracker?.let { it.addMovement(e); it.computeCurrentVelocity(1000); it.yVelocity } ?: 0f
                tracker?.recycle(); tracker = null
                press.aim(0f, 420f, 0.42f)
                when {
                    spent || longDone -> {}
                    card && dragging -> {
                        dragging = false
                        val speed = (vy / (g.ch - g.ph)).coerceIn(-14f, 14f)
                        if (up && dy < 0 && (openH.value < 0.78f || vy < -dp(320f))) { buzz(); Island.collapse(speed) }
                        else open(speed) // not far enough: pours back open
                    }
                    !card && moved && up && (dy < -dp(16f) || vy < -dp(420f)) -> { buzz(); Island.hideUntilNextSong() }
                    !card -> {
                        shift.aim(0f); shown.aim(1f)
                        if (up && !moved) { buzz(); Island.onTap() }
                    }
                    up && !moved -> { buzz(); if (Island.isExpanded()) Island.collapse() else Island.expand() }
                }
                dragging = false
                kick()
            }
        }
        true
    }
}
