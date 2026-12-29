package com.mouara.music.ui.desk

import androidx.compose.ui.draw.drawWithContent
import com.mouara.music.ui.player.ring
import com.mouara.music.core.now
import com.mouara.music.core.Fx
import com.mouara.music.ui.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import com.mouara.music.ui.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.mouara.music.ui.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mouara.music.R
import com.mouara.music.core.Lang
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.player.Visualizer
import com.mouara.music.ui.player.rememberLevels
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Desk mode: the window becomes a clock that plays music. Four faces, dragged sideways or picked with the dots: big
 * clock, turning record, large lyrics, a clock with hands. Everything drifts a few pixels each minute so an OLED screen does not burn in.
 */
object Desk { var open by mutableStateOf(false) }

@Composable
fun DeskHost() {
    AnimatedVisibility(Desk.open, enter = fadeIn(tween(420)), exit = fadeOut(tween(300))) {
        BackHandler { Desk.open = false }
        DeskScreen { Desk.open = false }
    }
}

@Composable
fun DeskScreen(onClose: () -> Unit) {
    val palette by NowPlaying.palette.collectAsState()
    val a = Color(palette.firstOrNull() ?: 0xFF6D5BD0.toInt()); val b = Color(palette.getOrNull(1) ?: palette.firstOrNull() ?: 0xFFE0569B.toInt())
    val pager = rememberPagerState(Prefs.deskFace.value.coerceIn(0, 3)) { 4 }
    LaunchedEffect(pager.settledPage) { Prefs.deskFace.value = pager.settledPage }
    val playsNow by NowPlaying.playing.collectAsState()
    androidx.compose.runtime.DisposableEffect(playsNow) { if (playsNow) com.mouara.music.core.Phone.keepAwake(true); onDispose { if (playsNow) com.mouara.music.core.Phone.keepAwake(false) } }
    var controls by remember { mutableStateOf(true) }
    LaunchedEffect(controls) { if (controls) { delay(4500); controls = false } }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000 - now % 1000) } }
    val levels = rememberLevels()
    val minute = (now / 60_000).toInt()
    // The face makes room for the buttons instead of being covered by them.
    val room by androidx.compose.animation.core.animateDpAsState(if (controls) 78.dp else 0.dp, tween(420), label = "room")
    val hour = remember(minute) { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val night = Fx.deskNight.now() && com.mouara.music.ui.theme.darkAt(hour, 21, 6)
    // Everything in dim red, which leaves the eyes used to the dark.
    Box(Modifier.fillMaxSize().then(if (!night) Modifier else Modifier.graphicsLayer { alpha = 0.6f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(Color(0xFFFF3B1F), blendMode = androidx.compose.ui.graphics.BlendMode.Multiply) }).background(Color.Black).clickable(remember { MutableInteractionSource() }, null) { controls = !controls }) {
        Canvas(Modifier.fillMaxSize()) {
            levels.frame
            val r = maxOf(size.width, size.height) * (0.62f + 0.12f * levels.beat)
            drawCircle(Brush.radialGradient(listOf(a.copy(alpha = 0.34f), Color.Transparent), Offset(size.width * 0.12f, size.height * 0.1f), r), r, Offset(size.width * 0.12f, size.height * 0.1f))
            drawCircle(Brush.radialGradient(listOf(b.copy(alpha = 0.28f), Color.Transparent), Offset(size.width * 0.92f, size.height * 0.95f), r), r, Offset(size.width * 0.92f, size.height * 0.95f))
        }
        HorizontalPager(pager, Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = room).graphicsLayer {
            translationX = ((minute * 7) % 13 - 6).dp.toPx(); translationY = ((minute * 5) % 11 - 5).dp.toPx()
        }) { p ->
            when (p) { 0 -> ClockFace(now, a, b); 1 -> RecordFace(now); 2 -> LyricFace(now); else -> HandsFace(now, a, b) }
        }
        if (Fx.deskBattery.now()) Battery(Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp))
        AnimatedVisibility(controls, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 18.dp), enter = fadeIn(), exit = fadeOut()) {
            val playing by NowPlaying.playing.collectAsState()
            Row(Modifier.clip(CircleShape).background(Color(0xE61A1A20)).padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(R.drawable.io_play_back) { PlayerConn.prev() }
                Btn(if (playing) R.drawable.io_pause else R.drawable.io_play) { PlayerConn.toggle() }
                Btn(R.drawable.io_play_forward) { PlayerConn.next() }
                Box(Modifier.width(1.dp).height(24.dp).background(Color.White.copy(alpha = 0.2f)))
                val turn = androidx.compose.runtime.rememberCoroutineScope()
                repeat(4) { i ->
                    Box(Modifier.size(24.dp).clip(CircleShape).pressable({ turn.launch { pager.animateScrollToPage(i) } }), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i == pager.currentPage) 0.95f else 0.3f)))
                    }
                }
                Btn(R.drawable.ic_x, onClose)
            }
        }
    }
}

