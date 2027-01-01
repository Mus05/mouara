package com.mouara.music.ui.settings

import com.mouara.music.ui.glass.iris
import com.mouara.music.core.now
import com.mouara.music.core.Fx
import android.content.Intent
import android.os.Build
import android.view.Display
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.BuildConfig
import com.mouara.music.R
import com.mouara.music.backup.Backup
import com.mouara.music.core.CrashLog
import com.mouara.music.core.Lang
import com.mouara.music.core.Prefs
import com.mouara.music.core.Updater
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.lyrics.LyricsRepo
import com.mouara.music.playback.AudioFx
import com.mouara.music.playback.MediaCache
import com.mouara.music.sync.SpotifyImport
import com.mouara.music.sync.YtMusicSync
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
import com.mouara.music.playback.Ways
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.screens.PageCache
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.accentChoices
import com.mouara.music.ui.theme.fontChoices
import com.mouara.music.ui.theme.fontFamily
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun fmtDate(ms: Long) = if (ms <= 0) tr("Belum pernah", "Never") else SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(ms))

@Composable
fun SettingsScreen() {
    val c = M.c
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val name by Prefs.ytName.flow.collectAsState()
    val handle by Prefs.ytHandle.flow.collectAsState()
    val avatar by Prefs.ytAvatar.flow.collectAsState()
    val cookie by Prefs.ytCookie.flow.collectAsState()
    val last by Prefs.lastBackup.flow.collectAsState()
    val syncMsg by YtMusicSync.progress.collectAsState()
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            Backup.readFrom(ctx, uri).onSuccess { Overlay.toast(tr("Dipulihkan", "Restored")) }.onFailure { Overlay.toast(it.message ?: "Error") }
        }
    }
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val desk = com.mouara.music.ui.shell.LocalDesk.current // there the other parts stand at the left
    LargeTitleScreen(if (desk) tr("Akaun dan segerak", "Accounts and sync") else tr("Tetapan", "Settings"), actions = {}) {
        if (!desk) item(key = "find") { SettingsSearch(query) { query = it } }
        if (query.trim().length >= 2) { item(key = "hits") { SettingsHits(query) }; return@LargeTitleScreen }
        item(key = "off") { SwitchedOffRow() }
        item(key = "mouara") {
            val st by com.mouara.music.account.Account.state.collectAsState(); val me by com.mouara.music.geng.GengPrefs.name.flow.collectAsState()
            val inside = st == com.mouara.music.account.Account.State.In
            SGroup {
                SRow(R.drawable.ic_circle_user, if (inside) me.ifBlank { tr("Akaun Mouara", "Mouara account") } else tr("Akaun Mouara", "Mouara account"), if (inside) com.mouara.music.ui.account.savedLine() else tr("Log masuk untuk simpan semua lagu dan tetapan", "Sign in to keep all your songs and settings"), divider = false) {
                    Nav.push(if (st == com.mouara.music.account.Account.State.SignedOut) Route.SignIn else Route.Account)
                }
            }
        }
        item(key = "account") {
            SGroup {
                Row(
                    Modifier.fillMaxWidth().pressable({ Nav.push(if (cookie.isBlank()) Route.Login else Route.SettingsPage("account")) }).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(54.dp).clip(CircleShape).background(Brush.linearGradient(listOf(c.accent, Color(0xFF8E7CF0)))), contentAlignment = Alignment.Center) {
                        if (avatar.isNotBlank()) AsyncImage(avatar, null, Modifier.size(54.dp).clip(CircleShape))
                        else Text((name.ifBlank { "M" }).take(1).uppercase(), style = M.t.title2, color = Color.White)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (cookie.isBlank()) tr("Log masuk YouTube Music", "Sign in to YouTube Music") else name.ifBlank { tr("Akaun disambung", "Account connected") }, style = M.t.headline.copy(fontWeight = FontWeight.SemiBold), color = c.text)
                        Text(if (cookie.isBlank()) tr("Segerak lagu disukai & playlist", "Sync likes & playlists") else handle.ifBlank { "YouTube Music" }, style = M.t.subhead, color = c.text2)
                    }
                    Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.size(20.dp))
                }
                SDivider()
                SRow(R.drawable.ic_cloud_upload, tr("Sandarkan sekarang", "Back up now"), tr("Sandaran terakhir: ", "Last backup: ") + fmtDate(last)) {
                    scope.launch {
                        val f = Backup.backupNow()
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                        val i = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        Overlay.toast(tr("Sandaran disimpan", "Backup saved"))
                        ctx.startActivity(Intent.createChooser(i, tr("Simpan sandaran ke…", "Save backup to…")))
                    }
                }
                SRow(R.drawable.ic_rotate_ccw, tr("Pulihkan dari sandaran", "Restore from backup"), divider = false) { restore.launch(arrayOf("application/json", "*/*")) }
            }
        }
        item(key = "pc") {
            SGroup {
                SRow(R.drawable.ic_qr_code, tr("Segerak dengan Mouara PC", "Sync with Mouara PC"), tr("Sambung dengan kod QR", "Connect with a QR code")) { Nav.push(Route.SyncPc) }
                SRow(R.drawable.ic_gamepad_2, tr("Kawal dari peranti lain", "Control from another device"), tr("Pasangkan telefon atau pelayar dengan kod QR", "Pair a phone or a browser with a QR code")) { Nav.push(Route.Remote) }
                SRow(R.drawable.ic_nfc, tr("Alat NFC", "NFC tool"), tr("Tulis lagu ke tag, baca tag", "Write songs to tags, read tags"), divider = false) { Nav.push(Route.Nfc) }
            }
        }
        item(key = "ytm") {
            SLabel("YouTube Music")
            SGroup {
                SToggle(R.drawable.ic_refresh_cw, tr("Auto-segerak", "Auto-sync"), Prefs.ytAutoSync)
                if (cookie.isNotBlank()) {
                    SRow(R.drawable.ic_cloud_download, tr("Segerak sekarang", "Sync now"), syncMsg.ifBlank { tr("Terakhir: ", "Last: ") + fmtDate(Prefs.ytLastSync.value) }) {
                        scope.launch { YtMusicSync.syncNow() }
                    }
                    SRow(R.drawable.ic_log_out, tr("Log keluar", "Sign out"), divider = false) {
                        Overlay.confirm(tr("Log keluar?", "Sign out?"), tr("Lagu dan playlist di peranti tetap disimpan.", "Songs and playlists on this device are kept."), tr("Log keluar", "Sign out")) {
                            signOut()
                        }
                    }
                } else SRow(R.drawable.ic_key_round, tr("Log masuk", "Sign in"), divider = false) { Nav.push(Route.Login) }
            }
        }
        item(key = "spotify") {
            val sp by SpotifyImport.progress.collectAsState()
            val spName by Prefs.spotifyName.flow.collectAsState()
            val spCookie by Prefs.spotifyCookie.flow.collectAsState()
            SLabel("Spotify")
            SGroup {
                if (spCookie.isBlank()) SRow(R.drawable.ic_key_round, tr("Log masuk Spotify", "Sign in to Spotify"), tr("Import lagu disukai & semua playlist", "Import liked songs & every playlist")) { Nav.push(Route.SpotifyLogin) }
                else SRow(R.drawable.ic_circle_user, spName.ifBlank { "Spotify" }, tr("Disambung · pilih playlist untuk import", "Connected · choose playlists to import")) { Nav.push(Route.Spotify) }
                SRow(R.drawable.ic_link, tr("Import playlist / album Spotify", "Import Spotify playlist / album"), sp.ifBlank { tr("Tampal pautan awam", "Paste a public link") }) {
                    Overlay.prompt(tr("Pautan Spotify", "Spotify link"), "https://open.spotify.com/playlist/…", confirm = tr("Import", "Import")) { link ->
                        scope.launch { SpotifyImport.import(link).onSuccess { Overlay.toast(tr("$it lagu diimport", "Imported $it songs")) } }
                    }
                }
                SRow(R.drawable.ic_refresh_cw, tr("Segerak semula import Spotify", "Re-sync Spotify imports"), divider = false) { scope.launch { SpotifyImport.resyncAll() } }
            }
        }
        if (!desk) item(key = "main") {
            Spacer(Modifier.height(10.dp))
            SGroup {
                SRow(R.drawable.ic_settings, tr("Umum", "General"), tr("Bahasa, penapis kandungan, tab mula", "Language, content filters, start tab")) { Nav.push(Route.SettingsPage("general")) }
                SRow(R.drawable.io_play, tr("Main balik", "Playback"), tr("Audio, equalizer, barisan, pemasa", "Audio, equalizer, queue, timer")) { Nav.push(Route.SettingsPage("playback")) }
                SRow(R.drawable.ic_palette, tr("Rupa", "Appearance"), tr("Tema, warna, ikon, pemain", "Theme, colours, icons, player")) { Nav.push(Route.SettingsPage("appearance")) }
                SRow(R.drawable.ic_sparkles, tr("Kesan & animasi", "Effects & animation"), tr("Tahap kesan, visualiser, getaran, pembukaan", "Effect level, visualiser, vibration, opening")) { Nav.push(Route.SettingsPage("effects")) }
                SRow(R.drawable.ic_gauge, tr("Prestasi", "Performance"), tr("Kesan, gerakan, ujian telefon", "Effects, motion, phone test")) { Nav.push(Route.SettingsPage("performance")) }
                SRow(R.drawable.ic_leaf, tr("Bateri", "Battery"), batteryLine()) { Nav.push(Route.SettingsPage("battery")) }
                SRow(R.drawable.ic_message_square_text, tr("Lirik", "Lyrics"), tr("Sumber, rupa, terjemahan", "Sources, look, translation")) { Nav.push(Route.SettingsPage("lyrics")) }
                SRow(R.drawable.ic_smartphone, "Dynamic Island", tr("Pil muzik di atas skrin, kembang jadi kad", "A music pill at the top of the screen that opens into a card")) { Nav.push(Route.SettingsPage("island")) }
                SRow(R.drawable.ic_steering_wheel, tr("Mod memandu", "Driving mode"), tr("Skrin kereta, Google Maps, butang terapung", "Car screen, Google Maps, floating buttons")) { Nav.push(Route.SettingsPage("drive")) }
                SRow(R.drawable.ic_clock, tr("Mod meja", "Desk mode"), tr("Jam besar, piring hitam, lirik", "Big clock, record, lyrics")) { Nav.push(Route.SettingsPage("desk")) }
                SRow(R.drawable.ic_layout_grid, "Widget", tr("Tambah widget pil, lirik dan sedang main", "Add the pill, lyrics and now playing widgets"), divider = false) { Nav.push(Route.SettingsPage("widgets")) }
            }
        }
        if (!desk) item(key = "data") {
            SGroup {
                SRow(R.drawable.ic_database, tr("Data", "Data"), tr("Muat turun, cache, sandaran, sejarah", "Downloads, cache, backup, history")) { Nav.push(Route.SettingsPage("data")) }
                val update by Updater.state.collectAsState()
                SRow(R.drawable.ic_info, tr("Tentang Mouara", "About Mouara"), if (Updater.pending(update) != null) UpdateText.row(update) else tr("Versi, kemas kini, lesen", "Version, updates, licences"), divider = false) { Nav.push(Route.SettingsPage("about")) }
            }
        }
    }
}

