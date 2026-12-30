package com.mouara.music.ui.screens

import com.mouara.music.ui.glass.pane
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Net
import com.mouara.music.core.Opt
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.playback.Ambience
import com.mouara.music.playback.AudioFx
import com.mouara.music.playback.AutoEq
import com.mouara.music.playback.Compare
import com.mouara.music.playback.Devices
import com.mouara.music.playback.EqPoint
import com.mouara.music.playback.Hearing
import com.mouara.music.playback.Meter
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.SavedEq
import com.mouara.music.share.Codes
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.SliderBlock
import com.mouara.music.ui.components.SoftChip
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SIntSlider
import com.mouara.music.ui.settings.SLabel
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.settings.SToggle
import com.mouara.music.ui.shell.Ask
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** How loud it is right now, and two sounds to go back and forth between. */
@Composable
internal fun CompareRow() {
    val slots by Compare.slots.collectAsState(); val at by Compare.at.collectAsState(); val c = M.c
    var level by remember { mutableFloatStateOf(-90f) }; var peak by remember { mutableFloatStateOf(-90f) }; val playing by NowPlaying.playing.collectAsState()
    DisposableEffect(Unit) { Meter.watching++; onDispose { Meter.watching-- } }
    LaunchedEffect(playing) { while (playing) withFrameMillis { level += (Meter.level - level) * 0.2f; peak = Meter.peak }; level = -90f; peak = -90f }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().pane(RoundedRectangle(24.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Kuat bunyi", "Loudness"), style = M.t.headline.copy(fontWeight = FontWeight.Medium), color = c.text, modifier = Modifier.weight(1f))
            Text(if (level < -70f) "–" else "%.0f dB".format(level), style = M.t.subhead, color = c.text2)
        }
        Canvas(Modifier.padding(top = 10.dp).fillMaxWidth().height(10.dp)) {
            fun x(db: Float) = ((db + 48f) / 48f).coerceIn(0f, 1f) * size.width
            val r = CornerRadius(size.height / 2)
            drawRoundRect(c.chip, size = size, cornerRadius = r); drawRoundRect(c.accent, size = Size(x(level).coerceAtLeast(if (level > -60f) size.height else 0f), size.height), cornerRadius = r)
            if (peak > -48f) drawRoundRect(c.text, Offset((x(peak) - 3.dp.toPx()).coerceAtLeast(0f), 0f), Size(3.dp.toPx(), size.height), CornerRadius(1.5.dp.toPx()))
        }
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Banding dua bunyi", "Compare two sounds"), style = M.t.subhead, color = c.text2, modifier = Modifier.weight(1f))
            listOf("A", "B").forEachIndexed { i, n -> SoftChip(if (slots[i] == null) "+ $n" else n, at == i, h = 18.dp) { Haptic.tap(); val new = slots[i] == null; Compare.tap(i); if (new) Overlay.toast(tr("Bunyi sekarang disimpan sebagai $n", "The present sound is kept as $n"), R.drawable.ic_check) } }
            if (slots.any { it != null }) SoftChip("×", false, h = 12.dp) { Compare.clear() }
        }
    }
}

