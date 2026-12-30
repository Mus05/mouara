package com.mouara.music.ui

import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import com.mouara.music.ui.glass.LightColors
import kotlin.math.exp
import kotlin.math.sin

/*
 * The opening of 5.0: Mouara's drop as a body of thick glass that fills with water in the colours of the last song, then
 * opens like a door onto the app. Drawn by a shader from Android 13 on, by hand before that or when a phone refuses it.
 */

/** Level of the water, -1 (empty) to 1 (full), and how much it still swings. */
private fun levelAt(t: Float): Float { val x = ((t - 0.2f) / 1.75f).coerceIn(0f, 1f); return -1f + 2f * (x * x * (3 - 2 * x)) }

/** By hand: outline, water with a swinging surface, light on the edge. [t] in seconds, [zoom] grows at the end. */
internal fun DrawScope.drawGlassDrop(t: Float, zoom: Float, alpha: Float, l: LightColors) {
    val u = size.minDimension * 0.40f * zoom; val c = Offset(size.width / 2f, size.height / 2f + u * 0.12f)
    val r = u * 0.42f
    val drop = Path().apply {
        moveTo(c.x, c.y - u * 0.78f)
        cubicTo(c.x + r * 0.30f, c.y - u * 0.46f, c.x + r, c.y - r * 0.36f, c.x + r, c.y + r * 0.22f)
        cubicTo(c.x + r, c.y + r * 0.80f, c.x + r * 0.56f, c.y + r * 1.22f, c.x, c.y + r * 1.22f)
        cubicTo(c.x - r * 0.56f, c.y + r * 1.22f, c.x - r, c.y + r * 0.80f, c.x - r, c.y + r * 0.22f)
        cubicTo(c.x - r, c.y - r * 0.36f, c.x - r * 0.30f, c.y - u * 0.46f, c.x, c.y - u * 0.78f); close()
    }
    val top = c.y - u * 0.78f; val bottom = c.y + r * 1.22f
    val lv = levelAt(t); val y0 = bottom + (top - bottom) * (lv + 1f) / 2f
    drawCircle(Brush.radialGradient(listOf(l.a.copy(alpha = 0.22f * alpha * (t / 2f).coerceIn(0f, 1f)), Color.Transparent), c, u * 1.5f), u * 1.5f, c)
    drawPath(drop, Color(0xFF0B0C12).copy(alpha = alpha))
    clipPath(drop) {
        val swing = u * (0.045f * exp(-(t - 1.2f).coerceAtLeast(0f) * 1.7f) + 0.004f)
        val water = Path().apply {
            moveTo(c.x - r * 1.1f, bottom + 4f); var i = 0
            while (i <= 40) { val x = -1.1f + 2.2f * i / 40f; lineTo(c.x + x * r, y0 + swing * sin(x * 4f + t * 7f) + swing * 0.5f * sin(x * 8f - t * 9f)); i++ }
            lineTo(c.x + r * 1.1f, bottom + 4f); close()
        }
        drawPath(water, Brush.verticalGradient(listOf(lerp(l.a, l.b, 0.18f).copy(alpha = alpha), lerp(l.a, l.c, 0.55f).copy(alpha = alpha), l.c.copy(alpha = alpha)), top, bottom))
        // Light that wanders in the water.
        for (k in 0..3) { val a = t * (0.9f + 0.2f * k) + k * 1.7f; val o = Offset(c.x + r * 0.55f * sin(a), y0 + (bottom - y0) * (0.25f + 0.2f * k) + r * 0.12f * sin(a * 1.6f)); drawCircle(Brush.radialGradient(listOf(l.b.copy(alpha = 0.34f * alpha), Color.Transparent), o, r * 0.5f), r * 0.5f, o) }
        // Thick glass: dark towards the edge, light from the upper left and the lower right.
        drawPath(drop, Color.Black.copy(alpha = 0.34f * alpha), style = Stroke(r * 0.34f)); drawPath(drop, Color.Black.copy(alpha = 0.30f * alpha), style = Stroke(r * 0.16f))
        drawPath(drop, Brush.linearGradient(0f to Color.White.copy(alpha = 0.95f * alpha), 0.36f to Color.White.copy(alpha = 0.12f * alpha), 0.66f to Color.White.copy(alpha = 0.06f * alpha), 1f to Color.White.copy(alpha = 0.8f * alpha), start = Offset(c.x - r, c.y - r), end = Offset(c.x + r, bottom)), style = Stroke(r * 0.055f))
        drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.75f * alpha), Color.White.copy(alpha = 0.05f * alpha)), c.y - r * 0.5f, c.y + r * 0.35f), Offset(c.x - r * 0.68f, c.y - r * 0.42f), Size(r * 0.17f, r * 0.74f), CornerRadius(r * 0.09f))
    }
}

@RequiresApi(33)
internal class DropShader private constructor(private val shader: RuntimeShader) {
    private val paint = Paint().asFrameworkPaint()

    fun draw(d: DrawScope, t: Float, zoom: Float, open: Float, l: LightColors) = with(d) {
        shader.setFloatUniform("R", size.width, size.height); shader.setFloatUniform("T", t); shader.setFloatUniform("Z", zoom); shader.setFloatUniform("O", open)
        shader.setFloatUniform("A", l.a.red, l.a.green, l.a.blue); shader.setFloatUniform("B", l.b.red, l.b.green, l.b.blue); shader.setFloatUniform("C", l.c.red, l.c.green, l.c.blue)
        paint.shader = shader
        drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
    }

