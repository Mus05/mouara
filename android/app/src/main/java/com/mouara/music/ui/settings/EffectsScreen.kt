package com.mouara.music.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.alive.PlayPauseIcon
import com.mouara.music.ui.alive.SlideIn
import com.mouara.music.ui.alive.bassGlow
import com.mouara.music.ui.alive.breathing
import com.mouara.music.ui.alive.heartBurst
import com.mouara.music.ui.alive.loop
import com.mouara.music.ui.alive.sheen
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.SoftChip
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.player.FancyLine
import com.mouara.music.ui.player.bars
import com.mouara.music.ui.player.dots
import com.mouara.music.ui.player.mirror
import com.mouara.music.ui.player.ring
import com.mouara.music.ui.player.visualiserKinds
import com.mouara.music.ui.player.visualiserName
import com.mouara.music.ui.player.wave
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/** Every effect of 3.3, with a sample at the top that shows at once what a switch does. */
@Composable
fun EffectsScreen() {
    LargeTitleScreen(tr("Kesan & animasi", "Effects & animation"), actions = {}) {
        item(key = "preview") { FxPreview() }
        item(key = "level") {
            val level = Fx.level.now()
            SLabel(tr("Tahap kesan", "Level"))
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("original", "premium", "max").forEach { k -> SoftChip(Fx.levelName(k), level == k) { Fx.apply(k); Haptic.tap(); Overlay.toast(Fx.levelName(k), R.drawable.ic_check) } }
            }
            Text(
                when (level) {
                    "original" -> tr("Rupa dan gerakan tepat seperti 3.2.", "Looks and moves exactly like 3.2."); "max" -> tr("Semua kesan hidup. Guna lebih bateri.", "Every effect on. Uses more battery.")
                    "custom" -> tr("Pilihan kau sendiri.", "Your own choice."); else -> tr("Kesan halus yang seimbang.", "Gentle, balanced effects.")
                }, style = M.t.footnote, color = M.c.text2, modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp),
            )
        }
        item(key = "pace") {
            SLabel(tr("Gerakan", "Motion"))
            SGroup {
                SChoice(R.drawable.ic_move, tr("Animasi", "Animations"), Prefs.motion, listOf("full" to tr("Penuh", "Full"), "reduced" to tr("Dikurangkan", "Reduced")))
                SIntSlider(R.drawable.ic_gauge, tr("Kelajuan animasi", "Animation speed"), Fx.motionSpeed, 50..200, "%")
                SChoice(R.drawable.ic_panel_top, tr("Tukar halaman", "Changing pages"), Fx.pageMotion, listOf("slide" to tr("Gelongsor", "Slide"), "fade" to tr("Pudar", "Fade"), "zoom" to tr("Zum", "Zoom"))) { Fx.touched() }
                SToggle(R.drawable.ic_zap, tr("Kurangkan bila bateri rendah", "Fewer effects on low battery"), Fx.ecoBattery, tr("Di bawah 15%, kesan berehat sampai telefon dicas", "Below 15% the effects rest until the phone is charged"), divider = false)
            }
        }
        item(key = "vis") {
            SLabel(tr("Visualiser dan latar pemain", "Visualiser and player background"))
            SGroup {
                SChoice(R.drawable.ic_audio_waveform, "Visualiser", Prefs.visualizer, visualiserKinds.map { it to visualiserName(it) })
                SChoice(R.drawable.ic_palette, tr("Warna visualiser", "Visualiser colour"), Fx.visColor, listOf("white" to tr("Putih", "White"), "song" to tr("Ikut lagu", "From the song"))) { Fx.touched() }
                SIntSlider(R.drawable.ic_activity, tr("Kepekaan", "Sensitivity"), Fx.visSense, 40..220, "%") { Fx.touched() }
                SIntSlider(R.drawable.ic_waves_horizontal, tr("Kelajuan latar", "Background speed"), Fx.bgSpeed, 0..300, "%") { Fx.touched() }
                SIntSlider(R.drawable.ic_contrast, tr("Kegelapan latar", "Background darkness"), Fx.bgDim, 0..70, "%") { Fx.touched() }
                SIntSlider(R.drawable.ic_speaker, tr("Denyut ikut bass", "Pulse with the bass"), Fx.bgBeat, 0..250, "%", divider = false) { Fx.touched() }
            }
        }
        item(key = "line") {
            SLabel(tr("Garis masa dan langit Utama", "Time line and Home sky"))
            SGroup {
                SChoice(R.drawable.ic_audio_lines, tr("Gaya garis masa", "Time line style"), Fx.scrubStyle, listOf("plain" to tr("Biasa", "Plain"), "wavy" to tr("Beralun", "Wavy"), "wave" to tr("Bar (hiasan)", "Bars (decoration)"))) { Fx.touched() }
                SChoice(R.drawable.ic_cloud_moon, tr("Latar Utama", "Home background"), Fx.homeSky, listOf("both" to tr("Aurora dan gelembung", "Aurora and bubbles"), "aurora" to "Aurora", "bubbles" to tr("Gelembung", "Bubbles"), "stars" to tr("Bintang", "Stars"), "off" to tr("Mati", "Off")), divider = false) { Fx.touched() }
            }
        }
        Fx.Group.entries.forEach { g ->
            item(key = "g-$g") {
                SLabel(Fx.groupName(g))
                val list = Fx.switches.filter { it.group == g }
                SGroup { list.forEachIndexed { i, s -> SToggle(s.icon, s.title, s.pref, divider = i < list.lastIndex) { Fx.touched() } } }
            }
        }
        item(key = "opening") {
            SLabel(tr("Pembukaan dan sentuhan", "Opening and touch"))
            SGroup {
                SToggle(R.drawable.ic_sparkles, tr("Animasi pembukaan", "Opening animation"), Prefs.introAnim)
                SChoice(R.drawable.ic_timer, tr("Panjang pembukaan", "Opening length"), Fx.introLength, listOf("full" to tr("Penuh", "Full"), "short" to tr("Pendek", "Short")))
                SToggle(R.drawable.ic_vibrate, tr("Getaran", "Vibration"), Prefs.haptics) { if (it) Haptic.tap() }
                SChoice(R.drawable.ic_activity, tr("Kekuatan getaran", "Vibration strength"), Fx.hapticLevel, listOf(1 to tr("Lembut", "Light"), 2 to tr("Sederhana", "Medium"), 3 to tr("Kuat", "Strong"))) { Haptic.tap() }
                SToggle(R.drawable.ic_volume_1, tr("Bunyi sentuhan", "Touch sounds"), Fx.touchSound, tr("Titisan air yang sangat perlahan", "A very quiet drop of water"), divider = false)
            }
        }
        item(key = "reset") {
            Box(Modifier.padding(16.dp)) { AccentButton(tr("Set semula semua kesan", "Reset every effect"), R.drawable.ic_rotate_ccw, { Fx.apply("premium"); Prefs.motion.reset(); Prefs.visualizer.reset(); Haptic.thump(); Overlay.toast(tr("Kesan ditetapkan semula", "Effects reset"), R.drawable.ic_check) }, Modifier.fillMaxWidth(), filled = false) }
        }
    }
}

