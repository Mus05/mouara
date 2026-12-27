package com.mouara.music.ui.alive

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.tr
import com.mouara.music.ui.glass.GlassIconButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/*
 * Mouara 3.3: small effects used all over the app. Each one is switched in Settings (core/Fx.kt); switched off, the code
 * of 3.2 draws instead.
 */

private fun out(x: Float) = 1f - (1f - x).pow(3)

/** One band of light crosses the element whenever [key] changes. */
fun Modifier.sheen(key: Any?, on: Boolean, strength: Float = 0.34f): Modifier = composed {
    if (!on) return@composed this
    val a = remember { Animatable(1f) }
    val before = remember { arrayOf(key) }
    LaunchedEffect(key) { if (before[0] != key) { before[0] = key; a.snapTo(0f); a.animateTo(1f, tween(1150, 160, FastOutSlowInEasing)) } }
    drawWithContent {
        drawContent()
        val p = a.value
        if (p < 1f) {
            val w = size.width; val x = w * (-0.5f + 2f * p)
            drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = strength), Color.White.copy(alpha = 0f)), Offset(x - w * 0.24f, 0f), Offset(x + w * 0.24f, w * 0.3f)))
        }
    }
}

/** Becoming liked (of the same song, not by changing to another): the heart pops and throws a few drops. */
fun Modifier.heartBurst(liked: Boolean, id: Any?, color: Color): Modifier = composed {
    if (!Fx.on(Fx.heartBurst)) return@composed this
    val a = remember { Animatable(1f) }
    val before = remember { arrayOf(liked, id) }
    LaunchedEffect(liked, id) {
        val born = liked && before[0] == false && before[1] == id
        before[0] = liked; before[1] = id
        if (born) { a.snapTo(0f); a.animateTo(1f, tween(640, easing = LinearEasing)) } else a.snapTo(1f)
    }
    drawWithContent {
        val p = a.value
        if (p >= 1f) { drawContent(); return@drawWithContent }
        burst(center, size.minDimension * 0.5f, p, color)
        val s = 1f + 0.42f * sin(p * PI.toFloat()) * (1f - p) - 0.25f * (1f - out((p * 5f).coerceAtMost(1f)))
        scale(s, s) { this@drawWithContent.drawContent() }
    }
}

/** A ring and nine drops flying outwards, [p] 0..1. */
internal fun DrawScope.burst(at: Offset, r: Float, p: Float, color: Color) {
    val e = out(p)
    drawCircle(color.copy(alpha = 0.55f * (1f - p)), r * (0.5f + 0.9f * e), at, style = Stroke((3.2f * (1f - p) + 0.4f) * density))
    for (i in 0 until 9) {
        val a = (i / 9f) * 2f * PI.toFloat() - PI.toFloat() / 2
        val far = r * (0.6f + (1.05f + 0.35f * (i % 3)) * e)
        drawCircle((if (i % 2 == 0) color else Color.White).copy(alpha = (1f - p)), (2.6f - 0.7f * (i % 3)) * density * (1f - 0.6f * p), at + Offset(cos(a) * far, sin(a) * far + 10f * density * p * p))
    }
}

/** Play and pause that turn into each other. At rest it is the very icon it always was. */
@Composable
fun PlayPauseIcon(playing: Boolean, tint: Color, size: Dp, shift: Float) {
    val label = if (playing) tr("Jeda", "Pause") else tr("Main", "Play")
    val still: @Composable (Boolean) -> Unit = { p ->
        Icon(painterResource(if (p) R.drawable.io_pause else R.drawable.io_play), label, tint = tint, modifier = Modifier.size(size).graphicsLayer { translationX = if (p) 0f else shift })
    }
    if (!Fx.on(Fx.iconMorph)) { still(playing); return }
    val p = animateFloatAsState(if (playing) 1f else 0f, spring(0.74f, 460f, 0.001f), label = "play")
    val at by remember { derivedStateOf { when (p.value) { 0f -> 0; 1f -> 1; else -> 2 } } }
    if (at < 2) still(at == 1)
    else Canvas(Modifier.size(size).graphicsLayer { translationX = shift * (1f - p.value); rotationZ = 0f }) {
        val v = p.value; val k = this.size.width / 512f
        fun m(a: Float, b: Float) = (a + (b - a) * v) * k
        val path = Path().apply {
            // Left half of the triangle to the left bar, right half to the right bar.
            moveTo(m(128f, 160f), m(100.6f, 96f)); lineTo(m(258f, 208f), m(178.3f, 96f)); lineTo(m(258f, 208f), m(333.7f, 416f)); lineTo(m(128f, 160f), m(411.4f, 416f)); close()
            moveTo(m(258f, 304f), m(178.3f, 96f)); lineTo(m(388f, 352f), m(256f, 96f)); lineTo(m(388f, 352f), m(256f, 416f)); lineTo(m(258f, 304f), m(333.7f, 416f)); close()
        }
        drawPath(path, tint)
        drawPath(path, tint, style = Stroke(m(64f, 32f).coerceAtLeast(1f), join = StrokeJoin.Round, cap = StrokeCap.Round))
    }
}

