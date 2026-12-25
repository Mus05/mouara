package com.mouara.music.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.mouara.music.R
import com.mouara.music.ui.painterResource
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.launch

/**
 * A horizontal shelf for mouse users: drag it sideways, or hover to get ‹ › buttons that move one page.
 * Takes the same arguments as [LazyRow], so the phone screens use it unchanged.
 */
@Composable
fun ScrollRow(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    content: LazyListScope.() -> Unit,
) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val scope = rememberCoroutineScope()
    Box(modifier.hoverable(hover)) {
        LazyRow(
            state = state,
            contentPadding = contentPadding,
            horizontalArrangement = horizontalArrangement,
            verticalAlignment = verticalAlignment,
            modifier = Modifier.pointerInput(Unit) {
                detectHorizontalDragGestures { change, dx -> change.consume(); scope.launch { state.scrollBy(-dx) } }
            },
            content = content,
        )
        fun page(dir: Int) = scope.launch { state.animateScrollBy(dir * state.layoutInfo.viewportSize.width * 0.8f) }
        Arrow(hovered && state.canScrollBackward, Alignment.CenterStart, R.drawable.ic_chevron_left) { page(-1) }
        Arrow(hovered && state.canScrollForward, Alignment.CenterEnd, R.drawable.ic_chevron_right) { page(1) }
    }
}

@Composable
private fun BoxScope.Arrow(visible: Boolean, align: Alignment, icon: Int, onClick: () -> Unit) {
    val c = M.c
    AnimatedVisibility(visible, Modifier.align(align).padding(horizontal = 10.dp), enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.size(38.dp).shadow(10.dp, CircleShape).clip(CircleShape).background(c.bgElevated).pressable(onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(icon), null, tint = c.text, modifier = Modifier.size(20.dp)) }
    }
}