/** A small player that plays nothing: touch the heart, the button or the line. */
@Composable
private fun FxPreview() {
    val c = M.c; val white = Color.White
    val art by NowPlaying.art.collectAsState(); val palette by NowPlaying.palette.collectAsState(); val song by NowPlaying.song.collectAsState()
    var playing by remember { mutableStateOf(true) }; var liked by remember { mutableStateOf(false) }; var n by remember { mutableIntStateOf(0) }; var at by remember { mutableFloatStateOf(0.4f) }
    LaunchedEffect(Unit) { while (true) { delay(4200); n++ } }
    val t = loop(0f, (2 * PI).toFloat(), 1700, rest = 0.8f)
    // Not the music: made-up levels, so the page shows something also when nothing plays.
    fun beat() = if (playing) (0.5f + 0.5f * sin(t.value * 2f)) else 0f
    val fake = remember { FloatArray(32) }
    val kind = Prefs.visualizer.now(); val own = Fx.visColor.now(); val sense = Fx.visSense.now() / 100f; val accent = Color(NowPlaying.accent.collectAsState().value)
    val tone = if (own == "song") androidx.compose.ui.graphics.lerp(accent, white, 0.25f) else white
    val a = Color(palette.firstOrNull() ?: 0xFF6D5BD0.toInt()); val b = Color(palette.getOrNull(1) ?: 0xFFE0569B.toInt()); val dim = Fx.bgDim.now() / 100f
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedRectangle(26.dp)).background(Brush.linearGradient(listOf(a, b))).background(Color.Black.copy(alpha = dim + 0.10f)).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(84.dp).breathing(Fx.on(Fx.artBreath) && playing, 0.05f).clip(RoundedRectangle(14.dp)).sheen(n, Fx.on(Fx.artSheen))) {
                val bmp = art
                if (bmp != null) Image(remember(bmp) { bmp.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFFFF7A59), Color(0xFF5B3BE8)))), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.io_musical_notes), null, tint = white, modifier = Modifier.size(34.dp)) }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                SlideIn(n % 2, Fx.on(Fx.titleSlide)) { k -> Text(if (k == 0) song?.title ?: "Mouara" else tr("Pratonton", "Preview"), style = M.t.title3.copy(fontWeight = FontWeight.Bold), color = white, maxLines = 1) }
                Text(Fx.levelName(Fx.level.now()), style = M.t.subhead, color = white.copy(alpha = 0.75f))
            }
            Box(Modifier.size(42.dp).heartBurst(liked, "preview", Color(0xFFFF375F)).clip(CircleShape).background(white.copy(alpha = 0.14f)).pressable({ liked = !liked; if (liked) Haptic.thump() else Haptic.tap() }), contentAlignment = Alignment.Center) {
                Icon(painterResource(if (liked) R.drawable.io_heart else R.drawable.ic_heart), tr("Suka", "Like"), tint = if (liked) Color(0xFFFF375F) else white, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.bassGlow(Fx.on(Fx.playGlow) && playing, white) { beat() }.size(46.dp).clip(CircleShape).pressable({ playing = !playing; Haptic.tap() }), contentAlignment = Alignment.Center) { PlayPauseIcon(playing, white, 34.dp, 2f) }
        }
        if (kind != "off") Canvas(Modifier.padding(top = 12.dp).fillMaxWidth().height(if (kind == "ring") 96.dp else 46.dp)) {
            for (i in fake.indices) fake[i] = if (playing) ((0.30f + 0.55f * (0.5f + 0.5f * sin(t.value * (1 + i % 3) + i * 0.9f))) * (1f - i / 48f) * sense).coerceIn(0f, 1f) else 0f
            when (kind) { "wave" -> wave(fake, tone); "ring" -> ring(fake, beat(), tone); "dots" -> dots(fake, tone); "mirror" -> mirror(fake, tone); else -> bars(fake, tone) }
        }
        val line = Fx.scrubStyle.now(); var dragging by remember { mutableStateOf(false) }
        Box(
            Modifier.padding(top = 12.dp).fillMaxWidth().height(26.dp).pointerInput(Unit) { detectTapGestures { at = (it.x / size.width).coerceIn(0f, 1f) } }
                .pointerInput(Unit) { detectHorizontalDragGestures(onDragStart = { dragging = true }, onDragEnd = { dragging = false }, onDragCancel = { dragging = false }) { ch, _ -> at = (ch.position.x / size.width).coerceIn(0f, 1f); Haptic.tick() } },
            contentAlignment = Alignment.CenterStart,
        ) {
            if (line != "plain") FancyLine(line, at, white, dragging)
            else Box(Modifier.fillMaxWidth().height(6.dp).clip(Capsule()).background(white.copy(alpha = 0.22f))) { Box(Modifier.fillMaxWidth(at).height(6.dp).background(white.copy(alpha = 0.8f))) }
            if (Fx.timeGlow.now()) Canvas(Modifier.matchParentSize()) { val o = Offset(size.width * at, size.height / 2); val r = 13.dp.toPx(); drawCircle(Brush.radialGradient(listOf(white.copy(alpha = 0.55f), white.copy(alpha = 0f)), o, r), r, o); drawCircle(white, 3.6.dp.toPx(), o) }
        }
    }
    if (c.dark) Spacer(Modifier.height(2.dp))
}

