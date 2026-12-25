package com.mouara.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mouara.music.core.tr
import com.mouara.music.ui.components.AppIconArt
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A short opening (about a second): the glass drop settles with a soft wobble, then the wordmark rises.
 * It carries on from the system splash, so the icon starts fully visible.
 */
@Composable
fun MouaraSplash(onDone: () -> Unit) {
    val c = M.c
    val drop = remember { Animatable(0.9f) }
    val word = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { drop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 220f)) }
        delay(220)
        word.animateTo(1f, tween(460, easing = FastOutSlowInEasing))
        delay(360)
        onDone()
    }
    Box(
        Modifier.fillMaxSize().background(c.bg).clickable(interactionSource = null, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AppIconArt(Modifier.graphicsLayer { scaleX = drop.value; scaleY = drop.value }, size = 112.dp)
            Spacer(Modifier.height(20.dp))
            Text(
                "Mouara",
                style = M.t.largeTitle.copy(letterSpacing = (0.4f + 1.6f * word.value).sp),
                color = c.text,
                modifier = Modifier.graphicsLayer { alpha = word.value; translationY = (1f - word.value) * 18.dp.toPx() },
            )
            Text(
                tr("Muzik, dalam kaca yang tenang", "Music, in calm glass"),
                style = M.t.footnote, color = c.text2,
                modifier = Modifier.graphicsLayer { alpha = word.value * 0.9f },
            )
        }
    }
}