/** Ways to an equalizer besides the ten bands. */
@Composable
internal fun EqMore() {
    val points by AudioFx.points.collectAsState(); val by = Opt.soundByDevice.now(); val levels by AudioFx.levels.collectAsState(); val preset = Prefs.eqPreset.now()
    SGroup {
        SRow(R.drawable.ic_activity, tr("Equalizer parametrik", "Parametric equalizer"), if (points.any { it.on && it.db != 0f }) tr("${points.count { it.on && it.db != 0f }} titik digunakan", "${points.count { it.on && it.db != 0f }} points in use") else tr("Lima titik bebas", "Five free points")) { Nav.push(Route.EqPoints) }
        SRow(R.drawable.ic_file_down, tr("Import tetapan AutoEq", "Import AutoEq settings"), tr("Fail ParametricEQ.txt atau GraphicEQ.txt untuk fon kepala kau", "The ParametricEQ.txt or GraphicEQ.txt for your headphones")) { autoEqSheet() }
        SRow(R.drawable.ic_mic, tr("Laras ikut pendengaran", "Tune to your hearing"), tr("Ujian ringkas dengan fon kepala. Bukan ujian perubatan.", "A short check with headphones. Not a medical test.")) { Nav.push(Route.Hearing) }
        SRow(R.drawable.ic_qr_code, tr("Kongsi equalizer dengan kod QR", "Share the equalizer as a QR code")) {
            val n = if (preset == "Custom") tr("Equalizer Mouara", "Mouara equalizer") else AudioFx.presetLabel(preset)
            com.mouara.music.ui.library.codeSheet(n, listOf(Codes.sound(Net.json.encodeToString(SavedEq.serializer(), SavedEq(n, levels, points)))), tr("Imbas dalam Mouara: Studio bunyi, Imbas equalizer", "Scan it in Mouara: Sound studio, Scan an equalizer"))
        }
        SRow(R.drawable.ic_scan, tr("Imbas equalizer", "Scan an equalizer")) { com.mouara.music.ui.library.scanCode() }
        SToggle(R.drawable.ic_headphones, tr("Bunyi ikut peranti", "Sound of each device"), Opt.soundByDevice, if (by) tr("Setiap fon kepala, kereta dan pembesar suara ingat bunyinya sendiri", "Each headphone, car and speaker remembers its own sound") else tr("Satu bunyi untuk semua peranti", "One sound for every device"), divider = false)
    }
}

/** What concerns the ears, not the taste. */
@Composable
internal fun Ears() {
    SLabel(tr("Telinga", "Ears"))
    SGroup {
        SIntSlider(R.drawable.ic_arrow_right, tr("Imbangan kiri dan kanan", "Left and right balance"), Opt.balance, -100..100, labelOf = { when { abs(it) < 3 -> tr("Tengah", "Centre"); it < 0 -> tr("Kiri", "Left") + " ${-it}%"; else -> tr("Kanan", "Right") + " $it%" } }) { if (abs(it) < 3 && it != 0) Opt.balance.value = 0; AudioFx.apply() }
        SToggle(R.drawable.ic_circle_dot, "Mono", Opt.mono, tr("Kedua-dua telinga dengar semuanya. Sesuai untuk satu fon telinga.", "Both ears hear everything. Good with a single earbud.")) { AudioFx.apply() }
        SIntSlider(R.drawable.ic_headphones, tr("Crossfeed fon kepala", "Headphone crossfeed"), Opt.crossfeed, 0..100, labelOf = { if (it == 0) tr("Mati", "Off") else tr("Lebih macam pembesar suara", "More like speakers") + " · $it%" }) { AudioFx.apply() }
        SIntSlider(R.drawable.ic_volume_1, tr("Had kelantangan", "Volume limit"), Opt.volumeCap, 30..100, labelOf = { if (it >= 100) tr("Tiada had", "No limit") else tr("Paling kuat $it% semasa Mouara dimainkan", "At most $it% while Mouara plays") }) { Devices.limit(App.ctx) }
        if (Opt.volumeCap.now() < 100) SToggle(R.drawable.ic_headphones, tr("Had untuk fon kepala sahaja", "Limit headphones only"), Opt.capWorn) { Devices.limit(App.ctx) }
        val mix = Opt.ambience.now()
        SRow(R.drawable.ic_cloud_rain, tr("Bunyi latar", "Background sounds"), if (mix.isEmpty()) tr("Hujan, ombak dan kipas", "Rain, waves and a fan") else Ambience.mix(mix).entries.joinToString(" · ") { ambienceName(it.key) + " ${it.value}%" }, divider = false) { Nav.push(Route.Ambience) }
    }
}

private fun ambienceName(k: String) = when (k) { "rain" -> tr("Hujan", "Rain"); "waves" -> tr("Ombak", "Waves"); else -> tr("Kipas", "Fan") }