/** Any colour for the accent: hue on one bar, strength on the other. */
fun accentSheet() = Overlay.sheet { dismiss ->
    val start = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(Fx.customAccent.value, it) } }
    var hue by remember { mutableFloatStateOf(start[0]) }; var sat by remember { mutableFloatStateOf(start[1].coerceIn(0.2f, 1f)) }; var light by remember { mutableFloatStateOf(start[2].coerceIn(0.4f, 1f)) }
    val col = Color.hsv(hue, sat, light)
    SheetTitle(tr("Warna aksen sendiri", "Your own accent colour"))
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(col).border(1.dp, M.c.line, CircleShape)); Spacer(Modifier.width(16.dp))
        Text(tr("Contoh teks", "Sample text"), style = M.t.title3, color = col, modifier = Modifier.weight(1f)); Text("#%06X".format(col.toArgb() and 0xFFFFFF), style = M.t.callout, color = M.c.text2)
    }
    Bar(hue / 360f, Brush.horizontalGradient((0..12).map { Color.hsv(it * 30f % 360f, 0.85f, 1f) })) { hue = (it * 360f).coerceIn(0f, 359.9f) }
    Bar((sat - 0.2f) / 0.8f, Brush.horizontalGradient(listOf(Color.hsv(hue, 0.2f, light), Color.hsv(hue, 1f, light)))) { sat = 0.2f + 0.8f * it }
    Bar((light - 0.4f) / 0.6f, Brush.horizontalGradient(listOf(Color.hsv(hue, sat, 0.4f), Color.hsv(hue, sat, 1f)))) { light = 0.4f + 0.6f * it }
    Box(Modifier.padding(20.dp)) { AccentButton(tr("Guna warna ini", "Use this colour"), R.drawable.ic_check, { Fx.customAccent.value = col.toArgb(); Prefs.accent.value = "custom"; Haptic.thump(); dismiss() }, Modifier.fillMaxWidth()) }
}

@Composable
private fun Bar(at: Float, brush: Brush, set: (Float) -> Unit) {
    val now by androidx.compose.runtime.rememberUpdatedState(set)
    Box(Modifier.padding(horizontal = 20.dp, vertical = 9.dp).fillMaxWidth().height(30.dp)
        .pointerInput(Unit) { detectTapGestures { now((it.x / size.width).coerceIn(0f, 1f)) } }
        .pointerInput(Unit) { detectHorizontalDragGestures { ch, _ -> ch.consume(); now((ch.position.x / size.width).coerceIn(0f, 1f)) } }) {
        Box(Modifier.fillMaxSize().clip(Capsule()).background(brush))
        Canvas(Modifier.fillMaxSize()) { val r = size.height / 2; val x = r + (size.width - 2 * r) * at.coerceIn(0f, 1f); drawCircle(Color.White, r * 0.86f, Offset(x, r)); drawCircle(Color.Black.copy(alpha = 0.22f), r * 0.86f, Offset(x, r), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())) }
    }
}
