package com.kyant.backdrop

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow

/**
 * Mouara Car "light glass".
 *
 * Car head units are often Android 7–10 with weak GPUs: they cannot run RenderEffect blur (12+) or AGSL lens
 * shaders (13+), and recording the whole screen into a layer every frame (what [backdrops.layerBackdrop] does)
 * costs more than the effect is worth. With [enabled] the vendored Kyant API keeps working but draws a cheap
 * imitation instead: an opaque-ish frosted base, the caller's tint, a soft top sheen and a hairline rim,
 * with a hardware outline shadow. Nothing is captured, blurred or shaded.
 */
object BackdropLite {
    @Volatile var enabled: Boolean = true

    /** Frosted base under every glass surface. Set by the app theme (dark / light). */
    @Volatile var base: Color = Color(0xF01C1C21)

    /** Hairline rim colour. */
    @Volatile var rim: Color = Color.White.copy(alpha = 0.10f)

    /** Strength of the top sheen (0 = flat). */
    @Volatile var sheen: Float = 0.07f
}

internal fun Modifier.liteBackdrop(
    shape: () -> Shape,
    highlight: (() -> Highlight?)?,
    shadow: (() -> Shadow?)?,
    layerBlock: (GraphicsLayerScope.() -> Unit)?,
    onDrawBehind: (DrawScope.() -> Unit)?,
    onDrawSurface: (DrawScope.() -> Unit)?,
    onDrawFront: (DrawScope.() -> Unit)?,
): Modifier {
    val sh = shadow?.invoke()
    val path = Path()
    return this
        .then(if (layerBlock != null) Modifier.graphicsLayer(layerBlock) else Modifier)
        .then(
            if (sh != null) Modifier.shadow(
                elevation = sh.radius / 3f,
                shape = shape(),
                clip = false,
                ambientColor = sh.color,
                spotColor = sh.color,
            ) else Modifier,
        )
        .drawWithContent {
            onDrawBehind?.invoke(this)
            val outline = shape().createOutline(size, layoutDirection, this)
            path.reset()
            path.addOutline(outline)
            clipPath(path) {
                drawRect(BackdropLite.base)
                onDrawSurface?.invoke(this)
                val s = BackdropLite.sheen
                if (s > 0f) drawRect(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = s),
                        0.55f to Color.Transparent,
                        startY = 0f, endY = size.height,
                    ),
                )
            }
            if (highlight?.invoke() != null) {
                drawPath(
                    path,
                    Brush.linearGradient(
                        listOf(BackdropLite.rim.copy(alpha = BackdropLite.rim.alpha * 1.8f), BackdropLite.rim, BackdropLite.rim.copy(alpha = BackdropLite.rim.alpha * 0.4f)),
                        start = Offset.Zero, end = Offset(size.width, size.height),
                    ),
                    style = Stroke(width = 1.2f * density),
                )
            }
            drawContent()
            onDrawFront?.invoke(this)
        }
}
