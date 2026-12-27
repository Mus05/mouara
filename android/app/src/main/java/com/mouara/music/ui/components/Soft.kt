package com.mouara.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.mouara.music.core.Prefs
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Round

/** On and off: a soft pill whose knob stretches as it slides across. */
@Composable
fun SoftToggle(on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val c = M.c
    val x by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.68f, stiffness = 420f), label = "toggle")
    val track by animateColorAsState(if (on) c.accent else c.chip, tween(200), label = "track")
    val knob by animateColorAsState(if (on) c.onAccent else c.text3, tween(200), label = "knob")
    Box(modifier.size(54.dp, 32.dp).clip(Capsule()).background(track).pressable({ onChange(!on) }).semantics { role = Role.Switch }, contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier.padding(horizontal = 5.dp).size(22.dp).graphicsLayer {
                translationX = x * 22.dp.toPx()
                scaleX = 1f + 0.55f * (1f - kotlin.math.abs(2f * x - 1f)).coerceIn(0f, 1f)
            }.clip(CircleShape).background(knob),
        )
    }
}

/**
 * A thick, knobless bar that swells under the finger. [value] is 0..1; [onChange] follows the finger and [onDone] is
 * called with the last value when it lifts. A tap jumps there.
 */
@Composable
fun SoftSlider(
    value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, height: Dp = 10.dp,
    fill: Color = M.c.accent, track: Color = M.c.chip, onDone: (Float) -> Unit = {},
) {
    var dragging by remember { mutableStateOf(false) }
    val thick by animateDpAsState(if (dragging) height * 1.7f else height, spring(dampingRatio = 0.6f, stiffness = 500f), label = "thick")
    val change by rememberUpdatedState(onChange); val done by rememberUpdatedState(onDone)
    Box(
        modifier.fillMaxWidth().height(34.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f) }
            .pointerInput(Unit) { detectTapGestures { o -> val f = (o.x / size.width).coerceIn(0f, 1f); change(f); done(f) } }
            .pointerInput(Unit) {
                var last = 0f
                detectHorizontalDragGestures(onDragStart = { dragging = true }, onDragEnd = { dragging = false; done(last) }, onDragCancel = { dragging = false; done(last) }) { ch, _ ->
                    last = (ch.position.x / size.width).coerceIn(0f, 1f); change(last)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(thick).clip(Capsule()).background(track)) {
            Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(thick).clip(Capsule()).background(fill))
        }
    }
}

/**
 * A whole tile that is its own slider: the name and the value lie on it and the tile fills up. It moves with the finger
 * (not to it), so scrolling past never changes anything; a gentle tick marks [detent] on the way.
 */
@Composable
fun PillSlider(icon: Int, title: String, value: Int, range: IntRange, label: String, modifier: Modifier = Modifier, detent: Int? = null, onChange: (Int) -> Unit) {
    val c = M.c
    val haptic = LocalHapticFeedback.current
    val span = (range.last - range.first).coerceAtLeast(1)
    val change by rememberUpdatedState(onChange); val now by rememberUpdatedState(value)
    var dragging by remember { mutableStateOf(false) }
    var pos by remember { mutableFloatStateOf(0f) }
    val shown by animateFloatAsState((value - range.first).toFloat() / span, spring(dampingRatio = 0.9f, stiffness = if (dragging) 4000f else 300f), label = "pill")
    val swell by animateFloatAsState(if (dragging) 1.015f else 1f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "swell")
    val long = label.length > 12
    Box(
        modifier.graphicsLayer { scaleX = swell; scaleY = swell }.fillMaxWidth().heightIn(min = 72.dp).clip(Round.m).background(c.card)
            .pointerInput(range) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true; pos = now.toFloat() }, onDragEnd = { dragging = false }, onDragCancel = { dragging = false },
                ) { ch, d ->
                    ch.consume()
                    val before = now
                    pos = (pos + d / size.width * span).coerceIn(range.first.toFloat(), range.last.toFloat())
                    val v = Math.round(pos)
                    if (v != before) {
                        if (Prefs.haptics.value && (v == range.first || v == range.last || (detent != null && (before < detent) != (v < detent)))) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        change(v)
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        if (shown > 0.004f) Box(Modifier.matchParentSize()) { Box(Modifier.fillMaxWidth(shown.coerceIn(0.004f, 1f)).fillMaxHeight().clip(Round.m).background(c.soft)) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, tint = c.text, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = M.t.headline, color = c.text, maxLines = 1)
                if (long) Text(label, style = M.t.footnote, color = c.text2, maxLines = 2)
            }
            if (!long) Text(label, style = M.t.callout.copy(fontFeatureSettings = "tnum"), color = c.text, modifier = Modifier.padding(start = 12.dp))
        }
    }
}
