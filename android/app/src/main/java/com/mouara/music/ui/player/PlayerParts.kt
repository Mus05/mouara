package com.mouara.music.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.runtime.derivedStateOf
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
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.ui.alive.PlayPauseIcon
import com.mouara.music.ui.alive.RollTime
import com.mouara.music.ui.alive.SlideIn
import com.mouara.music.ui.alive.Spinner
import com.mouara.music.ui.alive.bassGlow
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import kotlinx.coroutines.launch
import com.mouara.music.core.formatTime
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Mono
import kotlin.math.cos
import kotlin.math.sin

/** Slow, flowing gradient made from the artwork's colours (the "river" behind the player). */
@Composable
fun FlowBackground(colors: List<Int>, base: Color, modifier: Modifier = Modifier, animate: Boolean = true, beat: () -> Float = { 0f }) {
    val speed = Fx.bgSpeed.now()
    val ph by if (animate && speed > 0) com.mouara.music.ui.alive.drifting(0f, (2 * Math.PI).toFloat(), 26_000 * 100 / speed)
    else remember { mutableFloatStateOf(0.8f) }
    val melt = Fx.on(Fx.melt)
    val raw = (colors.ifEmpty { listOf(0xFF6D5BD0.toInt()) } + colors).let { l -> if (melt && l.size in 1..3) l + l + l else l }.take(4).map { Color(it) }
    // Four fixed places, so every colour melts into the one that takes its place.
    val cols = if (!melt) raw else raw.map { androidx.compose.animation.animateColorAsState(it, androidx.compose.animation.core.tween(1500), label = "flow").value }
    val ground = if (!melt) base else androidx.compose.animation.animateColorAsState(base, androidx.compose.animation.core.tween(1500), label = "ground").value
    Canvas(modifier.fillMaxSize()) {
        drawRect(ground)
        val w = size.width
        val h = size.height
        val r = maxOf(w, h) * (0.75f + 0.13f * beat()) // the colours breathe with the bass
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
    val look = Fx.scrubStyle.now(); val total = Fx.timeTotal.now()
    val frac = if (dragging) dragFrac else if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val thick by animateDpAsState(if (dragging) 11.dp else 6.dp, label = "t")
    Column(modifier.fillMaxWidth()) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(26.dp)
                .pointerInput(dur) {
                    detectTapGestures { o -> if (dur > 0) PlayerConn.seek((o.x / size.width * dur).toLong()) }
                }
                .pointerInput(dur) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragging = true; dragFrac = (o.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { if (dur > 0) PlayerConn.seek((dragFrac * dur).toLong()); dragging = false },
                        onDragCancel = { dragging = false },
                    ) { ch, _ ->
                        val to = (ch.position.x / size.width).coerceIn(0f, 1f)
                        if (notch(to) != notch(dragFrac) || (to != dragFrac && (to == 0f || to == 1f))) Haptic.tick()
                        dragFrac = to
                    }
                }
                .semantics { contentDescription = tr("Masa lagu", "Song time"); progressBarRangeInfo = ProgressBarRangeInfo(frac, 0f..1f); setProgress { v -> if (dur > 0) PlayerConn.seek((v * dur).toLong()); true } },
            contentAlignment = Alignment.CenterStart,
        ) {
            if (look != "plain") FancyLine(look, frac, fg, dragging)
            else Box(Modifier.fillMaxWidth().height(thick).clip(Capsule()).background(fg.copy(alpha = 0.22f))) {
                Box(Modifier.fillMaxWidth(frac).height(thick).background(fg.copy(alpha = if (dragging) 0.95f else 0.78f)))
            }
            ScrubExtras(frac, dragging, dur, fg, thick)
        }
        if (!compact) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val shown = if (dragging) (dragFrac * dur).toLong() else pos
            RollTime(formatTime(shown), M.t.caption.copy(fontFamily = Mono, fontSize = 11.5.sp), fg.copy(alpha = 0.65f), Modifier.weight(1f), still = dragging)
            if (showCodec && badge.isNotBlank()) Row(
                Modifier.clip(Capsule()).border(0.8.dp, fg.copy(alpha = 0.35f), Capsule()).pressable({ qualitySheet() }).padding(horizontal = 11.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (superbOn()) Icon(painterResource(R.drawable.ic_gem), null, tint = fg.copy(alpha = 0.85f), modifier = Modifier.padding(end = 5.dp).size(12.dp))
                Text(badge, style = M.t.caption.copy(fontWeight = FontWeight.SemiBold), color = fg.copy(alpha = 0.8f))
                Icon(painterResource(R.drawable.ic_chevron_down), tr("Kualiti", "Quality"), tint = fg.copy(alpha = 0.6f), modifier = Modifier.padding(start = 3.dp).size(12.dp))
            }
            // Tapped, it changes between what is left and the whole length.
            RollTime(if (total) formatTime(dur) else "-" + formatTime((dur - shown).coerceAtLeast(0)), M.t.caption.copy(fontFamily = Mono, fontSize = 11.5.sp), fg.copy(alpha = 0.65f),
                Modifier.weight(1f).pointerInput(Unit) { detectTapGestures { Fx.timeTotal.value = !Fx.timeTotal.value; Haptic.tick() } }, end = true, still = dragging)
        }
    }
}

