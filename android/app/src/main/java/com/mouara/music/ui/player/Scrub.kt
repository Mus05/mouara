package com.mouara.music.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.formatTime
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.Loop
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.alive.loop
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.glass.glass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/*
 * Mouara 3.3: the time line and the buttons under it.
 */

/** Drawn over the plain time line of 3.2: glow at its end, the repeated part, marked moments, the time under the finger. */
@Composable
internal fun BoxScope.ScrubExtras(frac: Float, dragging: Boolean, dur: Long, fg: Color, thick: Dp, quiet: Boolean = false) {
    // On the plain line of the poster the end glows only under the finger.
    val glow = Fx.timeGlow.now() && Fx.scrubStyle.now() != "wave" && (!quiet || dragging); val bubble = Fx.timeBubble.now()
    val a by Loop.a.collectAsState(); val b by Loop.b.collectAsState()
    val song by NowPlaying.song.collectAsState(); val lib by Library.data.collectAsState()
    val marks = song?.let { lib.marks[it.id] }.orEmpty()
    val pop by animateFloatAsState(if (dragging) 1f else 0f, spring(0.62f, 480f), label = "pop")
    if (glow || a != null || marks.isNotEmpty()) Canvas(Modifier.matchParentSize()) {
        val y = size.height / 2; val x = size.width * frac
        if (dur > 0) {
            a?.let { from -> val x0 = size.width * from / dur; val x1 = size.width * ((b ?: from).toFloat() / dur)
                drawRoundRect(fg.copy(alpha = 0.22f), Offset(x0, y - 9.dp.toPx()), Size((x1 - x0).coerceAtLeast(2.dp.toPx()), 18.dp.toPx()), CornerRadius(4.dp.toPx())) }
            marks.forEach { m -> drawCircle(fg, 2.4.dp.toPx(), Offset(size.width * m / dur, y - thick.toPx() / 2 - 5.dp.toPx())) }
        }
        if (glow) {
            val r = (11f + 9f * pop).dp.toPx()
            drawCircle(Brush.radialGradient(listOf(fg.copy(alpha = 0.55f), fg.copy(alpha = 0f)), Offset(x, y), r), r, Offset(x, y))
            drawCircle(fg, (3.4f + 3.6f * pop).dp.toPx(), Offset(x, y))
        }
    }
    if (bubble && pop > 0.01f && dur > 0) Box(
        Modifier.align(Alignment.CenterStart).offset { IntOffset(0, -34.dp.roundToPx()) }.fillMaxWidth().height(28.dp),
    ) {
        Box(Modifier.fillMaxWidth(frac.coerceIn(0.001f, 1f)), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.offset { IntOffset(26.dp.roundToPx(), 0) }.graphicsLayer { scaleX = pop; scaleY = pop; alpha = pop.coerceIn(0f, 1f); transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) }
                .size(52.dp, 28.dp).clip(Capsule()).background(fg.copy(alpha = 0.92f)), contentAlignment = Alignment.Center) {
                Text(formatTime((frac * dur).toLong()), style = M.t.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp), color = if (fg == Color.White) Color(0xFF121214) else Color.White, maxLines = 1)
            }
        }
    }
}

/** The pattern of a song: always the same for the same song. Decoration, not its real loudness. */
internal fun waveOf(key: String, n: Int): FloatArray { val r = Random(key.hashCode()); var v = 0.5f; return FloatArray(n) { i -> v = (v + (r.nextFloat() - 0.5f) * 0.9f).coerceIn(0.12f, 1f); v * (0.55f + 0.45f * kotlin.math.abs(sin(i * 0.17f + 0.6f))) } }

