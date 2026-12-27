package com.mouara.music.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.ui.components.AppIconArt
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private const val TOTAL_MS = 2700
/** Moment (0..1 of the timeline) the drop touches the surface. */
private const val IMPACT = 0.27f
/** Where the drop lands, as a fraction of the screen height. */
private const val SURFACE_Y = 0.44f

private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun easeOut(x: Float) = 1f - (1f - x).pow(3)
private fun easeIn(x: Float) = x * x

/** Small damped wobble 1 → overshoot → settle, for the icon rising out of the water. */
private fun wobble(x: Float): Float = if (x <= 0f) 0f else 1f - exp(-6f * x) * cos(11f * x)

private class Bead(val angle: Float, val speed: Float, val size: Float)

/**
 * "A drop of water into the music" — Mouara's opening (about 2.7 s, tap to skip).
 * A glass drop falls and lands on a calm surface; the ripples it makes wobble like sound, a few beads of water
 * jump up, a waveform spreads from the impact, and the Mouara drop icon rises out of the water with the name.
 * Colours follow the app theme (background, accent), so it feels like part of the app in light and dark mode.
 */
@Composable
fun MouaraSplash(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val c = M.c
    val accent = c.accent
    val t = remember { Animatable(0f) }
    val beads = remember {
        val r = Random(11)
        List(9) { Bead(angle = (-PI / 2 + (r.nextFloat() - 0.5f) * 1.9f).toFloat(), speed = 0.6f + r.nextFloat() * 0.6f, size = 2.2f + r.nextFloat() * 3.2f) }
    }
    LaunchedEffect(Unit) {
        if (Prefs.introSound.value) launch { IntroSound.play(ctx, impactDelayMs = if (com.mouara.music.core.Fx.introLength.value == "short") 160L else (IMPACT * TOTAL_MS).toLong()) }
        if (com.mouara.music.core.Fx.introLength.value == "short") { t.snapTo(IMPACT - 0.09f); t.animateTo(0.80f, tween((TOTAL_MS * 0.45f).toInt(), easing = LinearEasing)) }
        else t.animateTo(1f, tween(TOTAL_MS, easing = LinearEasing))
        onDone()
    }
    Box(
        Modifier.fillMaxSize().background(c.bg).clickable(interactionSource = null, indication = null) { onDone() },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val p = t.value
            val cy = size.height * SURFACE_Y
            val unit = size.minDimension
            // Soft accent light pooling under the surface after the impact.
            val glow = easeOut(seg(p, IMPACT, IMPACT + 0.3f))
            drawCircle(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.22f * glow), Color.Transparent), Offset(center.x, cy), unit * 0.75f),
                unit * 0.75f, Offset(center.x, cy),
            )
            drawWave(p, cy, accent)
            drawRipples(p, cy, accent)
            drawBeads(p, cy, beads, accent)
            drawDrop(p, cy, accent)
        }
        // Icon rising out of the water, then the name.
        val rise = seg(t.value, IMPACT + 0.16f, IMPACT + 0.55f)
        val word = seg(t.value, IMPACT + 0.34f, IMPACT + 0.58f)
        SplashIconAndName(rise, word, c.text, c.text2)
    }
}

@Composable
private fun SplashIconAndName(rise: Float, word: Float, text: Color, text2: Color) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val iconSize = 104.dp
        val top = maxHeight * SURFACE_Y - iconSize / 2
        Column(
            Modifier.offset(y = top).align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val s = 0.55f + 0.45f * wobble(rise)
            AppIconArt(
                Modifier.graphicsLayer {
                    alpha = easeOut(seg(rise, 0f, 0.35f))
                    scaleX = s; scaleY = s
                    translationY = (1f - easeOut(rise)) * 36.dp.toPx()
                },
                size = iconSize,
            )
            Spacer(Modifier.height(22.dp))
            Text(
                "Mouara",
                style = M.t.largeTitle.copy(letterSpacing = (0.4f + 1.4f * word).sp),
                color = text,
                modifier = Modifier.graphicsLayer { alpha = word; translationY = (1f - word) * 16.dp.toPx() },
            )
            Text(
                tr("Setitis air, ke dalam muzik", "A drop of water, into the music"),
                style = M.t.footnote, color = text2,
                modifier = Modifier.graphicsLayer { alpha = word * 0.9f; translationY = (1f - word) * 10.dp.toPx() },
            )
        }
    }
}

