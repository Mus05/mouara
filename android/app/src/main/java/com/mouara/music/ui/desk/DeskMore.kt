package com.mouara.music.ui.desk

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Opt
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.playback.Alarms
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The next alarm, small, under a clock. */
@Composable
internal fun NextAlarm(now: Long) {
    val at = remember(now / 60_000) { Alarms.upcoming(now)?.first } ?: return
    if (at - now > 24 * 3600_000L) return
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Icon(painterResource(R.drawable.ic_sunrise), tr("Penggera", "Alarm"), tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(android.text.format.DateFormat.getTimeFormat(App.ctx).format(java.util.Date(at)), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = 0.6f)) }
}

/** Cards that fall over when the minute changes, as at an old railway station. */
@Composable
internal fun FlipFace(now: Long, time: String, date: String, song: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
        val parts = time.split(':'); val digits = parts.sumOf { it.length }; val w = minOf((maxWidth - 14.dp * parts.size - 6.dp * digits) / digits, (maxHeight - 130.dp).coerceAtLeast(70.dp) / 1.5f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) { parts.forEachIndexed { i, p -> if (i > 0) Spacer(Modifier.width(14.dp)); p.forEachIndexed { k, ch -> FlipCard(ch, w, "$i-$k-${p.length}"); if (k < p.lastIndex) Spacer(Modifier.width(6.dp)) } } }
            Spacer(Modifier.height(20.dp)); Text(date, style = M.t.title3.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = 0.7f)); NextAlarm(now); Spacer(Modifier.height(10.dp)); song()
        }
    }
}

@Composable
private fun FlipCard(ch: Char, w: Dp, key: String) {
    val turn = remember(key) { Animatable(1f) }; var old by remember(key) { mutableStateOf(ch) }; var shown by remember(key) { mutableStateOf(ch) }
    LaunchedEffect(ch) { if (ch != shown) { old = shown; shown = ch; if (Fx.moves) { turn.snapTo(0f); turn.animateTo(1f, tween(560, easing = FastOutSlowInEasing)) } } }
    val h = w * 1.45f
    @Composable fun half(c: Char, top: Boolean, m: Modifier = Modifier) = Box(m.size(w, h).drawWithContent { clipRect(0f, if (top) 0f else size.height / 2, size.width, if (top) size.height / 2 else size.height) { this@drawWithContent.drawContent() } }.clip(RoundedRectangle(w * 0.13f)).background(if (top) Color(0xFF26262D) else Color(0xFF1D1D23)), contentAlignment = Alignment.Center) { Text("$c", style = big(h * 0.74f), color = Color.White.copy(alpha = if (top) 0.94f else 1f), maxLines = 1) }
    Box(Modifier.size(w, h)) {
        val t = turn.value
        half(shown, true); half(if (t < 1f) old else shown, false)
        if (t < 0.5f) half(old, true, Modifier.graphicsLayer { rotationX = -180f * t; cameraDistance = 24f; transformOrigin = TransformOrigin(0.5f, 0.5f) })
        else if (t < 1f) half(shown, false, Modifier.graphicsLayer { rotationX = 180f * (1f - t); cameraDistance = 24f; transformOrigin = TransformOrigin(0.5f, 0.5f) })
        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(2.dp).background(Color.Black.copy(alpha = 0.75f)))
    }
}

/** Work and rest in turns. Goes on while the app lives, also with desk mode closed; a sound tells when to change. */
object Focus {
    val plans = listOf(25 to 5, 50 to 10, 15 to 3)
    var running by mutableStateOf(false); private set
    var resting by mutableStateOf(false); private set
    /** When this part ends; while it stands still, how much is left. */
    var ends by mutableLongStateOf(0L); private set
    var left by mutableLongStateOf(0L); private set
    var rounds by mutableIntStateOf(0); private set
    private var job: kotlinx.coroutines.Job? = null
    val plan: Pair<Int, Int> get() = plans.getOrElse(Opt.focusPlan.value) { plans[0] }
    val length: Long get() = (if (resting) plan.second else plan.first) * 60_000L
    fun remaining(now: Long) = (if (running) ends - now else left.takeIf { it > 0 } ?: length).coerceAtLeast(0)

    fun toggle(now: Long = System.currentTimeMillis()) { if (running) { left = remaining(now); running = false; job?.cancel() } else { ends = now + remaining(now); left = 0; running = true; job = App.scope.launch { while (running) { delay((ends - System.currentTimeMillis()).coerceAtLeast(50)); if (running && System.currentTimeMillis() >= ends) turn(System.currentTimeMillis()) } } } }
    internal fun turn(now: Long) { if (!resting) rounds++; resting = !resting; ends = now + length; Haptic.thump(); runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70).let { t -> t.startTone(ToneGenerator.TONE_PROP_BEEP2, 500); App.scope.launch { delay(900); t.release() } } } }
    fun reset() { running = false; job?.cancel(); resting = false; left = 0; ends = 0; rounds = 0 }
    fun nextPlan() { Opt.focusPlan.value = (Opt.focusPlan.value + 1) % plans.size; reset() }
}

@Composable
internal fun FocusFace(now: Long, time: String, a: Color, b: Color) {
    Opt.focusPlan.now(); val left = Focus.remaining(now); val part = 1f - left.toFloat() / Focus.length; val tone = lerp(if (Focus.resting) b else a, Color.White, 0.35f)
    BoxWithConstraints(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
        val wide = maxWidth > maxHeight; val d = minOf(maxWidth * (if (wide) 0.5f else 0.8f), maxHeight * (if (wide) 0.96f else 0.56f))
        val ring: @Composable () -> Unit = { Box(Modifier.size(d), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(8.dp)) { drawCircle(Color.White.copy(alpha = 0.12f), style = Stroke(9.dp.toPx())); drawArc(tone, -90f, 360f * part.coerceIn(0f, 1f), false, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round)) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (Focus.resting) tr("Rehat", "Rest") else tr("Fokus", "Focus"), style = M.t.title3, color = Color.White.copy(alpha = 0.7f)); Text("%d:%02d".format((left + 999) / 60_000, (left + 999) / 1000 % 60), style = big(d * 0.26f), color = Color.White, maxLines = 1)
                Text("● ".repeat(Focus.rounds.coerceAtMost(8)).trim().ifEmpty { "${Focus.plan.first} / ${Focus.plan.second}" }, style = M.t.callout, color = tone)
            }
        } }
        val keys: @Composable () -> Unit = { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(time, style = M.t.title2, color = Color.White.copy(alpha = 0.6f))
            Text(if (Focus.running) tr("Jeda", "Pause") else tr("Mula", "Start"), style = M.t.headline, color = Color.Black, modifier = Modifier.clip(Capsule()).background(Color.White).pressable({ Haptic.tap(); Focus.toggle() }).padding(horizontal = 34.dp, vertical = 14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { listOf("${Focus.plan.first} / ${Focus.plan.second}" to { Focus.nextPlan() }, tr("Mula semula", "Reset") to { Focus.reset() }).forEach { (n, go) -> Text(n, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = Color.White, modifier = Modifier.clip(Capsule()).background(Color.White.copy(alpha = 0.16f)).pressable({ Haptic.tick(); go() }).padding(horizontal = 18.dp, vertical = 10.dp)) } }
        } }
        if (wide) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) { ring(); Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { keys() } } else Column(horizontalAlignment = Alignment.CenterHorizontally) { ring(); Spacer(Modifier.height(24.dp)); keys() }
    }
}