fun signOut() {
    Prefs.ytCookie.value = ""; Prefs.ytName.value = ""; Prefs.ytHandle.value = ""; Prefs.ytAvatar.value = ""; Prefs.ytDataSyncId.value = ""
    runCatching { com.mouara.music.yt.YouTube.tube.replaceSession(null, Prefs.ytVisitor.value.ifBlank { null }, null, "0", false) }
    runCatching { android.webkit.CookieManager.getInstance().removeAllCookies(null) }
    PageCache.clear()
    Overlay.toast(tr("Telah log keluar", "Signed out"))
}

@Composable
fun SettingsPage(page: String) {
    when (page) {
        "general" -> GeneralSettings()
        "playback" -> PlaybackSettings()
        "appearance" -> AppearanceSettings()
        "effects" -> EffectsScreen()
        "blocked" -> BlockedScreen()
        "desk" -> DeskSettings()
        "performance" -> PerformanceSettings()
        "battery" -> BatteryScreen()
        "background" -> BackgroundScreen()
        "mouara" -> com.mouara.music.ui.account.AccountScreen()
        "lyrics" -> LyricsSettings()
        "widgets" -> WidgetSettings()
        "island" -> com.mouara.music.island.IslandSettingsScreen()
        "drive" -> com.mouara.music.drive.DriveSettingsScreen()
        "data" -> DataSettings()
        "about" -> AboutSettings()
        "licenses" -> LicensesScreen()
        "account" -> AccountSettings()
        else -> SettingsScreen()
    }
}

/** Home-screen widgets: one tap asks the launcher to place each of them. */
@Composable
private fun WidgetSettings() {
    val ctx = LocalContext.current
    fun pin(cls: Class<*>) {
        val mgr = ctx.getSystemService(android.appwidget.AppWidgetManager::class.java)
        if (mgr != null && mgr.isRequestPinAppWidgetSupported) mgr.requestPinAppWidget(android.content.ComponentName(ctx, cls), null, null)
        else Overlay.toast(tr("Tekan lama skrin utama → Widget → Mouara", "Long-press your home screen → Widgets → Mouara"))
    }
    LargeTitleScreen("Widget", actions = {}) {
        item {
            SGroup {
                SRow(R.drawable.ic_layout_grid, tr("Tambah widget pil", "Add pill widget"), tr("Pil kaca kecil dengan kawalan", "Small glass pill with controls")) { pin(com.mouara.music.widget.PillWidgetReceiver::class.java) }
                SRow(R.drawable.ic_message_square_quote, tr("Tambah widget lirik + pemain", "Add lyrics + player widget"), tr("Lirik semasa bersama kawalan", "Live lyrics with controls")) { pin(com.mouara.music.widget.LyricWidgetReceiver::class.java) }
                SRow(R.drawable.io_musical_notes, tr("Tambah widget sedang main", "Add now playing widget")) { pin(com.mouara.music.widget.NowPlayingWidgetReceiver::class.java) }
            }
            SGroup {
                SRow(R.drawable.ic_square, tr("Kecil 2x1", "Small 2x1"), tr("Cover, main dan seterusnya", "Cover, play and next")) { pin(com.mouara.music.widget.SmallWidgetReceiver::class.java) }
                SRow(R.drawable.ic_list_ordered, tr("Lagu seterusnya", "Up next"), tr("Tiga lagu dalam barisan, ketik untuk lompat", "Three songs in the queue, tap to jump")) { pin(com.mouara.music.widget.NextWidgetReceiver::class.java) }
                SRow(R.drawable.ic_pin, tr("Playlist semat", "Pinned playlists"), tr("Empat playlist, sekali ketik untuk main", "Four playlists, one tap to play")) { pin(com.mouara.music.widget.ListsWidgetReceiver::class.java) }
                SRow(R.drawable.ic_chart_column, tr("Minggu ini", "This week"), tr("Berapa lama kau mendengar", "How long you listened")) { pin(com.mouara.music.widget.WeekWidgetReceiver::class.java) }
                SRow(R.drawable.ic_users, tr("Lagu kawan", "Friends' songs"), tr("Apa yang geng dengar, dikemas kini bila Mouara berhubung", "What the gang listens to, updated whenever Mouara is connected"), divider = false) { pin(com.mouara.music.widget.FriendsWidgetReceiver::class.java) }
            }
            SLabel(tr("Rupa", "Look"))
            SGroup {
                SChoice(R.drawable.ic_palette, tr("Gaya widget", "Widget style"), Prefs.widgetStyle, listOf("glass" to tr("Kaca", "Glass"), "solid" to tr("Padu", "Solid"), "minimal" to "Minimal")) { com.mouara.music.widget.Widgets.refresh(ctx) }
                SToggle(R.drawable.ic_message_square_text, tr("Lirik dalam widget", "Lyrics in widgets"), Prefs.widgetLyrics, divider = false) { com.mouara.music.widget.Widgets.refresh(ctx) }
            }
            com.mouara.music.ui.library.AroundRows()
        }
    }
}

