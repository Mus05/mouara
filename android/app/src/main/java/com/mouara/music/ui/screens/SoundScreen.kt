package com.mouara.music.ui.screens

import com.mouara.music.ui.glass.pane
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.playback.AudioFx
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.ui.player.bars
import com.mouara.music.ui.player.rememberLevels
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.settings.SChoice
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SIntSlider
import com.mouara.music.ui.settings.SLabel
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.settings.SToggle
import com.mouara.music.ui.theme.M

/**
 * Sound studio: one-tap scenes, a ten-band equalizer, rooms and effects. Everything is done by Mouara's own engine
 * (playback/SoundEngine.kt), so it works the same on every phone.
 */
@Composable
fun EqualizerScreen() {
    val c = M.c
    val ctx = LocalContext.current
    val levels by AudioFx.levels.collectAsState()
    val saved by AudioFx.saved.collectAsState()
    val on by Prefs.eqEnabled.flow.collectAsState()
    val fxOn by Prefs.fxOn.flow.collectAsState()
    val preset by Prefs.eqPreset.flow.collectAsState()
    val style by Prefs.soundStyle.flow.collectAsState()
    val space by Prefs.fxSpace.flow.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { AudioFx.load() }

    LargeTitleScreen(tr("Studio bunyi", "Sound studio"), actions = {}) {
        item(key = "stage") { Stage(style, fxOn) }
        item(key = "compare") { CompareRow() }
        item(key = "scenes") {
            SLabel(tr("Suasana sekali sentuh", "One-tap scenes"))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(AudioFx.scenes) { s -> SceneCard(s, fxOn && s.key == style) { AudioFx.setStyle(s.key) } }
            }
        }
        item(key = "eq") {
            SLabel("Equalizer")
            SGroup { SToggle(R.drawable.ic_sliders_horizontal, tr("Equalizer 10 jalur", "10-band equalizer"), Prefs.eqEnabled, AudioFx.presetLabel(preset), divider = false) { AudioFx.setEnabled(it) } }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().pane(RoundedRectangle(24.dp)).padding(vertical = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                    Text("+${AudioFx.RANGE.toInt()} dB", style = M.t.caption, color = c.text3, modifier = Modifier.weight(1f))
                    Text(tr("Seret untuk ubah", "Drag to adjust"), style = M.t.caption, color = c.text3)
                }
                EqCurve(AudioFx.bands.size, levels, on && fxOn) { i, l -> AudioFx.setBand(i, l) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    AudioFx.bands.forEach { hz ->
                        Text(if (hz >= 1000) "${hz / 1000}k" else "$hz", style = M.t.caption2, color = c.text2, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f))
                    }
                }
            }
            Chips(AudioFx.presets.keys.toList(), { AudioFx.presetLabel(it) }, { on && it == preset }) { AudioFx.applyPreset(it) }
            if (saved.isNotEmpty()) Chips(saved.map { it.name }, { "★ $it" }, { on && it == preset }, onLong = { n ->
                Overlay.confirm(tr("Padam pratetap?", "Delete preset?"), n, tr("Padam", "Delete")) { AudioFx.deletePreset(n) }
            }) { AudioFx.applyPreset(it) }
            if (preset == "Custom" && on) SGroup {
                SRow(R.drawable.ic_plus, tr("Simpan sebagai pratetap sendiri", "Save as my own preset"), divider = false) {
                    Overlay.prompt(tr("Nama pratetap", "Preset name"), tr("Contoh: Kereta aku", "For example: My car")) { AudioFx.savePreset(it) }
                }
            }
        }
        item(key = "eq-more") { EqMore() }
        item(key = "space") {
            SLabel(tr("Bunyi ruang (Spatial)", "Spatial sound"))
            Chips(AudioFx.spaceKeys, { AudioFx.spaceLabel(it) }, { fxOn && it == space }) { AudioFx.setSpace(it) }
            SGroup {
                if (space != "off") SIntSlider(R.drawable.ic_waves_horizontal, tr("Kekuatan ruang", "Room strength"), Prefs.fxSpaceAmount, 0..100, "%") { AudioFx.tweaked() }
                SIntSlider(R.drawable.ic_maximize_2, tr("Keluasan stereo", "Stereo width"), Prefs.virtualizer, 0..1000, labelOf = { "${it / 10}%" }) { AudioFx.tweaked() }
                SIntSlider(R.drawable.ic_orbit, tr("Putaran 8D", "8D orbit"), Prefs.fxOrbit, 0..100, labelOf = { if (it == 0) tr("Mati", "Off") else "$it%" }) { AudioFx.tweaked() }
                SChoice(R.drawable.ic_headphones, tr("Laras untuk", "Tuned for"), Prefs.fxOutput, listOf(
                    "auto" to tr("Automatik (ikut yang disambung)", "Automatic (what is connected)"), "head" to tr("Fon kepala / fon telinga", "Headphones / earbuds"), "speaker" to tr("Pembesar suara", "Speakers"),
                ), divider = false) { AudioFx.apply() }
            }
        }
        item(key = "effects") {
            SLabel(tr("Kesan", "Effects"))
            SGroup {
                SIntSlider(R.drawable.ic_speaker, tr("Bass padu", "Deep bass"), Prefs.bassBoost, 0..1000, labelOf = { "${it / 10}%" }) { AudioFx.tweaked() }
                SIntSlider(R.drawable.ic_guitar, tr("Resonans", "Resonance"), Prefs.fxResonance, 0..100, labelOf = { if (it == 0) tr("Badan kayu dan kehangatan tiub", "Wooden body and valve warmth") else "$it%" }) { AudioFx.tweaked() }
                SIntSlider(R.drawable.ic_sparkles, tr("Kejernihan", "Clarity"), Prefs.fxClarity, 0..100, "%") { AudioFx.tweaked() }
                SIntSlider(R.drawable.ic_mic_vocal, tr("Suara penyanyi", "Singer's voice"), Prefs.fxVocal, -100..100, labelOf = {
                    when { it == 0 -> tr("Asal", "Original"); it <= -95 -> "Karaoke"; it < 0 -> tr("Lebih perlahan", "Quieter") + " ${-it}%"; else -> tr("Lebih jelas", "Clearer") + " $it%" }
                }) { AudioFx.tweaked() }
                SIntSlider(R.drawable.ic_moon, tr("Mod malam", "Night mode"), Prefs.fxNight, 0..100, labelOf = { if (it == 0) tr("Mati", "Off") else tr("Ratakan kuat dan perlahan", "Evens out loud and quiet") + " · $it%" }) { AudioFx.tweaked() }
                SRow(R.drawable.ic_rotate_ccw, tr("Set semula semua", "Reset everything"), chevron = false, divider = false) { AudioFx.resetAll() }
            }
        }
        item(key = "ears") { Ears() }
        item(key = "phone") {
            SLabel(tr("Telefon", "Phone"))
            SGroup {
                SToggle(R.drawable.ic_gem, tr("Output Hi-Fi 32-bit", "Hi-Fi 32-bit output"), Prefs.hiFi, tr("Tiada pembundaran selepas kesan bunyi", "No rounding after the effects")) { PlaybackService.instance?.reloadStream() }
                SRow(R.drawable.ic_audio_waveform, "Dolby Atmos",
                    if (AudioFx.dolbyOnPhone) tr("Telefon ini ada Dolby. Tekan untuk buka tetapannya; ia berfungsi bersama Mouara.", "This phone has Dolby. Tap for its settings; it works together with Mouara.")
                    else tr("Telefon ini tiada Dolby Atmos. Guna Spatial 360 Mouara di atas.", "This phone has no Dolby Atmos. Use Mouara's Spatial 360 above."),
                    chevron = AudioFx.dolbyOnPhone) {
                    if (AudioFx.dolbyOnPhone) runCatching { ctx.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) } else AudioFx.setStyle("Spatial")
                }
                SRow(R.drawable.ic_external_link, tr("Equalizer sistem", "System equalizer"), divider = false) { Actions.systemEqualizer() }
            }
        }
    }
}