/** The falling glass drop: a teardrop that stretches with speed and squashes flat on impact. */
private fun DrawScope.drawDrop(p: Float, cy: Float, accent: Color) {
    val r = size.minDimension * 0.045f
    val fall = seg(p, 0.02f, IMPACT)
    val squash = seg(p, IMPACT, IMPACT + 0.05f)
    if (fall <= 0f || squash >= 1f) return
    val y = -r * 3f + (cy - r + r * 3f) * easeIn(fall)
    val speed = fall // proportional to falling speed under gravity
    val sx = (1f - 0.18f * speed) * (1f + 1.6f * squash)
    val sy = (1f + 0.45f * speed) * (1f - 0.85f * squash)
    val alpha = 1f - squash
    val path = Path().apply {
        // Teardrop: round bottom, pointed top.
        moveTo(0f, -r * 1.9f)
        cubicTo(r * 0.35f, -r * 1.2f, r, -r * 0.55f, r, 0f)
        cubicTo(r, r * 0.6f, r * 0.55f, r, 0f, r)
        cubicTo(-r * 0.55f, r, -r, r * 0.6f, -r, 0f)
        cubicTo(-r, -r * 0.55f, -r * 0.35f, -r * 1.2f, 0f, -r * 1.9f)
        close()
    }
    withTransform({
        translate(center.x, y)
        scale(sx, sy, Offset.Zero)
    }) {
        drawPath(path, Brush.radialGradient(
            listOf(lerp(accent, Color.White, 0.55f).copy(alpha = alpha), accent.copy(alpha = alpha), lerp(accent, Color.Black, 0.25f).copy(alpha = alpha)),
            center = Offset(-r * 0.3f, -r * 0.2f), radius = r * 1.6f,
        ))
        drawPath(path, Color.White.copy(alpha = 0.55f * alpha), style = Stroke(width = r * 0.08f))
        drawCircle(Color.White.copy(alpha = 0.85f * alpha), r * 0.22f, Offset(-r * 0.38f, -r * 0.3f))
    }
}

/** Rings spreading on the surface, seen at an angle; their edge wobbles like a sound wave. */
private fun DrawScope.drawRipples(p: Float, cy: Float, accent: Color) {
    val maxR = size.width * 0.62f
    for (i in 0 until 4) {
        val local = seg(p, IMPACT + i * 0.07f, IMPACT + i * 0.07f + 0.62f)
        if (local <= 0f || local >= 1f) continue
        val radius = maxR * easeOut(local)
        val a = (1f - local).pow(1.4f) * (if (i == 0) 0.9f else 0.6f)
        val amp = radius * 0.045f * (1f - local)
        val path = Path()
        val n = 96
        for (k in 0..n) {
            val th = (k.toFloat() / n) * 2f * PI.toFloat()
            val rr = radius + amp * sin(th * 7f + p * 40f + i)
            val x = center.x + cos(th) * rr
            val y = cy + sin(th) * rr * 0.3f
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, accent.copy(alpha = a), style = Stroke(width = (3.2f - i * 0.5f).dp.toPx() * (1f - local * 0.6f)))
    }
}

/** Beads of water thrown up by the impact, falling back with gravity. */
private fun DrawScope.drawBeads(p: Float, cy: Float, beads: List<Bead>, accent: Color) {
    val local = seg(p, IMPACT + 0.01f, IMPACT + 0.3f)
    if (local <= 0f || local >= 1f) return
    val unit = size.minDimension
    beads.forEach { b ->
        val v = unit * 0.32f * b.speed
        val tt = local
        val x = center.x + cos(b.angle) * v * tt
        val y = cy + sin(b.angle) * v * tt + unit * 0.55f * tt * tt
        if (y > cy + 2f && tt > 0.2f) return@forEach
        val a = 1f - easeIn(local)
        drawCircle(lerp(accent, Color.White, 0.4f).copy(alpha = a), b.size.dp.toPx() * (1f - 0.4f * local), Offset(x, y))
    }
}

