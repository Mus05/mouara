package com.mouara.music.ui.glass

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.alive.DayPart
import com.mouara.music.ui.alive.LocalDrift
import com.mouara.music.ui.alive.dayPart
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * The light behind everything (5.0): slow bands of light in the colours of the cover, on black. Glass needs something to
 * bend, and this is it. It is drawn small and scaled up, at most twenty times a second, and stands still while a page moves.
 *
 * The shader cannot be compiled on the PC. If a phone refuses it, or has no shaders (before Android 13), the same light is
 * worked out by the processor once per song, as a small picture that stands still. The app never depends on the shader.
 */

/** Main, bright and deep colour of the light. */
@Immutable
data class LightColors(val a: Color, val b: Color, val c: Color)

object Light {
    internal class Ripple(val x: Float, val y: Float, val at: Long)
    internal var ripple by mutableStateOf<Ripple?>(null)
    internal var refused by mutableStateOf(false)

    /** A ring runs through the light from here (0..1 of the window). */
    fun ring(x: Float, y: Float) { if (Fx.moves) ripple = Ripple(x, y, android.os.SystemClock.uptimeMillis()) }

    /** The colours of a cover, made fit to be light: one that carries, one nearly white, one deep. */
    fun of(palette: List<Int>, accent: Int): LightColors {
        val hsv = (palette + accent).distinct().map { c -> FloatArray(3).also { android.graphics.Color.colorToHSV(c, it) } }
        fun make(h: Float, s: Float, v: Float) = Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))))
        val main = hsv.maxByOrNull { it[1] * (0.35f + it[2]) } ?: return LightColors(Color(0xFFFF7A40), Color(0xFFBFE0FF), Color(0xFF5A1020))
        if (main[1] < 0.14f) return LightColors(Color(0xFFB9C0CE), Color(0xFFF4F6FA), Color(0xFF2A2F3B)) // a cover without colour
        val other = hsv.filter { turn(it[0], main[0]) > 28f && it[1] > 0.18f }.maxByOrNull { it[1] * turn(it[0], main[0]).coerceAtMost(120f) }
        val a = make(main[0], main[1].coerceIn(0.55f, 0.92f), 1f)
        return LightColors(a, lerp(if (other != null) make(other[0], 0.55f, 1f) else a, Color.White, 0.42f), make((other ?: main)[0], 0.82f, 0.36f).let { if (other == null) it else lerp(it, make(main[0], 0.85f, 0.34f), 0.45f) })
    }

    private fun turn(a: Float, b: Float): Float { val d = abs(a - b) % 360f; return min(d, 360f - d) }
}

/** The light in the colours of what is playing. [player] = the way it falls behind the open player: from above, into black. */
@Composable
fun LightField(modifier: Modifier = Modifier, player: Boolean = false, lyrics: () -> Float = { 0f }) {
    val amount = Fx.lightAmount.now() / 100f
    val black = M.c.bg
    if (amount <= 0f) { Box(modifier.background(black)); return }
    val palette by NowPlaying.palette.collectAsState()
    val accent by NowPlaying.accent.collectAsState()
    val byHour = Fx.on(Fx.skyTime)
    val goal = remember(palette, accent, byHour) {
        val l = Light.of(palette, accent)
        if (!byHour) l else l.copy(c = lerp(l.c, when (dayPart()) { DayPart.Morning -> Color(0xFF6B4310); DayPart.Noon -> Color(0xFF0D3F5E); DayPart.Evening -> Color(0xFF64220F); DayPart.Night -> Color(0xFF141C52) }, 0.35f))
    }
    val shader = remember { if (Build.VERSION.SDK_INT >= 33) LightShader.make() else null }
    if (shader == null || Build.VERSION.SDK_INT < 33 || Light.refused) { StillLight(modifier, goal, player, amount); return }
    val a = animateColorAsState(goal.a, tween(1300), label = "light-a")
    val b = animateColorAsState(goal.b, tween(1300), label = "light-b")
    val c = animateColorAsState(goal.c, tween(1300), label = "light-c")
    val tilt = LocalTiltLight.current; val dust = if (Fx.on(Fx.dust)) 1f else 0f
    val time = lightTime(Prefs.animatedBackground.now() && Fx.moves())
    Canvas(modifier.background(black).small()) {
        // A phone may take the shader and still fail at drawing it. Then the light is drawn without it from now on.
        runCatching { shader.draw(this, time.value, if (player) 1f else 0f, lyrics(), amount, a.value, b.value, c.value, tilt.value, dust) }.onFailure { Light.refused = true }
    }
}

