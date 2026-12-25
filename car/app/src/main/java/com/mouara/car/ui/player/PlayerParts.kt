package com.mouara.car.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.mouara.car.R
import com.mouara.car.core.Prefs
import com.mouara.car.core.formatTime
import com.mouara.car.core.tr
import com.mouara.car.playback.NowPlaying
import com.mouara.car.playback.PlayerConn
import com.mouara.car.ui.components.pressable
import com.mouara.car.ui.theme.M
import com.mouara.car.ui.theme.Mono
import kotlin.math.cos
import kotlin.math.sin

/** Slow, flowing gradient made from the artwork's colours (the "river" behind the player). */
@Composable
fun FlowBackground(colors: List<Int>, base: Color, modifier: Modifier = Modifier, animate: Boolean = true) {
    val t = rememberInfiniteTransition(label = "flow")
    val ph by if (animate) t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(26_000, easing = LinearEasing), RepeatMode.Restart), label = "p")
    else remember { mutableFloatStateOf(0.8f) }
    val cols = (colors.ifEmpty { listOf(0xFF6D5BD0.toInt()) } + colors).take(4).map { Color(it) }
    Canvas(modifier.fillMaxSize()) {
        drawRect(base)
        val w = size.width
        val h = size.height
        val r = maxOf(w, h) * 0.75f
        val centers = listOf(
            Offset(w * (0.25f + 0.15f * cos(ph)), h * (0.2f + 0.10f * sin(ph * 1.3f))),
            Offset(w * (0.80f + 0.12f * sin(ph * 0.8f)), h * (0.35f + 0.12f * cos(ph))),
            Offset(w * (0.30f + 0.18f * sin(ph * 1.1f)), h * (0.75f + 0.08f * cos(ph * 0.7f))),
            Offset(w * (0.85f + 0.10f * cos(ph * 1.4f)), h * (0.90f + 0.06f * sin(ph))),
        )
        cols.forEachIndexed { i, c ->
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.85f), c.copy(alpha = 0f)), centers[i], r), r, centers[i])
        }
    }
}

/** Apple-style scrubber: thin capsule that thickens while dragging, times and codec badge below. */
@Composable
fun Scrubber(fg: Color, modifier: Modifier = Modifier, compact: Boolean = false) {
    val pos by NowPlaying.position.collectAsState()
    val dur by NowPlaying.duration.collectAsState()
    val badge by NowPlaying.badge.collectAsState()
    val showCodec by Prefs.showCodec.flow.collectAsState()
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(0f) }
    val frac = if (dragging) dragFrac else if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val thick by animateDpAsState(if (dragging) 11.dp else 6.dp, label = "t")
    Column(modifier.fillMaxWidth()) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(36.dp)
                .pointerInput(dur) {
                    detectTapGestures { o -> if (dur > 0) PlayerConn.seek((o.x / size.width * dur).toLong()) }
                }
                .pointerInput(dur) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragging = true; dragFrac = (o.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { if (dur > 0) PlayerConn.seek((dragFrac * dur).toLong()); dragging = false },
                        onDragCancel = { dragging = false },
                    ) { ch, _ -> dragFrac = (ch.position.x / size.width).coerceIn(0f, 1f) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(thick).clip(Capsule()).background(fg.copy(alpha = 0.22f))) {
                Box(Modifier.fillMaxWidth(frac).height(thick).background(fg.copy(alpha = if (dragging) 0.95f else 0.78f)))
            }
        }
        if (!compact) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val shown = if (dragging) (dragFrac * dur).toLong() else pos
            Text(formatTime(shown), style = M.t.caption.copy(fontFamily = Mono, fontSize = 11.5.sp), color = fg.copy(alpha = 0.65f), modifier = Modifier.weight(1f))
            if (showCodec && badge.isNotBlank()) Text(
                badge, style = M.t.caption, color = fg.copy(alpha = 0.7f),
                modifier = Modifier.border(0.8.dp, fg.copy(alpha = 0.35f), Capsule()).padding(horizontal = 10.dp, vertical = 2.dp),
            )
            Text("-" + formatTime((dur - shown).coerceAtLeast(0)), style = M.t.caption.copy(fontFamily = Mono, fontSize = 11.5.sp), color = fg.copy(alpha = 0.65f),
                modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

@Composable
fun Controls(fg: Color, modifier: Modifier = Modifier, big: Dp = 64.dp, showSideButtons: Boolean = true) {
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    val shuffle by PlayerConn.shuffle.collectAsState()
    val repeat by PlayerConn.repeat.collectAsState()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        if (showSideButtons) SmallIcon(R.drawable.ic_shuffle, if (shuffle) fg else fg.copy(alpha = 0.5f), active = shuffle, fg = fg) { PlayerConn.toggleShuffle() }
        BigIcon(R.drawable.io_play_back, fg, big * 0.62f) { PlayerConn.prev() }
        Box(Modifier.size(big).clip(CircleShape).pressable({ PlayerConn.toggle() }), contentAlignment = Alignment.Center) {
            if (buffering && !playing) androidx.compose.material3.CircularProgressIndicator(color = fg, strokeWidth = 3.dp, modifier = Modifier.size(big * 0.6f))
            else Icon(
                painterResource(if (playing) R.drawable.io_pause else R.drawable.io_play), null, tint = fg,
                modifier = Modifier.size(big * 0.78f).graphicsLayer { translationX = if (playing) 0f else 3f },
            )
        }
        BigIcon(R.drawable.io_play_forward, fg, big * 0.62f) { PlayerConn.next() }
        if (showSideButtons) SmallIcon(if (repeat == 2) R.drawable.ic_repeat_1 else R.drawable.ic_repeat, if (repeat != 0) fg else fg.copy(alpha = 0.5f), active = repeat != 0, fg = fg) { PlayerConn.cycleRepeat() }
    }
}

