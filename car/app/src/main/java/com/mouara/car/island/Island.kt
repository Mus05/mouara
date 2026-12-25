package com.mouara.car.island

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.mouara.car.MainActivity
import com.mouara.car.R
import com.mouara.car.core.Lang
import com.mouara.car.core.formatTime
import com.mouara.car.playback.NowPlaying
import com.mouara.car.playback.PlaybackService
import com.mouara.car.ui.theme.Jakarta
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.sin

/**
 * Dynamic Island, Material Expressive style (after github.com/EvanKoe/expressive-cutout, GPL-3.0): a black pill with
 * the artwork and a moving equaliser, springing open into a music card tinted with the artwork colour, a wavy
 * progress line and a play button whose shape morphs between circle and squircle.
 *
 * Drawn as a normal overlay ("display over other apps"), owned by the player service, never by Accessibility.
 * Glitch-free by construction:
 *  - one window for the whole session; hiding only animates out and sets the view GONE, it is never removed/re-added;
 *  - the window has two sizes (pill, card); it grows before the open animation (which starts only once the larger
 *    window has been laid out) and shrinks after the close animation, so no frame ever resizes the window mid-motion;
 *  - the morph runs inside the fixed window, with the card laid out at its final size and revealed, not relaid out.
 */
@SuppressLint("StaticFieldLeak")
object Island {
    private var service: PlaybackService? = null
    private var view: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private var owner: OverlayOwner? = null
    private val expanded = mutableStateOf(false)
    private val wanted = mutableStateOf(false)
    private var appVisible = true
    private var hiddenFor: String? = null
    private val touch = mutableIntStateOf(0)
    private var testUntil = 0L
    private val main = Handler(Looper.getMainLooper())
    private val PAD = 12.dp
    private var cameraRect: Rect? = null

    /** One line for the settings page, so a phone that shows nothing can say why. */
    val status = MutableStateFlow("")