/** Seconds of the slow clock in steps of a twentieth; every step while a ring is running. */
@Composable
private fun lightTime(moving: Boolean): State<Float> {
    val clock = LocalDrift.current
    if (moving) DisposableEffect(clock) { clock.users++; onDispose { clock.users-- } }
    return remember(clock, moving) {
        derivedStateOf {
            if (!moving) 4f
            else { val r = Light.ripple; val live = r != null && android.os.SystemClock.uptimeMillis() - r.at < 3200; (if (live) clock.ms else clock.ms / 50 * 50) % 3_600_000L / 1000f + 4f }
        }
    }
}

/** Drawn at a quarter of its size and scaled up: light has no edges, and this is a sixteenth of the work. */
private fun Modifier.small(): Modifier = layout { m, room ->
    val w = room.maxWidth; val h = room.maxHeight
    val sw = (w / SMALL).coerceAtLeast(1); val sh = (h / SMALL).coerceAtLeast(1)
    val p = m.measure(Constraints.fixed(sw, sh))
    layout(w, h) { p.placeWithLayer(0, 0) { scaleX = w / sw.toFloat(); scaleY = h / sh.toFloat(); transformOrigin = TransformOrigin(0f, 0f); compositingStrategy = CompositingStrategy.Offscreen } }
}
private const val SMALL = 4

// ------------------------------------------------------------------------------------------------ without shaders

/** The same light as a small picture, worked out aside; a new song melts into the last one. */
@Composable
private fun StillLight(modifier: Modifier, goal: LightColors, player: Boolean, amount: Float) {
    var now by remember { mutableStateOf<ImageBitmap?>(null) }; var last by remember { mutableStateOf<ImageBitmap?>(null) }
    val mix = remember { Animatable(1f) }
    val still = !Fx.moves()
    LaunchedEffect(goal, player, amount) {
        val next = withContext(Dispatchers.Default) { LightMath.picture(goal, player, amount) }
        last = now; now = next
        if (last != null && !still) { mix.snapTo(0f); mix.animateTo(1f, tween(1100)) } else mix.snapTo(1f)
    }
    Canvas(modifier.background(M.c.bg)) {
        val box = IntSize(size.width.toInt(), size.height.toInt()); val m = mix.value
        if (m < 1f) last?.let { drawImage(it, IntOffset.Zero, IntSize(it.width, it.height), IntOffset.Zero, box, filterQuality = FilterQuality.Low) }
        now?.let { drawImage(it, IntOffset.Zero, IntSize(it.width, it.height), IntOffset.Zero, box, alpha = m, filterQuality = FilterQuality.Low) }
    }
}

/** What the shader does, in Kotlin. Change both together. */
internal object LightMath {
    private const val W = 150; private const val H = 325