/** The other two time lines: a string that swings while the music plays, or bars (decoration, a pattern of its own for every song). */
@Composable
internal fun BoxScope.FancyLine(style: String, frac: Float, fg: Color, dragging: Boolean) {
    val playing by NowPlaying.playing.collectAsState(); val song by NowPlaying.song.collectAsState()
    val swing by animateFloatAsState(if (playing && !dragging && Fx.moves()) 1f else 0f, tween(420), label = "swing")
    val ph = loop(0f, (2 * PI).toFloat(), 1500, rest = 0f)
    val bars = remember(song?.id) { waveOf(song?.id ?: "", 64) }; val levels = LocalLevels.current
    Canvas(Modifier.matchParentSize()) {
        val y = size.height / 2; val x = size.width * frac
        if (style == "wavy") {
            val s = 4.dp.toPx(); val amp = 3.6.dp.toPx() * swing; val len = 26.dp.toPx()
            drawLine(fg.copy(alpha = 0.22f), Offset((x + 5.dp.toPx()).coerceAtMost(size.width), y), Offset(size.width, y), s, StrokeCap.Round)
            val p = Path().apply { moveTo(0f, y + amp * sin(-ph.value)); var i = 0f; while (i < x) { i = (i + 3f).coerceAtMost(x); lineTo(i, y + amp * sin(i / len * 2 * PI.toFloat() - ph.value)) } }
            if (x > 0f) drawPath(p, fg.copy(alpha = 0.85f), style = Stroke(s, cap = StrokeCap.Round))
            drawCircle(fg, (if (dragging) 7f else 5f).dp.toPx(), Offset(x, y + amp * sin(x / len * 2 * PI.toFloat() - ph.value)))
        } else {
            val step = size.width / bars.size; val w = step * 0.52f
            bars.forEachIndexed { i, v ->
                val done = ((x - i * step) / step).coerceIn(0f, 1f)
                // Round the place that is playing the bars jump with the bass.
                val near = kotlin.math.exp(-kotlin.math.abs(i - x / step) * 0.32f); val beat = levels?.let { it.frame; it.beat } ?: 0f
                val h = (size.height * v * (1f + (0.06f + (0.26f + 0.5f * beat) * near) * swing * sin(ph.value * 2f + i * 1.9f))).coerceIn(3.dp.toPx(), size.height)
                drawRoundRect(fg.copy(alpha = 0.28f + 0.70f * done), Offset(i * step + (step - w) / 2, y - h / 2), Size(w, h), CornerRadius(w / 2))
            }
        }
    }
}

