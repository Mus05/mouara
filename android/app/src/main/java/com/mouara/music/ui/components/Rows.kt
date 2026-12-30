package com.mouara.music.ui.components

import com.mouara.music.ui.glass.glassEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.tr
import com.mouara.music.playback.Downloads
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Whether touches leave a light behind. Set once by the theme, because every row in every list asks. */
val LocalTouchLight = staticCompositionLocalOf { false }

/** The same for what else every row wants to know (set in MainShell). */
class RowStyle(val motion: Boolean, val swipe: Boolean, val saved: Set<String>)
val LocalRows = staticCompositionLocalOf { RowStyle(false, false, emptySet()) }

@Composable
fun rowStyle(): RowStyle { val m = Fx.on(Fx.listMotion); val s by Fx.swipeNext.flow.collectAsState(); val d by Downloads.done.collectAsState(); return remember(m, s, d) { RowStyle(m, s, d) } }

/** A press, and the light it leaves. The light is made with the first touch, so untouched rows carry nothing. */
internal class Press {
    var down by mutableStateOf(false)
    var at = Offset.Zero
    var light by mutableStateOf<Animatable<Float, *>?>(null)
}

@Composable
internal fun rememberPress(src: InteractionSource): Press {
    val p = remember { Press() }; val shines = LocalTouchLight.current
    LaunchedEffect(src, shines) {
        var n = 0
        src.interactions.collect { i ->
            when (i) {
                is PressInteraction.Press -> {
                    n++; p.down = true
                    if (shines) { p.at = i.pressPosition; val l = p.light ?: Animatable(1f).also { p.light = it }; launch { l.snapTo(0f); l.animateTo(1f, tween(560, easing = LinearOutSlowInEasing)) } }
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> { n = (n - 1).coerceAtLeast(0); if (n == 0) p.down = false }
            }
        }
    }
    return p
}

/** Light spreading from where the finger came down. */
@Composable
internal fun Modifier.touchLight(p: Press): Modifier {
    if (!LocalTouchLight.current) return this
    val col = if (M.c.dark) Color.White else M.c.accent
    return drawWithContent {
        drawContent()
        val t = p.light?.value ?: 1f
        if (t < 1f) { val r = (26f + 86f * t) * density; drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.20f * (1f - t)), col.copy(alpha = 0f)), p.at, r), r, p.at) }
    }
}

/** Rows glide when one before them comes, goes or moves. */
@Composable
fun LazyItemScope.rowMotion(): Modifier = if (LocalRows.current.motion) Modifier.animateItem() else Modifier

/** A name for every place of the list that stays with the song when it moves, also when a song is in it twice. */
fun keysOf(songs: List<Song>, prefix: String = ""): List<String> {
    val n = HashMap<String, Int>()
    return songs.map { s -> val k = n[s.id] ?: 0; n[s.id] = k + 1; "$prefix${s.id}#$k" }
}

/** The letters of [what] inside [text] are bold. */
fun marked(text: String, what: String?): AnnotatedString {
    val q = what?.trim().orEmpty()
    val at = if (q.length < 2) -1 else text.indexOf(q, ignoreCase = true)
    if (at < 0) return AnnotatedString(text)
    return buildAnnotatedString { append(text); addStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold), at, at + q.length); val dim = Color.White.copy(alpha = 0.62f); if (at > 0) addStyle(SpanStyle(color = dim), 0, at); if (at + q.length < text.length) addStyle(SpanStyle(color = dim), at + q.length, text.length) }
}

/** Several songs chosen at once, in whatever list is open. The bar with what to do lies over the page (ui/shell/PickBar.kt). */
object Pick {
    var open by mutableStateOf(false)
        private set
    /** The playlist of Mouara's own the songs are being chosen from, if any. */
    var playlist: String? = null
        private set
    val songs = mutableStateListOf<Song>()

    fun start(first: Song?, playlistId: String? = null) { songs.clear(); first?.let(songs::add); playlist = playlistId; open = true }
    fun toggle(s: Song) { Haptic.tick(); if (!songs.removeAll { it.id == s.id }) songs.add(s) }
    fun has(id: String) = songs.any { it.id == id }
    fun close() { open = false; songs.clear(); playlist = null }
}

@Composable
internal fun PickCircle(on: Boolean) {
    val c = M.c
    Box(Modifier.padding(end = 12.dp).size(22.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(22.dp)) { if (on) drawCircle(c.accent) else drawCircle(c.text3, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.6.dp.toPx())) }
        if (on) com.mouara.music.ui.alive.CheckMark(c.onAccent, 14.dp)
    }
}