@Composable
fun AmbienceScreen() {
    val mix = Ambience.mix(Opt.ambience.now()); LaunchedEffect(Unit) { Ambience.start() }
    LargeTitleScreen(tr("Bunyi latar", "Background sounds"), actions = {}) {
        item(key = "mix") { Column {
            SGroup { Ambience.kinds.forEachIndexed { i, k -> com.mouara.music.ui.settings.SSlider(when (k) { "rain" -> R.drawable.ic_cloud_rain; "waves" -> R.drawable.ic_waves_horizontal; else -> R.drawable.ic_orbit }, ambienceName(k), (mix[k] ?: 0).toFloat(), 0f..100f, { if (it < 1f) tr("Mati", "Off") else "${it.roundToInt()}%" }, divider = i < 2) { Ambience.set(k, it.roundToInt()) } } }
            SGroup { SToggle(R.drawable.ic_link, tr("Ikut lagu", "Follow the music"), Opt.ambienceFollows, if (Opt.ambienceFollows.now()) tr("Berhenti bila lagu dijeda atau pemasa tidur tamat", "Rests when the song is paused or the sleep timer ends") else tr("Berbunyi tanpa lagu juga, selagi app terbuka", "Sounds without a song too, as long as the app is open"), divider = false) }
            Text(tr("Bunyi ini dibuat dalam telefon. Tiada data digunakan.", "These sounds are made on the phone. No data is used."), style = M.t.footnote, color = M.c.text3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp))
            if (mix.isNotEmpty()) Row(Modifier.padding(16.dp)) { AccentButton(tr("Matikan semua", "Turn all off"), R.drawable.ic_x, { Opt.ambience.value = "" }, Modifier.weight(1f), filled = false) }
        } }
    }
}

// ---------------------------------------------------------------- free filters

/** The level (dB) a filter gives at [hz], for drawing. The same formulas the engine uses. */
internal fun gainAt(p: EqPoint, hz: Float, fs: Double = 48_000.0): Float {
    if (!p.on || p.db == 0f) return 0f
    val w0 = 2 * PI * p.hz / fs; val cs = cos(w0); val a = 10.0.pow(p.db / 40.0); val al = sin(w0) / (2 * if (p.kind == 0) p.q.toDouble() else 0.707); val s = 2 * sqrt(a) * al
    val b = when (p.kind) {
        1 -> doubleArrayOf(a * ((a + 1) - (a - 1) * cs + s), 2 * a * ((a - 1) - (a + 1) * cs), a * ((a + 1) - (a - 1) * cs - s), (a + 1) + (a - 1) * cs + s, -2 * ((a - 1) + (a + 1) * cs), (a + 1) + (a - 1) * cs - s)
        2 -> doubleArrayOf(a * ((a + 1) + (a - 1) * cs + s), -2 * a * ((a - 1) + (a + 1) * cs), a * ((a + 1) + (a - 1) * cs - s), (a + 1) - (a - 1) * cs + s, 2 * ((a - 1) - (a + 1) * cs), (a + 1) - (a - 1) * cs - s)
        else -> doubleArrayOf(1 + al * a, -2 * cs, 1 - al * a, 1 + al / a, -2 * cs, 1 - al / a)
    }
    val w = 2 * PI * hz / fs; fun mag(x: Double, y: Double, z: Double): Double { val re = x + y * cos(w) + z * cos(2 * w); val im = y * sin(w) + z * sin(2 * w); return re * re + im * im }
    return (10 * log10(mag(b[0], b[1], b[2]) / mag(b[3], b[4], b[5]))).toFloat()
}

private const val LOW = 20f; private const val HIGH = 20_000f
private fun hz(f: Float) = if (f >= 1000) "%.1f kHz".format(f / 1000).replace(".0 ", " ") else "${f.roundToInt()} Hz"

