package com.mouara.music.ui.shell

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.ui.alive.PlayPauseIcon
import com.mouara.music.ui.alive.heartBurst
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.components.rememberAppIconPainter
import com.mouara.music.ui.painterResource
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.MouaraTheme
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce

/**
 * The floating mini player: a glass pill that stays above other windows (the PC stand-in for the phone's
 * Dynamic Island and widgets). Drag it anywhere; it shows the current lyric line when there is one.
 */
@OptIn(FlowPreview::class)
@Composable
fun ApplicationScope.MiniPlayerWindow(onShowMain: () -> Unit) {
    val show by Prefs.miniPlayer.flow.collectAsState()
    val onTop by Prefs.miniOnTop.flow.collectAsState()
    val song by NowPlaying.song.collectAsState()
    if (!show || song == null) return
    val state = rememberWindowState(
        size = DpSize(430.dp, 84.dp),
        position = if (Prefs.miniX.value >= 0) WindowPosition(Prefs.miniX.value.dp, Prefs.miniY.value.dp)
        else WindowPosition(Alignment.BottomEnd),
    )
    LaunchedEffect(state) {
        snapshotFlow { state.position }.debounce(400).collect { p ->
            if (p.isSpecified) { Prefs.miniX.value = p.x.value.toInt(); Prefs.miniY.value = p.y.value.toInt() }
        }
    }
    Window(
        onCloseRequest = { Prefs.miniPlayer.value = false },
        state = state,
        title = "Mouara · " + tr("Pemain mini", "Mini player"),
        icon = rememberAppIconPainter(),
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = onTop,
        focusable = true,
    ) {
        com.mouara.music.core.Pace.Here()
        MouaraTheme { WindowDraggableArea { MiniPill(onShowMain) } }
    }
}

@Composable
private fun MiniPill(onShowMain: () -> Unit) {
    val song by NowPlaying.song.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val art by NowPlaying.art.collectAsState()
    val pos by NowPlaying.position.collectAsState()
    val dur by NowPlaying.duration.collectAsState()
    val line by NowPlaying.line.collectAsState()
    val lyrics by NowPlaying.lyrics.collectAsState()
    val surface by NowPlaying.accentDark.collectAsState()
    val lib by Library.data.collectAsState()
    val s = song ?: return
    val liked = lib.likedAt.containsKey(s.id)
    val lyric = lyrics?.takeIf { it.synced }?.lines?.getOrNull(line)?.text.orEmpty()
    val fg = Color.White
    val ring = Fx.miniRing.now(); val turn = if (Fx.on(Fx.miniSpin) && playing) com.mouara.music.ui.alive.drifting(0f, 360f, 9000) else null
    com.mouara.music.ui.alive.DriftClock()
    Box(Modifier.fillMaxSize().padding(6.dp).clip(Capsule()).background(Color(surface))) {
        // Simulated glass: a window cannot refract the desktop behind it, so the artwork is blurred instead.
        art?.let { Image(it, null, Modifier.fillMaxSize().blur(40.dp).graphicsLayer { alpha = 0.75f }, contentScale = ContentScale.Crop) }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.34f)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent, Color.Black.copy(alpha = 0.10f)))))
        Box(Modifier.fillMaxSize().border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.10f))), Capsule()))
        if (dur > 0 && !ring) Box(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 34.dp).fillMaxWidth((pos.toFloat() / dur).coerceIn(0f, 1f)).height(2.dp)
                .clip(CircleShape).background(fg.copy(alpha = 0.6f)),
        )
        Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(s.thumbnail, (if (ring) Modifier.songRing(fg, fg.copy(alpha = 0.18f)) else Modifier).size(56.dp).pressable(onShowMain)
                .graphicsLayer { rotationZ = turn?.value ?: 0f; if (ring) { scaleX = 0.88f; scaleY = 0.88f } }, CircleShape, hdSize = 226)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (lyric.isNotBlank()) lyric else s.title,
                    style = M.t.callout.copy(fontWeight = FontWeight.Bold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (lyric.isNotBlank()) "${s.title} · ${s.artistText}" else s.artistText,
                    style = M.t.caption, color = fg.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Box(Modifier.heartBurst(liked, s.id, fg)) { PillIcon(if (liked) R.drawable.io_heart else R.drawable.ic_heart, fg.copy(alpha = if (liked) 1f else 0.8f), 18.dp) { Library.toggleLike(s) } }
            PillIcon(R.drawable.io_play_back, fg, 20.dp) { PlayerConn.prev() }
            Box(Modifier.size(40.dp).clip(CircleShape).background(fg).pressable({ PlayerConn.toggle() }), contentAlignment = Alignment.Center) {
                PlayPauseIcon(playing, Color.Black, 18.dp, 1.5f)
            }
            PillIcon(R.drawable.io_play_forward, fg, 20.dp) { PlayerConn.next() }
            PillIcon(R.drawable.ic_x, fg.copy(alpha = 0.7f), 15.dp) { Prefs.miniPlayer.value = false }
        }
    }
}

@Composable
private fun PillIcon(icon: Int, tint: Color, size: Dp, onClick: () -> Unit) {
    Box(Modifier.size(34.dp).fillMaxHeight().clip(CircleShape).pressable(onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(size))
    }
}
