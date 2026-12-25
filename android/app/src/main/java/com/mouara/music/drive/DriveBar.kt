package com.mouara.music.drive

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Point
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.mouara.music.MainActivity
import com.mouara.music.R
import com.mouara.music.core.CrashLog
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.island.GlassButton
import com.mouara.music.island.GlassPainter
import com.mouara.music.island.Island
import com.mouara.music.island.OverlayArt
import com.mouara.music.island.OverlayGuard
import com.mouara.music.island.OverlayOwner
import com.mouara.music.island.blend
import com.mouara.music.island.overlayParams
import com.mouara.music.island.prepareArt
import com.mouara.music.island.roundImage
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * The driving bar: big previous / play / next buttons that float over Google Maps while driving mode is on and Mouara
 * is not on screen (when Maps sits beside Mouara in split screen the bar is not needed and stays away).
 * Drag it anywhere; the cover goes back to driving mode; × ends driving mode.
 */
@SuppressLint("StaticFieldLeak")
object DriveBar : OverlayOwner {
    private var service: PlaybackService? = null
    private var view: DriveBarView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var scope: CoroutineScope? = null
    private var art: OverlayArt? = null
    private var appVisible = true
    private var failures = 0
    private val main = Handler(Looper.getMainLooper())

    /** True while the bar is on screen: the island steps aside so there is only one set of controls. */
    val showing get() = view != null

