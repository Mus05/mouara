package com.mouara.music.ui.glass

import android.graphics.Matrix
import android.graphics.SweepGradient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mouara.music.core.Fx
import com.mouara.music.core.now
import com.mouara.music.ui.alive.loop

/*
 * Painted glass (5.0): the same light on the edge and the same sheen as the real thing, but nothing behind it is bent or
 * blurred. For cards and tiles in lists, where dozens of real lenses would hold up the scroll.
 */

/** Light on the edge: strong at the top left, again at the bottom right, nearly gone between. */
internal fun rimBrush(size: Size, strength: Float = 1f, tilt: Offset = Offset.Zero): Brush = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.62f * strength), 0.30f to Color.White.copy(alpha = 0.13f * strength),
    0.64f to Color.White.copy(alpha = 0.05f * strength), 1f to Color.White.copy(alpha = 0.42f * strength),
    // Tilted to one side the light runs along the edge to the other.
    start = Offset(size.width * tilt.x * 0.9f, size.height * tilt.y * 0.5f), end = Offset(size.width * (1f - tilt.x * 0.9f), size.height * (1f - tilt.y * 0.5f)),
)

/** Half of the line lies outside and is cut off by the shape, so it is drawn twice as wide. */
internal fun DrawScope.rim(outline: Outline, brush: Brush, width: Dp = 1.1.dp) = drawOutline(outline, brush, style = Stroke(width.toPx() * 2f))

/** A pane of painted glass. [tint] colours it; a press or a choice can make it brighter with [strength]. */
fun Modifier.pane(shape: Shape, tint: Color = Color.Unspecified, strength: Float = 1f): Modifier = clip(shape).drawWithCache {
    val o = shape.createOutline(size, layoutDirection, this)
    val line = rimBrush(size, 0.55f * strength)
    val fill = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.125f * strength), 0.42f to Color.White.copy(alpha = 0.04f * strength), 1f to Color.White.copy(alpha = 0.075f * strength),
        start = Offset(size.width * 0.12f, 0f), end = Offset(size.width * 0.88f, size.height),
    )
    onDrawWithContent {
        if (tint.isSpecified) drawRect(tint)
        drawRect(fill); drawContent(); rim(o, line)
    }
}

/** Only the light on the edge, over whatever lies there (covers, pictures). */
fun Modifier.glassEdge(shape: Shape, strength: Float = 0.7f): Modifier = drawWithCache {
    val o = shape.createOutline(size, layoutDirection, this); val line = rimBrush(size, strength)
    onDrawWithContent { drawContent(); drawOutline(o, line, style = Stroke(1.1.dp.toPx())) }
}

/** The rainbow edge of what is active (search, messages). It turns slowly; with calm motion it stands still. */
@Composable
fun Modifier.iris(shape: Shape, on: Boolean = true, width: Dp = 1.6.dp): Modifier {
    if (!on) return this
    val turn = loop(0f, 360f, 5200, rest = 40f)
    val m = remember { Matrix() }
    return drawWithCache {
        val o = shape.createOutline(size, layoutDirection, this)
        val sweep = SweepGradient(size.width / 2f, size.height / 2f, irisColors, irisStops)
        val brush = object : ShaderBrush() { override fun createShader(size: Size) = sweep }
        onDrawWithContent {
            drawContent()
            m.setRotate(turn.value, size.width / 2f, size.height / 2f); sweep.setLocalMatrix(m)
            drawOutline(o, brush, style = Stroke(width.toPx()))
        }
    }
}
private val irisColors = listOf(0xFFFFFFFF, 0xFF8FDCFF, 0xFF2F6D9C, 0xFFFFC58A, 0xFFFFFFFF, 0xFF7FE6CF, 0xFF2B5F78, 0xFFFFB27A, 0xFFFFFFFF).map { Color(it).toArgb() }.toIntArray()
private val irisStops = floatArrayOf(0f, 0.12f, 0.24f, 0.40f, 0.48f, 0.62f, 0.76f, 0.90f, 1f)

/** Keeps the outline of a shape while its size stays the same. */
internal class OutlineCache {
    private var size = Size.Unspecified; private var shape: Shape? = null; private var kept: Outline? = null
    fun of(s: Shape, to: Size, dir: LayoutDirection, d: Density): Outline {
        if (kept == null || to != size || s != shape) { size = to; shape = s; kept = s.createOutline(to, dir, d) }
        return kept!!
    }
}

/** How milky the glass is: "frosted" hides more of what lies behind it. */
@Composable
internal fun frostedChoice(): Boolean = Fx.glassKind.now() == "frosted"
