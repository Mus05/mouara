package com.mouara.music.ui.settings

import com.mouara.music.ui.glass.pane
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.mouara.music.App
import com.mouara.music.BuildConfig
import com.mouara.music.R
import com.mouara.music.backup.Backup
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.MediaCache
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.marked
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.components.rowMotion
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Where every setting lives, for the search field at the top of Settings. */
object SettingsIndex {
    class Entry(val name: String, val page: String, val more: String = "")

    fun all(): List<Entry> = listOf(
        Entry(tr("Bahasa", "Language"), "general", "melayu english"), Entry(tr("Rantau kandungan", "Content region"), "general"), Entry(tr("Tab mula", "Start tab"), "general"), Entry(tr("Sembunyi lagu eksplisit", "Hide explicit songs"), "general"),
        Entry(tr("Sejarah dengar", "Listening history"), "general", "privasi privacy"), Entry(tr("Sesi peribadi", "Private session"), "general", "incognito"), Entry(tr("Getaran", "Vibration"), "effects", "haptik haptic"), Entry(tr("Lagu yang takkan dimainkan", "Songs left out"), "blocked", "block sekat"),
        Entry(tr("Teks tebal", "Bold text"), "general", "akses accessibility"), Entry(tr("Kontras tinggi", "High contrast"), "general", "akses accessibility"), Entry(tr("Butang pemain besar", "Large player buttons"), "general"), Entry(tr("Saiz teks app", "App text size"), "appearance", "besar kecil"),
        Entry(tr("Kualiti audio", "Audio quality"), "playback", "bitrate kbps wifi data"), Entry("Hi-Fi 32-bit", "playback"), Entry(tr("Seimbangkan kelantangan", "Normalise volume"), "playback"), Entry(tr("Langkau senyap", "Skip silence"), "playback"), Entry(tr("Studio bunyi", "Sound studio"), "playback", "equalizer bass dolby 8d karaoke"),
        Entry(tr("Tempo dan pic", "Tempo and pitch"), "playback", "laju speed"), Entry(tr("Kualiti video", "Video quality"), "playback", "hd 1080p"), Entry(tr("Radio tanpa henti", "Endless radio"), "playback", "autoplay"), Entry(tr("Peralihan licin", "Smooth transitions"), "playback", "crossfade"),
        Entry(tr("Jeda lembut", "Soft pause"), "playback", "pudar fade"), Entry(tr("Butang lompat", "Jump buttons"), "playback", "10 saat seconds"), Entry(tr("Pemasa tidur", "Sleep timer"), "playback"), Entry(tr("Terbalikkan untuk jeda", "Turn over to pause"), "playback"), Entry(tr("Goncang untuk lagu seterusnya", "Shake for the next song"), "playback"),
        Entry(tr("Peringatan rehat telinga", "Ear rest reminder"), "playback"), Entry(tr("Henti muzik bila app ditutup", "Stop music when the app is closed"), "playback"), Entry(tr("Artis sama berturut-turut", "Same artist in a row"), "playback"),
        Entry(tr("Tema", "Theme"), "appearance", "gelap cerah dark light jadual schedule"), Entry(tr("Warna aksen", "Accent colour"), "appearance"), Entry(tr("Font app", "App font"), "appearance"), Entry(tr("Kebulatan bucu", "Roundness"), "appearance", "corner"), Entry(tr("Gaya pemain", "Player style"), "appearance", "kad card"),
        Entry(tr("Bentuk cover", "Cover shape"), "appearance", "piring hitam vinyl bulat"), Entry(tr("Latar pemain", "Player background"), "appearance"), Entry(tr("Mod fokus", "Focus mode"), "appearance"), Entry(tr("Bar kelantangan", "Volume bar"), "appearance"), Entry(tr("Bahagian Utama", "Parts of Home"), "appearance"),
        Entry(tr("Butang terapung di Utama", "Floating buttons on Home"), "appearance"), Entry(tr("Ikon app", "App icon"), "appearance"), Entry(tr("Label tab", "Tab labels"), "appearance"), Entry(tr("Artwork HD", "HD artwork"), "appearance"),
        Entry(tr("Tahap kesan", "Effect level"), "effects", "premium asal original"), Entry("Visualiser", "effects", "cincin ring bar"), Entry(tr("Kelajuan animasi", "Animation speed"), "effects"), Entry(tr("Garis masa beralun", "Wavy time line"), "effects"), Entry(tr("Zarah cahaya", "Floating light"), "effects"), Entry(tr("Latar Utama", "Home background"), "effects", "aurora bintang stars"),
        Entry(tr("Bunyi sentuhan", "Touch sounds"), "effects"), Entry(tr("Pembukaan", "Opening"), "effects", "splash intro"), Entry(tr("Kaca cecair", "Liquid glass"), "performance", "kekuatan"), Entry(tr("Kadar segar semula tinggi", "High refresh rate"), "performance", "120hz"), Entry(tr("Uji telefon ini", "Test this phone"), "performance"),
        Entry(tr("Sumber lirik", "Lyrics sources"), "lyrics"), Entry(tr("Saiz teks lirik", "Lyrics text size"), "lyrics"), Entry(tr("Terjemah lirik", "Translate lyrics"), "lyrics"), Entry(tr("Anjakan masa lirik", "Lyrics timing"), "lyrics"), Entry(tr("Warna dan gerakan lirik", "Lyrics colour and motion"), "lyrics"),
        Entry(tr("Bateri", "Battery"), "battery", "jimat saver power kuasa 60 hz"), Entry(tr("Had bateri telefon", "Your phone's battery limits"), "battery", "latar background"),
        Entry(tr("Penggera bangun", "Wake-up alarm"), "playback", "alarm jam bangun"), Entry(tr("Kunci barisan", "Lock the queue"), "playback"), Entry(tr("Cara rawak", "How to shuffle"), "playback", "shuffle"), Entry(tr("Ketuk fon kepala", "Headphone taps"), "playback", "headset earbuds"),
        Entry(tr("Main bila Bluetooth disambung", "Play when Bluetooth connects"), "playback", "kereta car"), Entry(tr("Kelantangan setiap peranti", "Volume of each device"), "playback"), Entry(tr("Kunci app", "App lock"), "general", "cap jari pin fingerprint sorok hide"), Entry(tr("Akaun Mouara", "Mouara account"), "mouara", "login log masuk awan cloud simpan save sync segerak kata laluan password"),
        Entry(tr("Had ruang muat turun", "Download limit"), "data", "gb storan storage penuh"), Entry(tr("Kad SD", "Memory card"), "data", "sd card muat turun download"), Entry(tr("Muat turun lagu yang disukai", "Download songs you like"), "data", "automatik automatic offline"),
        Entry(tr("Baris lirik dalam notifikasi", "Lyric line in the notification"), "lyrics", "kereta bluetooth"), Entry(tr("Gulung lirik tanpa masa", "Roll lyrics without times"), "lyrics", "autoscroll laju speed"), Entry(tr("Lirik untuk lagu dimuat turun", "Lyrics for downloaded songs"), "lyrics", "offline luar talian"), Entry(tr("Cari lagu melalui liriknya", "Find a song by its lyrics"), "lyrics"), Entry(tr("Baris disimpan", "Kept lines"), "lyrics"),
        Entry(tr("Had kelantangan", "Volume limit"), "playback", "telinga maksimum studio bunyi"), Entry("Mono", "playback", "satu telinga one ear studio bunyi"), Entry(tr("Bunyi latar", "Background sounds"), "playback", "hujan ombak kipas rain waves fan tidur sleep"), Entry("AutoEq", "playback", "equalizer parametric studio bunyi"), Entry(tr("Bunyi ikut peranti", "Sound of each device"), "playback", "equalizer fon kepala kereta"),
        Entry(tr("Susun Utama", "Arrange Home"), "appearance", "susunan order bahagian semat pinned"), Entry(tr("Radio tanpa lagu disukai", "Radio without liked songs"), "playback"),
        Entry(tr("Butang dalam notifikasi", "Buttons in the notification"), "widgets"), Entry(tr("Pautan dari app lain", "Links from other apps"), "widgets", "kongsi share barisan queue"), Entry(tr("Penyelamat skrin", "Screen saver"), "widgets", "jam clock cas charge dream"), Entry("Tasker", "widgets", "automasi automation macrodroid"), Entry("Android Auto", "widgets", "kereta car"), Entry(tr("Notifikasi muat turun siap", "Downloads finished notification"), "widgets"),
        Entry(tr("Sebut nama lagu", "Say the song's name"), "drive", "suara voice tts"), Entry(tr("Bacakan mesej geng", "Read gang messages aloud"), "drive"), Entry(tr("Buka sendiri di dalam kereta", "Open by itself in the car"), "drive", "bluetooth automatik"), Entry(tr("Pemasa fokus", "Focus timer"), "desk", "pomodoro 25 5"), Entry(tr("Jam flip", "Flip clock"), "desk"),
        Entry(tr("Profil tetapan", "Settings profiles"), "general", "rumah kereta malam home car night"), Entry(tr("Baru ditukar", "Recently changed"), "general", "batal undo"), Entry(tr("Mod kanak-kanak", "Kids mode"), "general", "anak children"), Entry(tr("Arahan suara", "Voice commands"), "general", "cakap speak mikrofon"), Entry(tr("Kongsi rupa dengan kod QR", "Share this look as a QR code"), "appearance"), Entry(tr("Semakan app", "App check"), "about", "sambungan kebenaran masalah problem permission"), Entry(tr("Panduan ciri baharu", "Guide to what's new"), "about"),
        Entry("Dynamic Island", "island"), Entry(tr("Mod memandu", "Driving mode"), "drive", "maps kereta"), Entry("Widget", "widgets"), Entry(tr("Mod meja", "Desk mode"), "desk", "jam clock"),
        Entry(tr("Jimat data", "Data saver"), "data"), Entry(tr("Muat turun", "Downloads"), "data", "wifi offline"), Entry(tr("Cache lagu", "Song cache"), "data", "storan storage"), Entry(tr("Sandaran", "Backup"), "data", "pulih restore export import"), Entry(tr("Set semula tetapan", "Reset settings"), "data"), Entry(tr("Tetapan hari sebelumnya", "Settings of an earlier day"), "data", "batal undo semalam yesterday"),
        Entry(tr("Muzik terhenti sendiri", "Music stops by itself"), "background", "latar background autostart automula hyperos bateri"), Entry(tr("Versi ujian awal", "Early test versions"), "about", "beta"),
        Entry(tr("Akaun YouTube Music dan Spotify", "YouTube Music and Spotify accounts"), "account", "login log masuk"), Entry(tr("Kemas kini", "Updates"), "about", "versi version"), Entry(tr("Apa yang baharu", "What's new"), "about"), Entry(tr("Lesen", "Licences"), "licenses"),
    )

