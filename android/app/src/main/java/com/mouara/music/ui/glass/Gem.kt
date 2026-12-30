package com.mouara.music.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle

/*
 * Icons as gems (5.0): a small cushion of dark glass, light in the colours of the cover inside it, and the sign on top.
 */

/** The colours of the light, worked out once for everything on the screen. */
val LocalLight = compositionLocalOf { LightColors(Color(0xFFFF7A40), Color(0xFFBFE0FF), Color(0xFF5A1020)) }

/** How the phone is tilted; the bright edges of the glass turn with it. */
val LocalTiltLight = staticCompositionLocalOf<State<Offset>> { mutableStateOf(Offset.Zero) }

/** One of a family of neighbouring colours between main and bright light. The same [seed] always gives the same one. */
fun LightColors.shade(seed: Int): Color {
    val i = (seed * 0x9E3779B1.toInt() ushr 8) % 7
    val hsv = FloatArray(3); android.graphics.Color.colorToHSV(lerp(a, b, (i % 4) * 0.16f).toArgb(), hsv)
    hsv[0] = (hsv[0] + (i - 3) * 9f + 360f) % 360f
    if (a.let { maxOf(it.red, it.green, it.blue) - minOf(it.red, it.green, it.blue) } > 0.15f) hsv[1] = hsv[1].coerceIn(0.5f, 0.95f)
    hsv[2] = 1f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

@Composable
fun Gem(icon: Int, modifier: Modifier = Modifier, seed: Int = icon, size: Dp = 38.dp, color: Color = Color.Unspecified, contentDescription: String? = null) {
    val light = if (color.isSpecified) color else LocalLight.current.shade(seed)
    val shape = RoundedRectangle(size * 0.36f)
    Box(
        modifier.size(size).pane(shape, tint = Color(0xFF0A0B10).copy(alpha = 0.72f), strength = 1.5f).drawBehind {
            val w = this.size.width; val h = this.size.height
            drawRect(Brush.radialGradient(0f to light.copy(alpha = 0.95f), 0.5f to light.copy(alpha = 0.42f), 1f to light.copy(alpha = 0f), center = Offset(w * 0.70f, h * 0.98f), radius = w * 0.98f))
            drawRect(Brush.radialGradient(listOf(light.copy(alpha = 0.34f), light.copy(alpha = 0f)), Offset(w * 0.1f, h * 0.05f), w * 0.7f))
            // The window it stands at, as a small bright bow.
            drawOval(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0f)), 0f, h * 0.42f), Offset(w * 0.12f, h * 0.05f), Size(w * 0.76f, h * 0.36f))
        },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), contentDescription, tint = Color.White, modifier = Modifier.size(size * 0.52f)) }
}

/** Paints whatever is drawn with a gradient instead of its own colour. */
fun Modifier.gradient(brush: () -> Brush): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(brush(), blendMode = BlendMode.SrcIn) }
