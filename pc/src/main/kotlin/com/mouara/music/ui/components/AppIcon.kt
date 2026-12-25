package com.mouara.music.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import com.mouara.music.ui.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.core.IconSwitcher
import com.mouara.music.core.Prefs

/**
 * The launcher icon drawn in Compose (painterResource cannot load an <adaptive-icon>): background and
 * foreground layers are 108/72 of the visible size, centred and clipped, exactly like a launcher mask.
 */
@Composable
fun AppIconArt(modifier: Modifier = Modifier, size: Dp = 96.dp, key: String? = null) {
    val chosen by Prefs.appIcon.flow.collectAsState()
    val icon = IconSwitcher.icons.firstOrNull { it.key == (key ?: chosen) } ?: IconSwitcher.icons.first()
    Box(modifier.size(size).clip(RoundedRectangle(size * 0.25f)), contentAlignment = Alignment.Center) {
        Image(painterResource(icon.bg), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Image(painterResource(icon.fg), null, Modifier.requiredSize(size * 1.5f))
    }
}

/** The chosen app icon as one painter (background + drop, clipped to a rounded square) for windows and the tray. */
@Composable
fun rememberAppIconPainter(): androidx.compose.ui.graphics.painter.Painter {
    val chosen by Prefs.appIcon.flow.collectAsState()
    val icon = IconSwitcher.icons.firstOrNull { it.key == chosen } ?: IconSwitcher.icons.first()
    val bg = painterResource(icon.bg)
    val fg = painterResource(icon.fg)
    return androidx.compose.runtime.remember(bg, fg) { AppIconPainter(bg, fg) }
}

private class AppIconPainter(
    private val bg: androidx.compose.ui.graphics.painter.Painter,
    private val fg: androidx.compose.ui.graphics.painter.Painter,
) : androidx.compose.ui.graphics.painter.Painter() {
    override val intrinsicSize = androidx.compose.ui.geometry.Size(256f, 256f)

    override fun androidx.compose.ui.graphics.drawscope.DrawScope.onDraw() {
        val r = size.minDimension * 0.23f
        val clip = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, androidx.compose.ui.geometry.CornerRadius(r, r)))
        }
        with(drawContext.canvas) { save(); clipPath(clip) }
        with(bg) { draw(size) }
        // The foreground layer is drawn 1.5x, centred, like a launcher's adaptive-icon mask.
        val big = size * 1.5f
        drawContext.transform.translate(-(big.width - size.width) / 2f, -(big.height - size.height) / 2f)
        with(fg) { draw(big) }
        drawContext.transform.translate((big.width - size.width) / 2f, (big.height - size.height) / 2f)
        drawContext.canvas.restore()
    }
}