    private val appObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) { appVisible = true; refresh() }
        override fun onStop(owner: LifecycleOwner) { appVisible = false; refresh() }
    }

    private fun safe(block: () -> Unit) {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { safe(block) }; return }
        try { block() } catch (t: Throwable) { fail(t) }
    }

    override fun fail(t: Throwable) {
        failures++
        Log.e("MouaraDriveBar", "driving bar failed", t)
        CrashLog.note("Driving bar", t)
        main.post { runCatching { remove() } }
    }

    fun attach(s: PlaybackService): Unit = safe {
        service = s
        failures = 0
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        lifecycle.addObserver(appObserver)
        appVisible = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = sc
        sc.launch { NowPlaying.song.collect { refresh() } }
        sc.launch { NowPlaying.playing.collect { p -> safe { view?.bindPlaying(p) } } }
        sc.launch { NowPlaying.surface.collect { c -> safe { view?.bindColour(c) } } }
        sc.launch {
            NowPlaying.art.collectLatest { bmp ->
                val a = withContext(Dispatchers.Default) { prepareArt(bmp) }
                safe { art = a; view?.bindArt(a) }
            }
        }
        refresh()
    }

    fun detach(): Unit = safe {
        runCatching { ProcessLifecycleOwner.get().lifecycle.removeObserver(appObserver) }
        scope?.cancel(); scope = null
        main.removeCallbacksAndMessages(null)
        remove()
        service = null
    }

    fun onConfigChanged(): Unit = safe { if (view != null) { remove(); refresh() } }

    fun refresh(): Unit = safe {
        val s = service ?: return@safe
        val want = Drive.open && !appVisible && DrivePrefs.bar.value && NowPlaying.song.value != null && failures < 3 && Island.canDraw(s)
        if (want == showing) return@safe
        if (want) add(s) else remove()
        Island.refresh()
    }

    private fun wm() = service?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private fun screen(ctx: Context, wm: WindowManager): Point = runCatching {
        if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { Point(it.width(), it.height()) }
        else @Suppress("DEPRECATION") Point().also { wm.defaultDisplay.getRealSize(it) }
    }.getOrElse { ctx.resources.displayMetrics.let { Point(it.widthPixels, it.heightPixels) } }

    private fun add(s: PlaybackService) {
        val wm = wm() ?: return
        val size = screen(s, wm)
        val v = DriveBarView(s, this)
        v.bindArt(art); v.bindPlaying(NowPlaying.playing.value); v.bindColour(NowPlaying.surface.value)
        val p = overlayParams(v.barW, v.barH).apply {
            gravity = Gravity.TOP or Gravity.START
            val freeX = (size.x - v.barW).coerceAtLeast(0); val freeY = (size.y - v.barH).coerceAtLeast(0)
            // Default: low on the map, clear of Maps' turn card (top) and trip card (bottom); to the right in landscape.
            val fx = if (DrivePrefs.barX.value >= 0) DrivePrefs.barX.value / 1000f else if (size.x > size.y) 0.94f else 0.5f
            val fy = if (DrivePrefs.barY.value >= 0) DrivePrefs.barY.value / 1000f else if (size.x > size.y) 0.88f else 0.74f
            x = (freeX * fx).toInt().coerceIn(0, freeX); y = (freeY * fy).toInt().coerceIn(0, freeY)
        }
        wm.addView(v, p)
        view = v; lp = p
        v.enter()
    }

    private fun remove() {
        val v = view ?: return
        view = null; lp = null
        runCatching { wm()?.removeViewImmediate(v) }
    }

    // ---- called by the view

    private var fromX = 0; private var fromY = 0

    internal fun dragStart() { lp?.let { fromX = it.x; fromY = it.y } }

    internal fun dragBy(dx: Float, dy: Float): Unit = safe {
        val p = lp ?: return@safe; val v = view ?: return@safe; val wm = wm() ?: return@safe; val s = service ?: return@safe
        val size = screen(s, wm)
        p.x = (fromX + dx).toInt().coerceIn(0, (size.x - v.barW).coerceAtLeast(0))
        p.y = (fromY + dy).toInt().coerceIn(0, (size.y - v.barH).coerceAtLeast(0))
        wm.updateViewLayout(v, p)
    }

    internal fun dragEnd(): Unit = safe {
        val p = lp ?: return@safe; val v = view ?: return@safe; val wm = wm() ?: return@safe; val s = service ?: return@safe
        val size = screen(s, wm)
        DrivePrefs.barX.value = p.x * 1000 / (size.x - v.barW).coerceAtLeast(1)
        DrivePrefs.barY.value = p.y * 1000 / (size.y - v.barH).coerceAtLeast(1)
    }

    internal fun toggle(): Unit = safe { service?.player?.let { if (it.isPlaying) it.pause() else { it.prepare(); it.play() } } }
    internal fun next(): Unit = safe { service?.player?.seekToNext() }
    internal fun prev(): Unit = safe { service?.player?.seekToPrevious() }
    internal fun back(): Unit = safe {
        val s = service ?: return@safe
        s.startActivity(Intent(s, MainActivity::class.java).putExtra("open_drive", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }
    internal fun end(): Unit = safe { Drive.stop() }
}

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class DriveBarView(ctx: Context, private val owner: OverlayOwner) : FrameLayout(ctx) {
    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = (v * d).toInt()
    private val pad = dp(12f)
    val barW = dp(340f).coerceAtMost(resources.displayMetrics.widthPixels - dp(12f))
    val barH = dp(84f) + pad * 2

    private val painter = GlassPainter(d)
    private val shape = RectF()
    private val art = roundImage(ctx) { 16f * d }
    private val play = GlassButton(ctx, R.drawable.io_play, 32f * d, true)

    private val glass = object : LinearLayout(ctx) {
        override fun dispatchDraw(canvas: Canvas) {
            OverlayGuard.run(owner, Unit) {
                shape.set(0f, 0f, width.toFloat(), height.toFloat())
                painter.body(canvas, shape, height / 2f, 1f)
            }
            super.dispatchDraw(canvas)
            OverlayGuard.run(owner, Unit) { painter.rim(canvas, shape, height / 2f) }
        }
    }

    init {
        clipToPadding = false; clipChildren = false
        setPadding(pad, pad, pad, pad)
        glass.orientation = LinearLayout.HORIZONTAL
        glass.gravity = Gravity.CENTER_VERTICAL
        glass.setWillNotDraw(false)
        glass.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) { outline.setRoundRect(0, 0, view.width, view.height, view.height / 2f); outline.alpha = 0.9f }
        }
        glass.clipToOutline = true
        glass.elevation = 8f * d
        addView(glass, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        fun slot(v: View, size: Float, desc: String, left: Float = 0f, onClick: () -> Unit) {
            v.contentDescription = desc
            v.setOnClickListener { OverlayGuard.run(owner, Unit) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); onClick() } }
            glass.addView(v, LinearLayout.LayoutParams(dp(size), dp(size)).apply { leftMargin = dp(left) })
        }
        fun gap() = glass.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        slot(art, 60f, tr("Kembali ke mod memandu", "Back to driving mode"), left = 14f) { DriveBar.back() }
        gap()
        slot(GlassButton(ctx, R.drawable.io_play_skip_back, 26f * d, false), 58f, tr("Sebelum", "Previous")) { DriveBar.prev() }
        gap()
        slot(play, 68f, tr("Main / jeda", "Play / pause")) { DriveBar.toggle() }
        gap()
        slot(GlassButton(ctx, R.drawable.io_play_skip_forward, 26f * d, false), 58f, tr("Seterusnya", "Next")) { DriveBar.next() }
        gap()
        val close = ImageView(ctx).apply { setImageResource(R.drawable.ic_x); setColorFilter(0xB3FFFFFF.toInt()); val p = dp(11f); setPadding(p, p, p, p) }
        slot(close, 42f, tr("Tamat mod memandu", "End driving mode")) { DriveBar.end() }
        glass.addView(View(ctx), LinearLayout.LayoutParams(dp(8f), 1))
    }

    fun enter() {
        if (Prefs.motion.value == "reduced") return
        glass.alpha = 0f; glass.scaleX = 0.8f; glass.scaleY = 0.8f
        glass.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(360).setInterpolator(android.view.animation.OvershootInterpolator(1.4f)).start()
    }

    fun bindArt(a: OverlayArt?) {
        if (a != null) { art.scaleType = ImageView.ScaleType.CENTER_CROP; art.setImageBitmap(a.cover) }
        else { art.scaleType = ImageView.ScaleType.CENTER_INSIDE; art.setImageResource(R.drawable.io_musical_note) }
        painter.frosted = a?.frosted
        glass.invalidate()
    }

    fun bindPlaying(p: Boolean) { play.setImageResource(if (p) R.drawable.io_pause else R.drawable.io_play) }
    fun bindColour(c: Int) { painter.tint = blend(Color.BLACK, c, 0.45f); painter.accent = c or 0xFF000000.toInt(); glass.invalidate() }

    // Drag from anywhere, buttons included.
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private var downX = 0f; private var downY = 0f; private var dragging = false

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = OverlayGuard.run(owner, false) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; dragging = false }
            MotionEvent.ACTION_MOVE -> if (!dragging && (abs(e.rawX - downX) > slop * 1.4f || abs(e.rawY - downY) > slop * 1.4f)) {
                dragging = true; downX = e.rawX; downY = e.rawY; DriveBar.dragStart()
            }
        }
        dragging
    }

    override fun onTouchEvent(e: MotionEvent): Boolean = OverlayGuard.run(owner, true) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop)) { dragging = true; downX = e.rawX; downY = e.rawY; DriveBar.dragStart() }
                if (dragging) DriveBar.dragBy(e.rawX - downX, e.rawY - downY)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { if (dragging) DriveBar.dragEnd(); dragging = false }
        }
        true
    }
}
