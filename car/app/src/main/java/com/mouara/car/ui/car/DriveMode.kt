package com.mouara.car.ui.car

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.mouara.car.R
import com.mouara.car.core.tr
import com.mouara.car.data.Library
import com.mouara.car.playback.NowPlaying
import com.mouara.car.playback.PlayerConn
import com.mouara.car.ui.components.Artwork
import com.mouara.car.ui.components.pressable
import com.mouara.car.ui.theme.M

/**
 * Driving view: one song, three giant buttons, the current lyric line. Swipe sideways anywhere to skip.
 * Drawn with flat fills and one gradient so it stays smooth on the slowest head unit.
 */
@Composable
fun DriveMode(onClose: () -> Unit) {
    val c = M.c
    val song by NowPlaying.song.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    val pos by NowPlaying.position.collectAsState()
    val dur by NowPlaying.duration.collectAsState()
    val palette by NowPlaying.palette.collectAsState()
    val lineIdx by NowPlaying.line.collectAsState()
    val lyrics by NowPlaying.lyrics.collectAsState()
    val lib by Library.data.collectAsState()
    val glow = Color(palette.firstOrNull() ?: 0xFF6D5BD0.toInt())
    var drag by remember { mutableStateOf(0f) }

    Box(
        Modifier.fillMaxSize()
            .background(Color(0xFF07070A))
            .background(Brush.radialGradient(listOf(glow.copy(alpha = 0.38f), Color.Transparent), radius = 1400f))
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = {
                    if (drag < -160) PlayerConn.next() else if (drag > 160) PlayerConn.prev()
                    drag = 0f
                }) { _, d -> drag += d }
            }
            .pressable({}) // swallow taps so nothing underneath reacts
            .systemBarsPadding()
            .padding(20.dp),
    ) {
        // Top bar: label + close.
        Row(Modifier.fillMaxWidth().align(Alignment.TopCenter), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_steering_wheel), null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Text(tr("Mod memandu", "Drive mode"), style = M.t.headline, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).pressable(onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ic_x), tr("Tutup", "Close"), tint = Color.White, modifier = Modifier.size(28.dp)) }
        }

        val s = song
        if (s == null) {
            Text(
                tr("Tiada lagu dimainkan", "Nothing playing"), style = M.t.title1, color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.align(Alignment.Center),
            )
            return@Box
        }

        BoxWithConstraints(Modifier.fillMaxSize().padding(top = 76.dp)) {
            val wide = maxWidth > maxHeight
            val content: @Composable () -> Unit = {
                Column(Modifier.fillMaxWidth()) {
                    AnimatedContent(s.id, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "drive-title") { _ ->
                        Column {
                            Text(s.title, style = M.t.largeTitle, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Text(s.artistText, style = M.t.title3.copy(fontWeight = FontWeight.Medium), color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    // Progress.
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f))) {
                        if (dur > 0) Box(Modifier.fillMaxWidth((pos.toFloat() / dur).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(Color.White))
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text(fmt(pos), style = M.t.footnote, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.weight(1f))
                        Text(fmt(dur), style = M.t.footnote, color = Color.White.copy(alpha = 0.6f))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        val liked = lib.likedAt.containsKey(s.id)
                        BigButton(if (liked) R.drawable.io_heart else R.drawable.ic_heart, 76.dp, 30.dp, Color.Transparent, if (liked) c.accent else Color.White) { Library.toggleLike(s) }
                        BigButton(R.drawable.io_play_skip_back, 100.dp, 44.dp, Color.White.copy(alpha = 0.12f), Color.White) { PlayerConn.prev() }
                        Box(
                            Modifier.size(128.dp).clip(CircleShape).background(Color.White).pressable({ PlayerConn.toggle() }),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (buffering && !playing) CircularProgressIndicator(color = Color.Black, strokeWidth = 3.dp, modifier = Modifier.size(44.dp))
                            else Icon(
                                painterResource(if (playing) R.drawable.io_pause else R.drawable.io_play), null, tint = Color.Black,
                                modifier = Modifier.size(56.dp).graphicsLayer { translationX = if (playing) 0f else 4f },
                            )
                        }
                        BigButton(R.drawable.io_play_skip_forward, 100.dp, 44.dp, Color.White.copy(alpha = 0.12f), Color.White) { PlayerConn.next() }
                        BigButton(R.drawable.ic_shuffle, 76.dp, 30.dp, Color.Transparent, Color.White) { PlayerConn.toggleShuffle() }
                    }
                    val line = lyrics?.let { NowPlaying.currentLineText() }.orEmpty()
                    if (line.isNotBlank()) {
                        Spacer(Modifier.height(14.dp))
                        AnimatedContent(lineIdx, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) }, label = "drive-line") { _ ->
                            Text(
                                NowPlaying.currentLineText(), style = M.t.title2, color = Color.White.copy(alpha = 0.92f),
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (wide) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Artwork(s.thumbnail, Modifier.fillMaxHeight(0.92f).aspectRatio(1f), RoundedRectangle(28.dp), hdSize = 544)
                Spacer(Modifier.width(32.dp))
                Box(Modifier.weight(1f)) { content() }
            } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                Artwork(s.thumbnail, Modifier.fillMaxWidth(0.7f).aspectRatio(1f).align(Alignment.CenterHorizontally), RoundedRectangle(28.dp), hdSize = 544)
                Spacer(Modifier.height(24.dp))
                content()
            }
        }
    }
}

@Composable
private fun BigButton(icon: Int, size: Dp, iconSize: Dp, bg: Color, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(bg).pressable(onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

private fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