    fun find(q: String): List<Entry> { val t = q.trim(); return if (t.length < 2) emptyList() else all().filter { e -> t.split(' ').all { w -> e.name.contains(w, true) || e.more.contains(w, true) } } }
    fun pageName(p: String) = when (p) {
        "general" -> tr("Umum", "General"); "playback" -> tr("Main balik", "Playback"); "appearance" -> tr("Rupa", "Appearance"); "effects" -> tr("Kesan & animasi", "Effects & animation"); "performance" -> tr("Prestasi", "Performance"); "lyrics" -> tr("Lirik", "Lyrics")
        "battery", "background" -> tr("Bateri", "Battery"); "mouara" -> tr("Akaun Mouara", "Mouara account"); "data" -> "Data"; "about" -> tr("Tentang", "About"); "desk" -> tr("Mod meja", "Desk mode"); "drive" -> tr("Mod memandu", "Driving mode"); "account" -> tr("Akaun", "Account"); "island" -> "Dynamic Island"; "blocked" -> tr("Umum", "General"); else -> "Widget"
    }
}

@Composable
fun SettingsSearch(query: String, set: (String) -> Unit) {
    val c = M.c
    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(46.dp).pane(Capsule()).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_search), null, tint = c.text3, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(tr("Cari tetapan", "Search settings"), style = M.t.body, color = c.text3)
            BasicTextField(query, set, singleLine = true, textStyle = M.t.body.copy(color = c.text), cursorBrush = SolidColor(c.accent), modifier = Modifier.fillMaxWidth())
        }
        if (query.isNotEmpty()) Icon(painterResource(R.drawable.ic_x), tr("Kosongkan", "Clear"), tint = c.text2, modifier = Modifier.size(19.dp).pressable({ set("") }))
    }
}