@Composable
private fun GeneralSettings() {
    val ctx = LocalContext.current
    LargeTitleScreen(tr("Umum", "General"), actions = {}) {
        item {
            SGroup {
                SChoice(R.drawable.ic_languages, tr("Bahasa", "Language"), Prefs.language, listOf("en" to "English", "ms" to "Bahasa Melayu")) {
                    Lang.set(it); App.instance.applyLocale(); PageCache.clear(); (ctx as? android.app.Activity)?.recreate()
                }
                SChoice(R.drawable.ic_globe, tr("Rantau kandungan", "Content region"), Prefs.region, regions) { App.instance.applyLocale(); PageCache.clear() }
                SChoice(R.drawable.ic_house, tr("Tab mula", "Start tab"), Prefs.startTab,
                    listOf("home" to tr("Utama", "Home"), "explore" to tr("Teroka", "Explore"), "geng" to "Geng", "radio" to "Radio", "library" to tr("Pustaka", "Library")), divider = false)
            }
            SGroup {
                SRow(R.drawable.ic_sliders_horizontal, tr("Profil tetapan", "Settings profiles"), com.mouara.music.core.Profiles.active.now().ifEmpty { tr("Rumah, Kereta, Malam", "Home, car, night") }) { Nav.push(Route.Profiles) }
                SRow(R.drawable.ic_rotate_ccw, tr("Baru ditukar", "Recently changed"), tr("Batalkan satu demi satu", "Take changes back one by one")) { Nav.push(Route.Changed) }
                SRow(R.drawable.ic_users, tr("Mod kanak-kanak", "Kids mode"), tr("Hanya playlist yang kau pilih", "Only the playlists you choose")) { com.mouara.music.ui.library.kidsSheet() }
                SRow(R.drawable.ic_mic, tr("Arahan suara", "Voice commands"), divider = false) { Nav.push(Route.Voice) }
            }
            SLabel(tr("Penapis kandungan", "Content filters"))
            SGroup {
                SToggle(R.drawable.ic_eye_off, tr("Sembunyi lagu eksplisit", "Hide explicit songs"), Prefs.hideExplicit)
                SToggle(R.drawable.ic_video, tr("Elak video dalam radio", "Skip videos in radio"), Prefs.hideVideos, divider = false)
            }
            SLabel(tr("Privasi & rasa", "Privacy & feel"))
            SGroup {
                SToggle(R.drawable.ic_clock, tr("Simpan sejarah dengar", "Keep listening history"), Prefs.keepHistory)
                SToggle(R.drawable.ic_search, tr("Simpan sejarah carian", "Keep search history"), Prefs.keepSearches)
                SToggle(R.drawable.ic_eye_off, tr("Sesi peribadi", "Private session"), Fx.privateSession, tr("Lagu tidak masuk sejarah atau statistik sampai dimatikan", "Songs stay out of history and statistics until you turn it off"))
                SToggle(R.drawable.ic_keyboard_music, tr("Papan kekunci terus di Cari", "Keyboard opens in Search"), Fx.searchKeyboard)
                SToggle(R.drawable.ic_list_ordered, tr("Leret lagu untuk main seterusnya", "Swipe a song to play it next"), Fx.swipeNext)
                val lib by Library.data.collectAsState()
                SRow(R.drawable.ic_ban, tr("Takkan dimainkan", "Left out"), "${lib.blocked.size + lib.blockedArtists.size} " + tr("lagu dan artis", "songs and artists")) { Nav.push(Route.SettingsPage("blocked")) }
                SToggle(R.drawable.ic_vibrate, tr("Maklum balas haptik", "Haptic feedback"), Prefs.haptics, divider = false)
            }
            SLabel(tr("Kunci", "Lock"))
            SGroup {
                val locks = com.mouara.music.core.Lock.on.now()
                SToggle(R.drawable.ic_lock, tr("Kunci app", "App lock"), com.mouara.music.core.Lock.on, tr("Buka dengan cap jari, muka atau PIN telefon. Muzik terus dimainkan.", "Open with the phone's fingerprint, face or PIN. Music goes on playing.")) {
                    if (it && !com.mouara.music.core.Lock.possible(ctx)) { com.mouara.music.core.Lock.on.value = false; Overlay.toast(tr("Telefon ini belum ada kunci skrin. Pasang dahulu dalam tetapan telefon.", "This phone has no screen lock yet. Set one up in the phone's settings."), R.drawable.ic_lock) }
                }
                if (locks) SChoice(R.drawable.ic_timer, tr("Kunci semula", "Lock again"), com.mouara.music.core.Lock.after, listOf(0 to tr("Serta-merta", "At once"), 60 to tr("Selepas 1 minit", "After 1 minute"), 300 to tr("Selepas 5 minit", "After 5 minutes"), 1800 to tr("Selepas 30 minit", "After 30 minutes")))
                SToggle(R.drawable.ic_eye_off, tr("Sorok dalam app terkini", "Hide in recent apps"), com.mouara.music.core.Lock.hidden, if (android.os.Build.VERSION.SDK_INT >= 33) null else tr("Tangkapan skrin Mouara juga dihalang di telefon ini", "On this phone it also blocks screenshots of Mouara"), divider = false)
            }
            SLabel(tr("Kemudahan akses", "Accessibility"))
            SGroup {
                SToggle(R.drawable.ic_type, tr("Teks tebal", "Bold text"), Fx.boldText)
                SToggle(R.drawable.ic_contrast, tr("Kontras tinggi", "High contrast"), Fx.highContrast, tr("Teks kelabu jadi lebih jelas", "Grey text becomes clearer"))
                SToggle(R.drawable.ic_maximize, tr("Butang pemain besar", "Large player buttons"), Fx.bigControls, divider = false)
            }
        }
    }
}

private val regions = listOf(
    "MY" to "Malaysia", "SG" to "Singapore", "ID" to "Indonesia", "BN" to "Brunei", "TH" to "Thailand", "PH" to "Philippines",
    "VN" to "Vietnam", "JP" to "Japan", "KR" to "South Korea", "TW" to "Taiwan", "HK" to "Hong Kong", "IN" to "India",
    "US" to "United States", "GB" to "United Kingdom", "AU" to "Australia", "CA" to "Canada", "DE" to "Germany", "FR" to "France", "BR" to "Brazil",
)

private val qualityOptions get() = com.mouara.music.ui.player.QualityText.options()
private fun qualityChanged() { com.mouara.music.playback.PlaybackService.instance?.reloadStream() }

