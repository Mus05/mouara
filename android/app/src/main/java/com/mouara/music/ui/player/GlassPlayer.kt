package com.mouara.music.ui.player

import androidx.compose.ui.draw.drawWithCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.alive.TapFx
import com.mouara.music.ui.alive.loop
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.glass.GlassLevel
import com.mouara.music.ui.glass.LocalBackdrop
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.glass.glassLevel
import com.mouara.music.ui.glass.pane
import com.mouara.music.ui.glass.rim
import com.mouara.music.ui.glass.rimBrush
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/*
 * The glass disc (5.0). The playing cover lies in the middle of a disc of clear glass; the songs before and after it wait
 * at its edge, bent by the glass. Turning the disc changes the song. The covers lie in the recorded layer behind the
 * glass (NowPlayingScreen), the disc itself in front.
 */

/** How far the player is open: 0 = the small one in the bar, 1 = the whole screen. Everything that moves reads this. */
object PlayerOpen {
    val p = Animatable(0f)
    /** Where the small cover is, in the window. */
    val from: Offset get() = TapFx.target

    /** Part of the way as 0..1. */
    fun part(a: Float, b: Float): Float = ((p.value - a) / (b - a)).coerceIn(0f, 1f)

    suspend fun go(open: Boolean) = p.animateTo(if (open) 1f else 0f, if (Fx.moves) spring(if (open) 0.8f else 1f, if (open) 210f else 320f, 0.0008f) else tween(120))
}

@Stable
class DiscStage(private val scope: CoroutineScope) {
    /** The place in the queue that lies in the middle; between whole numbers while the disc turns. */
    var at by mutableFloatStateOf(0f)
        private set
    /** Middle and width of the disc in the window. */
    var center by mutableStateOf(Offset.Unspecified)
    var width by mutableFloatStateOf(0f)
    /** Middle of the small cover in the header of lyrics and queue. */
    var header by mutableStateOf(Offset.Unspecified)
    private var speed = 0f
    private var turning: Job? = null
    private var held = false
    private var goal = 0

    internal fun arrive(index: Int) {
        goal = index
        if (held) return
        if (abs(index - at) > 1.7f) at = index - sign(index - at) * (if (Fx.moves) 1f else 0f)
        settle(index.toFloat())
    }

    private fun settle(to: Float) {
        turning?.cancel()
        if (!Fx.moves) { at = to; return }
        turning = scope.launch { animate(at, to, speed, spring(0.74f, 130f, 0.0008f)) { v, s -> at = v; speed = s } }
    }

    suspend fun listen(input: PointerInputScope) = with(input) {
        var told = false; var start = 0f; var moved = 0f
        detectHorizontalDragGestures(
            onDragStart = { turning?.cancel(); held = true; told = false; start = goal.toFloat(); moved = 0f; speed = 0f },
            onDragCancel = { held = false; settle(goal.toFloat()) },
            onDragEnd = {
                held = false
                val far = moved / (width * 0.75f).coerceAtLeast(1f)
                if (abs(far) > 0.3f) {
                    val dir = -sign(far).toInt()
                    settle(start + dir)
                    if (dir > 0) PlayerConn.next() else PlayerConn.prev()
                    // At the end of the queue, or when the same song starts over, the disc turns back.
                    scope.launch { delay(650); if (!held && abs(at - goal) > 0.02f) settle(goal.toFloat()) }
                } else settle(start)
            },
        ) { ch, d ->
            ch.consume(); moved += d
            val far = moved / (width * 0.75f).coerceAtLeast(1f)
            at = start - far.coerceIn(-1.15f, 1.15f)
            if (!told && abs(far) > 0.3f) { told = true; Haptic.tick() } else if (told && abs(far) < 0.3f) told = false
        }
    }
}

@Composable
fun rememberDiscStage(): DiscStage {
    val scope = rememberCoroutineScope(); val stage = remember { DiscStage(scope) }
    val index by PlayerConn.index.collectAsState()
    LaunchedEffect(index) { stage.arrive(index) }
    return stage
}

private fun ease(t: Float): Float { val x = t.coerceIn(0f, 1f); return x * x * (3 - 2 * x) }

