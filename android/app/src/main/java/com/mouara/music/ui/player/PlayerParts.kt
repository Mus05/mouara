package com.mouara.music.ui.player

import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.formatTime
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.SoftSlider
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.asLight
import com.mouara.music.ui.theme.figures
import com.mouara.music.ui.theme.onAccent
import kotlin.math.cos
import kotlin.math.sin

/** The room's own colour with the cover's other colours as slow, faint pools of light that breathe with the bass. */
@Composable
fun FlowBackground(colors: List<Int>, base: Color, modifier: Modifier = Modifier, strength: Float = 0.4f, animate: Boolean = true, beat: () -> Float = { 0f }) {
    val t = rememberInfiniteTransition(label = "flow")
    val ph by if (animate) t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(48_000, easing = LinearEasing), RepeatMode.Restart), label = "p")
    else remember { mutableFloatStateOf(0.8f) }
    val cols = (colors.ifEmpty { listOf(0xFF6D5BD0.toInt()) } + colors).take(4).map { Color(it).asLight(base.luminance() < 0.3f) }
    Canvas(modifier.fillMaxSize()) {
        drawRect(base)
        val w = size.width
        val h = size.height
        val r = maxOf(w, h) * (0.62f + 0.07f * beat()) // the colours breathe with the bass
        val centers = listOf(
            Offset(w * (0.25f + 0.15f * cos(ph)), h * (0.2f + 0.10f * sin(ph * 1.3f))),
            Offset(w * (0.80f + 0.12f * sin(ph * 0.8f)), h * (0.35f + 0.12f * cos(ph))),
            Offset(w * (0.30f + 0.18f * sin(ph * 1.1f)), h * (0.52f + 0.08f * cos(ph * 0.7f))),
            Offset(w * (0.85f + 0.10f * cos(ph * 1.4f)), h * (0.66f + 0.06f * sin(ph))),
        )
        cols.forEachIndexed { i, c ->
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = strength), c.copy(alpha = 0f)), centers[i], r), r, centers[i])
        }
        drawRect(Brush.verticalGradient(0.30f to base.copy(alpha = 0f), 1f to base.copy(alpha = 0.86f)))
    }
}