@Composable
fun Controls(fg: Color, modifier: Modifier = Modifier, big: Dp = 64.dp, showSideButtons: Boolean = true) {
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    val shuffle by PlayerConn.shuffle.collectAsState()
    val repeat by PlayerConn.repeat.collectAsState()
    val large = Fx.bigControls.now(); val jumps = Fx.jumpButtons.now()
    val main = if (large) big * 1.18f else big
    val tight = large || (jumps && showSideButtons)
    val side = if (jumps && showSideButtons) 36.dp else if (large) 48.dp else 42.dp
    val levels = LocalLevels.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        if (showSideButtons) SmallIcon(R.drawable.ic_shuffle, if (shuffle) fg else fg.copy(alpha = 0.5f), active = shuffle, fg = fg, label = tr("Rawak", "Shuffle"), spin = 180f, box = side) { PlayerConn.toggleShuffle() }
        if (jumps) JumpButton(-1, fg)
        SkipButton(R.drawable.io_play_back, tr("Lagu sebelum", "Previous song"), fg, main * 0.62f, -1, tight) { PlayerConn.prev() }
        Box(Modifier.bassGlow(Fx.on(Fx.playGlow) && playing && levels != null, fg) { levels?.let { it.frame; it.beat } ?: 0f }.size(main).clip(CircleShape).pressable({ Haptic.tap(); PlayerConn.toggle() }), contentAlignment = Alignment.Center) {
            if (buffering && !playing) Spinner(fg, main * 0.6f, 3.dp)
            else PlayPauseIcon(playing, fg, main * 0.78f, 3f)
        }
        SkipButton(R.drawable.io_play_forward, tr("Lagu seterusnya", "Next song"), fg, main * 0.62f, 1, tight) { PlayerConn.next() }
        if (jumps) JumpButton(1, fg)
        if (showSideButtons) SmallIcon(if (repeat == 2) R.drawable.ic_repeat_1 else R.drawable.ic_repeat, if (repeat != 0) fg else fg.copy(alpha = 0.5f), active = repeat != 0, fg = fg, label = tr("Ulang", "Repeat"), spin = 360f, box = side) { PlayerConn.cycleRepeat() }
    }
}

