package com.mouara.music.ui.player

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.playback.HdLink
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.VideoMode
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import kotlinx.coroutines.delay

/** The small picture from Mouara's own player. Only one is shown at a time: the newest wins. */
@Composable
private fun VideoSurface(modifier: Modifier = Modifier) {
    if (androidx.compose.ui.platform.LocalInspectionMode.current) { // drawings on the PC have no decoder
        Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF1F6F8B), Color(0xFF99A8B2), Color(0xFFE6D5B8)))))
        return
    }
    AndroidView(factory = { ctx -> TextureView(ctx).also { VideoMode.show(it) } }, onRelease = { VideoMode.hide(it) }, modifier = modifier)
}

/** The video: 360p at once, and the sharp picture on top of it as soon as that one moves. */
@Composable
fun VideoPicture(modifier: Modifier = Modifier) {
    val sharp by HdLink.shown.collectAsState()
    Box(modifier) {
        VideoSurface(Modifier.fillMaxSize())
        val web = HdWeb.current
        if (sharp && web != null) AndroidView(
            factory = { ctx -> FrameLayout(ctx).also { f -> (web.view.parent as? ViewGroup)?.removeView(web.view); f.addView(web.view) } },
            onRelease = { f -> f.removeAllViews() },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** "1080p" and the like, with a way to change it. */
@Composable
private fun QualityBubble(fg: Color = Color.White) {
    val stage by HdLink.stage.collectAsState()
    val h by HdLink.height.collectAsState()
    val text = when { stage == HdLink.Stage.On -> if (h > 0) "${h}p" else "HD"; stage == HdLink.Stage.Warming -> "360p → HD"; else -> "360p" }
    Bubble(text, fg) { videoQualitySheet() }
}

fun videoQualityName(k: String) = when (k) {
    "hd" -> tr("Sentiasa HD", "Always HD"); "sd" -> tr("360p sahaja", "360p only"); else -> tr("Automatik", "Automatic")
}

fun videoQualityDetail(k: String) = when (k) {
    "hd" -> tr("Sampai 1080p, juga pada data mudah alih (~1.5 GB sejam)", "Up to 1080p, on mobile data too (~1.5 GB an hour)")
    "sd" -> tr("Jimat data (~150 MB sejam), equalizer berfungsi", "Saves data (~150 MB an hour), the equalizer works")
    else -> tr("HD sampai 1080p pada Wi-Fi, 360p pada data mudah alih", "HD up to 1080p on Wi-Fi, 360p on mobile data")
}

fun videoQualitySheet() = Overlay.sheet { dismiss ->
    val cur by Prefs.videoQuality.flow.collectAsState()
    SheetTitle(tr("Kualiti video", "Video quality"), tr("HD dilukis dan dibunyikan oleh pemain rasmi YouTube di dalam Mouara, jadi kesan bunyi Mouara tak terpakai semasa HD.", "HD is drawn and played by YouTube's official player inside Mouara, so Mouara's sound effects do not apply to it."))
    listOf("auto", "hd", "sd").forEach { k ->
        Choice(videoQualityName(k), videoQualityDetail(k), k == cur) { Prefs.videoQuality.value = k; VideoMode.qualityChanged(); dismiss() }
    }
    Spacer(Modifier.height(8.dp))
}

/** Song | Video, like a light switch at the top of the player. */
@Composable
fun SongVideoSwitch(s: Song, fg: Color, modifier: Modifier = Modifier) {
    if (s.isLocal) return
    val on by VideoMode.wanted.collectAsState()
    val state by VideoMode.state.collectAsState()
    val x by animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 420f), label = "sv")
    val half = 74.dp
    Box(modifier.height(36.dp).width(half * 2 + 6.dp).clip(Capsule()).background(fg.copy(alpha = 0.16f)).pressable({ VideoMode.toggle() }).padding(3.dp)) {
        Box(Modifier.graphicsLayer { translationX = x * half.toPx() }.width(half).height(30.dp).clip(Capsule()).background(fg.copy(alpha = 0.92f)))
        Row {
            val inv = if (fg == Color.White) Color(0xFF121214) else Color.White
            listOf(tr("Lagu", "Song") to R.drawable.io_musical_note, "Video" to R.drawable.ic_clapperboard).forEachIndexed { i, (label, icon) ->
                val sel = (i == 1) == on
                val tint = if (sel) inv else fg.copy(alpha = 0.85f)
                Row(Modifier.width(half).height(30.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    if (i == 1 && state == VideoMode.State.Looking) CircularProgressIndicator(color = tint, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                    else Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(label, style = M.t.footnote.copy(fontWeight = FontWeight.Bold), color = tint, maxLines = 1)
                }
            }
        }
    }
}

/** What the artwork area says while there is no picture to show. */
@Composable
fun VideoNote(fg: Color, modifier: Modifier = Modifier) {
    val state by VideoMode.state.collectAsState()
    val on by VideoMode.wanted.collectAsState()
    val text = when {
        !on -> null
        state == VideoMode.State.Looking -> tr("Mencari video…", "Looking for the video…")
        state == VideoMode.State.None -> tr("Tiada video untuk lagu ini", "No video for this song")
        else -> null
    }
    AnimatedVisibility(text != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        Text(text.orEmpty(), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = Color.White,
            modifier = Modifier.clip(Capsule()).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 14.dp, vertical = 7.dp))
    }
}

/**
 * The video as a card inside the player, with a glow of the artwork's colour behind it. The buttons sit under the
 * picture, never on it: YouTube's player must stay free to be seen and touched.
 */
@Composable
fun VideoCard(modifier: Modifier = Modifier) {
    val ratio by VideoMode.ratio.collectAsState()
    val ready by VideoMode.ready.collectAsState()
    val full by VideoMode.full.collectAsState()
    val pip by VideoMode.pip.collectAsState()
    val accent by NowPlaying.accent.collectAsState()
    val sharp by HdLink.shown.collectAsState()
    val shown by animateFloatAsState(if (ready) 1f else 0f, tween(450), label = "video")
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val fitW = minOf(maxWidth, (maxHeight - 50.dp).coerceAtLeast(60.dp) * ratio)
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.graphicsLayer { alpha = 0.01f + 0.99f * shown }) { // never quite 0: an undrawn view gets no picture
            Box(
                Modifier.width(fitW).aspectRatio(ratio)
                    .shadow(34.dp, RoundedRectangle(20.dp), ambientColor = Color(accent), spotColor = Color(accent))
                    .clip(RoundedRectangle(if (sharp) 12.dp else 20.dp)).background(Color.Black)
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = { VideoMode.full.value = true }) },
            ) { if (!full && !pip) VideoPicture(Modifier.fillMaxSize()) }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.width(fitW), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                QualityBubble()
                Spacer(Modifier.weight(1f))
                PipBubble()
                Bubble(R.drawable.ic_maximize) { VideoMode.full.value = true }
            }
        }
    }
}