@Composable
fun SettingsHits(query: String) {
    val hits = remember(query) { SettingsIndex.find(query) }
    if (hits.isEmpty()) EmptyState(R.drawable.ic_search, tr("Tiada tetapan dengan nama itu", "No setting with that name"))
    else SGroup { hits.forEachIndexed { i, e -> Column(Modifier.pressable({ Nav.push(Route.SettingsPage(e.page)) })) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(marked(e.name, query), style = M.t.headline.copy(fontWeight = FontWeight.Medium), color = M.c.text); Text(SettingsIndex.pageName(e.page), style = M.t.subhead, color = M.c.text2) }
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = M.c.text3, modifier = Modifier.size(20.dp))
        }
        if (i < hits.lastIndex) SDivider()
    } } }
}

/** What was left out with "Don't play again", and the way back. */
@Composable
fun BlockedScreen() {
    val lib by Library.data.collectAsState(); val c = M.c
    LargeTitleScreen(tr("Takkan dimainkan", "Left out"), actions = {}) {
        if (lib.blocked.isEmpty() && lib.blockedArtists.isEmpty()) item { EmptyState(R.drawable.ic_ban, tr("Tiada lagu atau artis disekat", "Nothing is left out"), tr("Guna \"Jangan main lagi\" dalam menu lagu.", "Use \"Don't play again\" in a song's menu.")) }
        if (lib.blockedArtists.isNotEmpty()) {
            item { SLabel(tr("Artis", "Artists")) }
            items(lib.blockedArtists, key = { "a-$it" }) { a -> Row(rowMotion().fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_mic_vocal), null, tint = c.text2, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(14.dp)); Text(a, style = M.t.body, color = c.text, modifier = Modifier.weight(1f))
                Text(tr("Benarkan", "Allow"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.accent, modifier = Modifier.pressable({ Haptic.tap(); Library.unblockArtist(a) }))
            } }
        }
        if (lib.blocked.isNotEmpty()) {
            item { SLabel(tr("Lagu", "Songs")) }
            items(lib.blocked, key = { "s-${it.id}" }) { s -> Row(rowMotion().fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(s.thumbnail, Modifier.size(46.dp), androidx.compose.foundation.shape.CircleShape, hdSize = 226); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { Text(s.title, style = M.t.body, color = c.text, maxLines = 1); Text(s.artistText, style = M.t.subhead, color = c.text2, maxLines = 1) }
                Text(tr("Benarkan", "Allow"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.accent, modifier = Modifier.pressable({ Haptic.tap(); Library.unblock(s) }))
            } }
        }
    }
}

