package com.mouara.music.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.mouara.music.core.Prefs
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.Spectrum

/** The spectrum with weight: jumps up with the beat, falls back slowly. Read [frame] while drawing. */
class Levels {
    private val v = FloatArray(Spectrum.BARS)
    /** What is drawn: [v] with the chosen sensitivity. */
    val shown = FloatArray(Spectrum.BARS)
    private val raw = FloatArray(Spectrum.BARS)
    internal val tick = mutableIntStateOf(0)
    val frame: Int get() = tick.intValue
    /** 0..1, how hard the low end hits right now. */
    var beat = 0f
        private set

    /** Returns false once everything has settled. */
    internal fun step(playing: Boolean): Boolean {
        Spectrum.read(raw, playing)
        var most = 0f
        for (i in v.indices) { v[i] += (raw[i] - v[i]) * (if (raw[i] > v[i]) 0.55f else 0.13f); if (v[i] > most) most = v[i] }
        val low = (v[0] + v[1] + v[2] + v[3] + v[4]) / 5f
        val sense = com.mouara.music.core.Fx.visSense.value / 100f
        if (sense != 1f) for (i in v.indices) shown[i] = (v[i] * sense).coerceIn(0f, 1f) else v.copyInto(shown)
        beat += (low * sense.coerceAtMost(1.5f) - beat) * 0.35f
        tick.intValue++
        return playing || most > 0.004f
    }
}

@Composable
fun rememberLevels(on: Boolean = true, slow: Boolean = false): Levels {
    val l = remember { Levels() }
    val playing by NowPlaying.playing.collectAsState()
    val run = on && com.mouara.music.core.Fx.moves()
    DisposableEffect(run) {
        if (run) Spectrum.watching++
        onDispose { if (run) Spectrum.watching-- }
    }
    // [slow]: with the clock of the page's other decorations, so a small glow does not ask for every frame of its own.
    val clock = com.mouara.music.ui.alive.Drift.page
    DisposableEffect(run && slow && playing) {
        val on = run && slow && playing; val step = { l.step(true); Unit }
        if (on) { clock.users++; clock.steps += step }
        onDispose { if (on) { clock.users--; clock.steps -= step } }
    }
    LaunchedEffect(run, playing, slow) {
        if (!run) return@LaunchedEffect
        if (!slow || !playing) { var go = true; while (go) withFrameNanos { go = l.step(playing) } } // stopped: only until it has sunk
    }
    return l
}

/**
 * The visualiser chosen in the player menu. Draws nothing when it is off.
 * [ring]: where the ring goes, which needs more room than the others; null draws no ring here.
 */
@Composable
fun Visualizer(color: Color, modifier: Modifier = Modifier, ring: Modifier? = modifier) {
    val kind by Prefs.visualizer.flow.collectAsState()
    if (kind == "off" || (kind == "ring" && ring == null)) return
    val l = LocalLevels.current ?: rememberLevels()
    val own by com.mouara.music.core.Fx.visColor.flow.collectAsState(); val accent by NowPlaying.accent.collectAsState()
    val tone = if (own == "song") androidx.compose.ui.graphics.lerp(Color(accent), Color.White, 0.25f).copy(alpha = color.alpha) else color
    Canvas(if (kind == "ring") ring!! else modifier) {
        l.frame
        when (kind) { "wave" -> wave(l.shown, tone); "ring" -> ring(l.shown, l.beat, tone); "dots" -> dots(l.shown, tone); "mirror" -> mirror(l.shown, tone); else -> bars(l.shown, tone) }
    }
}

val visualiserKinds = listOf("off", "bars", "wave", "ring", "dots", "mirror")
fun visualiserName(k: String) = when (k) {
    "off" -> com.mouara.music.core.tr("Mati", "Off"); "wave" -> com.mouara.music.core.tr("Gelombang", "Wave"); "ring" -> com.mouara.music.core.tr("Cincin", "Ring")
    "dots" -> com.mouara.music.core.tr("Titik cahaya", "Dots of light"); "mirror" -> com.mouara.music.core.tr("Cermin", "Mirror"); else -> com.mouara.music.core.tr("Bar", "Bars")
}

