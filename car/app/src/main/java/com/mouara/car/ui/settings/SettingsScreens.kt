package com.mouara.car.ui.settings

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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.kyant.shapes.RoundedRectangle
import com.mouara.car.App
import com.mouara.car.BuildConfig
import com.mouara.car.R
import com.mouara.car.backup.Backup
import com.mouara.car.backup.WifiShare
import com.mouara.car.core.CrashLog
import com.mouara.car.core.Lang
import com.mouara.car.core.Prefs
import com.mouara.car.core.tr
import com.mouara.car.data.Library
import com.mouara.car.lyrics.LyricsRepo
import com.mouara.car.playback.AudioFx
import com.mouara.car.playback.MediaCache
import com.mouara.car.sync.SpotifyImport
import com.mouara.car.sync.YtMusicSync
import com.mouara.car.ui.components.Actions
import com.mouara.car.ui.components.Overlay
import com.mouara.car.ui.components.pressable
import com.mouara.car.ui.nav.Nav
import com.mouara.car.ui.nav.Route
import com.mouara.car.ui.screens.LargeTitleScreen
import com.mouara.car.ui.screens.PageCache
import com.mouara.car.ui.theme.M
import com.mouara.car.ui.theme.accentChoices
import com.mouara.car.ui.theme.fontChoices
import com.mouara.car.ui.theme.fontFamily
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
    LargeTitleScreen(tr("Tetapan", "Settings"), actions = {}) {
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
                SRow(R.drawable.ic_qr_code, tr("Pindah dari telefon / PC", "Transfer from phone / PC"), tr("Terima atau hantar dengan kod QR", "Receive or send with a QR code")) { Nav.push(Route.SyncPc) }
                // Most head units have no NFC reader: the tool only shows where there is one.
                val hasNfc = remember { ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_NFC) }
                SRow(R.drawable.ic_gamepad_2, tr("Kawal dari telefon penumpang", "Control from a passenger's phone"), tr("Pasangkan telefon atau pelayar dengan kod QR", "Pair a phone or a browser with a QR code"), divider = hasNfc) { Nav.push(Route.Remote) }
                if (hasNfc) SRow(R.drawable.ic_nfc, tr("Alat NFC", "NFC tool"), tr("Tulis lagu ke tag, baca tag", "Write songs to tags, read tags"), divider = false) { Nav.push(Route.Nfc) }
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
        item(key = "main") {
            Spacer(Modifier.height(10.dp))
            SGroup {
                SRow(R.drawable.ic_car_front, tr("Kereta", "Car"), tr("Buka bila hidup, mod memandu, saiz teks, Android Auto", "Open on start-up, drive mode, text size, Android Auto")) { Nav.push(Route.SettingsPage("car")) }
                SRow(R.drawable.ic_settings, tr("Umum", "General"), tr("Bahasa, penapis kandungan, tab mula", "Language, content filters, start tab")) { Nav.push(Route.SettingsPage("general")) }
                SRow(R.drawable.io_play, tr("Main balik", "Playback"), tr("Audio, equalizer, barisan, pemasa", "Audio, equalizer, queue, timer")) { Nav.push(Route.SettingsPage("playback")) }
                SRow(R.drawable.ic_palette, tr("Rupa", "Appearance"), tr("Tema, warna, ikon, pemain", "Theme, colours, icons, player")) { Nav.push(Route.SettingsPage("appearance")) }
                SRow(R.drawable.ic_gauge, tr("Prestasi", "Performance"), tr("Kesan, gerakan, ujian telefon", "Effects, motion, phone test")) { Nav.push(Route.SettingsPage("performance")) }
                SRow(R.drawable.ic_message_square_text, tr("Lirik", "Lyrics"), tr("Sumber, rupa, terjemahan", "Sources, look, translation")) { Nav.push(Route.SettingsPage("lyrics")) }
                SRow(R.drawable.ic_smartphone, "Dynamic Island", tr("Pil muzik gaya Expressive di atas skrin", "An Expressive-style music pill at the top of the screen")) { Nav.push(Route.SettingsPage("island")) }
                SRow(R.drawable.ic_layout_grid, "Widget", tr("Tambah widget pil, lirik dan sedang main", "Add the pill, lyrics and now playing widgets"), divider = false) { Nav.push(Route.SettingsPage("widgets")) }
            }
        }
        item(key = "data") {
            SGroup {
                SRow(R.drawable.ic_database, tr("Data", "Data"), tr("Muat turun, cache, sandaran, sejarah", "Downloads, cache, backup, history")) { Nav.push(Route.SettingsPage("data")) }
                SRow(R.drawable.ic_info, tr("Tentang Mouara", "About Mouara"), tr("Versi, kemas kini, lesen", "Version, updates, licences"), divider = false) { Nav.push(Route.SettingsPage("about")) }
            }
        }
    }
}