@Composable
fun SmallIcon(icon: Int, tint: Color, active: Boolean = false, fg: Color = tint, size: Dp = 22.dp, label: String? = null, spin: Float = 0f, box: Dp = 42.dp, onClick: () -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope(); val turn = remember { androidx.compose.animation.core.Animatable(0f) }
    Box(
        Modifier.size(box).clip(CircleShape).background(if (active) fg.copy(alpha = 0.14f) else Color.Transparent).pressable({
            if (label != null) Haptic.tap()
            if (spin != 0f && Fx.live(Fx.iconMorph)) scope.launch { turn.snapTo(-spin); turn.animateTo(0f, androidx.compose.animation.core.spring(0.72f, 180f)) }
            onClick()
        }),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), label, tint = tint, modifier = Modifier.size(size).graphicsLayer { if (spin == 180f) rotationX = turn.value else rotationZ = turn.value }) }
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
    var before by remember { mutableIntStateOf(0) }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        VolumeIcon(vol.toFloat() / max, fg, vol == 0) {
            Haptic.tap()
            val to = if (vol > 0) { before = vol; 0 } else before.takeIf { it > 0 } ?: (max / 3).coerceAtLeast(1)
            vol = to; am.setStreamVolume(AudioManager.STREAM_MUSIC, to, 0)
        }
        BoxWithConstraints(
            Modifier.weight(1f).padding(horizontal = 12.dp).height(26.dp)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(onDragStart = { dragging = true }, onDragEnd = { dragging = false }) { ch, _ ->
                        val v = ((ch.position.x / size.width) * max).toInt().coerceIn(0, max)
                        if (v != vol) { vol = v; Haptic.tick(); am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }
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
        LoudIcon(vol.toFloat() / max, fg)
        Spacer(Modifier.width(10.dp))
        Icon(
            painterResource(if (bt) R.drawable.ic_bluetooth else R.drawable.ic_speaker), tr("Peranti bunyi", "Sound device"), tint = fg.copy(alpha = 0.85f),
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

/** One-line lyric preview under the title: the sung part fills in, like the reference. */
@Composable
fun LyricPreview(fg: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val lyrics by NowPlaying.lyrics.collectAsState()
    val line by NowPlaying.line.collectAsState()
    val clock = com.mouara.music.playback.rememberPlaybackClock()
    val l = lyrics ?: return
    if (!l.synced) return
    SlideIn(line.coerceAtLeast(0), Fx.on(Fx.previewSlide)) { idx -> PreviewLine(l, idx, line >= 0, fg, clock, onClick, modifier) }
}

@Composable
private fun PreviewLine(l: com.mouara.music.lyrics.Lyrics, idx: Int, on: Boolean, fg: Color, clock: androidx.compose.runtime.State<Long>, onClick: () -> Unit, modifier: Modifier) {
    val cur = l.lines.getOrNull(idx) ?: return
    val words = remember(cur) { com.mouara.music.lyrics.LyricsParser.wordsWithSpaces(cur) }
    // How much is sung, in words or letters: the text is set anew only when that changes, not on every frame.
    val sungPart by remember(cur, on) {
        derivedStateOf {
            val pos = clock.value
            if (!on) 0
            else if (words.isNotEmpty()) words.count { pos >= it.start }
            else if (cur.end > cur.start) (cur.text.length * ((pos - cur.start).toFloat() / (cur.end - cur.start)).coerceIn(0f, 1f)).toInt() else 0
        }
    }
    val text = androidx.compose.ui.text.buildAnnotatedString {
        if (words.isNotEmpty() && on) {
            val upTo = if (sungPart > 0) words.map { it.start }.sorted()[(sungPart - 1).coerceAtMost(words.size - 1)] else Long.MIN_VALUE
            words.forEach { w -> withStyle(androidx.compose.ui.text.SpanStyle(color = if (w.start <= upTo) fg else fg.copy(alpha = 0.45f))) { append(w.text) } }
        } else {
            val cut = sungPart
            withStyle(androidx.compose.ui.text.SpanStyle(color = fg)) { append(cur.text.take(cut)) }
            withStyle(androidx.compose.ui.text.SpanStyle(color = fg.copy(alpha = 0.45f))) { append(cur.text.drop(cut)) }
        }
    }
    Row(modifier.fillMaxWidth().pressable(onClick), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = M.t.headline.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = fg.copy(alpha = 0.5f), modifier = Modifier.padding(start = 4.dp).size(16.dp))
    }
}