/** A thick soft bar that swells under the finger; times and the quality below. */
@Composable
fun Scrubber(fg: Color, modifier: Modifier = Modifier, compact: Boolean = false, fill: Color = fg, track: Color = fg.copy(alpha = 0.22f)) {
    val pos by NowPlaying.position.collectAsState()
    val dur by NowPlaying.duration.collectAsState()
    val badge by NowPlaying.badge.collectAsState()
    val showCodec by Prefs.showCodec.flow.collectAsState()
    var drag by remember { mutableFloatStateOf(-1f) } // where the finger is, or -1
    val dim = fg.copy(alpha = fg.alpha * 0.74f)
    Column(modifier.fillMaxWidth()) {
        SoftSlider(
            if (drag >= 0f) drag else if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f, { drag = it }, height = 7.dp, fill = fill, track = track,
        ) { f -> if (dur > 0) PlayerConn.seek((f * dur).toLong()); drag = -1f }
        if (!compact) Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            val shown = if (drag >= 0f) (drag * dur).toLong() else pos
            Text(formatTime(shown), style = M.t.caption.figures(), color = dim, modifier = Modifier.weight(1f))
            if (showCodec && badge.isNotBlank()) Row(
                Modifier.clip(Capsule()).pressable({ qualitySheet() }).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (superbOn()) Icon(painterResource(R.drawable.ic_gem), null, tint = dim, modifier = Modifier.padding(end = 5.dp).size(12.dp))
                Text(badge, style = M.t.caption, color = dim)
                Icon(painterResource(R.drawable.ic_chevron_down), tr("Kualiti", "Quality"), tint = dim, modifier = Modifier.padding(start = 3.dp).size(12.dp))
            }
            Text("-" + formatTime((dur - shown).coerceAtLeast(0)), style = M.t.caption.figures(), color = dim, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

/** The transport. The middle button is round while the music plays and softens to a cushion while it rests. */
@Composable
fun Controls(fg: Color, modifier: Modifier = Modifier, big: Dp = 64.dp, showSideButtons: Boolean = true, fill: Color = fg, ink: Color = onAccent(fill)) {
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    val shuffle by PlayerConn.shuffle.collectAsState()
    val repeat by PlayerConn.repeat.collectAsState()
    val round by animateFloatAsState(if (playing) 0.50f else 0.36f, spring(dampingRatio = 0.5f, stiffness = 320f), label = "round")
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        if (showSideButtons) SmallIcon(R.drawable.ic_shuffle, fg.copy(alpha = 0.66f), active = shuffle, fg = fg) { PlayerConn.toggleShuffle() }
        BigIcon(R.drawable.io_play_skip_back, fg, big * 0.36f, -1) { PlayerConn.prev() }
        Box(Modifier.pressable({ PlayerConn.toggle() }).size(big).clip(RoundedCornerShape(big * round.coerceIn(0.2f, 0.5f))).background(fill), contentAlignment = Alignment.Center) {
            if (buffering && !playing) androidx.compose.material3.CircularProgressIndicator(color = ink, strokeWidth = 2.dp, modifier = Modifier.size(big * 0.42f))
            else AnimatedContent(playing, transitionSpec = {
                (scaleIn(spring(dampingRatio = 0.5f, stiffness = 500f), initialScale = 0.4f) + fadeIn(tween(110))) togetherWith (scaleOut(tween(110), targetScale = 0.4f) + fadeOut(tween(90)))
            }, label = "play") { on ->
                Icon(
                    painterResource(if (on) R.drawable.io_pause else R.drawable.io_play), if (on) tr("Jeda", "Pause") else tr("Main", "Play"), tint = ink,
                    modifier = Modifier.size(big * 0.40f).graphicsLayer { translationX = if (on) 0f else 3f },
                )
            }
        }
        BigIcon(R.drawable.io_play_skip_forward, fg, big * 0.36f, 1) { PlayerConn.next() }
        if (showSideButtons) SmallIcon(if (repeat == 2) R.drawable.ic_repeat_1 else R.drawable.ic_repeat, fg.copy(alpha = 0.66f), active = repeat != 0, fg = fg) { PlayerConn.cycleRepeat() }
    }
}

/** The original transport: large plain signs. Shuffle and repeat stay quiet at the sides until they are on. */
@Composable
fun PlainControls(fg: Color, big: Dp, modifier: Modifier = Modifier) {
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    val shuffle by PlayerConn.shuffle.collectAsState()
    val repeat by PlayerConn.repeat.collectAsState()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        SmallIcon(R.drawable.ic_shuffle, fg.copy(alpha = 0.72f), active = shuffle, fg = fg, size = 21.dp) { PlayerConn.toggleShuffle() }
        BigIcon(R.drawable.io_play_back, fg, big * 0.48f, -1) { PlayerConn.prev() }
        Box(Modifier.pressable({ PlayerConn.toggle() }).size(big), contentAlignment = Alignment.Center) {
            if (buffering && !playing) androidx.compose.material3.CircularProgressIndicator(color = fg, strokeWidth = 2.5.dp, modifier = Modifier.size(big * 0.5f))
            else com.mouara.music.ui.shell.PlayPause(playing, fg, big * 0.64f)
        }
        BigIcon(R.drawable.io_play_forward, fg, big * 0.48f, 1) { PlayerConn.next() }
        SmallIcon(if (repeat == 2) R.drawable.ic_repeat_1 else R.drawable.ic_repeat, fg.copy(alpha = 0.72f), active = repeat != 0, fg = fg, size = 21.dp) { PlayerConn.cycleRepeat() }
    }
}

/** Skip: the arrows give a small push in their own direction. */
@Composable
private fun BigIcon(icon: Int, tint: Color, size: Dp, dir: Int, onClick: () -> Unit) {
    val push = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(Modifier.size(maxOf(size * 1.9f, 48.dp)).clip(CircleShape).pressable({
        onClick()
        scope.launch { push.snapTo(1f); push.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 380f)) }
    }), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), if (dir < 0) tr("Lagu sebelum", "Previous song") else tr("Lagu seterusnya", "Next song"), tint = tint, modifier = Modifier.size(size).graphicsLayer { translationX = push.value * dir * 9.dp.toPx() })
    }
}

/** A small button; while it is on it rests on its own soft disc. */
@Composable
fun SmallIcon(icon: Int, tint: Color, active: Boolean = false, fg: Color = tint, size: Dp = 20.dp, onClick: () -> Unit) {
    val disc by animateFloatAsState(if (active) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 420f), label = "disc")
    Box(Modifier.size(44.dp).clip(CircleShape).pressable(onClick), contentAlignment = Alignment.Center) {
        if (disc > 0.01f) Box(Modifier.size(40.dp).graphicsLayer { scaleX = disc; scaleY = disc }.clip(CircleShape).background(fg.copy(alpha = 0.14f)))
        Icon(painterResource(icon), null, tint = if (active) fg else tint, modifier = Modifier.size(size))
    }
}