@Composable
fun DeskSettings() {
    LargeTitleScreen(tr("Mod meja", "Desk mode"), actions = {}) {
        item {
            SGroup {
                SRow(R.drawable.io_play, tr("Buka mod meja", "Open desk mode"), tr("Leret ke sisi untuk tukar muka jam", "Swipe sideways to change the face")) { com.mouara.music.ui.desk.Desk.open = true }
                SChoice(R.drawable.ic_clock, tr("Jam", "Clock"), Fx.deskHours, listOf("auto" to tr("Ikut telefon", "Like the phone"), "12" to tr("12 jam", "12 hours"), "24" to tr("24 jam", "24 hours")))
                SToggle(R.drawable.ic_timer, tr("Tunjuk saat", "Show seconds"), Fx.deskSeconds)
                SToggle(R.drawable.ic_zap, tr("Tunjuk bateri", "Show battery"), Fx.deskBattery)
                SToggle(R.drawable.ic_moon, tr("Warna malam", "Night colour"), Fx.deskNight, tr("Merah malap dari 9 malam hingga 6 pagi", "Dim red from 9 pm to 6 am"))
                SToggle(R.drawable.ic_disc_3, tr("Cincin bunyi pada piring hitam", "Sound ring around the record"), Fx.deskRing, divider = false)
            }
        }
    }
}