fun signOut() {
    Prefs.ytCookie.value = ""; Prefs.ytName.value = ""; Prefs.ytHandle.value = ""; Prefs.ytAvatar.value = ""; Prefs.ytDataSyncId.value = ""
    runCatching { com.mouara.car.yt.YouTube.tube.replaceSession(null, Prefs.ytVisitor.value.ifBlank { null }, null, "0", false) }
    runCatching { android.webkit.CookieManager.getInstance().removeAllCookies(null) }
    PageCache.clear()
    Overlay.toast(tr("Telah log keluar", "Signed out"))
}

@Composable
fun SettingsPage(page: String) {
    when (page) {
        "car" -> CarSettings()
        "general" -> GeneralSettings()
        "playback" -> PlaybackSettings()
        "appearance" -> AppearanceSettings()
        "performance" -> PerformanceSettings()
        "lyrics" -> LyricsSettings()
        "widgets" -> WidgetSettings()
        "island" -> com.mouara.car.island.IslandSettingsScreen()
        "data" -> DataSettings()
        "about" -> AboutSettings()
        "licenses" -> LicensesScreen()
        "account" -> AccountSettings()
        else -> SettingsScreen()
    }
}

/** Mouara Car only: start-up behaviour, driving view and the layout for the head unit. */
@Composable
private fun CarSettings() {
    val ctx = LocalContext.current
    var overlayOk by remember { mutableStateOf(android.provider.Settings.canDrawOverlays(ctx)) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) { overlayOk = android.provider.Settings.canDrawOverlays(ctx); kotlinx.coroutines.delay(1500) }
    }
    LargeTitleScreen(tr("Kereta", "Car"), actions = {}) {
        item {
            SLabel(tr("Bila kereta dihidupkan", "When the car starts"))
            SGroup {
                SToggle(R.drawable.ic_power, tr("Buka Mouara Car", "Open Mouara Car"), Prefs.carBootStart,
                    tr("Dibuka sendiri selepas head unit hidup", "Opens by itself after the head unit boots"))
                SToggle(R.drawable.io_play, tr("Sambung main lagu terakhir", "Resume the last song"), Prefs.resumeOnStart,
                    tr("Main semula barisan terakhir bila Mouara dibuka", "Plays the last queue again when Mouara opens"))
                SRow(
                    R.drawable.ic_app_window, tr("Kebenaran papar atas app lain", "Display over other apps"),
                    if (overlayOk) tr("Dibenarkan", "Allowed") else tr("Perlu untuk buka sendiri pada Android 10+ dan untuk Dynamic Island", "Needed to open by itself on Android 10+ and for the Dynamic Island"),
                    divider = false,
                ) {
                    runCatching {
                        ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + ctx.packageName)))
                    }
                }
            }
            SLabel(tr("Memandu", "Driving"))
            SGroup {
                SToggle(R.drawable.ic_steering_wheel, tr("Mula dalam mod memandu", "Start in drive mode"), Prefs.carDriveMode,
                    tr("Butang besar dan satu baris lirik", "Big buttons and one lyric line"))
                SToggle(R.drawable.ic_moon, tr("Skrin sentiasa hidup dalam pemain", "Keep the screen on in the player"), Prefs.ambientMode, divider = false)
            }
            SLabel(tr("Susun atur", "Layout"))
            SGroup {
                SChoice(R.drawable.ic_type, tr("Saiz teks", "Text size"), Prefs.carTextScale, listOf(
                    1.0f to tr("Biasa", "Normal"), 1.12f to tr("Besar (lalai)", "Large (default)"), 1.25f to tr("Lebih besar", "Larger"), 1.4f to tr("Paling besar", "Largest"),
                ))
                SChoice(R.drawable.ic_panel_top, tr("Kedudukan menu", "Menu side"), Prefs.carRail, listOf(
                    "right" to tr("Kanan — dekat pemandu (stereng kanan, cth. Malaysia)", "Right — near the driver (right-hand drive)"), "left" to tr("Kiri — dekat pemandu (stereng kiri)", "Left — near the driver (left-hand drive)"),
                ), divider = false)
            }
            SLabel("Android Auto")
            SGroup {
                SRow(R.drawable.ic_car_front, tr("Pustaka dalam Android Auto", "Library in Android Auto"),
                    tr("Lagu disukai, baru dimainkan, playlist, muat turun dan carian suara. Untuk APK luar Play Store, hidupkan \"Sumber tidak diketahui\" dalam tetapan pembangun Android Auto.",
                        "Liked songs, recently played, playlists, downloads and voice search. For an APK from outside the Play Store, turn on \"Unknown sources\" in Android Auto's developer settings."),
                    divider = false) {}
            }
        }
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
                SRow(R.drawable.ic_layout_grid, tr("Tambah widget pil", "Add pill widget"), tr("Pil kaca kecil dengan kawalan", "Small glass pill with controls")) { pin(com.mouara.car.widget.PillWidgetReceiver::class.java) }
                SRow(R.drawable.ic_message_square_quote, tr("Tambah widget lirik + pemain", "Add lyrics + player widget"), tr("Lirik semasa bersama kawalan", "Live lyrics with controls")) { pin(com.mouara.car.widget.LyricWidgetReceiver::class.java) }
                SRow(R.drawable.io_musical_notes, tr("Tambah widget sedang main", "Add now playing widget"), divider = false) { pin(com.mouara.car.widget.NowPlayingWidgetReceiver::class.java) }
            }
            SLabel(tr("Rupa", "Look"))
            SGroup {
                SChoice(R.drawable.ic_palette, tr("Gaya widget", "Widget style"), Prefs.widgetStyle, listOf("glass" to tr("Kaca", "Glass"), "solid" to tr("Padu", "Solid"), "minimal" to "Minimal")) { com.mouara.car.widget.Widgets.refresh(ctx) }
                SToggle(R.drawable.ic_message_square_text, tr("Lirik dalam widget", "Lyrics in widgets"), Prefs.widgetLyrics, divider = false) { com.mouara.car.widget.Widgets.refresh(ctx) }
            }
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
                    listOf("home" to tr("Utama", "Home"), "explore" to tr("Teroka", "Explore"), "radio" to "Radio", "library" to tr("Pustaka", "Library")), divider = false)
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
                SToggle(R.drawable.ic_vibrate, tr("Maklum balas haptik", "Haptic feedback"), Prefs.haptics, divider = false)
            }
        }
    }
}