@Composable
private fun PlaybackSettings() {
    val ctx = LocalContext.current
    LargeTitleScreen(tr("Main balik", "Playback"), actions = {}) {
        item {
            SLabel(tr("Audio", "Audio"))
            SGroup {
                SChoice(R.drawable.ic_wifi, tr("Kualiti audio (Wi-Fi)", "Audio quality (Wi-Fi)"), Prefs.quality, qualityOptions) { qualityChanged() }
                SChoice(R.drawable.ic_smartphone, tr("Kualiti audio (data mudah alih)", "Audio quality (mobile data)"), Prefs.qualityMobile, qualityOptions) { qualityChanged() }
                SChoice(R.drawable.ic_download, tr("Kualiti muat turun", "Download quality"), Prefs.qualityDownload, qualityOptions.filter { it.first in listOf("max", "best", "balanced") })
                SToggle(R.drawable.ic_gem, tr("Output Hi-Fi 32-bit", "Hi-Fi 32-bit output"), Prefs.hiFi) { qualityChanged() }
                SToggle(R.drawable.ic_audio_lines, tr("Seimbangkan kelantangan", "Normalise volume"), Prefs.normalize, tr("Lagu kuat diperlahankan sedikit", "Loud masters are turned down a little"))
                SToggle(R.drawable.ic_skip_forward, tr("Langkau senyap", "Skip silence"), Prefs.skipSilence)
                SRow(R.drawable.ic_sliders_horizontal, tr("Studio bunyi", "Sound studio"), tr("Equalizer, spatial, resonans, karaoke, 8D", "Equalizer, spatial, resonance, karaoke, 8D")) { Nav.push(Route.Equalizer) }
                SRow(R.drawable.ic_sparkles, tr("Gaya bunyi", "Sound style"), AudioFx.styleLabel(Prefs.soundStyle.value)) { Actions.soundStyle() }
                SRow(R.drawable.ic_gauge, tr("Tempo dan pic", "Tempo and pitch"), "%.2f× · %.2f×".format(Prefs.speed.value, Prefs.pitch.value), divider = false) { Actions.tempoPitch() }
            }
            SLabel("Video")
            SGroup {
                SChoice(R.drawable.ic_tv, tr("Kualiti video", "Video quality"), Prefs.videoQuality, listOf("auto", "hd", "sd").map { it to com.mouara.music.ui.player.videoQualityName(it) }) { com.mouara.music.playback.VideoMode.qualityChanged() }
                SToggle(R.drawable.ic_clapperboard, tr("Mula dengan video", "Start with video"), Prefs.videoAuto, tr("Video dibuka terus bila lagu ada video", "Songs that have a video open with it")) { com.mouara.music.playback.VideoMode.set(it) }
                SToggle(R.drawable.ic_smartphone, tr("Video pada data mudah alih", "Video on mobile data"), Prefs.videoMobile, tr("Lebih kurang 150 MB sejam pada 360p", "About 150 MB an hour in 360p"))
                SToggle(R.drawable.ic_app_window, tr("Tetingkap terapung", "Floating window"), Prefs.videoPip, tr("Video mengecil bila anda keluar dari Mouara", "The video shrinks when you leave Mouara"), divider = false)
            }
            SLabel(tr("Barisan", "Queue"))
            SGroup {
                SToggle(R.drawable.ic_infinity, tr("Autoplay (radio tanpa henti)", "Autoplay (endless radio)"), Prefs.autoRadio)
                SToggle(R.drawable.ic_users, tr("Elak artis sama berturut-turut", "Not the same artist twice in a row"), Fx.varyArtists, tr("Untuk lagu yang ditambah oleh radio", "For the songs radio adds"))
                SToggle(R.drawable.ic_list_restart, tr("Ingat barisan", "Remember queue"), Prefs.persistQueue)
                SToggle(R.drawable.ic_lock, tr("Kunci barisan", "Lock the queue"), Ways.queueLock, tr("Lagu yang diketik diselit, barisan tidak diganti", "Tapped songs are slipped in, the queue is not replaced"))
                SRow(R.drawable.ic_shuffle, tr("Cara rawak", "How to shuffle"), com.mouara.music.ui.player.shuffleName(Ways.shuffleKind.now())) { com.mouara.music.ui.player.shuffleSheet() }
                SToggle(R.drawable.ic_clock, tr("Sambung lagu panjang", "Go on in long songs"), Ways.resumeLong, tr("Lagu 10 minit ke atas bermula di tempat kau berhenti", "Songs of 10 minutes and more start where you left them"))
                SToggle(R.drawable.ic_list_clock, tr("Buang dari Dengar kemudian selepas habis", "Off the Listen later list when heard"), Ways.laterGone)
                SToggle(R.drawable.io_play, tr("Sambung main bila buka app", "Resume when the app opens"), Prefs.resumeOnStart)
                SToggle(R.drawable.ic_headphones, tr("Jeda bila fon kepala dicabut", "Pause when headphones unplug"), Prefs.pauseOnNoisy)
                SToggle(R.drawable.ic_x, tr("Henti muzik bila app ditutup", "Stop music when the app is closed"), Prefs.stopOnSwipe, tr("Bila Mouara dileret keluar dari senarai app terkini", "When Mouara is swiped away from recent apps"), divider = false)
            }
            SLabel(tr("Butang pemain", "Player buttons"))
            SGroup {
                SToggle(R.drawable.ic_rotate_cw, tr("Butang lompat", "Jump buttons"), Fx.jumpButtons, tr("Undur dan maju beberapa saat, untuk podcast dan set panjang", "Back and forward a few seconds, for podcasts and long sets"))
                SChoice(R.drawable.ic_timer_reset, tr("Jarak lompat", "Jump length"), Fx.jumpSecs, listOf(5, 10, 15, 30).map { it to "$it " + tr("saat", "seconds") })
                SToggle(R.drawable.ic_skip_back, tr("Butang sebelum mengulang lagu", "Previous restarts the song"), Fx.prevRestart, tr("Mati: terus ke lagu sebelumnya", "Off: goes straight to the song before"))
                SToggle(R.drawable.ic_volume_2, tr("Leret tepi kanan untuk kelantangan", "Swipe the right edge for volume"), Ways.edgeVolume, divider = false)
            }
            HeadphoneSettings()
            SLabel(tr("Peralihan dan gerak isyarat", "Transitions and gestures"))
            SGroup {
                SToggle(R.drawable.ic_volume_1, tr("Jeda lembut", "Soft pause"), Fx.softPause, tr("Bunyi turun dan naik sekejap bila dijeda dan disambung", "The sound sinks and rises for a moment when you pause and play"))
                SIntSlider(R.drawable.ic_blend, tr("Peralihan licin", "Smooth transitions"), Prefs.fadeSecs, 0..10, labelOf = { if (it == 0) tr("Mati", "Off") else tr("Lagu pudar $it saat sebelum tamat, yang baharu naik perlahan", "Songs sink away over $it seconds and the next one rises") })
                SToggle(R.drawable.ic_smartphone, tr("Terbalikkan untuk jeda", "Turn over to pause"), Prefs.flipPause, tr("Letak telefon menghadap meja; angkat untuk sambung", "Lay the phone on its face; pick it up to go on"))
                SToggle(R.drawable.ic_vibrate, tr("Goncang untuk lagu seterusnya", "Shake for the next song"), Prefs.shakeSkip, divider = false)
            }
            SLabel(tr("Pemasa", "Timer"))
            SGroup {
                SRow(R.drawable.ic_moon, tr("Pemasa tidur", "Sleep timer")) { Actions.sleepTimer() }
                SToggle(R.drawable.ic_waves_horizontal, tr("Pudar perlahan", "Fade out gently"), Prefs.sleepFade)
                SToggle(R.drawable.ic_smartphone, tr("Angkat telefon untuk tambah 5 minit", "Pick the phone up for 5 more minutes"), Ways.lift, tr("Dalam minit terakhir pemasa", "In the timer's last minute"))
                val plan = Ways.planOn.now()
                SToggle(R.drawable.ic_cloud_moon, tr("Pemasa sendiri pada waktu malam", "Timer by itself at night"), Ways.planOn, tr("Bermula sekali semalam bila muzik dimainkan", "Starts once a night when music plays"))
                if (plan) {
                    val hours = (0..23).map { it to "%02d:00".format(it) }
                    SChoice(null, tr("Dari", "From"), Ways.planFrom, hours); SChoice(null, tr("Hingga", "Until"), Ways.planTo, hours); SChoice(null, tr("Tempoh", "Length"), Ways.planMinutes, listOf(15, 30, 45, 60, 90, 120).map { it to "$it " + tr("minit", "minutes") })
                }
                SRow(R.drawable.ic_sunrise, tr("Penggera bangun", "Wake-up alarm"), com.mouara.music.playback.Alarms.pref.now().let { com.mouara.music.playback.Alarms.upcoming()?.let { android.text.format.DateFormat.format("EEE HH:mm", it.first).toString() } ?: tr("Bangun dengan lagu kau", "Wake up with your songs") }) { Nav.push(Route.Alarms) }
                SChoice(R.drawable.ic_headphones, tr("Peringatan rehat telinga", "Ear rest reminder"), Fx.earRest, listOf(0 to tr("Mati", "Off"), 1 to tr("Selepas 1 jam", "After 1 hour"), 2 to tr("Selepas 2 jam", "After 2 hours"), 3 to tr("Selepas 3 jam", "After 3 hours")), divider = false)
            }
            SLabel(tr("Cache", "Cache"))
            SGroup {
                SIntSlider(R.drawable.ic_database, tr("Saiz cache lagu", "Song cache size"), Prefs.cacheMb, 256..8192,
                    labelOf = { if (it >= 1024) "%.1f GB".format(it / 1024f) else "$it MB" }, divider = false)
            }
        }
    }
}