/** The covers, drawn into the layer the glass bends. [lyrics] 0..1 moves the playing one up into the header. */
@Composable
fun DiscCovers(stage: DiscStage, song: Song, shown: () -> Float, lyrics: () -> Float) {
    val queue by PlayerConn.queue.collectAsState(); val index by PlayerConn.index.collectAsState()
    val middle by remember(stage) { derivedStateOf { stage.at.roundToInt() } }
    val playing by NowPlaying.playing.collectAsState()
    val turn = if (playing) loop(0f, 360f, 26_000, rest = 0f) else remember { mutableFloatStateOf(0f) }
    // Where it stood when the music stopped, so the cover does not jump upright.
    val stood = remember { floatArrayOf(0f) }
    val d = LocalDensity.current
    // Without a queue (just restored) the song itself is all there is.
    val list = queue.ifEmpty { listOf(song) }
    // Opened straight into lyrics or the queue the disc has not been laid out yet; only the header knows its place.
    val straight = stage.width <= 0f || !stage.center.isSpecified
    if (straight && !stage.header.isSpecified) return
    val whole = if (straight) with(d) { 300.dp.toPx() } else stage.width
    val size = with(d) { whole.toDp() } * 0.62f
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown() }) {
        for (i in (middle - 2)..(middle + 2)) {
            val s = if (i == index) song else list.getOrNull(i) ?: continue
            key(i) {
                Box(
                    Modifier.size(size).zIndex(if (i == middle) 1f else 0f).graphicsLayer {
                        val w = whole; val c0 = w * 0.62f; val mids = if (straight) stage.header else stage.center
                        val off = i - stage.at; val a = abs(off); val near = a.coerceAtMost(1f); val out = (a - 1f).coerceAtLeast(0f)
                        val open = PlayerOpen.p.value; val e = ease(open); val l = lyrics()
                        if (a >= 2f) { alpha = 0f; return@graphicsLayer }
                        val t = ease(near); val dir = if (off < 0) -1f else 1f
                        // At rest the last song waits at the upper left, the next one at the lower right; they come in on a curve.
                        val angle = ((if (off < 0) -152f else 32f) - (1f - near) * dir * 46f + out * dir * 64f) * PI.toFloat() / 180f
                        val r = (w * 0.5f * t + out * w * 0.1f) * lerp(0.3f, 1f, e)
                        val z = if (a <= 1f) lerp(c0, w * 0.275f, t) else lerp(w * 0.275f, w * 0.12f, out)
                        var x = mids.x + cos(angle) * r; var y = mids.y + sin(angle) * r; var s1 = z
                        val mid = 1f - near
                        val from = PlayerOpen.from
                        if (from.isSpecified) { x = lerp(x, from.x, mid * (1f - open)); y = lerp(y, from.y, mid * (1f - open)); s1 = lerp(s1, 40.dp.toPx(), mid * (1f - open)) }
                        val h = stage.header
                        if (h.isSpecified) { x = lerp(x, h.x, l * mid); y = lerp(y, h.y, l * mid); s1 = lerp(s1, 56.dp.toPx(), l * mid) }
                        translationX = x - c0 / 2f; translationY = y - c0 / 2f
                        scaleX = (s1 / c0).coerceAtLeast(0.01f); scaleY = scaleX
                        alpha = (1f - out * 1.4f).coerceIn(0f, 1f) * (if (mid > 0.5f) 1f else ((open * 1.4f - 0.3f).coerceIn(0f, 1f) * (1f - l * 2f).coerceIn(0f, 1f)))
                        shape = CircleShape; clip = true
                    },
                ) {
                    Box(Modifier.fillMaxSize().graphicsLayer { if (playing) stood[0] = turn.value; rotationZ = stood[0]; transformOrigin = TransformOrigin.Center }) {
                        Artwork(s.thumbnail, Modifier.fillMaxSize(), CircleShape, hdSize = 544)
                        if (i == index) Enhanced(song)
                    }
                }
            }
        }
    }
}

