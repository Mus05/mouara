package com.mouara.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import kotlin.math.roundToInt

/** "Playing Next": reorder with a long-press drag, swipe a row away to remove it. */
@Composable
fun QueueView(fg: Color, modifier: Modifier = Modifier) {
    val queue by PlayerConn.queue.collectAsState()
    val index by PlayerConn.index.collectAsState()
    val shuffle by PlayerConn.shuffle.collectAsState()
    val repeat by PlayerConn.repeat.collectAsState()
    val auto by Prefs.autoRadio.flow.collectAsState()
    val name by NowPlaying.queueName.collectAsState()
    val upcoming = queue.drop(index + 1)
    val state = rememberLazyListState()
    val rowPx = with(LocalDensity.current) { 64.dp.toPx() }
    var dragKey by remember { mutableStateOf<Int?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Seterusnya", "Playing Next"), style = M.t.headline.copy(fontWeight = FontWeight.Bold), color = fg)
                if (name.isNotBlank()) Text(tr("Dari ", "From ") + name, style = M.t.footnote, color = fg.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            SmallIcon(R.drawable.ic_shuffle, fg, active = shuffle, fg = fg, size = 18.dp) { PlayerConn.toggleShuffle() }
            SmallIcon(if (repeat == 2) R.drawable.ic_repeat_1 else R.drawable.ic_repeat, fg, active = repeat != 0, fg = fg, size = 18.dp) { PlayerConn.cycleRepeat() }
            SmallIcon(R.drawable.ic_infinity, fg, active = auto, fg = fg, size = 20.dp) { Prefs.autoRadio.value = !auto }
        }
        if (upcoming.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                Text(if (auto) tr("Radio akan sambung selepas lagu ini", "Autoplay continues after this song") else tr("Tiada lagu seterusnya", "Nothing up next"),
                    style = M.t.subhead, color = fg.copy(alpha = 0.6f))
            }
        }
        LazyColumn(state = state, modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(upcoming.size, key = { i -> "${upcoming[i].id}-${index + 1 + i}" }) { i ->
                val s = upcoming[i]
                val abs = index + 1 + i
                val dragging = dragKey == i
                var swipe by remember(s.id, abs) { mutableFloatStateOf(0f) }
                Row(
                    Modifier.fillMaxWidth().height(64.dp).zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (dragging) dragY else 0f
                            translationX = swipe
                            alpha = 1f - (kotlin.math.abs(swipe) / 600f).coerceIn(0f, 0.7f)
                            if (dragging) { scaleX = 1.02f; scaleY = 1.02f }
                        }
                        .background(if (dragging) fg.copy(alpha = 0.10f) else Color.Transparent)
                        .pointerInput(s.id, abs) {
                            detectHorizontalDragGestures(onDragEnd = {
                                if (kotlin.math.abs(swipe) > 220) PlayerConn.removeAt(abs)
                                swipe = 0f
                            }) { _, d -> swipe += d }
                        }
                        .pressable({ PlayerConn.jumpTo(abs) })
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(s.thumbnail, Modifier.size(46.dp), RoundedRectangle(7.dp), hdSize = 226)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.artistText, style = M.t.footnote, color = fg.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).pointerInput(abs) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dragKey = i; dragY = 0f },
                                onDragEnd = {
                                    val target = (i + (dragY / rowPx).roundToInt()).coerceIn(0, upcoming.size - 1)
                                    if (target != i) PlayerConn.move(abs, index + 1 + target)
                                    dragKey = null; dragY = 0f
                                },
                                onDragCancel = { dragKey = null; dragY = 0f },
                            ) { ch, d -> ch.consume(); dragY += d.y }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Icon(painterResource(R.drawable.ic_grip_vertical), null, tint = fg.copy(alpha = 0.5f), modifier = Modifier.size(20.dp)) }
                }
            }
            if (upcoming.isNotEmpty()) item {
                Text(tr("Kosongkan", "Clear"), style = M.t.callout, color = fg.copy(alpha = 0.7f),
                    modifier = Modifier.padding(22.dp).pressable({ PlayerConn.clearUpcoming() }))
            }
        }
    }
}