@Composable
private fun Bubble(icon: Int, size: Dp = 38.dp, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(Color.Black.copy(alpha = 0.32f)).pressable(onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(size * 0.46f))
    }
}

@Composable
private fun Bubble(text: String, fg: Color = Color.White, onClick: () -> Unit) {
    Box(Modifier.height(38.dp).clip(Capsule()).background(Color.Black.copy(alpha = 0.32f)).pressable(onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(text, style = M.t.footnote.copy(fontWeight = FontWeight.ExtraBold), color = fg)
    }
}

@Composable
private fun PipBubble() {
    val a = LocalActivity.current
    if (a != null && canPip(a)) Bubble(R.drawable.ic_app_window) { enterPip(a) }
}

fun canPip(a: Activity) = a.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)

fun pipParams(auto: Boolean): android.app.PictureInPictureParams = android.app.PictureInPictureParams.Builder().apply {
    // Android refuses shapes outside 1:2.39 … 2.39:1.
    val r = VideoMode.ratio.value.coerceIn(0.45f, 2.3f)
    setAspectRatio(android.util.Rational((r * 1000).toInt(), 1000))
    if (Build.VERSION.SDK_INT >= 31) { setAutoEnterEnabled(auto); setSeamlessResizeEnabled(true) }
}.build()

fun enterPip(a: Activity): Boolean = runCatching { a.enterPictureInPictureMode(pipParams(false)) }.getOrDefault(false)

/** Fills the floating window. */
@Composable
fun PipScreen() {
    val ratio by VideoMode.ratio.collectAsState()
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) { VideoPicture(Modifier.fit(ratio)) }
}

@Composable
private fun Modifier.fit(ratio: Float): Modifier = this.then(Modifier.aspectRatio(ratio, matchHeightConstraintsFirst = isWide(ratio)))

@Composable
private fun isWide(ratio: Float): Boolean {
    val c = androidx.compose.ui.platform.LocalConfiguration.current
    return c.screenWidthDp.toFloat() / c.screenHeightDp > ratio
}

/** Hides the system bars and turns the phone while something covers the whole screen. */
@Composable
internal fun Immersive(landscape: Boolean?) {
    val a = LocalActivity.current ?: return
    val view = LocalView.current
    DisposableEffect(landscape) {
        val before = a.requestedOrientation
        if (landscape != null) a.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        val bars = WindowCompat.getInsetsController(a.window, view)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        onDispose { a.requestedOrientation = before; bars.show(WindowInsetsCompat.Type.systemBars()); view.keepScreenOn = false }
    }
}

