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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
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

/** A sign in front of a line of a menu or of the settings. Since 6.0 it stands bare, as on the PC; [seed] is kept for those who still name one. */
@Composable
fun Gem(icon: Int, modifier: Modifier = Modifier, @Suppress("UNUSED_PARAMETER") seed: Int = icon, size: Dp = 38.dp, color: Color = Color.Unspecified, contentDescription: String? = null) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) { Icon(painterResource(icon), contentDescription, tint = if (color.isSpecified) color else Color.White, modifier = Modifier.size(size * 0.54f)) }
}

/** Paints whatever is drawn with a gradient instead of its own colour. */
fun Modifier.gradient(brush: () -> Brush): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(brush(), blendMode = BlendMode.SrcIn) }
