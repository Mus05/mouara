package com.mouara.car.ui.screens

import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.car.R
import com.mouara.car.core.Prefs
import com.mouara.car.core.tr
import com.mouara.car.playback.AudioFx
import com.mouara.car.ui.components.Overlay
import com.mouara.car.ui.components.pressable
import com.mouara.car.ui.settings.SGroup
import com.mouara.car.ui.settings.SIntSlider
import com.mouara.car.ui.settings.SLabel
import com.mouara.car.ui.settings.SRow
import com.mouara.car.ui.settings.SToggle
import com.mouara.car.ui.theme.M

/** Equalizer: drag each band up or down on the curve, or pick a preset and a sound style. */
@Composable
fun EqualizerScreen() {
    val c = M.c
    val ctx = LocalContext.current
    val bands by AudioFx.bands.collectAsState()
    val levels by AudioFx.levels.collectAsState()
    val range by AudioFx.range.collectAsState()
    val available by AudioFx.available.collectAsState()
    val on by Prefs.eqEnabled.flow.collectAsState()
    val preset by Prefs.eqPreset.flow.collectAsState()
    val style by Prefs.soundStyle.flow.collectAsState()

    LargeTitleScreen("Equalizer", actions = {}) {
        item(key = "switch") {
            SGroup {
                SToggle(R.drawable.ic_sliders_horizontal, tr("Equalizer", "Equalizer"), Prefs.eqEnabled, AudioFx.presetLabel(preset), divider = false) { AudioFx.setEnabled(it) }
            }
            if (!available) Text(
                tr("Mainkan lagu dahulu supaya equalizer dapat disambung pada bunyi.", "Play a song first so the equalizer can attach to the sound."),
                style = M.t.footnote, color = c.text2, modifier = Modifier.padding(horizontal = 32.dp, vertical = 4.dp),
            )
        }
        item(key = "curve") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().clip(RoundedRectangle(24.dp)).background(c.card).padding(vertical = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                    Text("+${range.second / 100} dB", style = M.t.caption, color = c.text3, modifier = Modifier.weight(1f))
                    Text(tr("Seret untuk ubah", "Drag to adjust"), style = M.t.caption, color = c.text3)
                }
                EqCurve(bands.size, levels, range, on) { i, l -> AudioFx.setBand(i, l) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    bands.forEach { hz ->
                        Text(
                            if (hz >= 1000) "${hz / 1000}k" else "$hz", style = M.t.caption2, color = c.text2,
                            textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text("${range.first / 100} dB", style = M.t.caption, color = c.text3, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp))
            }
        }
        item(key = "presets") {
            SLabel(tr("Pratetap", "Presets"))
            Chips(AudioFx.presets.keys.toList(), { AudioFx.presetLabel(it) }, { on && it == preset }) { AudioFx.applyPreset(it) }
        }
        item(key = "styles") {
            SLabel(tr("Gaya bunyi", "Sound style"))
            Chips(AudioFx.styles, { AudioFx.styleLabel(it) }, { it == style }) { AudioFx.setStyle(it) }
        }
        item(key = "effects") {
            SLabel(tr("Kesan", "Effects"))
            SGroup {
                SIntSlider(R.drawable.ic_speaker, tr("Bass", "Bass boost"), Prefs.bassBoost, 0..1000, labelOf = { "${it / 10}%" }) { AudioFx.setBass(it) }
                SIntSlider(R.drawable.ic_headphones, tr("Bunyi ruang", "Virtualizer"), Prefs.virtualizer, 0..1000, labelOf = { "${it / 10}%" }) { AudioFx.setVirtualizer(it) }
                SRow(R.drawable.ic_rotate_ccw, tr("Set semula", "Reset"), tr("Rata, tanpa bass dan ruang", "Flat, no bass or virtualizer")) {
                    AudioFx.applyPreset("Flat"); AudioFx.setBass(0); AudioFx.setVirtualizer(0); AudioFx.setStyle("Normal")
                }
                SRow(R.drawable.ic_external_link, tr("Equalizer sistem", "System equalizer"), divider = false) {
                    runCatching {
                        ctx.startActivity(
                            Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioFx.sessionId)
                                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, ctx.packageName)
                                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
                        )
                    }.onFailure { Overlay.toast(tr("Telefon ini tiada equalizer sistem", "This phone has no system equalizer")) }
                }
            }
        }
    }
}

@Composable
private fun <T> Chips(options: List<T>, label: (T) -> String, selected: (T) -> Boolean, onPick: (T) -> Unit) {
    val c = M.c
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options) { o ->
            val sel = selected(o)
            Text(
                label(o), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = if (sel) c.bg else c.text,
                modifier = Modifier.clip(Capsule()).background(if (sel) c.text else c.chip).pressable({ onPick(o) })
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            )
        }
    }
}

/**
 * One vertical capsule per band with a knob at its level, and a smooth curve flowing through the knobs.
 * Dragging anywhere in a band's column moves that band.
 */