/** The sharper picture of the playing song, once it is there. */
@Composable
private fun Enhanced(song: Song) {
    val art by NowPlaying.art.collectAsState(); val now by NowPlaying.song.collectAsState()
    val b = art ?: return
    if (now?.id != song.id) return
    val fade = remember(b) { Animatable(0f) }
    LaunchedEffect(b) { fade.animateTo(1f, tween(420)) }
    Image(remember(b) { b.asImageBitmap() }, null, Modifier.fillMaxSize().clip(CircleShape).graphicsLayer { alpha = fade.value }, contentScale = ContentScale.Crop)
}

/**
 * The disc: clear in the middle, bending light at its rim. Over the ring lie two bows of rainbow like on a CD; they turn with
 * the disc and with the phone. The time of the song runs round the cover, and the disc glows with the bass.
 */
@Composable
fun GlassDisc(diameter: Dp, stage: DiscStage, modifier: Modifier = Modifier) {
    val level = glassLevel(); val backdrop = LocalBackdrop.current; val amount = Fx.glassAmount.now() / 100f
    val light = com.mouara.music.ui.glass.LocalLight.current; val tilt = com.mouara.music.ui.glass.LocalTiltLight.current
    val rainbow = Fx.on(Fx.prism); val levels = LocalLevels.current; val playing by NowPlaying.playing.collectAsState()
    val pos = NowPlaying.position.collectAsState(); val dur = NowPlaying.duration.collectAsState()
    val slow = if (rainbow && playing) loop(0f, 360f, 48_000, rest = 0f) else remember { mutableFloatStateOf(20f) }
    val turn = remember { android.graphics.Matrix() }; val oval = remember { androidx.compose.ui.graphics.Path() }
    val glow = Modifier.drawBehind {
        val beat = levels?.let { it.frame; it.beat } ?: 0f; val r = size.minDimension * (0.60f + 0.05f * beat)
        drawCircle(Brush.radialGradient(0f to light.a.copy(alpha = 0f), 0.70f to light.a.copy(alpha = 0f), 0.80f to light.a.copy(alpha = if (playing) 0.22f + 0.34f * beat else 0.10f), 1f to light.a.copy(alpha = 0f), center = center, radius = r), r)
    }
    val ring = Modifier.drawWithCache {
        val r = size.minDimension / 2f; val c = Offset(size.width / 2f, size.height / 2f)
        // Nothing over the cover; from its edge outwards the glass gets a little milkier.
        val milk = Brush.radialGradient(0f to Color.Transparent, 0.612f to Color.Transparent, 0.63f to Color.White.copy(alpha = 0.045f), 0.97f to Color.White.copy(alpha = 0.13f), 1f to Color.White.copy(alpha = 0.10f), radius = r)
        val sweep = android.graphics.SweepGradient(c.x, c.y, prismColors, prismStops)
        val prism = object : androidx.compose.ui.graphics.ShaderBrush() { override fun createShader(size: androidx.compose.ui.geometry.Size) = sweep }
        val time = Brush.linearGradient(listOf(light.b, Color.White, light.a), Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r))
        oval.reset(); oval.addOval(androidx.compose.ui.geometry.Rect(Offset.Zero, size)); val edge = androidx.compose.ui.graphics.Outline.Generic(oval)
        val wide = r * 0.335f; val mid = r * 0.815f; val at = r * 0.665f; val line = 2.6.dp.toPx()
        onDrawBehind {
            drawCircle(milk)
            if (rainbow) {
                turn.setRotate(slow.value + stage.at * 70f + tilt.value.x * 100f - tilt.value.y * 60f, c.x, c.y); sweep.setLocalMatrix(turn)
                drawCircle(prism, mid, style = androidx.compose.ui.graphics.drawscope.Stroke(wide), blendMode = androidx.compose.ui.graphics.BlendMode.Plus)
                // Grooves, as fine as breath.
                for (k in 0..4) drawCircle(Color.White.copy(alpha = 0.035f), r * (0.72f + k * 0.055f), style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
            }
            val d = dur.value
            if (d > 0) {
                val part = (pos.value.toFloat() / d).coerceIn(0f, 1f); val box = Offset(c.x - at, c.y - at); val whole = androidx.compose.ui.geometry.Size(at * 2, at * 2)
                drawCircle(Color.White.copy(alpha = 0.10f), at, style = androidx.compose.ui.graphics.drawscope.Stroke(line * 0.6f))
                drawArc(time, -90f, 360f * part, false, box, whole, style = androidx.compose.ui.graphics.drawscope.Stroke(line, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                val a = (360f * part - 90f) * PI.toFloat() / 180f; val head = Offset(c.x + cos(a) * at, c.y + sin(a) * at)
                drawCircle(Brush.radialGradient(listOf(light.a.copy(alpha = 0.9f), light.a.copy(alpha = 0f)), head, 11.dp.toPx()), 11.dp.toPx(), head); drawCircle(Color.White, 3.6.dp.toPx(), head)
            }
            rim(edge, rimBrush(size, 1f, tilt.value), 0.8.dp)
        }
    }
    Box(
        modifier.size(diameter).then(glow).then(
            if (level != GlassLevel.Full) ring
            else Modifier.drawBackdrop(
                backdrop = backdrop, shape = { CircleShape },
                effects = { lens(44.dp.toPx() * amount.coerceIn(0.3f, 1.5f), 32.dp.toPx() * amount.coerceIn(0.3f, 1.5f), depthEffect = true, chromaticAberration = true) },
                highlight = { Highlight.Default.copy(alpha = 0.5f) }, shadow = { Shadow(radius = 34.dp, color = Color.Black.copy(alpha = 0.45f)) },
            ).then(ring),
        ),
    )
}
private fun prism(vararg c: Long) = c.map { it.toInt() }.toIntArray()
private val prismColors = prism(0x00FFFFFF, 0x30FF6F91, 0x44FFC36F, 0x40F4FF9A, 0x4467FFC8, 0x4864B8FF, 0x38B48CFF, 0x00FFFFFF, 0x00FFFFFF, 0x22FF9AC4, 0x32FFE39A, 0x3084FFD9, 0x3490B4FF, 0x00FFFFFF, 0x00FFFFFF)
private val prismStops = floatArrayOf(0f, 0.045f, 0.075f, 0.105f, 0.14f, 0.175f, 0.21f, 0.26f, 0.50f, 0.55f, 0.59f, 0.63f, 0.68f, 0.74f, 1f)

// ------------------------------------------------------------------------------------------------ volume of glass

/** A thick capsule with a brighter one in it: drag anywhere, tap the loudspeaker for silence (reference: volume slider). */
@Composable
fun GlassVolume(vol: Int, max: Int, fg: Color, modifier: Modifier = Modifier, onMute: () -> Unit, onSet: (Int) -> Unit) {
    val part by animateFloatAsState(vol.toFloat() / max, spring(0.9f, 900f), label = "volume")
    var width by remember { mutableFloatStateOf(1f) }
    val h = 54.dp
    val edge = with(LocalDensity.current) { h.toPx() } / 2f
    fun at(x: Float): Int = ((x - edge) / (width - edge * 2).coerceAtLeast(1f) * max).roundToInt().coerceIn(0, max)
    Box(
        modifier.height(h).onSizeChanged { width = it.width.toFloat() }
            .glass(Capsule(), tint = Color(0xFF090B11).copy(alpha = 0.22f), blur = 3.dp, lens = 16.dp, lensAmount = 26.dp)
            .pointerInput(max) { detectHorizontalDragGestures { ch, _ -> ch.consume(); onSet(at(ch.position.x)) } }
            .pointerInput(max) { detectTapGestures { o -> if (o.x < 54.dp.toPx()) onMute() else onSet(at(o.x)) } }
            .semantics { contentDescription = tr("Kelantangan", "Volume"); progressBarRangeInfo = ProgressBarRangeInfo(vol.toFloat() / max, 0f..1f); setProgress { v -> onSet((v * max).roundToInt().coerceIn(0, max)); true } },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxHeight().width(with(LocalDensity.current) { lerp(h.toPx(), width.coerceAtLeast(h.toPx()), part).toDp() }).pane(Capsule(), strength = 1.9f))
        Row(Modifier.padding(start = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(if (vol == 0) R.drawable.ic_volume else if (part < 0.5f) R.drawable.ic_volume_1 else R.drawable.ic_volume_2), null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(9.dp))
            Text((vol * 100f / max).roundToInt().toString(), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = fg)
        }
    }
}