/** Swiped to the right a row says "play next" and springs back. */
@Composable
internal fun SwipeNext(song: Song, on: Boolean, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    if (!on) { Box(modifier, content = content); return }
    val scope = rememberCoroutineScope()
    var x by remember(song.id) { mutableFloatStateOf(0f) }
    var told by remember { mutableStateOf(false) }
    val away by remember(song.id) { derivedStateOf { x > 1f } }
    val c = M.c
    fun back() { scope.launch { animate(x, 0f, animationSpec = spring(0.62f, 420f)) { v, _ -> x = v } } }
    Box(
        modifier.pointerInput(song.id) {
            val far = 96.dp.toPx()
            detectHorizontalDragGestures(
                onDragEnd = { if (x > far) { PlayerConn.playNext(song); Overlay.toast(tr("Dimain seterusnya", "Playing next"), R.drawable.ic_list_ordered) }; told = false; back() },
                onDragCancel = { told = false; back() },
            ) { ch, d ->
                if (x > 0f || d > 0f) {
                    ch.consume()
                    x = (x + d * (if (x > far) 0.3f else 0.85f)).coerceAtLeast(0f)
                    if (!told && x > far) { told = true; Haptic.tap() } else if (told && x < far * 0.9f) told = false
                }
            }
        },
    ) {
        if (away) Row(
            Modifier.matchParentSize().drawWithContent { clipRect(right = x) { this@drawWithContent.drawContent() } }.background(c.accent.copy(alpha = 0.14f)).padding(start = 22.dp).graphicsLayer { val p = (x / 96.dp.toPx()).coerceIn(0f, 1f); alpha = p; scaleX = 0.7f + 0.3f * p; scaleY = scaleX; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_list_ordered), null, tint = c.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr("Seterusnya", "Next"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.accent)
        }
        Box(Modifier.fillMaxWidth().graphicsLayer { translationX = x }, content = content)
    }
}

/** Small sign that a song is on the phone, or how far its download has come. */
@Composable
internal fun DownloadSign(id: String) {
    val part = Downloads.running[id]
    val done = LocalRows.current.saved
    val c = M.c
    if (part != null) Canvas(Modifier.padding(end = 5.dp).size(13.dp)) {
        val s = 2.dp.toPx(); val at = Offset(s / 2, s / 2); val box = androidx.compose.ui.geometry.Size(size.width - s, size.height - s)
        drawArc(c.text3.copy(alpha = 0.35f), 0f, 360f, false, at, box, style = Stroke(s))
        drawArc(c.accent, -90f, 360f * part.coerceIn(0.03f, 1f), false, at, box, style = Stroke(s, cap = StrokeCap.Round))
    } else if (id in done) Icon(painterResource(R.drawable.ic_download), tr("Dimuat turun", "Downloaded"), tint = c.accent, modifier = Modifier.padding(end = 4.dp).size(13.dp))
}

/** Dots under a pager; the current one is long. */
@Composable
fun PageDots(count: Int, at: () -> Float, modifier: Modifier = Modifier) {
    if (count < 2) return
    val on = M.c.accent; val off = M.c.text3.copy(alpha = 0.35f)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Canvas(Modifier.size((count * 12 + 10).dp, 6.dp)) {
            var x = 0f; val h = size.height
            for (i in 0 until count) {
                val near = (1f - abs(at() - i)).coerceIn(0f, 1f); val w = h + 10.dp.toPx() * near
                drawRoundRect(androidx.compose.ui.graphics.lerp(off, on, near), Offset(x, 0f), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
                x += w + 6.dp.toPx()
            }
        }
    }
}

/** A number that counts up to its value the first time it is seen, and on to a new one. */
@Composable
fun rememberCount(value: Long, key: String): Long {
    if (!Fx.on(Fx.countUp)) return value
    val a = remember(key) { Animatable(Counted.last[key] ?: 0f) }
    LaunchedEffect(value) { a.animateTo(value.toFloat(), tween(1100, easing = LinearOutSlowInEasing)); Counted.last[key] = value.toFloat() }
    return if (a.isRunning || a.value != value.toFloat()) a.value.toLong() else value
}
private object Counted { val last = HashMap<String, Float>() }


/** A filter that is on or off; its colours change softly. */
@Composable
fun SoftChip(text: String, on: Boolean, h: Dp = 15.dp, v: Dp = 8.dp, onClick: () -> Unit) {
    val c = M.c
    val soft = Fx.on(Fx.chipSlide)
    val p = androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, if (soft) spring(0.6f, 420f) else tween(1), label = "chip")
    val shape = com.kyant.shapes.Capsule()
    Box(
        Modifier.graphicsLayer { val s = 1f + 0.05f * p.value; scaleX = s; scaleY = s }.clip(shape)
            .drawWithContent { drawRect(Color.White.copy(alpha = 0.065f + 0.14f * p.value.coerceIn(0f, 1f))); drawContent() }
            .then(if (on) Modifier.glassEdge(shape, 0.9f) else Modifier)
            .pressable(onClick).padding(horizontal = h, vertical = v),
    ) { Text(text, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = if (on) c.text else c.text2) }
}

/** Tells when a finger comes down on this and when it is gone again, without taking anything from it. */
fun Modifier.onFinger(down: (Offset) -> Unit, up: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val e = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
        down(e.position)
        do { val m = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final) } while (m.changes.any { it.pressed && !it.isConsumed })
        up()
    }
}