@Composable
fun EqPointsScreen() {
    val saved by AudioFx.points.collectAsState(); LaunchedEffect(Unit) { AudioFx.load() }
    val pts = saved.ifEmpty { EqPoint.start }; var at by remember { mutableIntStateOf(2) }; val i = at.coerceIn(0, pts.lastIndex); val p = pts[i]; val c = M.c
    fun put(k: Int, n: EqPoint) = AudioFx.setPoints(pts.mapIndexed { j, x -> if (j == k) n else x })
    val now by rememberUpdatedState(pts); val chosen by rememberUpdatedState(i)
    LargeTitleScreen(tr("Equalizer parametrik", "Parametric equalizer"), actions = {}) {
        item(key = "curve") { Column {
            Canvas(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(230.dp).pane(RoundedRectangle(24.dp))
                .pointerInput(Unit) { detectTapGestures { o -> at = near(now, o, size.width.toFloat(), size.height.toFloat()); Haptic.tick() } }
                .pointerInput(Unit) { detectDragGestures(onDragStart = { o -> at = near(now, o, size.width.toFloat(), size.height.toFloat()); Haptic.tick() }) { ch, _ ->
                    ch.consume(); val k = chosen; val f = LOW * (HIGH / LOW).pow((ch.position.x / size.width).coerceIn(0f, 1f)); val db = ((0.5f - ch.position.y / size.height) * 30f).coerceIn(-12f, 12f)
                    put(k, now[k].copy(hz = f, db = (db * 2).roundToInt() / 2f, on = true))
                } }) {
                val w = size.width; val h = size.height
                fun y(db: Float) = h * (0.5f - db / 30f)
                fun x(f: Float) = w * ln(f / LOW) / ln(HIGH / LOW)
                listOf(100f, 1000f, 10_000f).forEach { drawLine(c.text.copy(alpha = 0.08f), Offset(x(it), 0f), Offset(x(it), h), 1.dp.toPx()) }; drawLine(c.text.copy(alpha = 0.16f), Offset(0f, y(0f)), Offset(w, y(0f)), 1.dp.toPx())
                val line = Path(); val fill = Path(); val n = 120
                for (k in 0..n) { val f = LOW * (HIGH / LOW).pow(k / n.toFloat()); val yy = y(pts.sumOf { gainAt(it, f).toDouble() }.toFloat()).coerceIn(0f, h); val xx = w * k / n; if (k == 0) { line.moveTo(xx, yy); fill.moveTo(xx, y(0f)); fill.lineTo(xx, yy) } else { line.lineTo(xx, yy); fill.lineTo(xx, yy) } }
                fill.lineTo(w, y(0f)); fill.close(); drawPath(fill, c.accent.copy(alpha = 0.16f)); drawPath(line, c.accent, style = Stroke(2.5.dp.toPx()))
                pts.forEachIndexed { k, q -> val o = Offset(x(q.hz), y(if (q.on) q.db else 0f)); drawCircle(if (k == i) c.accent else c.card, 9.dp.toPx(), o); drawCircle(if (k == i) c.onAccent else c.text2, 9.dp.toPx(), o, style = Stroke(2.dp.toPx())) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { pts.indices.take(10).forEach { k -> SoftChip("${k + 1}", k == i, h = if (pts.size > 5) 10.dp else 18.dp) { at = k; Haptic.tick() } } }
            androidx.compose.runtime.key(i, pts.size) {
                SliderBlock(tr("Kekuatan", "Gain"), "%+.1f dB".format(p.db), p.db, -12f..12f) { v -> put(i, p.copy(db = (v * 2).roundToInt() / 2f, on = true)) }
                SliderBlock(tr("Frekuensi", "Frequency"), hz(p.hz), ln(p.hz / LOW), 0f..ln(HIGH / LOW)) { v -> put(i, p.copy(hz = LOW * kotlin.math.exp(v))) }
                if (p.kind == 0) SliderBlock(tr("Lebar", "Width"), "Q %.2f".format(p.q), ln(p.q), ln(0.3f)..ln(8f)) { v -> put(i, p.copy(q = kotlin.math.exp(v))) }
            }
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(tr("Loceng", "Bell"), tr("Rak rendah", "Low shelf"), tr("Rak tinggi", "High shelf")).forEachIndexed { k, n -> SoftChip(n, p.kind == k) { put(i, p.copy(kind = k)); Haptic.tick() } } }
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AccentButton(tr("Kosongkan", "Clear"), R.drawable.ic_rotate_ccw, { AudioFx.setPoints(emptyList()); at = 2 }, Modifier.weight(1f), filled = false)
                AccentButton(tr("Simpan pratetap", "Save preset"), R.drawable.ic_plus, { Overlay.prompt(tr("Nama pratetap", "Preset name"), "") { AudioFx.savePreset(it); Overlay.toast(tr("Pratetap disimpan", "Preset saved"), R.drawable.ic_check) } }, Modifier.weight(1f))
            }
            Text(tr("Titik ini ditambah pada equalizer 10 jalur.", "These points add to the 10-band equalizer."), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(horizontal = 32.dp))
        } }
    }
}