@Composable
private fun EqCurve(n: Int, levels: List<Int>, range: Pair<Int, Int>, on: Boolean, onChange: (Int, Int) -> Unit) {
    val c = M.c
    val count = n.coerceAtLeast(1)
    val (lo, hi) = range
    var dragging by remember { mutableIntStateOf(-1) }
    val change by rememberUpdatedState(onChange)
    val dim by animateFloatAsState(if (on) 1f else 0.45f, label = "dim")
    Canvas(
        Modifier.fillMaxWidth().height(240.dp).padding(horizontal = 12.dp, vertical = 8.dp)
            .pointerInput(count, lo, hi) {
                val padY = 14.dp.toPx()
                fun bandAt(x: Float) = ((x / size.width) * count).toInt().coerceIn(0, count - 1)
                fun levelAt(y: Float): Int {
                    val f = 1f - ((y - padY) / (size.height - 2 * padY)).coerceIn(0f, 1f)
                    val raw = lo + f * (hi - lo)
                    return (Math.round(raw / 50f) * 50).coerceIn(lo, hi) // 0.5 dB steps
                }
                detectDragGestures(
                    onDragStart = { o -> dragging = bandAt(o.x); change(dragging, levelAt(o.y)) },
                    onDragEnd = { dragging = -1 },
                    onDragCancel = { dragging = -1 },
                ) { p, _ -> if (dragging >= 0) change(dragging, levelAt(p.position.y)) }
            }
            .pointerInput(count, lo, hi) {
                val padY = 14.dp.toPx()
                detectTapGestures { o ->
                    val i = ((o.x / size.width) * count).toInt().coerceIn(0, count - 1)
                    val f = 1f - ((o.y - padY) / (size.height - 2 * padY)).coerceIn(0f, 1f)
                    change(i, (Math.round((lo + f * (hi - lo)) / 50f) * 50).coerceIn(lo, hi))
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val padY = 14.dp.toPx()
        fun yFor(level: Int): Float {
            val f = if (hi == lo) 0.5f else (level - lo).toFloat() / (hi - lo)
            return padY + (1f - f) * (h - 2 * padY)
        }
        val zero = yFor(0)
        val col = w / count
        val pts = List(count) { i -> Offset(col * (i + 0.5f), yFor(levels.getOrElse(i) { 0 })) }

        // 0 dB guide.
        drawLine(c.text.copy(alpha = 0.12f), Offset(0f, zero), Offset(w, zero), 1.dp.toPx())

        // Band tracks with the filled part from 0 dB to the level.
        val trackW = 6.dp.toPx()
        pts.forEachIndexed { i, p ->
            drawRoundRect(c.text.copy(alpha = 0.07f), Offset(p.x - trackW / 2, padY), Size(trackW, h - 2 * padY), CornerRadius(trackW / 2))
            val top = minOf(p.y, zero)
            val len = kotlin.math.abs(p.y - zero)
            if (len > 0.5f) drawRoundRect(
                c.accent.copy(alpha = (if (i == dragging) 0.75f else 0.45f) * dim),
                Offset(p.x - trackW / 2, top), Size(trackW, len), CornerRadius(trackW / 2),
            )
        }

        // Smooth curve through the knobs (Catmull-Rom as cubic Béziers), with a soft fill under it.
        val ext = listOf(Offset(0f, pts.first().y)) + pts + listOf(Offset(w, pts.last().y))
        val curve = Path().apply {
            moveTo(ext[0].x, ext[0].y)
            for (i in 0 until ext.size - 1) {
                val p0 = ext[(i - 1).coerceAtLeast(0)]
                val p1 = ext[i]
                val p2 = ext[i + 1]
                val p3 = ext[(i + 2).coerceAtMost(ext.size - 1)]
                cubicTo(p1.x + (p2.x - p0.x) / 6, p1.y + (p2.y - p0.y) / 6, p2.x - (p3.x - p1.x) / 6, p2.y - (p3.y - p1.y) / 6, p2.x, p2.y)
            }
        }
        val fill = Path().apply { addPath(curve); lineTo(w, h); lineTo(0f, h); close() }
        drawPath(fill, Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.28f * dim), Color.Transparent), startY = padY, endY = h))
        drawPath(curve, c.accent.copy(alpha = dim), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))

        // Knobs.
        pts.forEachIndexed { i, p ->
            val r = if (i == dragging) 13.dp.toPx() else 10.dp.toPx()
            if (i == dragging) drawCircle(c.accent.copy(alpha = 0.22f), r * 2f, p)
            drawCircle(Color.Black.copy(alpha = 0.12f), r + 1.dp.toPx(), p + Offset(0f, 1.dp.toPx()))
            drawCircle(Color.White, r, p)
            drawCircle(c.accent.copy(alpha = dim), r * 0.42f, p)
        }
    }
}
