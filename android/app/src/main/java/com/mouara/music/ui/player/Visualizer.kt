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
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.mouara.music.core.Prefs
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.Spectrum
import com.mouara.music.yt.get

/** The spectrum with weight: jumps up with the beat, falls back slowly. Read [frame] while drawing. */
class Levels {
    val v = FloatArray(Spectrum.BARS)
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
        beat += (low - beat) * 0.35f
        tick.intValue++
        return playing || most > 0.004f
    }
}

@Composable
fun rememberLevels(on: Boolean = true): Levels {
    val l = remember { Levels() }
    val playing by NowPlaying.playing.collectAsState()
    val motion by Prefs.motion.flow.collectAsState()
    val run = on && motion != "reduced"
    DisposableEffect(run) {
        if (run) Spectrum.watching++
        onDispose { if (run) Spectrum.watching-- }
    }
    LaunchedEffect(run, playing) { if (run) { var go = true; while (go) withFrameNanos { go = l.step(playing) } } }
    return l
}

/** The visualiser chosen in the player menu. Draws nothing when it is off. */
@Composable
fun Visualizer(color: Color, modifier: Modifier = Modifier) {
    val kind by Prefs.visualizer.flow.collectAsState()
    if (kind == "off") return
    val l = rememberLevels()
    Canvas(modifier) {
        l.frame
        if (kind == "wave") wave(l.v, color) else bars(l.v, color)
    }
}

/** Rounded bars, low notes in the middle and mirrored to both sides. In silence nothing is drawn, or small stubs with [rest]. */
fun DrawScope.bars(v: FloatArray, color: Color, rest: Boolean = false) {
    val n = v.size
    val count = n * 2
    val step = size.width / count
    val w = (step * 0.52f).coerceAtLeast(1f)
    for (i in 0 until count) {
        val k = if (i < n) n - 1 - i else i - n
        val h = (w + (size.height - w) * v[k]).coerceIn(w, size.height)
        val fade = 1f - 0.72f * k / n
        if (!rest && v[k] < 0.004f) continue // silence is nothing, not a row of dots
        drawRoundRect(color.copy(alpha = color.alpha * (0.35f + 0.65f * v[k]) * fade * (if (rest) 1f else (v[k] * 25f).coerceAtMost(1f))), Offset(i * step + (step - w) / 2, size.height - h), Size(w, h), CornerRadius(w / 2))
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