@Composable
private fun Btn(icon: Int, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).pressable(onClick), contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(24.dp)) }
}

@Composable
private fun hm(now: Long): String {
    // "auto": the way Windows shows the time.
    val own = remember { "H" in (java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT) as? SimpleDateFormat)?.toPattern().orEmpty() }
    val h24 = when (Fx.deskHours.now()) { "12" -> false; "24" -> true; else -> own }; val s = Fx.deskSeconds.now()
    return remember(if (s) now / 1000 else now / 60_000, h24, s) { SimpleDateFormat((if (h24) "HH:mm" else "h:mm") + if (s) ":ss" else "", Locale.US).format(Date(now)) }
}

@Composable
private fun day(now: Long): String = remember(now / 3_600_000) { SimpleDateFormat("EEEE, d MMMM", if (Lang.ms) Locale("ms", "MY") else Locale.ENGLISH).format(Date(now)) }

/** Text sized to the space it has, not to the user's font size: a clock is a picture. */
@Composable
private fun big(h: Dp, weight: FontWeight = FontWeight.ExtraBold): TextStyle = with(LocalDensity.current) { M.t.largeTitle.copy(fontSize = h.toSp(), lineHeight = h.toSp(), fontWeight = weight) }

@Composable
private fun SongLine(modifier: Modifier = Modifier, center: Boolean = false) {
    val song by NowPlaying.song.collectAsState()
    val s = song
    Column(modifier, horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start) {
        Text(s?.title ?: "Mouara", style = M.t.title3.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (s != null) Text(s.artistText, style = M.t.callout, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ClockFace(now: Long, a: Color, b: Color) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 16.dp), contentAlignment = Alignment.Center) {
        val h = minOf(maxWidth * (if (Fx.deskSeconds.now()) 0.24f else 0.36f), (maxHeight - 150.dp).coerceAtLeast(60.dp) * 0.8f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(day(now), style = M.t.title3.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = 0.7f))
            Text(hm(now), style = big(h).copy(brush = Brush.linearGradient(listOf(Color.White, androidx.compose.ui.graphics.lerp(a, Color.White, 0.45f), androidx.compose.ui.graphics.lerp(b, Color.White, 0.45f)))), maxLines = 1)
            Visualizer(Color.White.copy(alpha = 0.8f), Modifier.fillMaxWidth(0.7f).height(34.dp))
            Spacer(Modifier.height(12.dp))
            SongLine(center = true)
        }
    }
}

@Composable
private fun RecordFace(now: Long) {
    val art by NowPlaying.art.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val motion = if (Fx.moves()) "full" else "reduced"
    var turn by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, motion) {
        if (!playing || motion == "reduced") return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { t -> if (last != 0L) turn = (turn + (t - last) / 1e9f * 200f) % 360f; last = t } // 33⅓ rpm
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(20.dp)) {
        val wide = maxWidth > maxHeight
        val d = minOf(if (wide) maxWidth * 0.46f else maxWidth * 0.86f, if (wide) maxHeight * 0.92f else maxHeight * 0.5f)
        val record: @Composable () -> Unit = {
            Box(Modifier.size(d), contentAlignment = Alignment.Center) {
                if (Fx.deskRing.now()) { val l = rememberLevels(); val tone = Color(NowPlaying.accent.collectAsState().value); Canvas(Modifier.fillMaxSize()) { l.frame; ring(l.shown, l.beat, androidx.compose.ui.graphics.lerp(tone, Color.White, 0.3f), size.minDimension * 0.475f, size.minDimension * 0.09f) } }
                Canvas(Modifier.fillMaxSize(if (Fx.deskRing.now()) 0.93f else 1f)) {
                    drawCircle(Color(0xFF111114)); val r = size.minDimension / 2
                    for (i in 0..13) drawCircle(Color.White.copy(alpha = if (i % 4 == 0) 0.09f else 0.045f), r * (0.50f + i * 0.035f), style = Stroke(1f))
                    // The light stays where it is while the record turns under it.
                    drawCircle(Brush.sweepGradient(0f to Color.Transparent, 0.08f to Color.White.copy(alpha = 0.13f), 0.16f to Color.Transparent, 0.5f to Color.Transparent, 0.58f to Color.White.copy(alpha = 0.13f), 0.66f to Color.Transparent, 1f to Color.Transparent))
                }
                val bmp = art
                val label = Modifier.size(d * 0.44f).graphicsLayer { rotationZ = turn }.clip(CircleShape)
                if (bmp != null) Image(bmp, null, label, contentScale = ContentScale.Crop)
                else Box(label.background(Color(0xFF5B3BE8)), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.io_musical_note), null, tint = Color.White, modifier = Modifier.size(d * 0.14f)) }
                Box(Modifier.size(10.dp).clip(CircleShape).background(Color.Black))
            }
        }
        val words: @Composable (Boolean) -> Unit = { center ->
            Column(horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start) {
                Text(hm(now), style = big(if (wide) 72.dp else 64.dp), color = Color.White)
                Text(day(now), style = M.t.callout, color = Color.White.copy(alpha = 0.65f))
                Spacer(Modifier.height(18.dp))
                SongLine(center = center)
            }
        }
        if (wide) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) { record(); Spacer(Modifier.width(36.dp)); Box(Modifier.weight(1f)) { words(false) } }
        else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) { record(); Spacer(Modifier.height(28.dp)); words(true) }
    }
}