private fun near(l: List<EqPoint>, o: Offset, w: Float, h: Float): Int = l.indices.minByOrNull { k -> val dx = w * ln(l[k].hz / LOW) / ln(HIGH / LOW) - o.x; val dy = h * (0.5f - l[k].db / 30f) - o.y; dx * dx + dy * dy * 0.3f } ?: 0

private fun autoEqSheet() = Overlay.sheet { dismiss ->
    SheetTitle("AutoEq", tr("Projek terbuka dengan tetapan untuk beribu fon kepala. Cari model kau di autoeq.app, kemudian bawa failnya ke sini.", "An open project with settings for thousands of headphones. Find your model on autoeq.app, then bring its file here."))
    fun take(t: String) { val f = AutoEq.read(t); if (f == null) Overlay.toast(tr("Ini bukan tetapan AutoEq", "Those are not AutoEq settings")) else { if (f.bands != null) { AudioFx.setPoints(emptyList()); AudioFx.setBands(f.bands) } else { AudioFx.setBands(emptyList()); AudioFx.setPoints(f.points) }; Overlay.toast(tr("AutoEq digunakan", "AutoEq is in use"), R.drawable.ic_check) } }
    MenuItem(tr("Pilih fail", "Choose a file"), R.drawable.ic_file_down) { dismiss(); Ask.file("text/plain", "*/*") { u -> App.scope.launch { take(withContext(Dispatchers.IO) { runCatching { App.ctx.contentResolver.openInputStream(u)!!.use { i -> val b = ByteArray(200_000); var n = 0; while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) break; n += r }; String(b, 0, n) } }.getOrDefault("") }) } } }
    MenuItem(tr("Tampal teks", "Paste the text"), R.drawable.ic_text_cursor_input) { dismiss(); Overlay.write("AutoEq", "Preamp: -6.0 dB\nFilter 1: ON PK Fc 105 Hz Gain 2.5 dB Q 0.70", confirm = tr("Guna", "Use")) { take(it) } }
    MenuItem(tr("Buka autoeq.app", "Open autoeq.app"), R.drawable.ic_external_link) { dismiss(); runCatching { App.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://autoeq.app"))) } }
    Spacer(Modifier.height(6.dp))
}

/** A preset that was scanned: shown first, then used and kept under its name. */
fun scannedSound(json: String) {
    val s = runCatching { Net.json.decodeFromString(SavedEq.serializer(), json) }.getOrNull()?.takeIf { it.bands.size == AudioFx.bands.size && it.bands.all { b -> b.isFinite() && abs(b) <= 24f } }
    if (s == null) { Overlay.toast(tr("Kod ini rosak", "That code is damaged")); return }
    Overlay.confirm(tr("Guna \"${s.name.take(24)}\"?", "Use \"${s.name.take(24)}\"?"), tr("Equalizer ini akan digunakan dan disimpan dalam pratetap kau.", "This equalizer is used and kept among your presets."), tr("Guna", "Use")) {
        AudioFx.setBands(s.bands); AudioFx.setPoints(EqPoint.read(EqPoint.write(s.points))); AudioFx.savePreset(s.name.let { if (it in AudioFx.presets) "$it 2" else it }); Overlay.toast(tr("Equalizer digunakan", "Equalizer in use"), R.drawable.ic_check)
    }
}

// ---------------------------------------------------------------- the hearing check

/** One quiet note that grows until it is heard. */
private class Tone {
    private var t: AudioTrack? = null; private var p = 0.0
    fun open() { t = runCatching { AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()).setAudioFormat(AudioFormat.Builder().setSampleRate(44_100).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()).setBufferSizeInBytes(16_384).build().also { it.play() } }.getOrNull() }
    /** 0.3 seconds of sound and 0.2 of silence; blocking. */
    fun beep(hz: Int, db: Float) {
        val n = 22_050; val on = 13_230; val b = ShortArray(n * 2); val a = 10.0.pow(db / 20.0) * 32_767
        for (i in 0 until on) { val e = minOf(1.0, i / 900.0, (on - i) / 900.0); val v = (sin(p) * a * e).roundToInt().toShort(); p += 2 * PI * hz / 44_100; b[i * 2] = v; b[i * 2 + 1] = v }
        t?.write(b, 0, b.size)
    }
    fun close() { runCatching { t?.pause(); t?.flush() }; t?.release(); t = null }
}