/** Previous and next: they push the way they point, and held down they run through the song. */
@Composable
internal fun SkipButton(icon: Int, label: String, tint: Color, size: Dp, dir: Int, tight: Boolean, glassBox: Dp? = null, onClick: () -> Unit) {
    val scope = rememberCoroutineScope()
    val push = remember { Animatable(0f) }; val sink = remember { Animatable(1f) }
    var running by remember { mutableStateOf(false) }
    Box(
        (if (glassBox != null) Modifier.size(if (tight) glassBox * 0.88f else glassBox).graphicsLayer { translationX = push.value.dp.toPx() * 0.5f; scaleX = sink.value; scaleY = sink.value }.glass(CircleShape, tint = tint.copy(alpha = 0.04f), blur = 2.dp, lens = 14.dp, lensAmount = 24.dp).clip(CircleShape)
        else Modifier.size(size * (if (tight) 1.16f else 1.5f)).clip(CircleShape))
            .semantics { role = Role.Button; contentDescription = label; onClick { onClick(); true } }
            .pointerInput(dir) {
                detectTapGestures(
                    onPress = {
                        var held = false
                        scope.launch { sink.animateTo(0.92f, spring(1f, 1400f)) }
                        val job = scope.launch {
                            delay(430); held = true; running = true; Haptic.tap()
                            var step = 2_000L
                            while (true) { PlayerConn.seekBy(dir * step); Haptic.tick(); step = (step + 400).coerceAtMost(8_000); delay(280) }
                        }
                        val up = tryAwaitRelease()
                        job.cancel(); running = false
                        scope.launch { sink.animateTo(1f, spring(if (Fx.moves) 0.45f else 1f, 520f)) }
                        if (up && !held) {
                            Haptic.tap()
                            if (Fx.live(Fx.nudge)) scope.launch { push.animateTo(dir * 9f, tween(80)); push.animateTo(0f, spring(0.38f, 420f)) }
                            onClick()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, tint = if (running) tint.copy(alpha = 0.6f) else tint, modifier = Modifier.size(size).graphicsLayer { translationX = push.value.dp.toPx(); scaleX = sink.value; scaleY = sink.value })
    }
}

/** Back or forward by a few seconds. */
@Composable
internal fun JumpButton(dir: Int, tint: Color, onBox: Dp = 36.dp) {
    val secs = Fx.jumpSecs.now(); val scope = rememberCoroutineScope(); val turn = remember { Animatable(0f) }
    Box(
        Modifier.size(onBox).clip(CircleShape).semantics { role = Role.Button; contentDescription = if (dir < 0) tr("Undur $secs saat", "Back $secs seconds") else tr("Maju $secs saat", "Forward $secs seconds"); onClick { PlayerConn.seekBy(dir * secs * 1000L); true } }
            .pointerInput(dir, secs) { detectTapGestures { Haptic.tap(); PlayerConn.seekBy(dir * secs * 1000L); if (Fx.moves) scope.launch { turn.snapTo(dir * 50f); turn.animateTo(0f, spring(0.5f, 300f)) } } },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(if (dir < 0) R.drawable.ic_rotate_ccw else R.drawable.ic_rotate_cw), null, tint = tint.copy(alpha = 0.85f), modifier = Modifier.size(27.dp).graphicsLayer { rotationZ = turn.value })
        Text("$secs", style = M.t.caption2.copy(fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold), color = tint, modifier = Modifier.padding(top = 1.dp))
    }
}

/** The loudspeaker at the left of the volume bar. A tap silences the music and brings it back. */
@Composable
internal fun VolumeIcon(part: Float, fg: Color, muted: Boolean, onClick: () -> Unit) {
    val slash by animateFloatAsState(if (muted) 1f else 0f, spring(0.8f, 400f), label = "mute")
    Box(Modifier.size(18.dp).semantics { role = Role.Button; contentDescription = if (muted) tr("Bunyikan semula", "Unmute") else tr("Bisu", "Mute"); onClick { onClick(); true } }.pointerInput(muted) { detectTapGestures { onClick() } }, contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_volume), null, tint = fg.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
        if (slash > 0.01f) Canvas(Modifier.size(18.dp)) { val a = Offset(size.width * 0.1f, size.height * 0.1f); drawLine(fg, a, a + Offset(size.width * 0.8f, size.height * 0.8f) * slash, 1.8.dp.toPx(), StrokeCap.Round) }
    }
}

/** At the right: more waves the louder it is. */
@Composable
internal fun LoudIcon(part: Float, fg: Color) {
    if (!Fx.on(Fx.iconMorph)) { Icon(painterResource(R.drawable.ic_volume_2), null, tint = fg.copy(alpha = 0.6f), modifier = Modifier.size(20.dp)); return }
    val s by animateFloatAsState(0.9f + 0.22f * part, spring(0.5f, 500f), label = "loud")
    val full by animateFloatAsState(if (part > 0.5f) 1f else 0f, tween(180), label = "waves")
    Box(Modifier.size(20.dp).graphicsLayer { scaleX = s; scaleY = s }) {
        Icon(painterResource(R.drawable.ic_volume_1), null, tint = fg.copy(alpha = 0.6f * (1f - full)), modifier = Modifier.size(20.dp))
        Icon(painterResource(R.drawable.ic_volume_2), null, tint = fg.copy(alpha = 0.6f * full), modifier = Modifier.size(20.dp))
    }
}

internal fun notch(frac: Float) = (frac * 40).roundToInt()