@Composable
private fun AppearanceSettings() {
    val ctx = LocalContext.current
    val fontKey by Prefs.font.flow.collectAsState()
    LargeTitleScreen(tr("Rupa", "Appearance"), actions = {}) {
        item {
            SLabel(tr("Kaca dan warna", "Glass and colour"))
            SGroup {
                SChoice(R.drawable.ic_image, tr("Latar di belakang kaca", "Behind the glass"), Prefs.backdropKind, listOf("cover" to tr("Kulit lagu", "Cover of the song"), "light" to tr("Cahaya", "Light")))
                SChoice(R.drawable.ic_droplet, tr("Kaca", "Glass"), Fx.glassKind, listOf("clear" to tr("Jernih", "Clear"), "frosted" to tr("Berkabus", "Frosted")))
                SIntSlider(R.drawable.ic_sun, tr("Cahaya latar", "Light behind the pages"), Fx.lightAmount, 0..160, "%")
                SToggle(R.drawable.ic_contrast, tr("Hitam pekat", "Pure black"), Prefs.pureBlack)
                SChoice(R.drawable.ic_palette, tr("Warna aksen", "Accent colour"), Prefs.accent, accentChoices.map { it.first to accentLabel(it.first) }) { if (it == "custom") accentSheet() }
                SRow(R.drawable.ic_pencil, tr("Warna sendiri…", "Your own colour…"), "#%06X".format(Fx.customAccent.now() and 0xFFFFFF)) { accentSheet() }
                SIntSlider(R.drawable.ic_rectangle_horizontal, tr("Kebulatan bucu", "Roundness"), Prefs.cornerScale, 30..170, "%")
                SIntSlider(R.drawable.ic_type, tr("Saiz teks app", "App text size"), Fx.textScale, 85..130, "%", divider = false)
            }
            SLabel(tr("Font", "Font"))
            SGroup {
                SRow(R.drawable.ic_type, tr("Font app", "App font"), fontChoices.firstOrNull { it.key == fontKey }?.label, divider = false) {
                    Overlay.sheet { dismiss ->
                        com.mouara.music.ui.components.SheetTitle(tr("Font app", "App font"))
                        fontChoices.forEach { f ->
                            Row(Modifier.fillMaxWidth().pressable({ Prefs.font.value = f.key; dismiss() }).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(f.label, style = M.t.title3.copy(fontFamily = fontFamily(f.key)), color = M.c.text, modifier = Modifier.weight(1f))
                                if (f.key == fontKey) Icon(painterResource(R.drawable.ic_check), null, tint = M.c.accent, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
            SLabel(tr("Pemain", "Player"))
            SGroup {
                SChoice(R.drawable.ic_rectangle_horizontal, tr("Gaya pemain", "Player style"), Prefs.playerStyle, listOf("poster" to tr("Poster", "Poster"), "disc" to tr("Cakera kaca", "Glass disc"), "immersive" to tr("Artwork penuh", "Full artwork"), "card" to tr("Kad", "Card")))
                SChoice(R.drawable.ic_blend, tr("Latar pemain", "Player background"), Prefs.playerBackground, listOf("flow" to tr("Cahaya cover", "Light of the cover"), "river" to tr("Aliran warna", "Colour flow"), "blur" to tr("Artwork kabur", "Blurred artwork"), "solid" to tr("Warna padu", "Solid colour")))
                SToggle(R.drawable.ic_badge_check, tr("Tunjuk lencana codec", "Show codec badge"), Prefs.showCodec)
                SToggle(R.drawable.ic_image, tr("Artwork HD", "HD artwork"), Prefs.hdArtwork, tr("Ambil resolusi asal dari pelayan", "Fetch the original resolution"))
                SToggle(R.drawable.ic_wand_sparkles, tr("Tingkatkan artwork", "Enhance artwork"), Prefs.enhanceArtwork, tr("Upscale + tajamkan cover kecil", "Upscale + sharpen small covers"), divider = false)
            }
            SLabel(tr("Susunan pemain", "Player layout"))
            SGroup {
                SChoice(R.drawable.ic_disc_3, tr("Bentuk cover (gaya Kad)", "Cover shape (Card style)"), Fx.coverShape, listOf("square" to tr("Segi empat", "Square"), "circle" to tr("Bulat", "Circle"), "vinyl" to tr("Piring hitam", "Vinyl")))
                SToggle(R.drawable.ic_volume_2, tr("Bar kelantangan", "Volume bar"), Fx.showVolume)
                SToggle(R.drawable.ic_eye_off, tr("Mod fokus", "Focus mode"), Fx.focusMode, tr("Butang memudar bila tak disentuh, sentuh untuk kembali", "Buttons fade when left alone; touch to bring them back"))
                SToggle(R.drawable.ic_skip_forward, tr("Tunjuk lagu seterusnya di hujung", "Show the next song near the end"), Fx.nextHint)
                SToggle(R.drawable.ic_arrow_up, tr("Leret ke atas untuk barisan", "Swipe up for the queue"), Fx.swipeQueue)
                SToggle(R.drawable.ic_sun, tr("Skrin kekal hidup dalam pemain", "Screen stays on in the player"), Fx.playerAwake, divider = false)
            }
            SGroup {
                SRow(R.drawable.ic_qr_code, tr("Kongsi rupa dengan kod QR", "Share this look as a QR code")) { com.mouara.music.ui.library.shareLook() }
                SRow(R.drawable.ic_scan, tr("Imbas rupa", "Scan a look"), divider = false) { com.mouara.music.ui.library.scanCode() }
            }
            SLabel(tr("Halaman Utama", "Home page"))
            SGroup {
                val off = Fx.homeHidden.now().split(',').count { it.isNotBlank() }
                SRow(R.drawable.ic_layout_grid, tr("Bahagian Utama", "Parts of Home"), if (off == 0) tr("Susun, tunjuk atau sorok", "Arrange, show or hide") else tr("$off disorok", "$off hidden")) { Nav.push(Route.HomeOrder) }
                SToggle(R.drawable.ic_circle_dot, tr("Butang terapung", "Floating buttons"), Fx.homeFab, tr("Memandu, kenal lagu dan rawak", "Driving, identify and shuffle"), divider = false)
            }
            SLabel(tr("Navigasi & ikon", "Navigation & icon"))
            SGroup {
                SToggle(R.drawable.ic_panel_top, tr("Label tab", "Tab labels"), Prefs.navLabels)
                IconChoice()
            }
        }
    }
}

private fun accentLabel(k: String) = when (k) {
    "artwork" -> tr("Ikut artwork", "From artwork"); "rose" -> "Rose"; "coral" -> "Coral"; "sunset" -> "Sunset"
    "mint" -> "Mint"; "ocean" -> "Ocean"; "lavender" -> "Lavender"; "custom" -> tr("Warna sendiri", "Your own"); else -> "Mono"
}

@Composable
private fun PerformanceSettings() {
    val ctx = LocalContext.current
    var result by remember { mutableStateOf<String?>(null) }
    LargeTitleScreen(tr("Prestasi", "Performance"), actions = {}) {
        item {
            SLabel(tr("Kesan", "Effects"))
            SGroup {
                SChoice(R.drawable.ic_droplet, tr("Kaca cecair", "Liquid glass"), Prefs.glassLevel, listOf(
                    "auto" to tr("Automatik", "Automatic"),
                    "full" to tr("Penuh (kanta biasan, Android 13+)", "Full (refracting lens, Android 13+)"),
                    "blur" to tr("Kabur sahaja", "Blur only"),
                    "frosted" to tr("Beku (paling ringan)", "Frosted (lightest)"),
                ))
                SIntSlider(R.drawable.ic_layers, tr("Kekuatan kaca", "Glass strength"), Fx.glassAmount, 30..180, "%")
                SRow(R.drawable.ic_sparkles, tr("Kesan & animasi", "Effects & animation"), Fx.levelName(Fx.level.now())) { Nav.push(Route.SettingsPage("effects")) }
                SToggle(R.drawable.ic_waves_horizontal, tr("Latar beranimasi", "Animated backgrounds"), Prefs.animatedBackground, divider = false)
            }
            SLabel(tr("Gerakan", "Motion"))
            SGroup {
                SChoice(R.drawable.ic_move, tr("Animasi", "Animations"), Prefs.motion, listOf("full" to tr("Penuh", "Full"), "reduced" to tr("Dikurangkan", "Reduced")))
                SToggle(R.drawable.ic_zap, tr("Kadar segar semula tinggi", "High refresh rate"), Prefs.highRefresh)
                SChoice(R.drawable.ic_droplet, tr("Animasi bila lagu ditekan", "Animation when a song is tapped"), Prefs.tapFx, com.mouara.music.ui.alive.TapFx.styles.map { it to com.mouara.music.ui.alive.TapFx.label(it) })
                SToggle(R.drawable.ic_layers, tr("Artwork 3D", "3D artwork"), Prefs.art3d, tr("Artwork dalam pemain ikut gerakan telefon", "The cover in the player follows the phone"))
                SToggle(R.drawable.ic_sparkles, tr("Animasi pembukaan", "Opening animation"), Prefs.introAnim)
                SToggle(R.drawable.ic_volume_2, tr("Bunyi pembukaan", "Opening sound"), Prefs.introSound, divider = false)
            }
            SLabel(tr("Ujian telefon", "Phone test"))
            SGroup {
                SRow(R.drawable.ic_activity, tr("Uji telefon ini", "Test this phone"), result ?: tr("Pilih kesan terbaik secara automatik", "Pick the best effects automatically"), divider = false) {
                    val r = PhoneTest.run(ctx)
                    result = r.summary
                    Prefs.glassLevel.value = r.glass
                    Prefs.animatedBackground.value = r.animated
                    Prefs.phoneScore.value = r.score
                    Overlay.toast(tr("Tetapan dioptimumkan", "Settings optimised"))
                }
            }
        }
    }
}

/** Quick capability check: Android version, RAM, cores and display refresh decide the effect level. */
object PhoneTest {
    data class Result(val score: Int, val glass: String, val animated: Boolean, val summary: String)

    fun run(ctx: android.content.Context): Result {
        val am = ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val ramGb = mem.totalMem / (1024.0 * 1024 * 1024)
        val cores = Runtime.getRuntime().availableProcessors()
        @Suppress("DEPRECATION")
        val hz = runCatching { (ctx.getSystemService(android.content.Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.refreshRate }.getOrDefault(60f)
        var score = 0
        score += when { Build.VERSION.SDK_INT >= 33 -> 40; Build.VERSION.SDK_INT >= 31 -> 25; else -> 5 }
        score += when { ramGb >= 7.5 -> 30; ramGb >= 5.5 -> 22; ramGb >= 3.5 -> 12; else -> 4 }
        score += when { cores >= 8 -> 15; cores >= 6 -> 10; else -> 4 }
        score += if (hz >= 90f) 15 else 6
        val glass = when { score >= 75 && Build.VERSION.SDK_INT >= 33 -> "full"; score >= 45 && Build.VERSION.SDK_INT >= 31 -> "blur"; else -> "frosted" }
        val summary = tr("Skor $score/100 · %.0f GB RAM · $cores teras · %.0f Hz", "Score $score/100 · %.0f GB RAM · $cores cores · %.0f Hz").format(ramGb, hz)
        return Result(score, glass, score >= 45, summary)
    }
}

@Composable
private fun LyricsSettings() {
    val order = remember { mutableStateOf(Prefs.lyricsOrder()) }
    val disabled by Prefs.lyricsDisabled.flow.collectAsState()
    val lyricsFont by Prefs.lyricsFont.flow.collectAsState()
    LargeTitleScreen(tr("Lirik", "Lyrics"), actions = {}) {
        item {
            SGroup {
                SToggle(R.drawable.ic_message_square_text, tr("Tunjuk lirik", "Show lyrics"), Prefs.lyricsOn)
                SToggle(R.drawable.ic_text_cursor_input, tr("Utamakan lirik perkataan demi perkataan", "Prefer word-by-word lyrics"), Prefs.lyricsWordSync)
                SToggle(R.drawable.ic_captions, tr("Pratonton lirik dalam pemain", "Lyric preview in player"), Prefs.lyricsPreviewInPlayer)
                SToggle(R.drawable.ic_bell, tr("Baris lirik dalam notifikasi", "Lyric line in the notification"), com.mouara.music.core.Opt.lyricsNotice, tr("Menggantikan nama artis semasa lagu dimainkan, juga pada skrin kereta", "Takes the artist's place while a song plays, on a car's display too"))
                SToggle(R.drawable.ic_download, tr("Lirik untuk lagu dimuat turun", "Lyrics for downloaded songs"), com.mouara.music.core.Opt.lyricsOffline, tr("Disimpan bersama lagu, boleh dibaca tanpa internet", "Kept with the song, readable without internet"))
                SChoice(R.drawable.ic_arrow_down, tr("Gulung lirik tanpa masa", "Roll lyrics without times"), com.mouara.music.core.Opt.lyricsScroll, listOf(0 to tr("Mati", "Off"), 60 to tr("Perlahan", "Slow"), 80 to tr("Sederhana", "Medium"), 100 to tr("Ikut panjang lagu", "By the length of the song"), 130 to tr("Laju", "Fast")), divider = false)
            }
            SGroup {
                SRow(R.drawable.ic_search, tr("Cari lagu melalui liriknya", "Find a song by its lyrics")) { Nav.push(Route.FindByLyrics) }
                SRow(R.drawable.ic_message_square_quote, tr("Baris disimpan", "Kept lines"), divider = false) { Nav.push(Route.KeptLines) }
            }
            SLabel(tr("Sumber (atas = utama)", "Sources (top = first choice)"))
            SGroup {
                val all = listOf("betterlyrics", "lyricsplus", "binilyrics", "paxsenix", "simpmusic", "lrclib", "kugou", "youtube")
                val full = (Prefs.lyricsProviders.value.split(',').filter { it in all } + all).distinct()
                full.forEachIndexed { i, id ->
                    val p = com.mouara.music.lyrics.allLyricsProviders.first { it.id == id }
                    val on = id !in disabled.split(',')
                    SRow(null, "${i + 1}. ${p.label}", if (on) tr("Aktif", "On") else tr("Mati", "Off"), chevron = false, divider = i < full.lastIndex, trailing = {
                        Row {
                            Icon(painterResource(R.drawable.ic_arrow_up), null, tint = M.c.text2, modifier = Modifier.size(34.dp).padding(6.dp).pressable({
                                if (i > 0) { val l = full.toMutableList(); l.add(i - 1, l.removeAt(i)); Prefs.lyricsProviders.value = l.joinToString(","); order.value = Prefs.lyricsOrder() }
                            }))
                            Icon(painterResource(if (on) R.drawable.ic_check else R.drawable.ic_x), null, tint = if (on) M.c.accent else M.c.text3, modifier = Modifier.size(34.dp).padding(6.dp).pressable({
                                val set = disabled.split(',').filter { it.isNotBlank() }.toMutableSet()
                                if (on) set += id else set -= id
                                Prefs.lyricsDisabled.value = set.joinToString(","); order.value = Prefs.lyricsOrder()
                            }))
                        }
                    })
                }
            }
            SLabel(tr("Rupa", "Look"))
            SGroup {
                SSlider(R.drawable.ic_type, tr("Saiz teks", "Text size"), Prefs.lyricsSize.value, 20f..44f, { "${it.toInt()} sp" }) { Prefs.lyricsSize.value = it }
                SChoice(R.drawable.ic_text_align_start, tr("Penjajaran", "Alignment"), Prefs.lyricsAlign, listOf("start" to tr("Kiri", "Left"), "center" to tr("Tengah", "Centre")))
                SRow(R.drawable.ic_type, tr("Font lirik", "Lyrics font"), fontChoices.firstOrNull { it.key == lyricsFont }?.label) {
                    Overlay.choose(tr("Font lirik", "Lyrics font"), fontChoices.map { it.key to it.label }, lyricsFont) { Prefs.lyricsFont.value = it }
                }
                SChoice(R.drawable.ic_palette, tr("Warna baris semasa", "Colour of the current line"), Fx.lyricsColor, listOf("white" to tr("Putih", "White"), "song" to tr("Ikut lagu", "From the song"))) { Fx.touched() }
                SChoice(R.drawable.ic_move, tr("Gerakan", "Motion"), Fx.lyricsFlow, listOf("flow" to tr("Mengalir", "Flowing"), "fade" to tr("Pudar", "Fading"), "bounce" to tr("Lantun", "Bouncing"))) { Fx.touched() }
                SIntSlider(R.drawable.ic_arrow_up_down, tr("Jarak baris", "Line spacing"), Fx.lyricsGap, 8..44, " dp") { Fx.touched() }
                SChoice(R.drawable.ic_type, tr("Ketebalan huruf", "Weight"), Fx.lyricsWeight, listOf(500 to tr("Nipis", "Medium"), 600 to tr("Sederhana", "Semibold"), 700 to tr("Tebal", "Bold"), 800 to tr("Paling tebal", "Extra bold"))) { Fx.touched() }
                SIntSlider(R.drawable.ic_blend, tr("Kekuatan kabur", "Blur strength"), Fx.lyricsBlurAmount, 0..200, "%") { Fx.touched() }
                SToggle(R.drawable.ic_sun, tr("Skrin kekal hidup semasa lirik", "Screen stays on with lyrics"), Fx.lyricsAwake)
                SToggle(R.drawable.ic_droplet, tr("Kaburkan baris lain", "Blur other lines"), Prefs.lyricsBlur)
                SToggle(R.drawable.ic_sparkles, tr("Cahaya pada baris semasa", "Glow on current line"), Prefs.lyricsGlow, divider = false)
            }
            SLabel(tr("Terjemahan", "Translation"))
            SGroup {
                SToggle(R.drawable.ic_languages, tr("Terjemah lirik", "Translate lyrics"), Prefs.lyricsTranslate) { LyricsRepo.cacheDir?.let { } }
                SChoice(R.drawable.ic_globe, tr("Terjemah ke", "Translate to"), Prefs.lyricsTranslateTo, listOf("en" to "English", "ms" to "Melayu", "id" to "Indonesia", "zh-CN" to "中文", "ja" to "日本語", "ko" to "한국어"))
                SToggle(R.drawable.ic_type, tr("Romanisasi", "Romanisation"), Prefs.lyricsRomanize, tr("Untuk lirik Jepun, Korea, Cina…", "For Japanese, Korean, Chinese…"), divider = false)
            }
            SLabel(tr("Penyegerakan", "Sync"))
            SGroup {
                SIntSlider(R.drawable.ic_clock, tr("Anjakan masa lirik", "Lyrics timing offset"), Prefs.lyricsOffset, -2000..2000, " ms")
                SRow(R.drawable.ic_trash, tr("Kosongkan cache lirik", "Clear lyrics cache"), divider = false) {
                    LyricsRepo.cacheDir?.resolve("lyrics")?.deleteRecursively(); Overlay.toast(tr("Cache lirik dikosongkan", "Lyrics cache cleared"))
                }
            }
        }
    }
}

private fun clearImages(ctx: android.content.Context) { runCatching { coil.Coil.imageLoader(ctx).diskCache?.clear(); coil.Coil.imageLoader(ctx).memoryCache?.clear() } }

@Composable
private fun DataSettings() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val lib by Library.data.collectAsState()
    var cacheMb by remember { mutableStateOf(MediaCache.playbackBytes() / (1024 * 1024)) }
    var cleared by remember { mutableStateOf(0) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { Backup.writeTo(ctx, uri).onSuccess { Overlay.toast(tr("Dieksport", "Exported")) } }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { Backup.readFrom(ctx, uri).onSuccess { Overlay.toast(tr("Diimport", "Imported")) }.onFailure { Overlay.toast(it.message ?: "Error") } }
    }
    LargeTitleScreen(tr("Data", "Data"), actions = {}) {
        item {
            SLabel(tr("Penggunaan data", "Data use"))
            SGroup {
                SToggle(R.drawable.ic_leaf, tr("Jimat data", "Data saver"), Fx.dataSaver, tr("Pada data mudah alih: bunyi ringan, cover kecil, tiada video", "On mobile data: lighter sound, small covers, no video")) { qualityChanged() }
                SToggle(R.drawable.ic_wifi, tr("Muat turun dengan Wi-Fi sahaja", "Download on Wi-Fi only"), Fx.downloadWifi)
                SToggle(R.drawable.ic_heart, tr("Muat turun lagu yang disukai", "Download songs you like"), Fx.downloadLikes, tr("Setiap lagu baharu yang kau suka disimpan dalam telefon", "Every song you like from now on is kept on the phone"))
                com.mouara.music.ui.library.KeepLikedRow()
                SToggle(R.drawable.ic_bell, tr("Notis tiada internet", "Notice when offline"), Fx.offlineNote, divider = false)
            }
            SLabel(tr("Storan", "Storage"))
            SGroup { StorageCard(cleared) }
            SGroup {
                SRow(R.drawable.ic_download, tr("Muat turun", "Downloads"), "${lib.downloads.size} " + tr("lagu", "songs") + " · ${MediaCache.downloadBytes() / (1024 * 1024)} MB") { Nav.push(Route.LibraryList("downloads")) }
                com.mouara.music.ui.library.DownloadRoomRows()
                SRow(R.drawable.ic_database, tr("Cache lagu", "Song cache"), "$cacheMb MB") {
                    Overlay.confirm(tr("Kosongkan cache?", "Clear cache?"), tr("Lagu yang dimuat turun tidak terjejas.", "Downloaded songs are kept."), tr("Kosongkan", "Clear")) {
                        MediaCache.clearPlayback(); cacheMb = 0
                    }
                }
                SRow(R.drawable.ic_image, tr("Cache imej", "Image cache")) { clearImages(ctx); cleared++; Overlay.toast(tr("Dikosongkan", "Cleared"), R.drawable.ic_check) }
                SRow(R.drawable.ic_trash, tr("Kosongkan semua cache", "Clear every cache"), tr("Lagu, imej dan lirik sementara", "Temporary songs, pictures and lyrics"), divider = false) {
                    Overlay.confirm(tr("Kosongkan semua cache?", "Clear every cache?"), tr("Lagu yang dimuat turun, playlist dan tetapan tidak terjejas.", "Downloaded songs, playlists and settings are kept."), tr("Kosongkan", "Clear")) {
                        MediaCache.clearPlayback(); clearImages(ctx); LyricsRepo.cacheDir?.resolve("lyrics")?.deleteRecursively(); cacheMb = 0; cleared++; Overlay.toast(tr("Semua cache dikosongkan", "Every cache cleared"), R.drawable.ic_check)
                    }
                }
            }
            SLabel(tr("Sandaran", "Backup"))
            SGroup {
                SToggle(R.drawable.ic_calendar, tr("Sandaran automatik mingguan", "Automatic weekly backup"), Fx.autoBackup, tr("Disimpan dalam telefon, 10 yang terakhir", "Kept on the phone, the last 10"))
                SRow(R.drawable.ic_rotate_ccw, tr("Pulih dari sandaran dalam telefon", "Restore a backup on this phone")) { localBackupsSheet() }
                SRow(R.drawable.ic_file_up, tr("Eksport ke fail", "Export to file")) { export.launch(Backup.fileName()) }
                SRow(R.drawable.ic_file_down, tr("Import dari fail", "Import from file")) { import.launch(arrayOf("application/json", "*/*")) }
                SRow(R.drawable.ic_qr_code, tr("Pindah guna kod QR", "Transfer with a QR code"), divider = false) { Nav.push(Route.SyncPc) }
            }
            SLabel(tr("Sejarah", "History"))
            SGroup {
                SRow(R.drawable.ic_clock, tr("Kosongkan sejarah dengar", "Clear listening history"), "${lib.history.size}") { Library.clearHistory() }
                SRow(R.drawable.ic_search, tr("Kosongkan sejarah carian", "Clear search history"), "${lib.searches.size}") { Library.clearSearches() }
                SRow(R.drawable.ic_audio_lines, tr("Kosongkan lagu dikenal pasti", "Clear recognised songs"), "${lib.identified.size}", divider = false) { Library.clearIdentified() }
            }
            SGroup { SRow(R.drawable.ic_calendar, tr("Guna tetapan hari sebelumnya", "Use the settings of an earlier day"), tr("Batalkan perubahan yang kau tak ingat", "Take back changes you don't remember"), divider = false) { settingsDiarySheet() } }
            SGroup { SRow(R.drawable.ic_rotate_ccw, tr("Set semula tetapan", "Reset settings"), tr("Lagu dan akaun tidak disentuh", "Songs and accounts are not touched"), chevron = false, danger = true, divider = false) { resetSettings() } }
        }
    }
}

@Composable
private fun AboutSettings() {
    val c = M.c
    LargeTitleScreen(tr("Tentang", "About"), actions = {}) {
        item {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                com.mouara.music.ui.components.AppIconArt(size = 96.dp)
                Spacer(Modifier.height(12.dp))
                Text("Mouara", style = M.t.title1, color = c.text)
                Text(tr("Versi ", "Version ") + BuildConfig.VERSION_NAME + " (${BuildConfig.VERSION_CODE})", style = M.t.subhead, color = c.text2)
                Spacer(Modifier.height(6.dp))
                Text(tr("Pemain muzik selesa dengan kaca cecair, dikuasakan YouTube Music.", "A cozy liquid-glass music player powered by YouTube Music."), style = M.t.subhead, color = c.text2,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            SGroup {
                val update by Updater.state.collectAsState()
                SRow(R.drawable.ic_activity, tr("Semakan app", "App check"), tr("Sambungan, storan dan kebenaran", "Connection, storage and permissions")) { Nav.push(Route.Checkup) }
                SRow(R.drawable.ic_sparkles, tr("Panduan ciri baharu", "Guide to what's new")) { Nav.push(Route.Guide) }
                SRow(R.drawable.ic_refresh_cw, tr("Semak kemas kini", "Check for updates"), UpdateText.row(update)) { onUpdateRow(update) }
                SToggle(R.drawable.ic_bell, tr("Beritahu versi baharu", "Tell me about new versions"), Prefs.updateAuto, tr("Semak laman Mouara sekali sehari", "Checks Mouara's website once a day"))
                SToggle(R.drawable.ic_zap, tr("Versi ujian awal", "Early test versions"), Prefs.updateTest, tr("Dapat versi baharu lebih awal. Ia mungkin ada pepijat.", "Get new versions sooner. They may have bugs.")) { Updater.check() }
                SRow(R.drawable.ic_sparkles, tr("Apa yang baharu", "What's new"), tr("Versi ", "Version ") + BuildConfig.VERSION_NAME) { newsSheet() }
                SRow(R.drawable.ic_shield, tr("Privasi", "Privacy")) { Nav.push(Route.Privacy) }
                SRow(R.drawable.ic_scroll_text, tr("Lesen sumber terbuka", "Open-source licences")) { Nav.push(Route.SettingsPage("licenses")) }
                SRow(R.drawable.ic_octagon_exclamation_point, tr("Kongsi log ranap", "Share crash log"), if (CrashLog.read().isBlank()) tr("Tiada", "None") else null, divider = false) {
                    val log = CrashLog.read()
                    if (log.isBlank()) Overlay.toast(tr("Tiada ranap direkod", "No crashes recorded")) else Actions.share(log, "Mouara crash log")
                }
            }
        }
    }
}

@Composable
private fun AccountSettings() {
    val scope = rememberCoroutineScope()
    val name by Prefs.ytName.flow.collectAsState()
    val handle by Prefs.ytHandle.flow.collectAsState()
    val busy by YtMusicSync.busy.collectAsState()
    val msg by YtMusicSync.progress.collectAsState()
    LargeTitleScreen(tr("Akaun", "Account"), actions = {}) {
        item {
            SLabel("YouTube Music")
            SGroup {
                SRow(R.drawable.ic_circle_user, name.ifBlank { if (Prefs.ytCookie.value.isNotBlank()) tr("Akaun disambung", "Account connected") else tr("Belum log masuk", "Not signed in") }, handle.ifBlank { null }, chevron = false)
                SToggle(R.drawable.ic_refresh_cw, tr("Auto-segerak (setiap 6 jam)", "Auto-sync (every 6 hours)"), Prefs.ytAutoSync)
                SToggle(R.drawable.ic_heart, tr("Hantar 'suka' ke YouTube Music", "Send likes to YouTube Music"), Prefs.ytPushLikes)
                SRow(R.drawable.ic_cloud_download, if (busy) tr("Sedang segerak…", "Syncing…") else tr("Segerak sekarang", "Sync now"), msg.ifBlank { null }) { scope.launch { YtMusicSync.syncNow() } }
                SRow(R.drawable.ic_log_out, tr("Log keluar", "Sign out"), danger = true, divider = false) { signOut(); Nav.pop() }
            }
            val spName by Prefs.spotifyName.flow.collectAsState()
            val spCookie by Prefs.spotifyCookie.flow.collectAsState()
            SLabel("Spotify")
            SGroup {
                if (spCookie.isBlank()) SRow(R.drawable.ic_key_round, tr("Log masuk Spotify", "Sign in to Spotify"), tr("Import lagu disukai & semua playlist", "Import liked songs & every playlist"), divider = false) { Nav.push(Route.SpotifyLogin) }
                else SRow(R.drawable.ic_circle_user, spName.ifBlank { "Spotify" }, tr("Disambung · pilih playlist untuk import", "Connected · choose playlists to import"), divider = false) { Nav.push(Route.Spotify) }
            }
        }
    }
}

/** Every open-source project compiled into Mouara, with its licence. */
@Composable
fun LicensesScreen() {
    val c = M.c
    val ctx = LocalContext.current
    LargeTitleScreen(tr("Lesen", "Licences"), actions = {}) {
        item {
            Text(
                tr("Mouara ialah perisian bebas di bawah GNU GPL v3, dibina dengan projek sumber terbuka berikut.",
                    "Mouara is free software under the GNU GPL v3, built with these open-source projects."),
                style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
        Licenses.all.forEach { l ->
            item(key = l.name) {
                SGroup {
                    SRow(null, l.name, l.license + " · " + l.author, onClick = {
                        Overlay.sheet { _ ->
                            com.mouara.music.ui.components.SheetTitle(l.name, l.url)
                            val text = remember(l.file) { runCatching { ctx.assets.open("licenses/" + l.file).bufferedReader().readText() }.getOrDefault(l.license) }
                            Text(text, style = M.t.footnote.copy(fontFamily = com.mouara.music.ui.theme.Mono), color = M.c.text2, modifier = Modifier.padding(20.dp))
                        }
                    }, divider = false)
                }
            }
        }
    }
}

object Licenses {
    data class Lib(val name: String, val author: String, val license: String, val url: String, val file: String)

    val all = listOf(
        Lib("InnerTubeX", "MetrolistGroup", "GPL-3.0", "github.com/MetrolistGroup/innertubex", "GPL-3.0.txt"),
        Lib("QuackJS", "MetrolistGroup", "GPL-3.0", "github.com/MetrolistGroup/quackjs", "GPL-3.0.txt"),
        Lib("Metrolist (reference design & parsers)", "MetrolistGroup", "GPL-3.0", "github.com/MetrolistGroup/Metrolist", "GPL-3.0.txt"),
        Lib("spotlib in Metrolist (Spotify sign-in and library reading)", "MetrolistGroup", "GPL-3.0", "github.com/MetrolistGroup/Metrolist", "GPL-3.0.txt"),
        Lib("Audile (music recognition approach)", "AudileTeam", "GPL-3.0", "github.com/AudileTeam/Audile", "Audile-GPL-3.0.md"),
        Lib("Backdrop (Liquid Glass)", "Kyant0", "Apache-2.0", "github.com/Kyant0/AndroidLiquidGlass", "Backdrop-Apache-2.0.txt"),
        Lib("Shapes", "Kyant0", "Apache-2.0", "github.com/Kyant0/Shapes", "Shapes-Apache-2.0.txt"),
        Lib("Lucide icons", "Lucide Contributors", "ISC", "lucide.dev", "Lucide-ISC.txt"),
        Lib("Ionicons", "Ionic", "MIT", "ionic.io/ionicons", "Ionicons-MIT.txt"),
        Lib("Plus Jakarta Sans, Inter, Nunito, Arimo, Albert Sans, Nunito Sans, Jost, Figtree, Newsreader, Bricolage Grotesque, Gelasio, Playfair Display, Space Grotesk, Rubik, DM Sans, JetBrains Mono, Caveat", "Google Fonts designers", "SIL OFL 1.1", "fonts.google.com", "OFL-1.1.txt"),
        Lib("Jetpack Compose, Media3, AndroidX", "Google", "Apache-2.0", "developer.android.com/jetpack", "Backdrop-Apache-2.0.txt"),
        Lib("Firebase Android SDK", "Google", "Apache-2.0", "github.com/firebase/firebase-android-sdk", "Backdrop-Apache-2.0.txt"),
        Lib("Kotlin, kotlinx.coroutines, kotlinx.serialization", "JetBrains", "Apache-2.0", "kotlinlang.org", "Backdrop-Apache-2.0.txt"),
        Lib("Ktor", "JetBrains", "Apache-2.0", "ktor.io", "Backdrop-Apache-2.0.txt"),
        Lib("OkHttp", "Square", "Apache-2.0", "square.github.io/okhttp", "Backdrop-Apache-2.0.txt"),
        Lib("Coil", "Coil Contributors", "Apache-2.0", "coil-kt.github.io/coil", "Backdrop-Apache-2.0.txt"),
        Lib("ZXing & ZXing Android Embedded", "ZXing authors, JourneyApps", "Apache-2.0", "github.com/zxing/zxing", "Backdrop-Apache-2.0.txt"),
        Lib("Lyrics: LRCLIB, KuGou, BetterLyrics, LyricsPlus (KPoe), BiniLyrics, Paxsenix, SimpMusic Lyrics", "Their respective providers", "Service terms", "lrclib.net · better-lyrics · youlyplus · simpmusic.org", "GPL-3.0.txt"),
        Lib("Real-ESRGAN (artwork enhancement inspiration)", "Xintao Wang", "BSD-3-Clause", "github.com/xinntao/Real-ESRGAN", "Backdrop-Apache-2.0.txt"),
    )
}

/** The launcher icons as pictures; the chosen one wears the rainbow edge. */
@Composable
private fun IconChoice() {
    val ctx = LocalContext.current; val now = Prefs.appIcon.now(); val title = tr("Ikon app", "App icon")
    com.mouara.music.core.Changes.names[Prefs.appIcon.key] = title
    com.mouara.music.core.IconSwitcher.icons.forEach { com.mouara.music.core.Changes.values[Prefs.appIcon.key to it.key] = it.label }
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Text(title, style = M.t.headline.copy(fontWeight = FontWeight.Medium), color = M.c.text, modifier = Modifier.padding(horizontal = 18.dp))
        androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(com.mouara.music.core.IconSwitcher.icons.size) { i ->
                val icon = com.mouara.music.core.IconSwitcher.icons[i]; val on = icon.key == now || (i == 0 && com.mouara.music.core.IconSwitcher.icons.none { it.key == now })
                Column(Modifier.pressable({ com.mouara.music.core.Haptic.tap(); Prefs.appIcon.value = icon.key; com.mouara.music.core.IconSwitcher.apply(ctx, icon.key) }), horizontalAlignment = Alignment.CenterHorizontally) {
                    com.mouara.music.ui.components.AppIconArt(Modifier.iris(RoundedRectangle(20.dp), on = on, width = 2.4.dp), size = 80.dp, key = icon.key)
                    Text(icon.label, style = M.t.footnote.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), color = if (on) M.c.text else M.c.text2, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}