    fun picture(l: LightColors, player: Boolean, amount: Float, t: Float = 4f): ImageBitmap {
        val px = IntArray(W * H); val rgb = FloatArray(3)
        for (y in 0 until H) for (x in 0 until W) { at((x + 0.5f) / W, (y + 0.5f) / H, W / H.toFloat(), l, player, amount, t, rgb); px[y * W + x] = argb(rgb) }
        return Bitmap.createBitmap(px, W, H, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    private fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
    private fun argb(c: FloatArray): Int = (0xFF shl 24) or (byte(c[0]) shl 16) or (byte(c[1]) shl 8) or byte(c[2])

    private fun band(px: Float, py: Float, base: Float, k: Float, side: Float, w: Float, t: Float): Float {
        val y = base + 0.17f * sin(px * 1.25f + t * 0.13f + k * 1.9f) + 0.07f * sin(px * 2.9f - t * 0.19f + k)
        val d = (py - y) * side
        return if (d > 0) exp(-d * w * 7f) else exp(d * w)
    }

    private fun add(out: FloatArray, l: LightColors, x: Float, k: Float, turned: Boolean = false) {
        val c = min(x * 1.3f, 1f) * 0.8f; val a = x * x * 1.1f; val b = x.pow(5) * 0.9f; val w = x.pow(12) * 0.6f
        // Thin film: the colours of oil on water, faint, where the light runs out.
        val f = x * (1f - x).pow(3) * 0.85f; fun film(at: Float) = (0.5f + 0.5f * cos(6.2832f * (x * 1.9f + at))) * f
        val r = l.c.red * c + l.a.red * a + l.b.red * b + w + film(0f); val g = l.c.green * c + l.a.green * a + l.b.green * b + w + film(0.33f); val u = l.c.blue * c + l.a.blue * a + l.b.blue * b + w + film(0.67f)
        out[0] += (if (turned) u else r) * k; out[1] += g * k; out[2] += (if (turned) r else u) * k
    }

    fun at(u: Float, v: Float, ratio: Float, l: LightColors, player: Boolean, amount: Float, t: Float, out: FloatArray) {
        val x = (u * 2 - 1) * ratio * 1.55f; val y = 1 - v * 2
        out[0] = 0.006f; out[1] = 0.007f; out[2] = 0.011f
        if (!player) {
            add(out, l, band(x, y, 0.93f, 0f, -1f, 2.1f, t), 0.40f)
            add(out, l, band(x, y, -0.66f, 2f, 1f, 3f, t), 0.42f)
            add(out, l, band(x, y, -0.93f, 4.4f, -1f, 3.6f, t), 0.26f, turned = true)
            add(out, l, band(x, y, 0.02f, 6f, 1f, 4.6f, t), 0.13f)
        } else {
            val e = ((y - (-0.35f + 0.12f * sin(x * 1.6f + t * 0.2f))) / (1.25f - (-0.35f))).coerceIn(0f, 1f); val top = e * e * (3 - 2 * e)
            val m = top.pow(1.45f) * 0.82f; val h = top.pow(5) * 0.2f
            out[0] += (l.c.red + (l.a.red - l.c.red) * 0.62f) * m + l.b.red * h; out[1] += (l.c.green + (l.a.green - l.c.green) * 0.62f) * m + l.b.green * h; out[2] += (l.c.blue + (l.a.blue - l.c.blue) * 0.62f) * m + l.b.blue * h
            add(out, l, band(x, y, -0.80f, 3f, 1f, 3.4f, t), 0.34f)
        }
        for (i in 0..2) { val s = out[i] * amount; out[i] = s / (1f + s * 0.28f) }
    }
}

// ---------------------------------------------------------------------------------------------------- with shaders

@RequiresApi(33)
internal class LightShader private constructor(private val shader: RuntimeShader) {
    private val paint = Paint().asFrameworkPaint()

    fun draw(d: androidx.compose.ui.graphics.drawscope.DrawScope, t: Float, player: Float, lyrics: Float, amount: Float, a: Color, b: Color, c: Color, tilt: Offset, dust: Float) = with(d) {
        val r = Light.ripple; val age = if (r == null) 9f else ((android.os.SystemClock.uptimeMillis() - r.at) / 1000f).coerceIn(0f, 9f)
        val ratio = size.width / size.height * 1.55f
        shader.setFloatUniform("R", size.width, size.height)
        shader.setFloatUniform("T", t); shader.setFloatUniform("P", player); shader.setFloatUniform("L", lyrics.coerceIn(0f, 1f)); shader.setFloatUniform("G", amount)
        shader.setFloatUniform("A", a.red, a.green, a.blue); shader.setFloatUniform("B", b.red, b.green, b.blue); shader.setFloatUniform("C", c.red, c.green, c.blue)
        shader.setFloatUniform("X", ((r?.x ?: 0f) * 2 - 1) * ratio, 1 - (r?.y ?: 0f) * 2, age)
        shader.setFloatUniform("K", tilt.x, tilt.y); shader.setFloatUniform("D", dust)
        paint.shader = shader
        drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
    }

    companion object {
        /** Null when this phone does not take the shader; the light is drawn without it then. */
        fun make(): LightShader? = runCatching { LightShader(RuntimeShader(SOURCE)) }.getOrNull()

        private const val SOURCE = """
uniform float2 R;
uniform float T;
uniform float P;
uniform float L;
uniform float G;
uniform float3 A;
uniform float3 B;
uniform float3 C;
uniform float3 X;
uniform float2 K;
uniform float D;

float grain(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }

float3 ramp(float x) {
    float3 film = (0.5 + 0.5 * cos(6.2832 * (x * 1.9 + float3(0.0, 0.33, 0.67)))) * x * pow(1.0 - x, 3.0) * 0.85;
    return C * min(x * 1.3, 1.0) * 0.8 + A * x * x * 1.1 + B * pow(x, 5.0) * 0.9 + float3(1.0) * pow(x, 12.0) * 0.6 + film;
}

// Specks that drift upwards and twinkle; near ones are larger and softer.
float dust(float2 p, float s, float speed, float seed) {
    // The height counts for more than the width in p; the specks are to be round.
    float2 q = float2(p.x, p.y * 1.55) * s + float2(0.0, -T * speed);
    float2 g = floor(q);
    float2 f = fract(q) - 0.5;
    float r = grain(g + seed);
    float2 o = float2(grain(g + seed + 7.1), grain(g + seed + 13.7)) - 0.5;
    float on = step(0.86, r);
    float d = length(f - o * 0.6);
    return on * exp(-d * d * 90.0) * (0.35 + 0.65 * sin(T * (0.6 + r) + r * 60.0));
}

float band(float2 p, float base, float k, float side, float w) {
    float y = base + 0.17 * sin(p.x * 1.25 + T * 0.13 + k * 1.9) + 0.07 * sin(p.x * 2.9 - T * 0.19 + k);
    float d = (p.y - y) * side;
    return d > 0.0 ? exp(-d * w * 7.0) : exp(d * w);
}

half4 main(float2 at) {
    float2 u = at / R;
    float2 p = float2((u.x * 2.0 - 1.0) * R.x / R.y * 1.55, 1.0 - u.y * 2.0);
    float2 q = p - X.xy;
    float l = length(q);
    float front = l - X.z * 1.7;
    float wave = sin(front * 26.0) * exp(-abs(front) * 7.0) * exp(-X.z * 2.2);
    p += q / max(l, 0.05) * wave * 0.05;
    float2 k = K * 0.09;
    float3 c = float3(0.006, 0.007, 0.011);
    if (P < 0.5) {
        c += ramp(band(p + k, 0.93, 0.0, -1.0, 2.1)) * 0.40;
        c += ramp(band(p + k * 1.7, -0.66, 2.0, 1.0, 3.0)) * 0.42;
        c += ramp(band(p + k * 0.6, -0.93, 4.4, -1.0, 3.6)).bgr * 0.26;
        c += ramp(band(p + k * 2.4, 0.02, 6.0, 1.0, 4.6)) * 0.13;
    } else {
        float top = smoothstep(-0.35 + 0.12 * sin(p.x * 1.6 + T * 0.2), 1.25, p.y);
        c += (mix(C, A, 0.62) * pow(top, 1.45) * 0.82 + B * pow(top, 5.0) * 0.2) * (1.0 - 0.35 * L);
        c += ramp(band(p + k * 1.5, -0.80, 3.0, 1.0, 3.4)) * 0.34;
        c += mix(A, C, 0.4) * 0.16 * L * (0.5 + 0.5 * sin(p.y * 2.0 + p.x + T * 0.3));
    }
    c += B * max(wave, 0.0) * 0.5;
    c += mix(B, float3(1.0), 0.3) * (max(dust(p + k * 3.0, 9.0, 0.10, 1.0), 0.0) * 0.55 + max(dust(p + k * 5.0, 5.0, 0.16, 4.0), 0.0) * 0.38) * D;
    c = c * G;
    c = c / (1.0 + c * 0.28);
    c += (grain(at + fract(T)) - 0.5) * 0.008;
    return half4(half3(clamp(c, 0.0, 1.0)), 1.0);
}
"""
    }
}