private val regions = listOf(
    "MY" to "Malaysia", "SG" to "Singapore", "ID" to "Indonesia", "BN" to "Brunei", "TH" to "Thailand", "PH" to "Philippines",
    "VN" to "Vietnam", "JP" to "Japan", "KR" to "South Korea", "TW" to "Taiwan", "HK" to "Hong Kong", "IN" to "India",
    "US" to "United States", "GB" to "United Kingdom", "AU" to "Australia", "CA" to "Canada", "DE" to "Germany", "FR" to "France", "BR" to "Brazil",
)

private val qualityOptions get() = listOf("best" to tr("Terbaik (Opus ~160 kbps)", "Best (Opus ~160 kbps)"), "auto" to tr("Automatik", "Automatic"), "saver" to tr("Jimat data", "Data saver"))

@Composable
private fun PlaybackSettings() {
    val ctx = LocalContext.current
    val hdr = remember { hdrSupport(ctx) }
    LargeTitleScreen(tr("Main balik", "Playback"), actions = {}) {
        item {
            SLabel(tr("Audio", "Audio"))
            SGroup {
                SChoice(R.drawable.ic_wifi, tr("Kualiti audio (Wi-Fi)", "Audio quality (Wi-Fi)"), Prefs.quality, qualityOptions) { com.mouara.car.yt.Streams.clearAll() }
                SChoice(R.drawable.ic_smartphone, tr("Kualiti audio (data mudah alih)", "Audio quality (mobile data)"), Prefs.qualityMobile, qualityOptions) { com.mouara.car.yt.Streams.clearAll() }
                SToggle(R.drawable.ic_audio_lines, tr("Seimbangkan kelantangan", "Normalise volume"), Prefs.normalize, tr("Lagu kuat diperlahankan sedikit", "Loud masters are turned down a little"))
                SToggle(R.drawable.ic_skip_forward, tr("Langkau senyap", "Skip silence"), Prefs.skipSilence)
                SRow(R.drawable.ic_sliders_horizontal, "Equalizer", AudioFx.presetLabel(Prefs.eqPreset.value)) { Nav.push(Route.Equalizer) }
                SRow(R.drawable.ic_sparkles, tr("Gaya bunyi", "Sound style"), AudioFx.styleLabel(Prefs.soundStyle.value)) { Actions.soundStyle() }
                SRow(R.drawable.ic_gauge, tr("Tempo dan pic", "Tempo and pitch"), "%.2f× · %.2f×".format(Prefs.speed.value, Prefs.pitch.value), divider = false) { Actions.tempoPitch() }
            }
            SLabel(tr("Barisan", "Queue"))
            SGroup {
                SToggle(R.drawable.ic_infinity, tr("Autoplay (radio tanpa henti)", "Autoplay (endless radio)"), Prefs.autoRadio)
                SToggle(R.drawable.ic_list_restart, tr("Ingat barisan", "Remember queue"), Prefs.persistQueue)
                SToggle(R.drawable.io_play, tr("Sambung main bila buka app", "Resume when the app opens"), Prefs.resumeOnStart)
                SToggle(R.drawable.ic_headphones, tr("Jeda bila fon kepala dicabut", "Pause when headphones unplug"), Prefs.pauseOnNoisy)
                SToggle(R.drawable.ic_x, tr("Henti muzik bila app ditutup", "Stop music when the app is closed"), Prefs.stopOnSwipe, tr("Bila Mouara dileret keluar dari app terkini atau tetingkapnya ditutup", "When Mouara is swiped away from recent apps or its window is closed"), divider = false)
            }
            SLabel(tr("Pemasa", "Timer"))
            SGroup {
                SRow(R.drawable.ic_moon, tr("Pemasa tidur", "Sleep timer")) { Actions.sleepTimer() }
                SToggle(R.drawable.ic_waves_horizontal, tr("Pudar perlahan", "Fade out gently"), Prefs.sleepFade, divider = false)
            }
            SLabel(tr("Video & HDR", "Video & HDR"))
            SGroup {
                SToggle(R.drawable.ic_square_play, tr("Utamakan video muzik", "Prefer music videos"), Prefs.preferVideo)
                SToggle(R.drawable.ic_sun, "HDR / Dolby Vision", Prefs.videoHdr, hdr)
                SChoice(R.drawable.ic_tv, tr("Resolusi video maksimum", "Max video resolution"), Prefs.videoMaxHeight,
                    listOf(480 to "480p", 720 to "720p", 1080 to "1080p", 1440 to "1440p", 2160 to "4K"), divider = false)
            }
            SLabel(tr("Cache", "Cache"))
            SGroup {
                SIntSlider(R.drawable.ic_database, tr("Saiz cache lagu", "Song cache size"), Prefs.cacheMb, 256..8192,
                    labelOf = { if (it >= 1024) "%.1f GB".format(it / 1024f) else "$it MB" }, divider = false)
            }
        }
    }
}