/** A waveform spreading sideways from the impact: the water turning into music. */
private fun DrawScope.drawWave(p: Float, cy: Float, accent: Color) {
    val local = seg(p, IMPACT + 0.06f, 0.98f)
    if (local <= 0f) return
    val spread = easeOut(seg(local, 0f, 0.6f))
    val fade = 1f - seg(local, 0.7f, 1f)
    val half = size.width * 0.5f * spread
    val amp = size.minDimension * 0.05f
    val path = Path()
    val steps = 120
    for (k in 0..steps) {
        val u = k.toFloat() / steps * 2f - 1f            // -1..1 across the visible width
        val x = center.x + u * half
        val env = exp(-(u * u) * 2.2f) * (1f - local * 0.5f)
        val y = cy + amp * env * (sin(u * 18f - p * 38f) * 0.7f + sin(u * 31f + p * 22f) * 0.3f)
        if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    val edge = 0f
    drawPath(
        path,
        Brush.horizontalGradient(
            listOf(accent.copy(alpha = edge), accent.copy(alpha = 0.85f * fade), lerp(accent, Color.White, 0.3f).copy(alpha = 0.85f * fade), accent.copy(alpha = edge)),
            startX = center.x - half, endX = center.x + max(half, 1f),
        ),
        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
    )
}

/**
 * The opening sound, synthesized at runtime (no audio file): a water "plip" as the drop lands, then a soft
 * bell-like chord that rings out under the ripples. Only when the ringer is in normal mode.
 */
object IntroSound {
    private const val RATE = 44100

    suspend fun play(ctx: Context, impactDelayMs: Long) = withContext(Dispatchers.Default) {
        runCatching {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return@runCatching
            val pcm = synth()
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            track.write(pcm, 0, pcm.size)
            delay((impactDelayMs - 60).coerceAtLeast(0)) // ~60 ms output latency
            track.play()
            delay(2400)
            track.release()
        }
    }

    private fun synth(): ShortArray {
        val n = (RATE * 2.2).toInt()
        val out = FloatArray(n)
        // Water "plip": a short sine whose pitch sweeps up quickly, like a drop meeting water.
        run {
            var phase = 0.0
            for (i in 0 until (RATE * 0.16).toInt()) {
                val tt = i.toFloat() / RATE
                val f = 520f + 1250f * (1f - exp(-tt * 55f))
                phase += 2 * PI * f / RATE
                val env = (1f - exp(-tt * 900f)) * exp(-tt * 34f)
                out[i] += 0.9f * env * sin(phase).toFloat()
            }
        }
        // Second, smaller bubble a moment later.
        run {
            val start = (RATE * 0.11).toInt()
            var phase = 0.0
            for (i in start until start + (RATE * 0.1).toInt()) {
                val tt = (i - start).toFloat() / RATE
                val f = 900f + 900f * (1f - exp(-tt * 70f))
                phase += 2 * PI * f / RATE
                out[i] += 0.35f * (1f - exp(-tt * 900f)) * exp(-tt * 45f) * sin(phase).toFloat()
            }
        }
        // Soft bell chord (pentatonic, so it sounds calm), each note slightly later, ringing out.
        val notes = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f)
        notes.forEachIndexed { k, f ->
            val start = (RATE * (0.05 + k * 0.07)).toInt()
            for (i in start until n) {
                val tt = (i - start).toFloat() / RATE
                val env = (1f - exp(-tt * 300f)) * exp(-tt * 2.1f)
                if (env < 1e-4f && tt > 0.1f) break
                val s = sin(2 * PI * f * tt) + 0.25 * sin(2 * PI * f * 2.01 * tt) * exp(-tt * 4.0)
                out[i] += 0.16f * env * s.toFloat()
            }
        }
        val peak = out.maxOf { abs(it) }.coerceAtLeast(1e-3f)
        val g = 0.6f / peak
        return ShortArray(n) { (out[it] * g * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort() }
    }
}