private fun size(dir: File): Long = dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
fun mb(bytes: Long) = if (bytes >= 1L shl 30) "%.1f GB".format(bytes / (1L shl 30).toDouble()) else "${bytes / (1 shl 20)} MB"

/** What Mouara keeps on the phone, as one bar with its parts named underneath. */
@Composable
fun StorageCard(version: Int) {
    val c = M.c; var pictures by remember { mutableLongStateOf(0L) }
    LaunchedEffect(version) { pictures = withContext(Dispatchers.IO) { runCatching { size(App.ctx.cacheDir.resolve("images")) }.getOrDefault(0L) } }
    val parts = listOf(tr("Muat turun", "Downloads") to MediaCache.downloadBytes(), tr("Cache lagu", "Song cache") to MediaCache.playbackBytes(), tr("Imej", "Images") to pictures)
    val total = parts.sumOf { it.second }.coerceAtLeast(1); val tones = listOf(c.accent, c.accent.copy(alpha = 0.58f), c.accent.copy(alpha = 0.28f))
    Column(Modifier.padding(18.dp)) {
        Row { Text(tr("Digunakan oleh Mouara", "Used by Mouara"), style = M.t.headline.copy(fontWeight = FontWeight.Medium), color = c.text, modifier = Modifier.weight(1f)); Text(mb(parts.sumOf { it.second }), style = M.t.headline, color = c.text) }
        Canvas(Modifier.padding(vertical = 12.dp).fillMaxWidth().height(12.dp).clip(Capsule()).background(c.chip)) {
            var x = 0f; val gap = 2.dp.toPx()
            parts.forEachIndexed { i, (_, v) -> val w = size.width * v / total; if (w > gap) drawRect(tones[i], Offset(x, 0f), Size(w - gap, size.height)); x += w }
        }
        parts.forEachIndexed { i, (n, v) -> Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(tones[i])); Spacer(Modifier.width(9.dp)); Text(n, style = M.t.subhead, color = c.text2, modifier = Modifier.weight(1f)); Text(mb(v), style = M.t.subhead, color = c.text)
        } }
    }
}

/** Backups kept inside the app: the weekly ones and those made by hand. */
fun localBackupsSheet() = Overlay.sheet { dismiss ->
    val files = remember { Backup.locals() }
    SheetTitle(tr("Sandaran dalam telefon", "Backups on this phone"), tr("Hilang jika Mouara dibuang dari telefon. Simpan satu di tempat lain juga.", "They go when Mouara is uninstalled. Keep one elsewhere too."))
    val fmt = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
    files.forEach { f -> MenuItem(fmt.format(Date(f.lastModified())), R.drawable.ic_rotate_ccw, value = "${f.length() / 1024} KB") {
        dismiss()
        backupSheet(f, fmt.format(Date(f.lastModified())))
    } }
    if (files.isEmpty()) Text(tr("Belum ada sandaran.", "No backups yet."), style = M.t.subhead, color = M.c.text2, modifier = Modifier.padding(20.dp))
    Spacer(Modifier.height(6.dp))
}

/** One backup: look inside, or take all of it back. */
private fun backupSheet(f: File, name: String) = Overlay.sheet { dismiss ->
    SheetTitle(name, "${f.length() / 1024} KB")
    MenuItem(tr("Lihat isi dahulu", "Look inside first"), R.drawable.ic_search) {
        dismiss(); App.scope.launch { withContext(Dispatchers.IO) { runCatching { com.mouara.music.core.Net.json.decodeFromString(com.mouara.music.backup.BackupFile.serializer(), f.readText()).library } }.onSuccess { com.mouara.music.ui.account.insideSheet(name, it) }.onFailure { Overlay.toast(tr("Sandaran ini rosak", "This backup is damaged"), R.drawable.ic_octagon_exclamation_point) } }
    }
    MenuItem(tr("Pulihkan pustaka dan tetapan", "Restore library and settings"), R.drawable.ic_rotate_ccw) {
        dismiss()
        Overlay.confirm(tr("Pulihkan sandaran ini?", "Restore this backup?"), tr("Pustaka dan tetapan sekarang akan diganti dengan yang dari ", "Your library and settings are replaced by those of ") + name + ".", tr("Pulihkan", "Restore")) {
            App.scope.launch { withContext(Dispatchers.IO) { runCatching { f.readText() } }.mapCatching { Backup.restore(it).getOrThrow() }.onSuccess { Overlay.toast(tr("Dipulihkan", "Restored"), R.drawable.ic_check) }.onFailure { Overlay.toast(tr("Sandaran ini rosak", "This backup is damaged"), R.drawable.ic_octagon_exclamation_point) } }
        }
    }
    Spacer(Modifier.height(6.dp))
}