/** What you hear, drawn live, with a button to compare against the untouched song. */
@Composable
private fun Stage(style: String, fxOn: Boolean) {
    val c = M.c
    val l = rememberLevels()
    val bypass by AudioFx.bypass.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val song by NowPlaying.song.collectAsState()
    val hd by com.mouara.music.playback.HdLink.stage.collectAsState()
    val dark = Color(0xFF14121F)
    Box(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(176.dp).clip(RoundedRectangle(28.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF2A1E5C), dark, Color(0xFF4A1D3F)))),
    ) {
        Canvas(Modifier.fillMaxWidth().height(96.dp).align(Alignment.BottomCenter).padding(horizontal = 14.dp)) { l.frame; bars(l.shown, Color.White) }
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (bypass) tr("Asal", "Original") else if (fxOn) AudioFx.styleLabel(style) else tr("Kesan dimatikan", "Effects off"), style = M.t.title2.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                Text(if (hd == com.mouara.music.playback.HdLink.Stage.On) tr("Video HD guna bunyi YouTube; pilih 360p untuk kesan ini", "HD video uses YouTube's sound; choose 360p for these effects") else if (playing) song?.title.orEmpty() else tr("Mainkan lagu untuk dengar perubahan", "Play a song to hear the changes"), style = M.t.footnote, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            // Held down: the song as it is. Let go: with the effects.
            Text(
                tr("Tahan: asal", "Hold: original"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = if (bypass) dark else Color.White,
                modifier = Modifier.clip(Capsule()).background(Color.White.copy(alpha = if (bypass) 0.95f else 0.16f))
                    .pointerInput(Unit) { detectTapGestures(onPress = { AudioFx.compare(true); try { tryAwaitRelease() } finally { AudioFx.compare(false) } }) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(38.dp).clip(Capsule()).background(Color.White.copy(alpha = if (fxOn) 0.95f else 0.16f)).pressable({ Prefs.fxOn.value = !fxOn; AudioFx.apply() }),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ic_zap), tr("Hidup / mati", "On / off"), tint = if (fxOn) dark else Color.White, modifier = Modifier.size(18.dp)) }
        }
    }
}

