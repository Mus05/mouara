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
import androidx.compose.ui.res.painterResource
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
