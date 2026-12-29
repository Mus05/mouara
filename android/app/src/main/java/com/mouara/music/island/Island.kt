package com.mouara.music.island

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.mouara.music.MainActivity
import com.mouara.music.core.CrashLog
import com.mouara.music.core.Lang
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Dynamic Island v4 (Mouara 1.9): plain Android views in ordinary overlay windows, in portrait and landscape.
 *
 * Two windows that never change size while something moves:
 *  - the pill window, just big enough for the pill, so the rest of the status bar area stays usable;
 *  - the card window, hidden (no surface, no touches) until the pill is opened. It first draws exactly the same pill
 *    on top, then pours open. On closing it shrinks back to that pill and hands over again.
 * Until 1.8 one window was resized before and after each animation, which made the island jump and flicker.
 *
 * Safety: see [OverlayGuard]. Every entry point here runs in [safe]; every callback in the views runs in the guard.
 */
@SuppressLint("StaticFieldLeak")
object Island : OverlayOwner {
    private const val TAG = "MouaraIsland"
    private const val LINGER_MS = 8000L // the pill stays a moment after pausing, so you can resume from it
    private var service: PlaybackService? = null
    private var pill: IslandView? = null
    private var card: IslandView? = null
    private var art: OverlayArt? = null
    private var scope: CoroutineScope? = null
    private val main = Handler(Looper.getMainLooper())
    private var appVisible = true
    private var hiddenFor: String? = null
    private var testUntil = 0L
    private var expanded = false
    private var lastTouch = 0L
    private var wasPlaying = false
    private var pausedAt = -LINGER_MS
    private var cameraRect: Rect? = null
    private var screenKey = ""
    private var failures = 0
    private var failedNow = false

    /** One line for the settings page, so a phone that shows nothing can say why. */
    val status = MutableStateFlow("")