/** What belongs to [state] slides up into place when it changes. */
@Composable
fun <T> SlideIn(state: T, on: Boolean, modifier: Modifier = Modifier, contentKey: (T) -> Any? = { it }, content: @Composable (T) -> Unit) {
    if (!on) { content(state); return }
    AnimatedContent(
        state, modifier, contentKey = contentKey, label = "slide",
        transitionSpec = {
            (slideInVertically(spring(0.82f, 320f)) { it / 2 } + fadeIn(tween(260, 60))) togetherWith (slideOutVertically(tween(220)) { -it / 2 } + fadeOut(tween(160))) using SizeTransform(clip = false)
        },
    ) { content(it) }
}

/** A clock whose changed digits roll. [still]: write it plainly (while the finger moves the time). */
@Composable
fun RollTime(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, end: Boolean = false, still: Boolean = false) {
    if (still || !Fx.on(Fx.rollTime)) { Text(text, style = style, color = color, modifier = modifier, textAlign = if (end) TextAlign.End else TextAlign.Start); return }
    Row(modifier.clearAndSetSemantics { contentDescription = text }, horizontalArrangement = if (end) Arrangement.End else Arrangement.Start) {
        text.forEachIndexed { i, ch ->
            key(text.length - i) {
                AnimatedContent(ch, label = "digit", transitionSpec = {
                    (slideInVertically(tween(280)) { it * 2 / 3 } + fadeIn(tween(220))) togetherWith (slideOutVertically(tween(280)) { -it * 2 / 3 } + fadeOut(tween(160))) using SizeTransform(clip = false)
                }) { Text(it.toString(), style = style, color = color) }
            }
        }
    }
}

/** Very slow growing and sinking. */
@Composable
fun Modifier.breathing(on: Boolean, by: Float = 0.016f): Modifier {
    if (!on) return this
    val p = drifting(0f, 1f, 4800, reverse = true)
    return graphicsLayer { val s = 1f + by * p.value; scaleX = s; scaleY = s }
}

/** Light behind a button, moving with the low notes. */
fun Modifier.bassGlow(on: Boolean, color: Color, beat: () -> Float): Modifier = if (!on) this else drawWithContent {
    val b = beat().coerceIn(0f, 1f); val r = size.minDimension * (0.62f + 0.34f * b)
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.10f + 0.30f * b), color.copy(alpha = 0f)), center, r), r)
    drawContent()
}

/** Specks of light rising slowly through the player. */
@Composable
fun LightMotes(color: Color, modifier: Modifier = Modifier, beat: () -> Float = { 0f }) {
    val ph = loop(0f, 1f, 46_000, rest = 0.3f)
    val dots = remember { val r = Random(9); List(34) { floatArrayOf(r.nextFloat(), r.nextFloat(), 0.8f + 2.2f * r.nextFloat(), (1 + r.nextInt(3)).toFloat(), r.nextFloat()) } }
    Canvas(modifier) {
        val b = beat()
        dots.forEach { d ->
            val f = (ph.value * d[3] + d[1]) % 1f
            val y = size.height * (1.04f - 1.1f * f); val x = size.width * d[0] + sin((f * 5f + d[4]) * 2f * PI.toFloat()) * 12.dp.toPx()
            val a = sin(f * PI.toFloat()) * (0.20f + 0.35f * d[4]) * (0.75f + 0.6f * b); val r = d[2].dp.toPx()
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = (a * 0.7f).coerceIn(0f, 1f)), color.copy(alpha = 0f)), Offset(x, y), r * 4f), r * 4f, Offset(x, y))
            drawCircle(color.copy(alpha = a.coerceIn(0f, 1f)), r * 0.7f, Offset(x, y))
        }
    }
}