    private val appObserver = object : androidx.lifecycle.DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) { appVisible = true; refresh() }
        override fun onStop(owner: LifecycleOwner) { appVisible = false; refresh() }
    }

    fun canDraw(ctx: Context) = Settings.canDrawOverlays(ctx)
    fun permissionIntent(ctx: Context) = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${ctx.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // ---------------------------------------------------------------- lifecycle (called by PlaybackService)

    fun attach(s: PlaybackService) {
        service = s
        runCatching { detectCamera(s) }
        ProcessLifecycleOwner.get().lifecycle.addObserver(appObserver)
        appVisible = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        refresh()
    }

    fun detach() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(appObserver)
        expanded.value = false
        wanted.value = false
        removeWindow() // uses the service's WindowManager, so before letting go of it
        service = null
        updateStatus(false)
    }

    fun onConfigChanged() {
        val s = service ?: return
        runCatching { detectCamera(s) }
        expanded.value = false
        applyWindow(open = false)
        refresh()
    }

    fun settingsChanged() { applyWindow(open = expanded.value); refresh() }

    /** Shows the island for 8 s even inside Mouara (needs the player running). */
    fun test(): Boolean {
        if (service == null) return false
        testUntil = System.currentTimeMillis() + 8000
        refresh()
        main.postDelayed({ refresh() }, 8100)
        return true
    }

    fun refresh() {
        val s = service ?: run { updateStatus(false); return }
        val song = NowPlaying.song.value
        if (song?.id != hiddenFor) hiddenFor = null
        val landscape = s.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val playing = runCatching { s.player.isPlaying || s.player.playWhenReady }.getOrDefault(false)
        val testing = System.currentTimeMillis() < testUntil
        val want = canDraw(s) && (testing || (IslandPrefs.on.value && song != null && hiddenFor == null &&
            (!appVisible || IslandPrefs.showInApp.value) && !landscape && (playing || expanded.value)))
        updateStatus(want)
        if (want) {
            ensureWindow(s)
            if (view == null) return
            view?.visibility = View.VISIBLE
            setTouchable(true)
            wanted.value = true
        } else {
            expanded.value = false
            wanted.value = false // the composable calls onFullyHidden() once it has animated out
        }
    }

    private fun updateStatus(shown: Boolean) {
        val ms = Lang.ms
        fun yn(b: Boolean) = if (ms) (if (b) "ya" else "tidak") else (if (b) "yes" else "no")
        val ctx = service ?: com.mouara.car.App.ctx
        status.value = buildString {
            append(if (ms) "Kebenaran: " else "Permission: ").append(yn(canDraw(ctx)))
            append(if (ms) " · Pemain: " else " · Player: ").append(yn(service != null))
            append(if (ms) " · Lagu: " else " · Song: ").append(yn(NowPlaying.song.value != null))
            append(if (ms) " · App di depan: " else " · App in front: ").append(yn(appVisible))
            append(if (ms) " · Dipapar: " else " · Showing: ").append(yn(shown))
        }
    }

    // ---------------------------------------------------------------- geometry

    private fun detectCamera(ctx: Context) {
        val rects: List<Rect> = if (Build.VERSION.SDK_INT >= 30)
            (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).currentWindowMetrics.windowInsets.displayCutout?.boundingRects.orEmpty()
        else emptyList()
        cameraRect = rects.filter { it.top <= 10 }.minByOrNull { it.top }
    }

    private fun density() = service?.resources?.displayMetrics?.density ?: 2.75f
    private fun Dp.px() = (value * density()).toInt()
    private fun k() = IslandPrefs.size.value / 100f
    fun pillW(): Dp = 156.dp * k()
    fun pillH(): Dp = 36.dp * k()
    fun cardW(): Dp = 344.dp * k()
    fun cardH(): Dp = 176.dp * k()

    private fun windowSize(open: Boolean): Pair<Int, Int> =
        if (open) (cardW() + PAD * 2).px() to (cardH() + PAD * 2).px() else (pillW() + PAD * 2).px() to (pillH() + PAD * 2).px()

    private fun statusBarPx(ctx: Context): Int {
        @SuppressLint("DiscouragedApi", "InternalInsetResource")
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) ctx.resources.getDimensionPixelSize(id) else (24 * density()).toInt()
    }

    private fun place(ctx: Context, p: WindowManager.LayoutParams) {
        val dm = ctx.resources.displayMetrics
        val cam = cameraRect
        if (IslandPrefs.position.value == "camera" && cam != null) {
            p.x = cam.centerX() - dm.widthPixels / 2
            p.y = (cam.centerY() - pillH().px() / 2 - PAD.px()).coerceAtLeast(0)
        } else {
            p.x = 0
            p.y = (statusBarPx(ctx) + IslandPrefs.yOffset.value.dp.px() - PAD.px()).coerceAtLeast(0)
        }
    }

    // ---------------------------------------------------------------- window

    private fun wm(): WindowManager? = service?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private fun ensureWindow(s: PlaybackService) {
        if (view != null) return
        val (w, h) = windowSize(open = false)
        val lp = WindowManager.LayoutParams(
            w, h,
            // Android 7.x has no TYPE_APPLICATION_OVERLAY; TYPE_PHONE is the overlay type there.
            @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            windowAnimations = 0
        }
        place(s, lp)
        val o = OverlayOwner().also { it.start() }
        val cv = ComposeView(s).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent { Content() }
            setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_OUTSIDE && expanded.value) collapse(); false }
        }
        runCatching { wm()?.addView(cv, lp) }
            .onSuccess { view = cv; params = lp; owner = o }
            .onFailure { o.stop() }
    }

    private fun applyWindow(open: Boolean) {
        val s = service ?: return
        val v = view ?: return
        val p = params ?: return
        val (w, h) = windowSize(open)
        val ox = p.x; val oy = p.y
        place(s, p)
        if (p.width == w && p.height == h && p.x == ox && p.y == oy) return
        p.width = w; p.height = h
        runCatching { wm()?.updateViewLayout(v, p) }
    }

    private fun setTouchable(on: Boolean) {
        val v = view ?: return
        val p = params ?: return
        val f = if (on) p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (f == p.flags) return
        p.flags = f
        runCatching { wm()?.updateViewLayout(v, p) }
    }

    private fun onFullyHidden() {
        if (wanted.value) return
        applyWindow(open = false)
        setTouchable(false)
        view?.visibility = View.GONE
    }

    private fun removeWindow() {
        val v = view ?: return
        runCatching { wm()?.removeViewImmediate(v) }
        owner?.stop()
        view = null; params = null; owner = null
    }

    // ---------------------------------------------------------------- actions

    /** Grows the window first and starts the morph only once the larger window is laid out: no clipped first frame. */
    private fun expand() {
        touch.intValue++
        if (expanded.value) return
        val v = view ?: return
        val (w, h) = windowSize(open = true)
        if (v.width >= w && v.height >= h) { expanded.value = true; return }
        var started = false
        fun go() { if (!started) { started = true; v.postOnAnimation { expanded.value = true } } }
        val listener = object : View.OnLayoutChangeListener {
            override fun onLayoutChange(x: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, orr: Int, ob: Int) {
                if (x.width >= w && x.height >= h) { x.removeOnLayoutChangeListener(this); go() }
            }
        }
        v.addOnLayoutChangeListener(listener)
        applyWindow(open = true)
        main.postDelayed({ v.removeOnLayoutChangeListener(listener); go() }, 160)
    }

    private fun collapse() { expanded.value = false }

    private fun openApp(lyrics: Boolean = false) {
        val s = service ?: return
        collapse()
        s.startActivity(
            Intent(s, MainActivity::class.java).putExtra("open_player", true).putExtra("open_lyrics", lyrics)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
    }

    private fun toggle() { service?.player?.let { if (it.isPlaying) it.pause() else { it.prepare(); it.play() } } }

    // ---------------------------------------------------------------- UI

    @Composable
    private fun Content() {
        val song by NowPlaying.song.collectAsState()
        val playing by NowPlaying.playing.collectAsState()
        val art by NowPlaying.art.collectAsState()
        val accentInt by NowPlaying.accent.collectAsState()
        val colourful by IslandPrefs.colourful.flow.collectAsState()
        val collapseAfter by IslandPrefs.collapseAfter.flow.collectAsState()
        val tapAction by IslandPrefs.tapAction.flow.collectAsState()
        val haptics by IslandPrefs.haptics.flow.collectAsState()
        val sizePref by IslandPrefs.size.flow.collectAsState()
        val k = sizePref / 100f
        val open = expanded.value
        val want = wanted.value
        val t = touch.intValue
        val view = LocalView.current
        val scope = rememberCoroutineScope()
        val accent = brighten(Color(accentInt))
        val tint = if (colourful) accent else Color.White

        // Expressive spatial spring for the morph: critically damped on the way in (no wobble at the bezel), firm on
        // the way out; the window shrinks only after it settles.
        val morph = remember { Animatable(0f) }
        LaunchedEffect(open) {
            morph.animateTo(if (open) 1f else 0f, spring(dampingRatio = if (open) 0.82f else 1f, stiffness = if (open) 380f else 560f, visibilityThreshold = 0.001f))
            if (!open) applyWindow(open = false)
        }
        val appear = remember { Animatable(0f) }
        LaunchedEffect(want) {
            if (want) appear.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 420f))
            else { appear.animateTo(0f, tween(180)); onFullyHidden() }
        }
        LaunchedEffect(open, t, collapseAfter) { if (open && collapseAfter > 0) { delay(collapseAfter * 1000L); collapse() } }
        // The tap "pop": one spring launched with velocity, so the swell and settle are a single arc.
        val pop = remember { Animatable(1f) }
        fun popNow() = scope.launch { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 400f), initialVelocity = 1.2f) }
        fun buzz() { if (haptics) view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) }

        val p = morph.value
        val w = lerp(pillW(), cardW(), p)
        val h = lerp(pillH(), cardH(), p)
        val r = lerp(pillH() / 2, 34.dp * k, p)
        val surface = Brush.verticalGradient(
            listOf(lerpColor(Color.Black, tint.copy(alpha = 1f), if (colourful) 0.16f * p else 0f), Color.Black),
        )
        Box(Modifier.fillMaxSize().pointerInput(open) { detectTapGestures { if (open) collapse() } }, contentAlignment = Alignment.TopCenter) {
            Box(
                Modifier.padding(top = PAD)
                    .graphicsLayer {
                        val a = appear.value
                        val s = (0.6f + 0.4f * a) * pop.value
                        scaleX = s; scaleY = s; alpha = a.coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                    .size(w, h)
                    .clip(RoundedCornerShape(r))
                    .background(surface),
            ) {
                if (p < 0.5f) Box(
                    Modifier.fillMaxSize().graphicsLayer { alpha = (1f - p * 2f).coerceIn(0f, 1f) }
                        .pointerInput(tapAction) {
                            detectTapGestures(
                                onTap = { buzz(); popNow(); when (tapAction) { "open" -> openApp(); "toggle" -> toggle(); else -> expand() } },
                                onLongPress = { buzz(); openApp() },
                            )
                        }
                        .pointerInput(Unit) {
                            var dy = 0f
                            detectVerticalDragGestures(onDragStart = { dy = 0f }, onDragEnd = { if (dy < -30f) { hiddenFor = NowPlaying.song.value?.id; refresh() } }) { _, d -> dy += d }
                        },
                    contentAlignment = Alignment.Center,
                ) { Pill(art, playing, tint, k) }
                if (p > 0.3f) Box(
                    Modifier.fillMaxSize().wrapContentSize(Alignment.TopCenter, unbounded = true).requiredSize(cardW(), cardH())
                        .graphicsLayer { alpha = ((p - 0.3f) / 0.7f).coerceIn(0f, 1f) },
                ) {
                    Card(song?.title.orEmpty(), song?.artistText.orEmpty(), art, playing, tint, k,
                        onTap = { touch.intValue++ }, onToggle = { buzz(); touch.intValue++; toggle() },
                        onPrev = { buzz(); touch.intValue++; service?.player?.seekToPrevious() },
                        onNext = { buzz(); touch.intValue++; service?.player?.seekToNext() },
                        onSeek = { f -> touch.intValue++; val d = NowPlaying.duration.value; if (d > 0) service?.player?.seekTo((f * d).toLong()) },
                        onOpen = { openApp() }, onLyrics = { openApp(lyrics = true) }, onClose = { collapse() })
                }
            }
        }
    }

    @Composable
    private fun Pill(art: android.graphics.Bitmap?, playing: Boolean, tint: Color, k: Float) {
        val spin by rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "s")
        Row(Modifier.fillMaxSize().padding(horizontal = 5.dp * k), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp * k).graphicsLayer { rotationZ = if (playing) spin else 0f }.clip(CircleShape).background(Color(0xFF2A2A2E)), contentAlignment = Alignment.Center) {
                if (art != null) Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(painterResource(R.drawable.io_musical_note), null, tint = Color.White, modifier = Modifier.size(14.dp * k))
            }
            Spacer(Modifier.weight(1f))
            Bars(playing, tint, Modifier.size(22.dp * k, 14.dp * k))
            Spacer(Modifier.width(6.dp * k))
        }
    }

    @Composable
    private fun Card(
        title: String, artist: String, art: android.graphics.Bitmap?, playing: Boolean, tint: Color, k: Float,
        onTap: () -> Unit, onToggle: () -> Unit, onPrev: () -> Unit, onNext: () -> Unit, onSeek: (Float) -> Unit,
        onOpen: () -> Unit, onLyrics: () -> Unit, onClose: () -> Unit,
    ) {
        val pos by NowPlaying.position.collectAsState()
        val dur by NowPlaying.duration.collectAsState()
        val line by NowPlaying.line.collectAsState()
        val lyric = remember(line) { NowPlaying.currentLineText() }
        val text = TextStyle(fontFamily = Jakarta, color = Color.White)
        // Expressive play button: a circle while paused, a squircle while playing.
        val corner by animateFloatAsState(if (playing) 30f else 50f, spring(dampingRatio = 0.5f, stiffness = 380f), label = "corner")
        var dy = 0f
        Column(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onTap() } }
                .pointerInput(Unit) { detectVerticalDragGestures(onDragStart = { dy = 0f }, onDragEnd = { if (dy < -40f) onClose() }) { _, d -> dy += d } }
                .padding(horizontal = 18.dp * k, vertical = 16.dp * k),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(58.dp * k).clip(RoundedCornerShape(18.dp * k)).background(Color(0xFF2A2A2E)).pointerInput(Unit) { detectTapGestures { onOpen() } }, contentAlignment = Alignment.Center) {
                    if (art != null) Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(painterResource(R.drawable.io_musical_notes), null, tint = Color.White, modifier = Modifier.size(26.dp * k))
                }
                Spacer(Modifier.width(12.dp * k))
                Column(Modifier.weight(1f)) {
                    Text(title, style = text.copy(fontSize = (16 * k).sp, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(artist, style = text.copy(fontSize = (13 * k).sp, color = Color.White.copy(alpha = 0.65f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(lyric.ifBlank { " " }, style = text.copy(fontSize = (12 * k).sp, fontWeight = FontWeight.SemiBold, color = tint), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp * k))
                Box(
                    Modifier.size(50.dp * k).clip(RoundedCornerShape(percent = corner.toInt())).background(tint)
                        .pointerInput(Unit) { detectTapGestures { onToggle() } },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(if (playing) R.drawable.io_pause else R.drawable.io_play), null, tint = Color.Black,
                        modifier = Modifier.size(22.dp * k).graphicsLayer { translationX = if (playing) 0f else 2f })
                }
            }
            Spacer(Modifier.height(12.dp * k))
            Wavy(if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f, playing, tint, onSeek, Modifier.fillMaxWidth().height(20.dp * k))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(formatTime(pos), style = text.copy(fontSize = (11 * k).sp, color = Color.White.copy(alpha = 0.6f)))
                Spacer(Modifier.weight(1f))
                CardIcon(R.drawable.ic_message_square_quote, k, onLyrics)
                Spacer(Modifier.width(4.dp))
                CardIcon(R.drawable.io_play_skip_back, k, onPrev)
                Spacer(Modifier.width(4.dp))
                CardIcon(R.drawable.io_play_skip_forward, k, onNext)
                Spacer(Modifier.weight(1f))
                Text("-" + formatTime((dur - pos).coerceAtLeast(0)), style = text.copy(fontSize = (11 * k).sp, color = Color.White.copy(alpha = 0.6f)))
            }
        }
    }

    @Composable
    private fun CardIcon(icon: Int, k: Float, onClick: () -> Unit) {
        Box(Modifier.size(40.dp * k).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).pointerInput(Unit) { detectTapGestures { onClick() } }, contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(18.dp * k))
        }
    }

    /** Equaliser bars that breathe with the music. */
    @Composable
    private fun Bars(playing: Boolean, color: Color, modifier: Modifier) {
        val ph by rememberInfiniteTransition(label = "eq").animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "ph")
        Canvas(modifier) {
            val n = 4
            val bw = size.width / (n * 2 - 1)
            for (i in 0 until n) {
                val f = if (playing) 0.3f + 0.7f * ((sin(ph * (1 + i * 0.17f) + i * 1.7f) + 1f) / 2f) else 0.25f
                val hh = size.height * f
                drawRoundRect(color, Offset(i * 2 * bw, (size.height - hh) / 2), Size(bw, hh), CornerRadius(bw / 2))
            }
        }
    }

    /** Material Expressive wavy progress: the played part ripples while music plays and flattens when paused. */
    @Composable
    private fun Wavy(progress: Float, playing: Boolean, color: Color, onSeek: (Float) -> Unit, modifier: Modifier) {
        val amount by animateFloatAsState(if (playing) 1f else 0f, tween(400), label = "amt")
        val phase by rememberInfiniteTransition(label = "wave").animateFloat(0f, 6.2831855f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "ph")
        Canvas(modifier.pointerInput(Unit) { detectTapGestures { o -> onSeek((o.x / size.width).coerceIn(0f, 1f)) } }) {
            val mid = size.height / 2
            val px = size.width * progress
            val sw = 3.5.dp.toPx()
            val gap = 6.dp.toPx()
            if (px + gap < size.width) drawLine(color.copy(alpha = 0.25f), Offset(px + gap, mid), Offset(size.width, mid), sw, StrokeCap.Round)
            if (px > 1f) {
                val path = Path()
                val amp = 3.dp.toPx() * amount
                val wl = 22.dp.toPx()
                var x = 0f
                path.moveTo(0f, mid)
                while (x <= px) {
                    path.lineTo(x, mid + amp * sin(x / wl * 6.2831855f - phase))
                    x += 2f
                }
                drawPath(path, color, style = Stroke(sw, cap = StrokeCap.Round))
            }
            drawRoundRect(color, Offset(px - 2.dp.toPx(), mid - 8.dp.toPx()), Size(4.dp.toPx(), 16.dp.toPx()), CornerRadius(2.dp.toPx()))
        }
    }

    private fun brighten(c: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(c.toArgb(), hsv)
        hsv[1] = hsv[1].coerceIn(0.35f, 0.85f)
        hsv[2] = hsv[2].coerceIn(0.82f, 1f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }

    private fun lerpColor(a: Color, b: Color, f: Float) = Color(
        red = a.red + (b.red - a.red) * f, green = a.green + (b.green - a.green) * f, blue = a.blue + (b.blue - a.blue) * f, alpha = 1f,
    )

}

private class OverlayOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val ssrc = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = ssrc.savedStateRegistry
    fun start() {
        ssrc.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }
    fun stop() { registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY) }
}
