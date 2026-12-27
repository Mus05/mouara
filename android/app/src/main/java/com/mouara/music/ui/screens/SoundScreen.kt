package com.mouara.music.ui.screens

import androidx.compose.animation.core.snap
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.playback.AudioFx
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.ChoiceChip
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.PillSlider
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.player.bars
import com.mouara.music.ui.player.rememberLevels
import com.mouara.music.ui.settings.SChoice
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SLabel
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.settings.SToggle
import com.mouara.music.ui.theme.Gap
import com.mouara.music.ui.theme.Gutter
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.card
import com.mouara.music.ui.theme.lift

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
        item(key = "scenes") {
            SLabel(tr("Suasana sekali sentuh", "One-tap scenes"))
            LazyRow(contentPadding = PaddingValues(horizontal = Gutter, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                items(AudioFx.scenes) { s -> SceneCard(s, fxOn && s.key == style) { AudioFx.setStyle(s.key) } }
            }
        }
        item(key = "eq") {
            SLabel("Equalizer")
            SGroup { SToggle(R.drawable.ic_sliders_horizontal, tr("Equalizer 10 jalur", "10-band equalizer"), Prefs.eqEnabled, AudioFx.presetLabel(preset), divider = false) { AudioFx.setEnabled(it) } }
            Column(Modifier.padding(horizontal = Gutter, vertical = 8.dp).fillMaxWidth().card().padding(vertical = 18.dp)) {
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
        item(key = "space") {
            SLabel(tr("Bunyi ruang (Spatial)", "Spatial sound"))
            Chips(AudioFx.spaceKeys, { AudioFx.spaceLabel(it) }, { fxOn && it == space }) { AudioFx.setSpace(it) }
            Tiles {
                if (space != "off") Fx(R.drawable.ic_waves_horizontal, tr("Kekuatan ruang", "Room strength"), Prefs.fxSpaceAmount, 0..100) { "$it%" }
                Fx(R.drawable.ic_maximize_2, tr("Keluasan stereo", "Stereo width"), Prefs.virtualizer, 0..1000) { "${it / 10}%" }
                Fx(R.drawable.ic_orbit, tr("Putaran 8D", "8D orbit"), Prefs.fxOrbit, 0..100) { if (it == 0) tr("Mati", "Off") else "$it%" }
            }
            SGroup {
                SChoice(R.drawable.ic_headphones, tr("Laras untuk", "Tuned for"), Prefs.fxOutput, listOf(
                    "auto" to tr("Automatik (ikut yang disambung)", "Automatic (what is connected)"), "head" to tr("Fon kepala / fon telinga", "Headphones / earbuds"), "speaker" to tr("Pembesar suara", "Speakers"),
                ), divider = false) { AudioFx.apply() }
            }
        }
        item(key = "effects") {
            SLabel(tr("Kesan", "Effects"))
            Tiles {
                Fx(R.drawable.ic_speaker, tr("Bass padu", "Deep bass"), Prefs.bassBoost, 0..1000) { "${it / 10}%" }
                Fx(R.drawable.ic_guitar, tr("Resonans", "Resonance"), Prefs.fxResonance, 0..100) { if (it == 0) tr("Badan kayu dan kehangatan tiub", "Wooden body and valve warmth") else "$it%" }
                Fx(R.drawable.ic_sparkles, tr("Kejernihan", "Clarity"), Prefs.fxClarity, 0..100) { "$it%" }
                Fx(R.drawable.ic_mic_vocal, tr("Suara penyanyi", "Singer's voice"), Prefs.fxVocal, -100..100, detent = 0) {
                    when { it == 0 -> tr("Asal", "Original"); it <= -95 -> "Karaoke"; it < 0 -> tr("Lebih perlahan", "Quieter") + " ${-it}%"; else -> tr("Lebih jelas", "Clearer") + " $it%" }
                }
                Fx(R.drawable.ic_moon, tr("Mod malam", "Night mode"), Prefs.fxNight, 0..100) { if (it == 0) tr("Mati", "Off") else tr("Ratakan kuat dan perlahan", "Evens out loud and quiet") + " · $it%" }
            }
            SGroup { SRow(R.drawable.ic_rotate_ccw, tr("Set semula semua", "Reset everything"), chevron = false, divider = false) { AudioFx.resetAll() } }
        }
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

/** The effects, each one a tile that fills under the finger. */
@Composable
private fun Tiles(content: @Composable () -> Unit) = Column(Modifier.padding(horizontal = Gutter, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }

@Composable
private fun Fx(icon: Int, title: String, pref: com.mouara.music.core.Pref<Int>, range: IntRange, detent: Int? = null, label: (Int) -> String) {
    val v by pref.flow.collectAsState()
    PillSlider(icon, title, v, range, label(v), detent = detent) { pref.value = it; AudioFx.tweaked() }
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
    Box(Modifier.padding(horizontal = Gutter).fillMaxWidth().height(188.dp).lift(Round.xl, 14.dp).clip(Round.xl).background(c.card)) {
        Canvas(Modifier.fillMaxWidth().height(92.dp).align(Alignment.BottomCenter).padding(start = 22.dp, end = 22.dp, bottom = 20.dp)) { l.frame; bars(l.v, c.accent, rest = true) }
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 16.dp, top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (bypass) tr("Asal", "Original") else if (fxOn) AudioFx.styleLabel(style) else tr("Kesan dimatikan", "Effects off"), style = M.t.title1, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (hd == com.mouara.music.playback.HdLink.Stage.On) tr("Video HD guna bunyi YouTube; pilih 360p untuk kesan ini", "HD video uses YouTube's sound; choose 360p for these effects") else if (playing) song?.title.orEmpty() else tr("Mainkan lagu untuk dengar perubahan", "Play a song to hear the changes"), style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            // Held down: the song as it is. Let go: with the effects.
            Text(
                tr("Tahan: asal", "Hold: original"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = if (bypass) c.onAccent else c.text,
                modifier = Modifier.clip(Capsule()).background(if (bypass) c.accent else c.chip)
                    .pointerInput(Unit) { detectTapGestures(onPress = { AudioFx.compare(true); try { tryAwaitRelease() } finally { AudioFx.compare(false) } }) }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(46.dp).clip(Capsule()).background(if (fxOn) c.accent else c.chip).pressable({ Prefs.fxOn.value = !fxOn; AudioFx.apply() }),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ic_zap), tr("Hidup / mati", "On / off"), tint = if (fxOn) c.onAccent else c.text, modifier = Modifier.size(20.dp)) }
        }
    }
}

@Composable
private fun SceneCard(s: AudioFx.Scene, on: Boolean, onClick: () -> Unit) {
    val c = M.c
    val fill by animateColorAsState(if (on) c.accent else c.card, tween(240), label = "scene")
    val ink = if (on) c.onAccent else c.text
    Column(Modifier.width(116.dp).height(100.dp).clip(Round.m).background(fill).pressable(onClick).padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Icon(painterResource(s.icon), null, tint = ink, modifier = Modifier.size(22.dp))
        Text(AudioFx.styleLabel(s.key), style = M.t.callout, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun <T> Chips(options: List<T>, label: (T) -> String, selected: (T) -> Boolean, onLong: ((T) -> Unit)? = null, onPick: (T) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options) { o ->
            ChoiceChip(label(o), selected(o), onLongClick = onLong?.let { { it(o) } }) { onPick(o) }
        }
    }
}

/**
 * One soft column per band, filled up to its level, with a tick where the sound is untouched. Dragging anywhere in a
 * band's column moves that band.
 */
@Composable
private fun EqCurve(n: Int, levels: List<Float>, on: Boolean, onChange: (Int, Float) -> Unit) {
    val c = M.c
    val count = n.coerceAtLeast(1)
    val lo = -AudioFx.RANGE; val hi = AudioFx.RANGE
    var dragging by remember { mutableIntStateOf(-1) }
    val change by rememberUpdatedState(onChange)
    val dim by animateFloatAsState(if (on) 1f else 0f, label = "dim")
    // The columns glide to a new preset, but stay under the finger.
    val shown = List(count) { i -> animateFloatAsState(levels.getOrElse(i) { 0f }, if (dragging >= 0) snap() else spring(dampingRatio = 0.7f, stiffness = 240f), label = "band") }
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
        val h = size.height
        val padY = 14.dp.toPx()
        fun yFor(level: Float): Float = padY + (1f - (level - lo) / (hi - lo)) * (h - 2 * padY)
        val zero = yFor(0f)
        val col = size.width / count
        for (i in 0 until count) {
            val held = i == dragging
            val w = (if (held) 22.dp else 16.dp).toPx().coerceAtMost(col * 0.78f)
            val x = col * (i + 0.5f) - w / 2
            val top = padY - 6.dp.toPx(); val bottom = h - padY + 6.dp.toPx()
            val y = yFor(shown[i].value).coerceAtMost(bottom - w)
            drawRoundRect(c.bg, Offset(x, top), Size(w, bottom - top), CornerRadius(w / 2))
            drawRoundRect(c.accent.copy(alpha = 0.35f + 0.65f * dim), Offset(x, y - 6.dp.toPx()), Size(w, bottom - y + 6.dp.toPx()), CornerRadius(w / 2))
            drawRoundRect(c.onAccent.copy(alpha = if (y < zero) 0.45f else 0f), Offset(x + w * 0.28f, zero - 1.dp.toPx()), Size(w * 0.44f, 2.dp.toPx()), CornerRadius(1.dp.toPx()))
            if (y >= zero) drawRoundRect(c.text3.copy(alpha = 0.45f), Offset(x + w * 0.28f, zero - 1.dp.toPx()), Size(w * 0.44f, 2.dp.toPx()), CornerRadius(1.dp.toPx()))
        }
    }
}