    private val appObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) { appVisible = true; refresh() }
        override fun onStop(owner: LifecycleOwner) { appVisible = false; refresh() }
    }

    fun canDraw(ctx: Context) = Settings.canDrawOverlays(ctx)
    fun permissionIntent(ctx: Context) = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${ctx.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Runs [block] on the main thread; any failure closes the island and is logged, never thrown. */
    private fun safe(block: () -> Unit) {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { safe(block) }; return }
        try { block() } catch (t: Throwable) { fail(t) }
    }

    /** Something inside the island failed: write it down, close it, try again later (three times per session). */
    override fun fail(t: Throwable) {
        if (failedNow) return
        failedNow = true
        failures++
        Log.e(TAG, "island failed", t)
        CrashLog.note("Dynamic Island", t)
        main.post {
            runCatching { removeWindows() }
            status.value = "Error: ${t::class.java.simpleName} ${t.message.orEmpty()}".take(160)
            if (failures < 3) main.postDelayed({ failedNow = false; refresh() }, 2000)
        }
    }

    // ---------------------------------------------------------------- lifecycle (called by PlaybackService)

    fun attach(s: PlaybackService): Unit = safe {
        service = s
        failures = 0; failedNow = false
        screenKey = keyOf(s.resources.configuration)
        ProcessLifecycleOwner.get().lifecycle.addObserver(appObserver)
        appVisible = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = sc
        sc.launch { NowPlaying.song.collect { safe { each { bindSong() }; refresh() } } }
        sc.launch {
            NowPlaying.art.collectLatest { bmp ->
                val a = withContext(Dispatchers.Default) { prepareArt(bmp) }
                safe { art = a; each { bindArt(a) } }
            }
        }
        sc.launch {
            combine(NowPlaying.accent, NowPlaying.surface) { a, s2 -> a to s2 }.collect { (a, s2) -> safe { each { bindColours(a, s2) } } }
        }
        sc.launch { NowPlaying.playing.collect { p -> safe { each { bindPlaying(p) }; refresh() } } }
        sc.launch { com.mouara.music.core.Eco.resting(com.mouara.music.core.Eco.island).collect { safe { refresh() } } }
        refresh()
    }

    fun detach(): Unit = safe {
        runCatching { ProcessLifecycleOwner.get().lifecycle.removeObserver(appObserver) }
        scope?.cancel(); scope = null
        main.removeCallbacksAndMessages(null)
        removeWindows()
        service = null
        updateStatus(false)
    }

    private fun keyOf(c: Configuration) = "${c.orientation}/${c.screenWidthDp}/${c.screenHeightDp}/${c.densityDpi}"

    /** Rotation or a new display size: rebuilt for it. Other changes (theme, font…) are ignored. */
    fun onConfigChanged(): Unit = safe {
        val s = service ?: return@safe
        val key = keyOf(s.resources.configuration)
        if (key == screenKey) return@safe
        screenKey = key
        removeWindows()
        refresh()
    }

    fun settingsChanged(): Unit = safe {
        failures = 0; failedNow = false
        removeWindows() // rebuilt at the new size on the next refresh
        refresh()
    }

    /** Shows the island for 8 s even inside Mouara (needs the player running). */
    fun test(): Boolean {
        if (service == null) return false
        failures = 0; failedNow = false
        testUntil = SystemClock.uptimeMillis() + 8000
        refresh()
        main.postDelayed({ refresh() }, 8100)
        return true
    }

    private val later = Runnable { refresh() }

    fun refresh(): Unit = safe {
        if (failedNow) return@safe
        val s = service ?: run { updateStatus(false); return@safe }
        val song = NowPlaying.song.value
        if (song?.id != hiddenFor) hiddenFor = null
        val now = SystemClock.uptimeMillis()
        val playing = runCatching { s.player.isPlaying || s.player.playWhenReady }.getOrDefault(false)
        if (wasPlaying && !playing) pausedAt = now
        wasPlaying = playing
        val alive = playing || now - pausedAt < LINGER_MS
        main.removeCallbacks(later)
        if (alive && !playing) main.postDelayed(later, LINGER_MS - (now - pausedAt) + 50)
        val want = canDraw(s) && song != null && (now < testUntil || (IslandPrefs.on.value && hiddenFor == null && !com.mouara.music.core.Eco.rests(com.mouara.music.core.Eco.island) &&
            !com.mouara.music.drive.DriveBar.showing && (!appVisible || IslandPrefs.showInApp.value) && (alive || expanded)))
        updateStatus(want)
        if (want) {
            ensureWindows(s)
            if (!expanded && card?.visibility != View.VISIBLE) pill?.appear()
        } else {
            val c = card
            if (c != null && c.visibility == View.VISIBLE) {
                // Leaving with the card open: the card fades away itself, the pill underneath is already blank.
                expanded = false
                main.removeCallbacks(autoCollapse)
                pill?.let { p -> p.visibility = View.GONE; p.reset(); p.handedOver = false }
                c.leave { refresh() }
            } else pill?.leave()
        }
    }

    private fun updateStatus(shown: Boolean) {
        val ms = Lang.ms
        fun yn(b: Boolean) = if (ms) (if (b) "ya" else "tidak") else (if (b) "yes" else "no")
        val ctx = service ?: com.mouara.music.App.ctx
        status.value = buildString {
            append(if (ms) "Kebenaran: " else "Permission: ").append(yn(canDraw(ctx)))
            append(if (ms) " · Pemain: " else " · Player: ").append(yn(service != null))
            append(if (ms) " · Lagu: " else " · Song: ").append(yn(NowPlaying.song.value != null))
            append(if (ms) " · App di depan: " else " · App in front: ").append(yn(appVisible))
            append(if (ms) " · Dipapar: " else " · Showing: ").append(yn(shown))
        }
    }

    // ---------------------------------------------------------------- geometry

    private fun wm(): WindowManager? = service?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private fun detectCamera(wm: WindowManager) {
        cameraRect = runCatching {
            val rects = if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.windowInsets.displayCutout?.boundingRects.orEmpty() else emptyList()
            rects.filter { it.top <= 10 }.minByOrNull { it.top }
        }.getOrNull()
    }

    private fun screenWidth(ctx: Context, wm: WindowManager): Int = runCatching {
        if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.width()
        else @Suppress("DEPRECATION") Point().also { wm.defaultDisplay.getRealSize(it) }.x
    }.getOrNull()?.takeIf { it > 0 } ?: ctx.resources.displayMetrics.widthPixels

    private fun statusBarPx(ctx: Context): Int {
        @SuppressLint("DiscouragedApi", "InternalInsetResource")
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) ctx.resources.getDimensionPixelSize(id) else (24 * ctx.resources.displayMetrics.density).toInt()
    }

    internal class Place(val geo: IslandGeo, val pillX: Int, val cardX: Int, val y: Int)

    /** Sizes and places both windows for a screen [screenW] wide; everything stays 8 dp inside its edges. */
    internal fun plan(density: Float, screenW: Int, statusBar: Int, size: Int, camera: Rect?, yOffsetDp: Int, attached: Boolean = false): Place {
        fun dp(v: Float) = v * density
        val edge = dp(8f)
        // Whole, even pixels: both windows are centred, so an odd width would put them half a pixel apart.
        fun even(v: Float) = (v / 2f).toInt() * 2f
        val cw = even(minOf(dp(348f) * size / 100f, screenW - edge * 2))
        val k = cw / dp(348f)
        if (attached) {
            // From the very top. The status bar lies over it and keeps its own touches, so what the island shows, and
            // where a finger can reach it, starts just above the bar's lower end.
            val head = even((statusBar - dp(5f)).coerceAtLeast(dp(6f)))
            return Place(IslandGeo(even(dp(172f) * k), even(dp(32f) * k), cw, even(dp(180f) * k), even(dp(18f)), 0f, even(dp(16f)), 0f, k, true, head), 0, 0, 0)
        }
        val pw = even(dp(164f) * k); val ph = even(dp(36f) * k); val ch = even(dp(184f) * k)
        val pillTop = if (camera != null) (camera.centerY() - ph / 2f).coerceAtLeast(0f) else (statusBar + dp(yOffsetDp.toFloat())).coerceAtLeast(0f)
        fun inside(x: Float, w: Float) = ((screenW - w) / 2f - edge).coerceAtLeast(0f).let { room -> x.coerceIn(-room, room) }
        val off = if (camera != null) camera.centerX() - screenW / 2f else 0f
        val pillX = inside(off, pw).toInt(); val cardX = inside(off, cw).toInt()
        val padTop = minOf(dp(14f), pillTop).toInt().toFloat()
        return Place(IslandGeo(pw, ph, cw, ch, even(dp(14f)), padTop, even(dp(16f)), (pillX - cardX).toFloat(), k), pillX, cardX, (pillTop - padTop).toInt())
    }

    /** A punch-hole, drop or notch at the top. Phones describe it in a system resource, readable without a window. */
    @SuppressLint("DiscouragedApi")
    private fun hasCutout(ctx: Context): Boolean = cameraRect != null || runCatching {
        val id = ctx.resources.getIdentifier("config_mainBuiltInDisplayCutout", "string", "android")
        id > 0 && ctx.resources.getString(id).isNotBlank()
    }.getOrDefault(false)

    // ---------------------------------------------------------------- windows

    private inline fun each(block: IslandView.() -> Unit) { pill?.block(); card?.block() }

    private fun ensureWindows(s: PlaybackService) {
        if (pill != null && card != null) return
        removeWindows()
        val wm = wm() ?: return
        detectCamera(wm)
        val where = IslandPrefs.position.value.let { if (it == "auto") (if (hasCutout(s)) "below" else "edge") else it }
        val at = plan(s.resources.displayMetrics.density, screenWidth(s, wm), statusBarPx(s), IslandPrefs.size.value,
            cameraRect.takeIf { where == "camera" }, IslandPrefs.yOffset.value, attached = where == "edge")
        fun add(isCard: Boolean): IslandView {
            val v = IslandView(s, at.geo, isCard, this)
            v.bindSong(); v.bindArt(art); v.bindColours(NowPlaying.accent.value, NowPlaying.surface.value); v.bindPlaying(NowPlaying.playing.value)
            val lp = overlayParams(at.geo.windowW(isCard), at.geo.windowH(isCard), if (isCard) WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else 0).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = if (isCard) at.cardX else at.pillX
                y = at.y
            }
            wm.addView(v, lp)
            return v
        }
        pill = add(false)
        card = add(true) // added second: lies above the pill
    }

    private fun removeWindows() {
        main.removeCallbacks(autoCollapse)
        val wm = wm()
        listOfNotNull(card, pill).forEach { v -> runCatching { v.release() }; runCatching { wm?.removeViewImmediate(v) } }
        pill = null; card = null; expanded = false
    }

    // ---------------------------------------------------------------- open / close

    internal fun touched() { lastTouch = SystemClock.uptimeMillis(); scheduleCollapse() }

    private val autoCollapse: Runnable = Runnable {
        safe {
            if (!expanded) return@safe
            if (card?.busy == true || SystemClock.uptimeMillis() - lastTouch < IslandPrefs.collapseAfter.value * 1000L - 50) scheduleCollapse() else collapse()
        }
    }

    private fun scheduleCollapse() {
        main.removeCallbacks(autoCollapse)
        val secs = IslandPrefs.collapseAfter.value
        if (expanded && secs > 0) main.postDelayed(autoCollapse, secs * 1000L)
    }

    internal fun expand(speed: Float = 0f): Unit = safe {
        val p = pill ?: return@safe
        val c = card ?: return@safe
        if (expanded) return@safe
        expanded = true
        touched()
        if (c.visibility == View.VISIBLE) { p.handedOver = true; c.open(speed); return@safe } // caught while closing: turns round in place
        c.reset()
        c.visibility = View.VISIBLE
        c.whenDrawn { if (expanded) { p.handedOver = true; c.open(speed) } }
    }

    internal fun collapse(speed: Float = 0f): Unit = safe {
        val c = card ?: return@safe
        if (!expanded) return@safe
        expanded = false
        main.removeCallbacks(autoCollapse)
        c.close(speed) {
            // Back to exactly the pill's shape: the small window takes over, then the large one goes away.
            pill?.handedOver = false
            c.postOnAnimationDelayed({ safe { if (!expanded && card === c) { c.visibility = View.GONE; refresh() } } }, 48)
        }
    }

    // ---------------------------------------------------------------- actions

    internal fun hideUntilNextSong(): Unit = safe {
        hiddenFor = NowPlaying.song.value?.id
        refresh()
    }

    internal fun openApp(): Unit = safe {
        val s = service ?: return@safe
        collapse()
        s.startActivity(
            Intent(s, MainActivity::class.java).putExtra("open_player", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
    }

    internal fun toggle(): Unit = safe { service?.remote?.let { if (it.isPlaying) it.pause() else { it.prepare(); it.play() } } }
    internal fun next(): Unit = safe { service?.remote?.seekToNext() }
    internal fun prev(): Unit = safe { service?.remote?.seekToPrevious() }
    internal fun seekTo(f: Float): Unit = safe { service?.remote?.let { p -> if (p.duration > 0) p.seekTo((p.duration * f).toLong()) } }
    internal fun positionFraction(): Pair<Long, Long> =
        service?.player?.let { p -> p.currentPosition.coerceAtLeast(0) to p.duration.coerceAtLeast(0) } ?: (0L to 0L)
    internal fun isExpanded() = expanded

    internal fun onTap() {
        when (IslandPrefs.tapAction.value) {
            "open" -> openApp()
            "toggle" -> toggle()
            else -> expand()
        }
    }
}