/** Fullscreen video with controls that step aside; double tap a side to jump ten seconds. */
@Composable
fun VideoFullscreenHost() {
    val full by VideoMode.full.collectAsState()
    val pip by VideoMode.pip.collectAsState()
    if (!full || pip) return
    val ratio by VideoMode.ratio.collectAsState()
    val song by NowPlaying.song.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    var controls by remember { mutableStateOf(true) }
    var fill by remember { mutableStateOf(false) }
    var jump by remember { mutableIntStateOf(0) }
    LaunchedEffect(controls, playing) { if (controls && playing) { delay(3500); controls = false } }
    LaunchedEffect(jump) { if (jump != 0) { delay(600); jump = 0 } }
    BackHandler { VideoMode.full.value = false }
    Immersive(landscape = ratio >= 1f)
    val sharp by HdLink.shown.collectAsState()
    if (sharp) { SharpFullscreen(ratio); return }
    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { o ->
                val d = if (o.x > size.width / 2) 10 else -10
                jump = d
                PlayerConn.seek((NowPlaying.position.value + d * 1000).coerceIn(0, NowPlaying.duration.value))
            }) { controls = !controls }
        },
        contentAlignment = Alignment.Center,
    ) {
        VideoPicture(Modifier.fit(ratio).graphicsLayer { val z = if (fill) zoomToFill(size.width, size.height) else 1f; scaleX = z; scaleY = z })
        if (jump != 0) Text(if (jump > 0) "+10 s" else "−10 s", style = M.t.title2.copy(fontWeight = FontWeight.Bold), color = Color.White,
            modifier = Modifier.align(if (jump > 0) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 60.dp))
        if (buffering && !controls) CircularProgressIndicator(color = Color.White)
        AnimatedVisibility(controls, Modifier.fillMaxSize(), enter = fadeIn(tween(160)), exit = fadeOut(tween(260))) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.6f), 0.3f to Color.Transparent, 0.65f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f)))
                .windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 20.dp, vertical = 14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(song?.title.orEmpty(), style = M.t.headline.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song?.artistText.orEmpty(), style = M.t.subhead, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    QualityBubble()
                    PipBubble()
                    Bubble(if (fill) R.drawable.ic_minimize else R.drawable.ic_scan) { fill = !fill }
                    Bubble(R.drawable.ic_x) { VideoMode.full.value = false }
                }
                Controls(Color.White, Modifier.align(Alignment.Center).width(300.dp), showSideButtons = false)
                Scrubber(Color.White, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

/** How much a fitted 16:9 (or other) picture must grow to leave no black borders. */
private fun zoomToFill(w: Float, h: Float): Float {
    val m = App.ctx.resources.displayMetrics
    if (w <= 0f || h <= 0f) return 1f
    return maxOf(m.widthPixels / w, m.heightPixels / h).coerceIn(1f, 1.6f)
}

/**
 * Fullscreen for the sharp picture. Nothing may lie over YouTube's player, so the buttons live in the black bars a
 * long phone has anyway, and the timeline slides in underneath, moving the picture up instead of covering it.
 */
@Composable
private fun SharpFullscreen(ratio: Float) {
    val playing by NowPlaying.playing.collectAsState()
    var line by remember { mutableStateOf(false) }
    val faint = Color.White.copy(alpha = 0.82f)
    Column(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { line = !line } }) {
        Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(56.dp).fillMaxHeight().padding(vertical = 14.dp), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally) {
                SideButton(R.drawable.ic_x, faint) { VideoMode.full.value = false }
                SideButton(R.drawable.io_play_back, faint) { PlayerConn.prev() }
                SideButton(R.drawable.ic_sliders_horizontal, if (line) Color.White else faint) { line = !line }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                val w = minOf(maxWidth, maxHeight * ratio)
                VideoPicture(Modifier.width(w).aspectRatio(ratio))
            }
            Column(Modifier.width(56.dp).fillMaxHeight().padding(vertical = 14.dp), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally) {
                val a = LocalActivity.current
                if (a != null && canPip(a)) SideButton(R.drawable.ic_app_window, faint) { enterPip(a) } else Spacer(Modifier.size(44.dp))
                SideButton(if (playing) R.drawable.io_pause else R.drawable.io_play, Color.White) { PlayerConn.toggle() }
                SideButton(R.drawable.io_play_forward, faint) { PlayerConn.next() }
            }
        }
        AnimatedVisibility(line) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 64.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                QualityBubble()
                Spacer(Modifier.width(14.dp))
                Scrubber(Color.White, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SideButton(icon: Int, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).pressable(onClick), contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(24.dp)) }
}