/** Percent, and a bolt while it charges. */
@Composable
private fun Battery(modifier: Modifier) {
    val p by com.mouara.music.core.Phone.battery.collectAsState(); val on by com.mouara.music.core.Phone.charging.collectAsState()
    if (p < 0) return
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (on) { Icon(painterResource(R.drawable.ic_zap), tr("Sedang dicas", "Charging"), tint = Color(0xFF30D158), modifier = Modifier.size(15.dp)); Spacer(Modifier.width(4.dp)) }
        Text("$p%", style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = if (p <= 15 && !on) Color(0xFFFF6B5E) else Color.White.copy(alpha = 0.6f))
    }
}

/** A clock with hands. */
@Composable
private fun HandsFace(now: Long, a: Color, b: Color) {
    val cal = remember(now / 1000) { java.util.Calendar.getInstance().apply { timeInMillis = now } }
    val h = cal.get(java.util.Calendar.HOUR); val m = cal.get(java.util.Calendar.MINUTE); val s = cal.get(java.util.Calendar.SECOND); val secs = Fx.deskSeconds.now()
    BoxWithConstraints(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
        val wide = maxWidth > maxHeight; val d = minOf(maxWidth * (if (wide) 0.5f else 0.86f), maxHeight * (if (wide) 0.94f else 0.56f))
        val face: @Composable () -> Unit = {
            Canvas(Modifier.size(d)) {
                val r = size.minDimension / 2
                fun at(turn: Float, far: Float): Offset { val x = (turn * 2 * Math.PI - Math.PI / 2); return center + Offset((kotlin.math.cos(x) * far).toFloat(), (kotlin.math.sin(x) * far).toFloat()) }
                for (i in 0 until 60) { val big = i % 5 == 0; drawLine(Color.White.copy(alpha = if (big) 0.85f else 0.25f), at(i / 60f, r * (if (big) 0.88f else 0.93f)), at(i / 60f, r * 0.98f), (if (big) 3f else 1.4f).dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round) }
                drawLine(Color.White, center, at((h + m / 60f) / 12f, r * 0.50f), 9.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(androidx.compose.ui.graphics.lerp(a, Color.White, 0.5f), center, at((m + s / 60f) / 60f, r * 0.76f), 6.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
                if (secs) drawLine(androidx.compose.ui.graphics.lerp(b, Color.White, 0.2f), at(s / 60f + 0.5f, r * 0.14f), at(s / 60f, r * 0.84f), 2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
                drawCircle(Color.White, 6.dp.toPx()); drawCircle(Color.Black, 2.4.dp.toPx())
            }
        }
        val words: @Composable () -> Unit = { Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(day(now), style = M.t.title3, color = Color.White.copy(alpha = 0.7f)); Spacer(Modifier.height(14.dp)); SongLine(center = true) } }
        if (wide) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) { face(); Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { words() } }
        else Column(horizontalAlignment = Alignment.CenterHorizontally) { face(); Spacer(Modifier.height(26.dp)); words() }
    }
}

@Composable
private fun LyricFace(now: Long) {
    val lyrics by NowPlaying.lyrics.collectAsState()
    val line by NowPlaying.line.collectAsState()
    val l = lyrics
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 20.dp)) {
        val h = minOf(maxWidth * 0.085f, maxHeight * 0.15f).coerceAtLeast(24.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SongLine(Modifier.weight(1f))
            Text(hm(now), style = M.t.title1.copy(fontWeight = FontWeight.Bold), color = Color.White.copy(alpha = 0.8f))
        }
        Column(Modifier.align(Alignment.Center).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val text = when {
                l == null || !l.synced -> tr("Tiada lirik berjadual untuk lagu ini", "No timed lyrics for this song")
                line < 0 -> "♪"
                else -> l.lines.getOrNull(line)?.text?.ifBlank { "♪" } ?: "♪"
            }
            Crossfade(text, animationSpec = tween(380), label = "line") { t ->
                Text(t, style = big(h).copy(textAlign = TextAlign.Center, lineHeight = with(LocalDensity.current) { (h * 1.25f).toSp() }), color = Color.White, modifier = Modifier.fillMaxWidth(), maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(18.dp))
            if (l != null && l.synced) Text(NowPlaying.nextLineText(), style = M.t.title2.copy(textAlign = TextAlign.Center), color = Color.White.copy(alpha = 0.35f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