/** Rays around a circle, low notes at the bottom, the same on both sides. */
fun DrawScope.ring(v: FloatArray, beat: Float, color: Color, r0: Float = size.minDimension * 0.24f, reach: Float = size.minDimension * 0.26f) {
    val n = v.size; val r = r0 * (1f + 0.10f * beat)
    drawCircle(color.copy(alpha = color.alpha * 0.35f), r, style = Stroke(1.2.dp.toPx()))
    for (i in 0 until n * 2) {
        val k = if (i < n) i else 2 * n - 1 - i
        val a = Math.PI / 2 + (i + 0.5) / (2 * n) * 2 * Math.PI
        val far = r + 2.dp.toPx() + reach * v[k]; val c = kotlin.math.cos(a).toFloat(); val s = kotlin.math.sin(a).toFloat()
        drawLine(color.copy(alpha = color.alpha * (0.35f + 0.65f * v[k])), center + Offset(c * (r + 2.dp.toPx()), s * (r + 2.dp.toPx())), center + Offset(c * far, s * far), 2.2.dp.toPx(), StrokeCap.Round)
    }
}

/** Points of light that jump with their note. */
fun DrawScope.dots(v: FloatArray, color: Color) {
    val n = v.size; val count = n * 2; val step = size.width / count
    for (i in 0 until count) {
        val k = if (i < n) n - 1 - i else i - n
        val x = i * step + step / 2; val y = size.height - step * 0.5f - (size.height - step) * v[k]; val r = step * (0.20f + 0.20f * v[k])
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = color.alpha * 0.5f * v[k]), Color.Transparent), Offset(x, y), r * 3.4f), r * 3.4f, Offset(x, y))
        drawCircle(color.copy(alpha = color.alpha * (0.45f + 0.55f * v[k])), r, Offset(x, y))
    }
}

/** Bars with their reflection in the water underneath. */
fun DrawScope.mirror(v: FloatArray, color: Color) {
    val n = v.size; val count = n * 2; val step = size.width / count; val w = (step * 0.52f).coerceAtLeast(1f); val line = size.height * 0.64f
    for (i in 0 until count) {
        val k = if (i < n) n - 1 - i else i - n
        val fade = 1f - 0.6f * k / n; val h = (w + (line - w) * v[k]).coerceIn(w, line); val x = i * step + (step - w) / 2
        drawRoundRect(color.copy(alpha = color.alpha * (0.4f + 0.6f * v[k]) * fade), Offset(x, line - h), Size(w, h), CornerRadius(w / 2))
        val d = (h * 0.5f).coerceAtMost(size.height - line - 2f)
        if (d > 0f) drawRoundRect(color.copy(alpha = color.alpha * 0.22f * fade), Offset(x, line + 2.dp.toPx()), Size(w, d), CornerRadius(w / 2))
    }
}

/** Rounded bars, low notes in the middle and mirrored to both sides. */
fun DrawScope.bars(v: FloatArray, color: Color) {
    val n = v.size
    val count = n * 2
    val step = size.width / count
    val w = (step * 0.52f).coerceAtLeast(1f)
    for (i in 0 until count) {
        val k = if (i < n) n - 1 - i else i - n
        val h = (w + (size.height - w) * v[k]).coerceIn(w, size.height)
        val fade = 1f - 0.72f * k / n
        drawRoundRect(color.copy(alpha = color.alpha * (0.35f + 0.65f * v[k]) * fade), Offset(i * step + (step - w) / 2, size.height - h), Size(w, h), CornerRadius(w / 2))
    }
}

/** One flowing line with light under it. */
fun DrawScope.wave(v: FloatArray, color: Color) {
    val n = v.size
    val p = Path()
    val count = n * 2
    fun y(i: Int): Float { val k = if (i < n) n - 1 - i else i - n; return size.height * (1f - 0.92f * v[k.coerceIn(0, n - 1)]) - 1.dp.toPx() }
    val step = size.width / (count - 1)
    p.moveTo(0f, y(0))
    for (i in 1 until count) { val x0 = (i - 1) * step; val x1 = i * step; p.cubicTo(x0 + step / 2, y(i - 1), x0 + step / 2, y(i), x1, y(i)) }
    val under = Path().apply { addPath(p); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
    drawPath(under, Brush.verticalGradient(listOf(color.copy(alpha = color.alpha * 0.42f), Color.Transparent)))
    drawPath(p, color, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
}