    companion object {
        fun make(): DropShader? = runCatching { DropShader(RuntimeShader(SOURCE)) }.getOrNull()

        private const val SOURCE = """
uniform float2 R;
uniform float T;
uniform float Z;
uniform float O;
uniform float3 A;
uniform float3 B;
uniform float3 C;

float grain(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7)) + 3.0) * 43758.5453); }

float drop(float2 p) {
    float r1 = 0.40;
    float r2 = 0.012;
    float h = 0.72;
    p.x = abs(p.x);
    p.y += 0.2;
    float b = (r1 - r2) / h;
    float a = sqrt(1.0 - b * b);
    float k = dot(p, float2(-b, a));
    if (k < 0.0) return length(p) - r1;
    if (k > a * h) return length(p - float2(0.0, h)) - r2;
    return dot(p, float2(a, b)) - r1;
}

float body(float2 p) { float d = clamp(-drop(p) / 0.3, 0.0, 1.0); return sqrt(1.0 - (1.0 - d) * (1.0 - d)) * 0.3; }

float caustic(float2 q, float t) {
    float2 p = mod(q, 6.2832) - 250.0;
    float2 i = p;
    float c = 1.0;
    for (int n = 0; n < 4; n++) {
        float k = t * (1.0 - 3.5 / float(n + 1));
        i = p + float2(cos(k - i.x) + sin(k + i.y), sin(k - i.y) + cos(k + i.x));
        c += 1.0 / length(float2(p.x / (sin(i.x + k) / 0.006), p.y / (cos(i.y + k) / 0.006)));
    }
    c = 1.17 - pow(c / 4.0, 1.4);
    return pow(abs(c), 8.0);
}

half4 main(float2 at) {
    float2 p = float2(at.x * 2.0 - R.x, R.y - at.y * 2.0) / min(R.x, R.y * 0.75) / Z;
    p.y -= 0.02;
    float d = drop(p);
    float e = 0.05;
    float3 c = float3(0.0);
    if (d < 0.0) {
        float h0 = body(p);
        float3 m = normalize(float3(h0 - body(p + float2(e, 0.0)), h0 - body(p + float2(0.0, e)), e));
        float fr = 1.0 - m.z;
        float2 q = p - m.xy * fr * 0.34;
        float ls = max(dot(m, normalize(float3(-0.62, 0.66, 0.42))), 0.0);
        float lr = max(dot(m, normalize(float3(0.7, -0.55, 0.45))), 0.0);
        float lv = mix(-0.75, 0.74, smoothstep(0.2, 1.95, T));
        float am = 0.055 * exp(-max(T - 1.3, 0.0) * 1.7) + 0.004;
        float y = lv + am * sin(q.x * 8.0 + T * 7.0) + am * 0.6 * sin(q.x * 15.0 - T * 9.0);
        float w = 1.0 - smoothstep(-0.008, 0.008, q.y - y);
        float dp = clamp((y - q.y) * 1.1, 0.0, 1.0);
        float3 water = mix(A * 0.95 + B * 0.12, C * 0.75, dp) * (0.42 + 0.58 * m.z);
        float k = caustic(q * 3.4 + 3.0, T * 0.55 + 3.0);
        c += w * (water + mix(A, B, 0.75) * clamp(k, 0.0, 1.0) * 1.5 * (1.0 - 0.4 * dp));
        c += (1.0 - w) * float3(0.035, 0.038, 0.05) * (1.0 + fr);
        c += exp(-abs(q.y - y) * 60.0) * (B * 0.75 + 0.25) * step(lv, 0.7);
        float2 cell = p * 30.0 + float2(0.0, -T * 4.0);
        float2 g = floor(cell);
        float2 gf = fract(cell) - 0.5;
        float r = grain(g);
        c += w * step(0.955, r) * exp(-dot(gf, gf) * 46.0) * (0.4 + 0.6 * sin(T * 9.0 + r * 90.0)) * exp(-abs(q.y - y) * 3.0) * 1.5;
        c += pow(ls, 22.0) * float3(1.0, 0.98, 0.95) * 1.3 + pow(ls, 3.0) * fr * 0.4;
        c += pow(lr, 9.0) * mix(B, float3(1.0), 0.35) * 0.8;
        c += float3(0.5, 0.2, 0.1) * fr * fr * smoothstep(0.1, 0.8, m.x) * 0.7 + float3(0.1, 0.3, 0.6) * fr * fr * smoothstep(0.1, 0.8, -m.x) * 0.7;
        c += smoothstep(-0.02, -0.004, d) * 0.3;
        c *= 1.0 - smoothstep(-0.006, 0.0, d);
    } else {
        c += mix(A, B, 0.3) * exp(-d * 4.5) * 0.17 * smoothstep(0.6, 2.0, T);
    }
    float hole = (1.0 - smoothstep(-0.05, 0.0, d)) * O;
    float cover = (1.0 - O) * (1.0 - hole);
    return half4(half3(clamp(c, 0.0, 1.0)) * cover, cover);
}
"""
    }
}

