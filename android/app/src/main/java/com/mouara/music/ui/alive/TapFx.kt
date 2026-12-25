package com.mouara.music.ui.alive

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.shell.Chrome
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import com.mouara.music.yt.hdArt
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Tap a song anywhere and its cover jumps out from under the finger, splashes, and flies into the mini player, which
 * catches it with a wobble. It hangs on [PlayerConn.onStart], so every list, card and button in the app has it.
 */
object TapFx {
    val styles = listOf("random", "drop", "vinyl", "notes", "off")
    fun label(k: String) = when (k) {
        "drop" -> tr("Titisan air", "Water drop"); "vinyl" -> tr("Piring hitam", "Vinyl"); "notes" -> tr("Not muzik", "Notes")
        "off" -> tr("Mati", "Off"); else -> tr("Rawak", "Surprise me")
    }

    internal class Flight(val song: Song, val from: Offset, val style: String, val seed: Int) { val t = Animatable(0f) }

    internal val flights = mutableStateListOf<Flight>()
    private var finger = Offset.Unspecified
    private var fingerAt = 0L

    /** Centre of the mini player's cover, on screen. */
    var target = Offset.Unspecified

    internal fun touched(o: Offset) { finger = o; fingerAt = SystemClock.uptimeMillis() }

    /** Only for a song somebody just touched; not for the next one in the queue, the car or the remote control. */
    internal fun launch(song: Song) {
        val kind = Prefs.tapFx.value
        if (kind == "off" || !motionOn || Nav.playerOpen || com.mouara.music.drive.Drive.open) return
        if (!finger.isSpecified || SystemClock.uptimeMillis() - fingerAt > 2500) return
        val style = if (kind == "random") listOf("drop", "vinyl", "notes").random() else kind
        while (flights.size >= 3) flights.removeAt(0)
        flights += Flight(song, finger, style, Random.nextInt())
    }
}

/** Remembers where the finger is, without taking the touch from anybody. */
fun Modifier.watchFinger(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); e.changes.firstOrNull()?.let { TapFx.touched(it.position) } } }
}

@Composable
fun TapFxHost() {
    DisposableEffect(Unit) { PlayerConn.onStart = TapFx::launch; onDispose { PlayerConn.onStart = null } }
    TapFx.flights.toList().forEach { f -> key(f) { FlightView(f) } }
}

private fun outCubic(x: Float) = 1f - (1f - x).pow(3)
private fun outBack(x: Float): Float { val y = x - 1f; return 1f + 2.4f * y * y * y + 1.4f * y * y }
private fun inOut(x: Float) = if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
private fun part(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
private fun mix(a: Float, b: Float, f: Float) = a + (b - a) * f

@Composable
private fun FlightView(f: TapFx.Flight) {
    val cover = rememberAsyncImagePainter(hdArt(f.song.thumbnail, 226))
    val note = painterResource(R.drawable.io_musical_note); val notes = painterResource(R.drawable.io_musical_notes)
    val accent = M.c.accent
    val dark = M.c.dark
    val scope = rememberCoroutineScope()
    val bits = remember(f) { Random(f.seed).let { r -> List(14) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat()) } } }
    LaunchedEffect(f) {
        f.t.animateTo(0.88f, tween(860, easing = LinearEasing))
        scope.launch { Chrome.kick.snapTo(-0.06f); Chrome.kick.animateTo(0f, spring(dampingRatio = 0.28f, stiffness = 260f)) }
        f.t.animateTo(1f, tween(260, easing = LinearEasing))
        TapFx.flights.remove(f)
    }
    Canvas(Modifier.fillMaxSize()) { flight(f, f.t.value, cover, note, notes, bits, accent, dark) }
}