/** System media volume, kept in sync with the hardware buttons. */
@Composable
fun VolumeRow(fg: Color, modifier: Modifier = Modifier, height: Dp = 14.dp, fill: Color = M.c.accent, track: Color = M.c.chip) {
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var vol by remember { mutableIntStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    var bt by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { vol = am.getStreamVolume(AudioManager.STREAM_MUSIC); bt = isBluetooth(am) }
        }
        val f = IntentFilter("android.media.VOLUME_CHANGED_ACTION").apply { addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY) }
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED) else @Suppress("UnspecifiedRegisterReceiverFlag") ctx.registerReceiver(r, f)
        bt = isBluetooth(am)
        onDispose { runCatching { ctx.unregisterReceiver(r) } }
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_volume), null, tint = fg.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
        SoftSlider(vol.toFloat() / max, { f -> val v = Math.round(f * max).coerceIn(0, max); if (v != vol) { vol = v; am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) } }, Modifier.weight(1f).padding(horizontal = 14.dp), height = height, fill = fill, track = track)
        Icon(painterResource(if (bt) R.drawable.ic_bluetooth else R.drawable.ic_volume_2), null, tint = fg.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
    }
}

private fun isBluetooth(am: AudioManager): Boolean = runCatching {
    am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
    }
}.getOrDefault(false)

fun openOutputSwitcher(ctx: Context) {
    if (Build.VERSION.SDK_INT >= 34) {
        val ok = runCatching { android.media.MediaRouter2.getInstance(ctx).showSystemOutputSwitcher() }.getOrDefault(false)
        if (ok) return
    }
    runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

fun deviceName(ctx: Context): String {
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val bt = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }?.productName?.toString() }.getOrNull()
    return bt ?: (android.provider.Settings.Global.getString(ctx.contentResolver, "device_name") ?: Build.MODEL)
}

/** One-line lyric preview under the title: the sung part fills in, like the reference. */
@Composable
fun LyricPreview(fg: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val lyrics by NowPlaying.lyrics.collectAsState()
    val line by NowPlaying.line.collectAsState()
    val pos by com.mouara.music.playback.rememberPlaybackClock()
    val l = lyrics ?: return
    if (!l.synced) return
    val idx = line.coerceAtLeast(0)
    val cur = l.lines.getOrNull(idx) ?: return
    val words = com.mouara.music.lyrics.LyricsParser.wordsWithSpaces(cur)
    val text = androidx.compose.ui.text.buildAnnotatedString {
        if (words.isNotEmpty() && line >= 0) words.forEach { w ->
            val sung = pos >= w.start
            withStyle(androidx.compose.ui.text.SpanStyle(color = if (sung) fg else fg.copy(alpha = 0.45f))) { append(w.text) }
        } else {
            val frac = if (line >= 0 && cur.end > cur.start) ((pos - cur.start).toFloat() / (cur.end - cur.start)).coerceIn(0f, 1f) else 0f
            val cut = (cur.text.length * frac).toInt()
            withStyle(androidx.compose.ui.text.SpanStyle(color = fg)) { append(cur.text.take(cut)) }
            withStyle(androidx.compose.ui.text.SpanStyle(color = fg.copy(alpha = 0.45f))) { append(cur.text.drop(cut)) }
        }
    }
    Row(modifier.fillMaxWidth().pressable(onClick), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = M.t.headline.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = fg.copy(alpha = 0.5f), modifier = Modifier.padding(start = 4.dp).size(16.dp))
    }
}

/** Sleep timer countdown chip. */
@Composable
fun SleepChip(fg: Color) {
    val at by NowPlaying.sleepAt.collectAsState()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(at) { while (at > 0) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
    if (at <= 0) return
    Row(Modifier.clip(Capsule()).pressable({ com.mouara.music.ui.components.Actions.sleepTimer() }).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_moon), tr("Pemasa tidur", "Sleep timer"), tint = fg.copy(alpha = 0.8f), modifier = Modifier.size(14.dp))
        Text(formatTime(at - now), style = M.t.caption.figures(), color = fg.copy(alpha = 0.8f), modifier = Modifier.padding(start = 5.dp))
    }
}
