package com.mouara.music.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.AudioFx
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.rememberPlaybackClock
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.delay

/** Words over the whole screen, and the singer as quiet as one likes. Turned back when it closes: the sound settings themselves are not touched. */
object Karaoke {
    var open by mutableStateOf(false)
        private set
    fun start() { open = true }
    fun close() { open = false }
}

@Composable
fun KaraokeHost() {
    AnimatedVisibility(Karaoke.open, enter = fadeIn(tween(320)), exit = fadeOut(tween(260))) {
        Immersive(landscape = null)
        BackHandler { Karaoke.close() }
        DisposableEffect(Unit) { AudioFx.voice.value = -100; AudioFx.apply(); onDispose { AudioFx.voice.value = null; AudioFx.apply() } }
        KaraokeScreen { Karaoke.close() }
    }
}

@Composable
fun KaraokeScreen(close: () -> Unit) {
    val lyrics by NowPlaying.lyrics.collectAsState(); val song by NowPlaying.song.collectAsState(); val palette by NowPlaying.palette.collectAsState(); val playing by NowPlaying.playing.collectAsState()
    val voice by AudioFx.voice.collectAsState(); val dur by NowPlaying.duration.collectAsState()
    val a = Color(LyricCards.dark(palette.firstOrNull() ?: 0xFF6D5BD0.toInt(), 0.10)); val b = lerp(a, Color.Black, 0.72f)
    val clock = rememberPlaybackClock(); val late = Prefs.lyricsOffset.value + Library.tweak(song?.id.orEmpty()).words
    val l = lyrics; val at by remember(l, late) { derivedStateOf { l?.indexAt(clock.value + late + 140) ?: -1 } }
    var shown by remember { mutableStateOf(true) }; var touch by remember { mutableIntStateOf(0) }
    LaunchedEffect(touch, playing) { shown = true; if (playing) { delay(3800); shown = false } }
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(a, b))).pointerInput(Unit) { detectTapGestures { if (shown) shown = false else touch++ } }) {
        val big = minOf(maxWidth * 0.095f, maxHeight * 0.14f).coerceIn(26.dp, 84.dp); val sp = with(LocalDensity.current) { big.toSp() }
        val style = M.t.title1.copy(fontSize = sp, lineHeight = sp * 1.18f, fontWeight = FontWeight.SemiBold)
        Column(Modifier.align(Alignment.Center).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (l == null || !l.synced) Text(if (l == null) tr("Tiada lirik untuk lagu ini", "No lyrics for this song") else tr("Lirik lagu ini belum ada masa. Selaraskan dahulu dalam Alat lirik.", "The lyrics of this song have no times yet. Time them in Lyrics tools first."), style = M.t.title2, color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center)
            else {
                val main = remember(l) { l.lines.filter { !it.background } }; val i = l.lines.getOrNull(at)?.let { x -> main.indexOf(x) } ?: -1; val now = main.getOrNull(i)
                Text(main.getOrNull(i - 1)?.text.orEmpty(), style = style.copy(fontSize = sp * 0.5f, lineHeight = sp * 0.62f, textAlign = TextAlign.Center), color = Color.White.copy(alpha = 0.28f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(big * 0.5f))
                if (now == null) Count(clock, main.firstOrNull()?.start ?: 0, late, style)
                else {
                    val spans = remember(now) { wordSpans(now) }
                    if (spans.isNotEmpty()) WordFillText(now.text, spans, style, TextAlign.Center, Color.White, clock, late)
                    else Text(now.text, style = style, color = Color.White, textAlign = TextAlign.Center)
                    val next = main.getOrNull(i + 1)?.start ?: 0
                    if (next - now.end > 7000) Count(clock, next, late, style.copy(fontSize = sp * 0.6f))
                }
                Spacer(Modifier.height(big * 0.7f))
                Text(main.getOrNull(i + 1)?.text.orEmpty(), style = style.copy(fontSize = sp * 0.62f, lineHeight = sp * 0.76f), color = Color.White.copy(alpha = 0.5f), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        // How far the song is, always there, always thin.
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).drawBehind { drawRect(Color.White.copy(alpha = 0.16f)); if (dur > 0) drawRect(Color.White.copy(alpha = 0.8f), Offset.Zero, Size(size.width * (clock.value.toFloat() / dur).coerceIn(0f, 1f), size.height)) })
        AnimatedVisibility(shown, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
            Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(song?.title.orEmpty(), style = M.t.headline, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(song?.artistText.orEmpty(), style = M.t.subhead, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Knob(R.drawable.ic_x, tr("Tutup", "Close"), close)
            }
        }
        AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Row(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Knob(R.drawable.io_play_back, tr("Lagu sebelum", "Previous")) { touch++; PlayerConn.prev() }
                Knob(if (playing) R.drawable.io_pause else R.drawable.io_play, tr("Main", "Play")) { touch++; PlayerConn.toggle() }
                Knob(R.drawable.io_play_forward, tr("Lagu seterusnya", "Next")) { touch++; PlayerConn.next() }
                val v = voice ?: 0
                Row(Modifier.height(50.dp).clip(Capsule()).background(Color.White.copy(alpha = 0.16f)).pressable({ touch++; Haptic.tick(); AudioFx.voice.value = when { v <= -100 -> -60; v < 0 -> 0; else -> -100 }; AudioFx.apply() }).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(if (v == 0) R.drawable.ic_mic_vocal else R.drawable.ic_mic_off), null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.size(9.dp))
                    Text(if (v == 0) tr("Penyanyi: penuh", "Singer: full") else if (v > -100) tr("Penyanyi: perlahan", "Singer: quiet") else tr("Penyanyi: mati", "Singer: off"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                }
            }
        }
    }
}


/** Seconds until the voice comes in. */
@Composable
private fun Count(clock: androidx.compose.runtime.State<Long>, to: Long, late: Int, style: androidx.compose.ui.text.TextStyle) {
    val left by remember(to, late) { derivedStateOf { ((to - clock.value - late + 999) / 1000).toInt() } }
    Text(if (left in 1..5) "$left" else "♪", style = style, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
}

@Composable
private fun Knob(icon: Int, label: String, go: () -> Unit) = Box(Modifier.size(50.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).pressable(go), contentAlignment = Alignment.Center) { Icon(painterResource(icon), label, tint = Color.White, modifier = Modifier.size(22.dp)) }