private fun DrawScope.flight(f: TapFx.Flight, t: Float, cover: Painter, note: Painter, notes: Painter, bits: List<FloatArray>, accent: Color, dark: Boolean) {
    val d = density
    val from = f.from
    val to = TapFx.target.takeIf { it.isSpecified } ?: Offset(46 * d, size.height - 140 * d)
    val light = if (dark) Color.White else accent

    // The splash under the finger.
    val b = part(t, 0f, 0.46f)
    if (b < 1f) {
        for (k in 0..1) {
            val x = part(b, k * 0.18f, 1f)
            if (x > 0f) drawCircle(light.copy(alpha = (1f - x) * 0.55f), mix(8f, 92f + 58f * k, outCubic(x)) * d, from, style = Stroke((4f * (1f - x) + 0.6f) * d))
        }
        drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.34f * (1f - b)), Color.Transparent), from, (30f + 110f * outCubic(b)) * d), (30f + 110f * outCubic(b)) * d, from)
        bits.forEachIndexed { i, r ->
            val a = 2 * PI * (i + r[0] * 0.7) / bits.size
            val far = (46f + 84f * r[1]) * d * outCubic(b)
            val p = from + Offset((cos(a) * far).toFloat(), (sin(a) * far).toFloat() + 46f * d * b * b)
            val tint = if (i % 3 == 0) light else accent
            if (f.style == "notes") {
                val s = (13f + 12f * r[2]) * d
                translate(p.x - s / 2, p.y - s / 2 - 26f * d * b) { rotate((r[3] - 0.5f) * 90f * b, Offset(s / 2, s / 2)) { with(if (i % 2 == 0) note else notes) { draw(Size(s, s), alpha = (1f - b).coerceIn(0f, 1f), colorFilter = ColorFilter.tint(tint)) } } }
            } else drawCircle(tint.copy(alpha = 0.9f * (1f - b)), (1.6f + 4.4f * r[2]) * d * (1f - 0.7f * b), p)
        }
    }

    // The cover: pops up, then flies in an arc.
    val u = inOut(part(t, 0.2f, 0.88f))
    val lift = from + Offset(0f, -34f * d * outCubic(part(t, 0f, 0.2f)))
    val top = Offset((lift.x + to.x) / 2 + (if (lift.x < size.width / 2) 1 else -1) * 70f * d, minOf(lift.y, to.y) - 90f * d)
    fun at(v: Float) = Offset(
        (1 - v) * (1 - v) * lift.x + 2 * (1 - v) * v * top.x + v * v * to.x,
        (1 - v) * (1 - v) * lift.y + 2 * (1 - v) * v * top.y + v * v * to.y,
    )
    if (u > 0f && t < 0.93f) for (j in 1..7) {
        val v = u - j * 0.045f
        if (v > 0f) drawCircle(accent.copy(alpha = 0.5f * (1f - j / 8f)), (9f - j) * d, at(v))
    }
    val gone = part(t, 0.9f, 1f)
    if (gone < 1f) {
        val c = at(u)
        val s = mix(86f, 48f, u) * d * outBack(part(t, 0f, 0.2f)).coerceAtLeast(0f)
        if (s > 1f) {
            val vinyl = f.style == "vinyl"
            val turn = if (vinyl) t * 760f else sin(u * PI).toFloat() * (if (to.x < lift.x) -16f else 16f)
            // A drop stretches in the direction it falls.
            val pull = if (vinyl) 0f else 0.16f * sin(u * PI).toFloat()
            translate(c.x - s / 2, c.y - s / 2) {
                rotate(turn, Offset(s / 2, s / 2)) {
                    scale(1f - pull, 1f + pull, Offset(s / 2, s / 2)) {
                        if (vinyl) {
                            drawCircle(Color(0xFF0E0E12), s * 0.62f, Offset(s / 2, s / 2), alpha = 1f - gone)
                            for (g in 0..3) drawCircle(Color.White.copy(alpha = 0.10f * (1f - gone)), s * (0.42f + g * 0.055f), Offset(s / 2, s / 2), style = Stroke(0.8f * d))
                        }
                        val r = if (vinyl) s * 0.36f else mix(18f * d, s / 2, u)
                        val box = if (vinyl) androidx.compose.ui.geometry.Rect(s * 0.14f, s * 0.14f, s * 0.86f, s * 0.86f) else androidx.compose.ui.geometry.Rect(0f, 0f, s, s)
                        val shape = Path().apply { addRoundRect(RoundRect(box, CornerRadius(r))) }
                        clipPath(shape) {
                            drawRect(Brush.linearGradient(listOf(accent, Color(0xFF5B3BE8)), end = Offset(s, s)), alpha = 1f - gone)
                            translate(box.left, box.top) { with(cover) { if (intrinsicSize.isSpecified) draw(box.size, alpha = 1f - gone) } }
                            drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.38f * (1f - gone)), Color.Transparent), end = Offset(s * 0.6f, s * 0.7f)))
                        }
                    }
                }
            }
        }
    }

    // It lands: a ring runs out of the mini player.
    val l = part(t, 0.86f, 1f)
    if (l > 0f && l < 1f) drawCircle(light.copy(alpha = 0.7f * (1f - l)), mix(22f, 64f, outCubic(l)) * d, to, style = Stroke(2.6f * d * (1f - l) + 0.5f))
}