private fun hdrSupport(ctx: android.content.Context): String {
    val d = (ctx.getSystemService(android.content.Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)
    @Suppress("DEPRECATION")
    val types = runCatching { d.hdrCapabilities?.supportedHdrTypes?.toList() }.getOrNull().orEmpty()
    val names = types.mapNotNull {
        when (it) {
            Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
            Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
            Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
            Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
            else -> null
        }
    }
    return if (names.isEmpty()) tr("Skrin ini tidak menyokong HDR", "This screen doesn't support HDR") else tr("Disokong: ", "Supported: ") + names.joinToString(", ")
}

@Composable
private fun AppearanceSettings() {
    val ctx = LocalContext.current
    val fontKey by Prefs.font.flow.collectAsState()
    LargeTitleScreen(tr("Rupa", "Appearance"), actions = {}) {
        item {
            SLabel(tr("Tema", "Theme"))
            SGroup {
                SChoice(R.drawable.ic_sun_moon, tr("Tema", "Theme"), Prefs.theme, listOf("system" to tr("Ikut sistem", "System"), "light" to tr("Cerah", "Light"), "dark" to tr("Gelap", "Dark")))
                SToggle(R.drawable.ic_contrast, tr("Hitam pekat (mod gelap)", "Pure black (dark mode)"), Prefs.pureBlack)
                SChoice(R.drawable.ic_palette, tr("Warna aksen", "Accent colour"), Prefs.accent, accentChoices.map { it.first to accentLabel(it.first) }, divider = false)
            }
            SLabel(tr("Font", "Font"))
            SGroup {
                SRow(R.drawable.ic_type, tr("Font app", "App font"), fontChoices.firstOrNull { it.key == fontKey }?.label, divider = false) {
                    Overlay.sheet { dismiss ->
                        com.mouara.car.ui.components.SheetTitle(tr("Font app", "App font"))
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
                SChoice(R.drawable.ic_rectangle_horizontal, tr("Gaya pemain", "Player style"), Prefs.playerStyle, listOf("immersive" to tr("Imersif (artwork penuh)", "Immersive (full artwork)"), "card" to tr("Kad (klasik)", "Card (classic)")))
                SChoice(R.drawable.ic_blend, tr("Latar pemain", "Player background"), Prefs.playerBackground, listOf("flow" to tr("Aliran warna", "Colour flow"), "blur" to tr("Artwork kabur", "Blurred artwork"), "solid" to tr("Warna padu", "Solid colour")))
                SToggle(R.drawable.ic_badge_check, tr("Tunjuk lencana codec", "Show codec badge"), Prefs.showCodec)
                SToggle(R.drawable.ic_image, tr("Artwork HD", "HD artwork"), Prefs.hdArtwork, tr("Ambil resolusi asal dari pelayan", "Fetch the original resolution"))
                SToggle(R.drawable.ic_wand_sparkles, tr("Tingkatkan artwork", "Enhance artwork"), Prefs.enhanceArtwork, tr("Upscale + tajamkan cover kecil", "Upscale + sharpen small covers"), divider = false)
            }
            SLabel(tr("Navigasi & ikon", "Navigation & icon"))
            SGroup {
                SToggle(R.drawable.ic_panel_top, tr("Label tab", "Tab labels"), Prefs.navLabels)
                SChoice(R.drawable.ic_app_window, tr("Ikon app", "App icon"), Prefs.appIcon, com.mouara.car.core.IconSwitcher.icons.map { it.key to it.label }, divider = false) {
                    com.mouara.car.core.IconSwitcher.apply(ctx, it)
                }
            }
        }
    }
}

private fun accentLabel(k: String) = when (k) {
    "artwork" -> tr("Ikut artwork", "From artwork"); "rose" -> "Rose"; "coral" -> "Coral"; "sunset" -> "Sunset"
    "mint" -> "Mint"; "ocean" -> "Ocean"; "lavender" -> "Lavender"; else -> "Mono"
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
                    "auto" to tr("Kaca ringan (untuk kereta)", "Light glass (for cars)"),
                    "full" to tr("Penuh (kanta biasan, Android 13+)", "Full (refracting lens, Android 13+)"),
                    "blur" to tr("Kabur sahaja", "Blur only"),
                    "frosted" to tr("Beku (paling ringan)", "Frosted (lightest)"),
                ))
                SToggle(R.drawable.ic_waves_horizontal, tr("Latar beranimasi", "Animated backgrounds"), Prefs.animatedBackground, divider = false)
            }
            SLabel(tr("Gerakan", "Motion"))
            SGroup {
                SChoice(R.drawable.ic_move, tr("Animasi", "Animations"), Prefs.motion, listOf("full" to tr("Penuh", "Full"), "reduced" to tr("Dikurangkan", "Reduced")))
                SToggle(R.drawable.ic_zap, tr("Kadar segar semula tinggi", "High refresh rate"), Prefs.highRefresh, divider = false)
            }
            SLabel(tr("Ujian head unit", "Head unit test"))
            SGroup {
                SRow(R.drawable.ic_activity, tr("Uji head unit ini", "Test this head unit"), result ?: tr("Pilih kesan terbaik secara automatik", "Pick the best effects automatically"), divider = false) {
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
                SToggle(R.drawable.ic_captions, tr("Pratonton lirik dalam pemain", "Lyric preview in player"), Prefs.lyricsPreviewInPlayer, divider = false)
            }
            SLabel(tr("Sumber (atas = utama)", "Sources (top = first choice)"))
            SGroup {
                val all = listOf("betterlyrics", "lyricsplus", "binilyrics", "paxsenix", "simpmusic", "lrclib", "kugou", "youtube")
                val full = (Prefs.lyricsProviders.value.split(',').filter { it in all } + all).distinct()
                full.forEachIndexed { i, id ->
                    val p = com.mouara.car.lyrics.allLyricsProviders.first { it.id == id }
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

@Composable
private fun DataSettings() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val lib by Library.data.collectAsState()
    var cacheMb by remember { mutableStateOf(MediaCache.playbackBytes() / (1024 * 1024)) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { Backup.writeTo(ctx, uri).onSuccess { Overlay.toast(tr("Dieksport", "Exported")) } }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { Backup.readFrom(ctx, uri).onSuccess { Overlay.toast(tr("Diimport", "Imported")) }.onFailure { Overlay.toast(it.message ?: "Error") } }
    }
    LargeTitleScreen(tr("Data", "Data"), actions = {}) {
        item {
            SLabel(tr("Storan", "Storage"))
            SGroup {
                SRow(R.drawable.ic_download, tr("Muat turun", "Downloads"), "${lib.downloads.size} " + tr("lagu", "songs") + " · ${MediaCache.downloadBytes() / (1024 * 1024)} MB") { Nav.push(Route.LibraryList("downloads")) }
                SRow(R.drawable.ic_database, tr("Cache lagu", "Song cache"), "$cacheMb MB") {
                    Overlay.confirm(tr("Kosongkan cache?", "Clear cache?"), tr("Lagu yang dimuat turun tidak terjejas.", "Downloaded songs are kept."), tr("Kosongkan", "Clear")) {
                        MediaCache.clearPlayback(); cacheMb = 0
                    }
                }
                SRow(R.drawable.ic_image, tr("Cache imej", "Image cache"), divider = false) {
                    ctx.cacheDir.resolve("images").deleteRecursively(); Overlay.toast(tr("Dikosongkan", "Cleared"))
                }
            }
            SLabel(tr("Sandaran", "Backup"))
            SGroup {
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
        }
    }
}

@Composable
private fun AboutSettings() {
    val c = M.c
    LargeTitleScreen(tr("Tentang", "About"), actions = {}) {
        item {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                com.mouara.car.ui.components.AppIconArt(size = 96.dp)
                Spacer(Modifier.height(12.dp))
                Text("Mouara", style = M.t.title1, color = c.text)
                Text(tr("Versi ", "Version ") + BuildConfig.VERSION_NAME + " (${BuildConfig.VERSION_CODE})", style = M.t.subhead, color = c.text2)
                Spacer(Modifier.height(6.dp))
                Text(tr("Pemain muzik selesa dengan kaca cecair, dikuasakan YouTube Music.", "A cozy liquid-glass music player powered by YouTube Music."), style = M.t.subhead, color = c.text2,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            SGroup {
                SRow(R.drawable.ic_refresh_cw, tr("Semak kemas kini", "Check for updates"), tr("Anda menggunakan versi terkini", "You're on the latest version")) { Overlay.toast(tr("Tiada kemas kini", "No updates")) }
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
                            com.mouara.car.ui.components.SheetTitle(l.name, l.url)
                            val text = remember(l.file) { runCatching { ctx.assets.open("licenses/" + l.file).bufferedReader().readText() }.getOrDefault(l.license) }
                            Text(text, style = M.t.footnote.copy(fontFamily = com.mouara.car.ui.theme.Mono), color = M.c.text2, modifier = Modifier.padding(20.dp))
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
        Lib("Expressive Cutout (Dynamic Island motion and look)", "EvanKoe", "GPL-3.0", "github.com/EvanKoe/expressive-cutout", "GPL-3.0.txt"),
        Lib("Audile (music recognition approach)", "AudileTeam", "GPL-3.0", "github.com/AudileTeam/Audile", "Audile-GPL-3.0.md"),
        Lib("Backdrop (Liquid Glass)", "Kyant0", "Apache-2.0", "github.com/Kyant0/AndroidLiquidGlass", "Backdrop-Apache-2.0.txt"),
        Lib("Shapes", "Kyant0", "Apache-2.0", "github.com/Kyant0/Shapes", "Shapes-Apache-2.0.txt"),
        Lib("Lucide icons", "Lucide Contributors", "ISC", "lucide.dev", "Lucide-ISC.txt"),
        Lib("Ionicons", "Ionic", "MIT", "ionic.io/ionicons", "Ionicons-MIT.txt"),
        Lib("Plus Jakarta Sans, Inter, Nunito, Arimo, Albert Sans, Nunito Sans, Jost, Figtree, Newsreader, Bricolage Grotesque, Gelasio, Playfair Display, Space Grotesk, Rubik, DM Sans, JetBrains Mono, Caveat", "Google Fonts designers", "SIL OFL 1.1", "fonts.google.com", "OFL-1.1.txt"),
        Lib("Jetpack Compose, Media3, AndroidX", "Google", "Apache-2.0", "developer.android.com/jetpack", "Backdrop-Apache-2.0.txt"),
        Lib("Kotlin, kotlinx.coroutines, kotlinx.serialization", "JetBrains", "Apache-2.0", "kotlinlang.org", "Backdrop-Apache-2.0.txt"),
        Lib("Ktor", "JetBrains", "Apache-2.0", "ktor.io", "Backdrop-Apache-2.0.txt"),
        Lib("OkHttp", "Square", "Apache-2.0", "square.github.io/okhttp", "Backdrop-Apache-2.0.txt"),
        Lib("Coil", "Coil Contributors", "Apache-2.0", "coil-kt.github.io/coil", "Backdrop-Apache-2.0.txt"),
        Lib("ZXing & ZXing Android Embedded", "ZXing authors, JourneyApps", "Apache-2.0", "github.com/zxing/zxing", "Backdrop-Apache-2.0.txt"),
        Lib("Lyrics: LRCLIB, KuGou, BetterLyrics, LyricsPlus (KPoe), BiniLyrics, Paxsenix, SimpMusic Lyrics", "Their respective providers", "Service terms", "lrclib.net · better-lyrics · youlyplus · simpmusic.org", "GPL-3.0.txt"),
        Lib("Real-ESRGAN (artwork enhancement inspiration)", "Xintao Wang", "BSD-3-Clause", "github.com/xinntao/Real-ESRGAN", "Backdrop-Apache-2.0.txt"),
    )
}