@Composable
fun HearingScreen() {
    val heard = remember { mutableStateListOf<Float?>() }; var at by remember { mutableIntStateOf(-1) }; var level by remember { mutableFloatStateOf(-84f) }; val c = M.c; val worn by AudioFx.headphones.collectAsState(); var done by remember { mutableStateOf(false) }
    LaunchedEffect(at) {
        if (at < 0) return@LaunchedEffect
        if (at >= Hearing.notes.size) { done = true; return@LaunchedEffect }
        level = -84f; delay(500)
        val tone = Tone(); try { withContext(Dispatchers.IO) { tone.open(); while (isActive && level < -8f) { tone.beep(Hearing.notes[at], level); level += 3f } } } finally { tone.close() }
        // As loud as it gets, and still nothing.
        heard += null; at++
    }
    LargeTitleScreen(tr("Pendengaran", "Hearing"), actions = {}) {
        item(key = "h") { Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when {
                at < 0 -> {
                    Text(tr("Pakai fon kepala, duduk di tempat senyap, dan set kelantangan telefon kira-kira separuh.\n\nLapan nada dimainkan satu demi satu, bermula sangat perlahan. Tekan sebaik sahaja kau dengar.\n\nIni bukan ujian perubatan. Hasilnya cuma satu tetapan equalizer.", "Wear headphones, sit somewhere quiet, and set the phone's volume to about half.\n\nEight notes play one after another, very quietly at first. Tap as soon as you hear one.\n\nThis is not a medical test. The result is only an equalizer setting."), style = M.t.body, color = c.text2)
                    if (!worn) Text(tr("Fon kepala belum disambung.", "No headphones are connected."), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.danger, modifier = Modifier.padding(top = 14.dp))
                    Row(Modifier.padding(top = 24.dp)) { AccentButton(tr("Mula", "Start"), null, { if (NowPlaying.playing.value) PlayerConn.toggle(); heard.clear(); at = 0 }, Modifier.weight(1f)) }
                }
                done -> {
                    val bands = remember { Hearing.bands(heard.toList()) }
                    Text(tr("Siap", "Done"), style = M.t.title2, color = c.text)
                    Text(bands.mapIndexed { i, b -> (if (AudioFx.bands[i] >= 1000) "${AudioFx.bands[i] / 1000}k" else "${AudioFx.bands[i]}") + " %+.1f".format(b) }.joinToString("   "), style = M.t.callout, color = c.text2, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 14.dp))
                    if (heard.count { it == null } > 3) Text(tr("Banyak nada tak didengar. Kuatkan telefon sedikit dan cuba lagi.", "Many notes were not heard. Turn the phone up a little and try again."), style = M.t.callout, color = c.danger, textAlign = TextAlign.Center)
                    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccentButton(tr("Ulang", "Again"), R.drawable.ic_rotate_ccw, { done = false; at = -1 }, Modifier.weight(1f), filled = false)
                        AccentButton(tr("Guna", "Use"), R.drawable.ic_check, { AudioFx.setBands(bands); AudioFx.savePreset(tr("Telinga aku", "My ears")); Nav.pop(); Overlay.toast(tr("Disimpan sebagai \"Telinga aku\"", "Saved as \"My ears\""), R.drawable.ic_check) }, Modifier.weight(1f))
                    }
                }
                else -> {
                    Text("${at + 1} / ${Hearing.notes.size}", style = M.t.title2, color = c.text, modifier = Modifier.padding(top = 20.dp))
                    Text(tr("Tekan sebaik sahaja kau dengar bunyi.", "Tap as soon as you hear the sound."), style = M.t.body, color = c.text2, modifier = Modifier.padding(vertical = 14.dp))
                    AccentButton(tr("Aku dengar", "I hear it"), null, { Haptic.tap(); heard += level; at++ }, Modifier.fillMaxWidth().height(96.dp))
                    Box(Modifier.size(20.dp)); Text(tr("Batal", "Cancel"), style = M.t.callout, color = c.accent, modifier = Modifier.clip(RoundedRectangle(12.dp)).pointerInput(Unit) { detectTapGestures { at = -1 } }.padding(12.dp))
                }
            }
        } }
    }
}