@Composable
private fun SceneCard(s: AudioFx.Scene, on: Boolean, onClick: () -> Unit) {
    val c = M.c
    Column(
        Modifier.width(112.dp).height(92.dp).clip(RoundedRectangle(22.dp))
            .background(if (on) Brush.linearGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.12f))) else Brush.linearGradient(listOf(c.card, c.card)))
            .pressable(onClick).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        val fg = if (on) Color.White else c.text
        Icon(painterResource(s.icon), null, tint = fg, modifier = Modifier.size(24.dp))
        Text(AudioFx.styleLabel(s.key), style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun <T> Chips(options: List<T>, label: (T) -> String, selected: (T) -> Boolean, onLong: ((T) -> Unit)? = null, onPick: (T) -> Unit) {
    val c = M.c
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options) { o ->
            val sel = selected(o)
            Text(
                label(o), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = if (sel) c.bg else c.text,
                modifier = Modifier.clip(Capsule()).background(if (sel) c.text else c.chip).pressable({ onPick(o) }, onLong?.let { { it(o) } })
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
private fun EqCurve(n: Int, levels: List<Float>, on: Boolean, onChange: (Int, Float) -> Unit) {
    val c = M.c
    val count = n.coerceAtLeast(1)
    val lo = -AudioFx.RANGE; val hi = AudioFx.RANGE
    var dragging by remember { mutableIntStateOf(-1) }
    val change by rememberUpdatedState(onChange)
    val dim by animateFloatAsState(if (on) 1f else 0.45f, label = "dim")
    Canvas(
        Modifier.fillMaxWidth().height(240.dp).padding(horizontal = 12.dp, vertical = 8.dp)
            .pointerInput(count) {
                val padY = 14.dp.toPx()
                fun bandAt(x: Float) = ((x / size.width) * count).toInt().coerceIn(0, count - 1)
                fun levelAt(y: Float): Float {
                    val f = 1f - ((y - padY) / (size.height - 2 * padY)).coerceIn(0f, 1f)
                    return Math.round((lo + f * (hi - lo)) * 2f) / 2f // 0.5 dB steps
                }
                detectDragGestures(
                    onDragStart = { o -> dragging = bandAt(o.x); change(dragging, levelAt(o.y)) },
                    onDragEnd = { dragging = -1 },
                    onDragCancel = { dragging = -1 },
                ) { p, _ -> if (dragging >= 0) change(dragging, levelAt(p.position.y)) }
            }
            .pointerInput(count) {
                val padY = 14.dp.toPx()
                detectTapGestures { o ->
                    val i = ((o.x / size.width) * count).toInt().coerceIn(0, count - 1)
                    val f = 1f - ((o.y - padY) / (size.height - 2 * padY)).coerceIn(0f, 1f)
                    change(i, Math.round((lo + f * (hi - lo)) * 2f) / 2f)
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val padY = 14.dp.toPx()
        fun yFor(level: Float): Float {
            val f = (level - lo) / (hi - lo)
            return padY + (1f - f) * (h - 2 * padY)
        }
        val zero = yFor(0f)
        val col = w / count
        val pts = List(count) { i -> Offset(col * (i + 0.5f), yFor(levels.getOrElse(i) { 0f })) }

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
            val r = if (i == dragging) 12.dp.toPx() else 8.dp.toPx()
            if (i == dragging) drawCircle(c.accent.copy(alpha = 0.22f), r * 2f, p)
            drawCircle(Color.Black.copy(alpha = 0.12f), r + 1.dp.toPx(), p + Offset(0f, 1.dp.toPx()))
            drawCircle(Color.White, r, p)
            drawCircle(c.accent.copy(alpha = dim), r * 0.42f, p)
        }
    }
}