@Composable
private fun BigIcon(icon: Int, tint: Color, size: Dp, onClick: () -> Unit) {
    Box(Modifier.size(size * 1.5f).clip(CircleShape).pressable(onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(size))
    }
}

@Composable
fun SmallIcon(icon: Int, tint: Color, active: Boolean = false, fg: Color = tint, size: Dp = 26.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(58.dp).clip(CircleShape).background(if (active) fg.copy(alpha = 0.14f) else Color.Transparent).pressable(onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(size)) }
}

/** System media volume, kept in sync with the hardware buttons. */
@Composable
fun VolumeRow(fg: Color, modifier: Modifier = Modifier) {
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
    var dragging by remember { mutableStateOf(false) }
    val thick by animateDpAsState(if (dragging) 10.dp else 6.dp, label = "v")
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_volume), null, tint = fg.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
        BoxWithConstraints(
            Modifier.weight(1f).padding(horizontal = 12.dp).height(26.dp)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(onDragStart = { dragging = true }, onDragEnd = { dragging = false }) { ch, _ ->
                        val v = ((ch.position.x / size.width) * max).toInt().coerceIn(0, max)
                        if (v != vol) { vol = v; am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { o -> val v = ((o.x / size.width) * max).toInt().coerceIn(0, max); vol = v; am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(thick).clip(Capsule()).background(fg.copy(alpha = 0.22f))) {
                Box(Modifier.fillMaxWidth(vol.toFloat() / max).height(thick).background(fg.copy(alpha = 0.8f)))
            }
        }
        Icon(painterResource(R.drawable.ic_volume_2), null, tint = fg.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Icon(
            painterResource(if (bt) R.drawable.ic_bluetooth else R.drawable.ic_speaker), null, tint = fg.copy(alpha = 0.85f),
            modifier = Modifier.size(22.dp).pressable({ openOutputSwitcher(ctx) }),
        )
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

/** Segmented glass switch (Audio | Video), as in the reference. */
@Composable
fun AudioVideoSwitch(video: Boolean, fg: Color, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.height(38.dp).clip(Capsule()).background(fg.copy(alpha = 0.12f)).border(0.6.dp, fg.copy(alpha = 0.25f), Capsule()).padding(3.dp),
    ) {
        listOf(false to tr("Audio", "Audio"), true to "Video").forEach { (v, label) ->
            val sel = v == video
            Box(
                Modifier.width(96.dp).fillMaxSize().clip(Capsule()).background(if (sel) Color.White.copy(alpha = if (fg == Color.White) 0.22f else 0.9f) else Color.Transparent)
                    .pressable({ onChange(v) }),
                contentAlignment = Alignment.Center,
            ) { Text(label, style = M.t.callout.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium), color = if (sel && fg != Color.White) Color.Black else fg.copy(alpha = if (sel) 1f else 0.75f)) }
        }
    }
}

/** One-line lyric preview under the title: the sung part fills in, like the reference. */
@Composable
fun LyricPreview(fg: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val lyrics by NowPlaying.lyrics.collectAsState()
    val line by NowPlaying.line.collectAsState()
    val pos by NowPlaying.position.collectAsState()
    val l = lyrics ?: return
    if (!l.synced) return
    val idx = line.coerceAtLeast(0)
    val cur = l.lines.getOrNull(idx) ?: return
    val words = com.mouara.car.lyrics.LyricsParser.wordsWithSpaces(cur)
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
    Text("☾ " + formatTime(at - now), style = M.t.caption, color = fg.copy(alpha = 0.8f), modifier = Modifier.padding(top = 4.dp))
}
