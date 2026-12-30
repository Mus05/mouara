package com.mouara.music.ui

import androidx.compose.foundation.layout.padding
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


private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun easeOut(x: Float) = 1f - (1f - x).pow(3)

/**
 * Mouara's opening (about 3 s, tap to skip): the drop of the icon as thick glass, filling with water in the colours of the
 * last song. When it is full it grows, and the app is seen through it. What is drawn: ui/DropArt.kt.
 */
@Composable
fun MouaraSplash(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val short = com.mouara.music.core.Fx.introLength.value == "short"
    val t = remember { Animatable(if (short) 0.9f else 0f) }
    val light = remember { com.mouara.music.ui.glass.Light.of(com.mouara.music.playback.NowPlaying.palette.value, com.mouara.music.playback.NowPlaying.accent.value) }
    val shader = remember { if (android.os.Build.VERSION.SDK_INT >= 33) DropShader.make() else null }
    LaunchedEffect(Unit) {
        if (Prefs.introSound.value) launch { IntroSound.play(ctx, impactDelayMs = if (short) 120L else 420L) }
        t.animateTo(END, tween(((END - t.value) * 1000 / (if (short) 1.5f else 1f)).toInt(), easing = LinearEasing))
        onDone()
    }
    Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { onDone() }) {
        Canvas(Modifier.fillMaxSize()) {
            val now = t.value; val x = seg(now, OPENS, END)
            val zoom = 0.96f + 0.12f * easeOut(seg(now, 0f, 0.8f)) + 7f * x.pow(2.6f)
            val open = seg(x, 0.25f, 1f).let { it * it * (3 - 2 * it) }
            val drawn = shader != null && android.os.Build.VERSION.SDK_INT >= 33 && runCatching { shader.draw(this, now, zoom, open, light) }.isSuccess
            if (!drawn) { drawRect(Color.Black.copy(alpha = 1f - open)); drawGlassDrop(now, zoom, 1f - open, light) }
        }
        val word = easeOut(seg(t.value, 0.9f, 1.7f)) * (1f - seg(t.value, OPENS, OPENS + 0.22f))
        Text(
            "Mouara", style = M.t.title1.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = Color.White,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp).graphicsLayer { alpha = word; translationY = (1f - word) * 14.dp.toPx() },
        )
    }
}
private const val OPENS = 2.3f
private const val END = 3.05f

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