fun resetSettings() = Overlay.confirm(tr("Set semula tetapan?", "Reset settings?"), tr("Semua tetapan kembali seperti asal. Lagu, playlist, sejarah dan akaun tidak disentuh. Bahasa kekal.", "Every setting goes back to the way it was. Songs, playlists, history and accounts are not touched. The language stays."), tr("Set semula", "Reset")) {
    Prefs.exportable.filter { it !== Prefs.language && it !== Prefs.region && it !== Prefs.appIcon }.forEach { it.reset() }
    com.mouara.music.playback.AudioFx.reload()
    Haptic.thump(); Overlay.toast(tr("Tetapan ditetapkan semula", "Settings reset"), R.drawable.ic_check)
}

/** Shown once after an update, and from About. */
fun newsSheet() = Overlay.sheet { dismiss ->
    val inside = com.mouara.music.account.Account.state.value != com.mouara.music.account.Account.State.SignedOut
    SheetTitle(tr("Apa yang baharu dalam ${BuildConfig.VERSION_NAME}", "What's new in ${BuildConfig.VERSION_NAME}"), tr("Rupa baharu. Semua ciri lama masih ada.", "A new look. Everything from before is still here."))
    listOf(
        Triple(R.drawable.ic_droplet, tr("Kaca cecair", "Liquid glass"), tr("Gelap sepenuhnya, dengan cahaya daripada cover lagu di belakang kaca", "Dark throughout, with the light of the cover behind the glass")),
        Triple(R.drawable.ic_disc_3, tr("Cakera pemain", "The player's disc"), tr("Seret cakera ke tepi untuk tukar lagu, tarik ke bawah untuk tutup", "Turn the disc sideways to change songs, pull it down to close")),
        Triple(R.drawable.ic_app_window, tr("Ikon baharu", "New icons"), tr("Titisan kaca dengan bar bunyi, enam warna. Pilih di Tetapan > Rupa", "A drop of glass with bars of sound, in six colours. Settings > Appearance")),
        Triple(R.drawable.ic_search, tr("Carian yang mengembang", "Search that grows"), tr("Butang cari dalam bar bawah menjadi kotak carian", "The search button in the bar turns into the search field")),
        Triple(R.drawable.ic_mic_vocal, tr("Halaman artis", "Artist pages"), tr("Sentuh gambar untuk besarkan, skrol untuk lihat ia cair", "Tap the picture to open it, scroll and watch it melt")),
        Triple(R.drawable.ic_sliders_horizontal, tr("Ikut mata kau", "To your eyes"), tr("Tetapan > Rupa: kaca jernih atau berkabus, dan kekuatan cahaya", "Settings > Appearance: clear or frosted glass, and how bright the light is")),
    ).forEach { (icon, a, b) -> Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(M.c.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, tint = M.c.accent, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Text(a, style = M.t.headline, color = M.c.text); Text(b, style = M.t.subhead, color = M.c.text2) }
    } }
    Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AccentButton(tr("Okey", "OK"), null, { dismiss() }, Modifier.weight(1f), filled = false)
        if (inside) AccentButton(tr("Lihat semua", "See everything"), null, { dismiss(); Nav.playerOpen = false; Nav.push(Route.Guide) }, Modifier.weight(1f))
        if (!inside) AccentButton(tr("Log masuk", "Sign in"), null, { dismiss(); Nav.playerOpen = false; Nav.push(Route.SignIn) }, Modifier.weight(1f))
    }
}