/** A tick that is drawn stroke by stroke. */
@Composable
fun CheckMark(tint: Color, size: Dp, modifier: Modifier = Modifier) {
    if (!Fx.on(Fx.drawnCheck)) { Icon(painterResource(R.drawable.ic_check), null, tint = tint, modifier = modifier.size(size)); return }
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(90); a.animateTo(1f, tween(340, easing = FastOutSlowInEasing)) }
    Canvas(modifier.size(size)) {
        val k = this.size.width / 24f; val p = a.value
        if (p <= 0f) return@Canvas
        val path = Path().apply {
            moveTo(4f * k, 12f * k)
            val one = (p / 0.35f).coerceAtMost(1f); lineTo((4f + 5f * one) * k, (12f + 5f * one) * k)
            if (p > 0.35f) { val two = (p - 0.35f) / 0.65f; lineTo((9f + 11f * two) * k, (17f - 11f * two) * k) }
        }
        drawPath(path, tint, style = Stroke(2f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Waiting: Mouara's drops, or the plain circle of 3.2. */
@Composable
fun Spinner(color: Color, size: Dp, stroke: Dp, modifier: Modifier = Modifier) {
    if (Fx.on(Fx.dropsLoader)) DropsLoading(color, modifier, width = size) else CircularProgressIndicator(color = color, strokeWidth = stroke, modifier = modifier.size(size))
}

/** Appears once a list has been scrolled far, and takes it back to the start. */
@Composable
fun ToTop(state: LazyListState, modifier: Modifier = Modifier) {
    if (!Fx.on(Fx.toTop)) return
    val far by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 14 } }
    val scope = rememberCoroutineScope()
    AnimatedVisibility(far, modifier, enter = scaleIn(spring(0.62f, 420f), 0.4f) + fadeIn(), exit = scaleOut(tween(160), 0.6f) + fadeOut(tween(140))) {
        GlassIconButton(R.drawable.ic_arrow_up, { Haptic.tap(); scope.launch { if (state.firstVisibleItemIndex > 40) state.scrollToItem(24); state.animateScrollToItem(0) } }, size = 46.dp, iconSize = 20.dp, contentDescription = tr("Balik ke atas", "Back to top"))
    }
}

// ---------------------------------------------------------------------------------------------- pull to refresh

/** The page is pulled down and a drop of water forms above it; let go when it is full. */
class Pull internal constructor(private val scope: CoroutineScope, private val full: Float, private val refresh: State<(suspend () -> Unit)?>) {
    var y by mutableFloatStateOf(0f); private set
    var busy by mutableStateOf(false); private set
    val part: Float get() = (y / full).coerceIn(0f, 1.4f)
    private var back: Job? = null
    private var told = false

    private fun settle() {
        back?.cancel(); told = false
        back = scope.launch { Animatable(y).animateTo(if (busy) full * 0.72f else 0f, spring(0.7f, 260f)) { y = value } }
    }

    /** The same pull without anything to refresh: only the stretch, which springs back. */
    internal val stretch = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = connection.onPreScroll(available, source)
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
            back?.cancel(); y += available.y * 0.45f / (1f + 1.2f * part)
            return Offset(0f, available.y)
        }
        override suspend fun onPreFling(available: Velocity): Velocity { if (y <= 0f) return Velocity.Zero; settle(); return available }
    }

    internal val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (busy || y <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
            back?.cancel()
            val take = available.y.coerceAtLeast(-y); y += take
            return Offset(0f, take)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (busy || available.y <= 0f || source != NestedScrollSource.UserInput || refresh.value == null) return Offset.Zero
            back?.cancel()
            y += available.y * 0.5f / (1f + 1.6f * part)
            if (!told && part >= 1f) { told = true; Haptic.tap() }
            if (part < 0.9f) told = false
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (y <= 0f || busy) return Velocity.Zero
            if (part >= 1f) refresh.value?.let { work ->
                busy = true
                scope.launch { val at = System.nanoTime(); runCatching { work() }; delay((650 - (System.nanoTime() - at) / 1_000_000).coerceAtLeast(0)); busy = false; settle() }
            }
            settle()
            return available
        }
    }
}

@Composable
fun rememberPull(refresh: (suspend () -> Unit)?): Pull {
    val scope = rememberCoroutineScope()
    val work = rememberUpdatedState(refresh)
    val full = with(androidx.compose.ui.platform.LocalDensity.current) { 84.dp.toPx() }
    return remember { Pull(scope, full, work) }
}

@Composable
fun PullDrop(pull: Pull, color: Color, modifier: Modifier = Modifier) {
    val seen by remember { derivedStateOf { pull.y > 1f } }
    if (!seen) return
    Box(modifier.size(120.dp, 90.dp), contentAlignment = Alignment.TopCenter) {
        if (pull.busy) Box(Modifier.size(120.dp, 60.dp), contentAlignment = Alignment.Center) { DropsLoading(color) }
        else Canvas(Modifier.size(120.dp, 90.dp)) {
            val p = pull.part; val r = (4f + 9f * p.coerceAtMost(1f)).dp.toPx(); val cx = size.width / 2; val cy = pull.y * 0.62f
            // Hangs on a thread that gets thinner, and is round once it is full.
            val neck = r * (0.75f - 0.6f * p.coerceAtMost(1f))
            if (p < 1f) drawPath(Path().apply {
                moveTo(cx - neck, 0f); cubicTo(cx - neck * 0.4f, cy * 0.5f, cx - r, cy - r * 0.9f, cx - r, cy); lineTo(cx + r, cy)
                cubicTo(cx + r, cy - r * 0.9f, cx + neck * 0.4f, cy * 0.5f, cx + neck, 0f); close()
            }, color.copy(alpha = (p * 1.4f).coerceAtMost(1f)))
            drawCircle(color.copy(alpha = (p * 1.4f).coerceAtMost(1f)), r, Offset(cx, cy))
            drawCircle(Color.White.copy(alpha = 0.55f * p.coerceAtMost(1f)), r * 0.26f, Offset(cx - r * 0.35f, cy - r * 0.35f))
            if (p >= 1f) drawArc(color, 0f, 360f * ((p - 1f) / 0.4f).coerceIn(0f, 1f), false, Offset(cx - r * 1.6f, cy - r * 1.6f), Size(r * 3.2f, r * 3.2f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round), alpha = 0.5f)
        }
    }
}
