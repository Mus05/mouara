package com.mouara.music.ui.settings

import com.mouara.music.ui.Build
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
import com.mouara.music.ui.LocalContext
import com.mouara.music.ui.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.backup.Backup
import com.mouara.music.backup.WifiShare
import com.mouara.music.core.CrashLog
import com.mouara.music.core.Lang
import com.mouara.music.core.Prefs
import com.mouara.music.core.Updater
import com.mouara.music.core.tr
import com.mouara.music.playback.PlayerConn
import com.mouara.music.data.Library
import com.mouara.music.lyrics.LyricsRepo
import com.mouara.music.playback.AudioFx
import com.mouara.music.sync.SpotifyImport
import com.mouara.music.sync.YtMusicSync
import com.mouara.music.core.AppDirs
import com.mouara.music.core.Desktop
import com.mouara.music.core.FileDialogs
import com.mouara.music.playback.AudioCache
import com.mouara.music.ui.components.Actions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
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
    val scope = rememberCoroutineScope()
    val name by Prefs.ytName.flow.collectAsState()
    val handle by Prefs.ytHandle.flow.collectAsState()
    val avatar by Prefs.ytAvatar.flow.collectAsState()
    val cookie by Prefs.ytCookie.flow.collectAsState()
    val last by Prefs.lastBackup.flow.collectAsState()
    val syncMsg by YtMusicSync.progress.collectAsState()
    fun restore() = scope.launch {
        val f = withContext(Dispatchers.IO) { FileDialogs.open(tr("Pilih fail sandaran Mouara", "Choose a Mouara backup file"), "json") } ?: return@launch
        Backup.readFrom(f).onSuccess { Overlay.toast(tr("Dipulihkan", "Restored")) }.onFailure { Overlay.toast(it.message ?: "Error") }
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
                        Overlay.toast(tr("Sandaran disimpan dalam Documents\\Mouara\\Backups", "Backup saved in Documents\\Mouara\\Backups"))
                        Desktop.reveal(f)
                    }
                }
                SRow(R.drawable.ic_rotate_ccw, tr("Pulihkan dari sandaran", "Restore from backup"), divider = false) { restore() }
            }
        }
        item(key = "pc") {
            SGroup {
                SRow(R.drawable.ic_qr_code, tr("Segerak dengan telefon", "Sync with your phone"), tr("Sambung dengan kod QR", "Connect with a QR code")) { Nav.push(Route.SyncPc) }
                SRow(R.drawable.ic_gamepad_2, tr("Kawal dari peranti lain", "Control from another device"), tr("Telefon kawal PC, atau PC kawal telefon", "The phone controls the PC, or the PC the phone"), divider = false) { Nav.push(Route.Remote) }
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
                SRow(R.drawable.ic_settings, tr("Umum", "General"), tr("Bahasa, penapis kandungan, tab mula", "Language, content filters, start tab")) { Nav.push(Route.SettingsPage("general")) }
                SRow(R.drawable.io_play, tr("Main balik", "Playback"), tr("Audio, equalizer, barisan, pemasa", "Audio, equalizer, queue, timer")) { Nav.push(Route.SettingsPage("playback")) }
                SRow(R.drawable.ic_palette, tr("Rupa", "Appearance"), tr("Tema, warna, ikon, pemain", "Theme, colours, icons, player")) { Nav.push(Route.SettingsPage("appearance")) }
                SRow(R.drawable.ic_gauge, tr("Prestasi", "Performance"), tr("Kesan, gerakan, ujian PC", "Effects, motion, PC test")) { Nav.push(Route.SettingsPage("performance")) }
                SRow(R.drawable.ic_message_square_text, tr("Lirik", "Lyrics"), tr("Sumber, rupa, terjemahan", "Sources, look, translation")) { Nav.push(Route.SettingsPage("lyrics")) }
                SRow(R.drawable.ic_app_window, tr("Tetingkap & pemain mini", "Window & mini player"), tr("Pemain mini, tray, kekunci media", "Mini player, tray, media keys"), divider = false) { Nav.push(Route.SettingsPage("desktop")) }
            }
        }
        item(key = "data") {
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
    PageCache.clear()
    Overlay.toast(tr("Telah log keluar", "Signed out"))
}

@Composable
fun SettingsPage(page: String) {
    when (page) {
        "general" -> GeneralSettings()
        "playback" -> PlaybackSettings()
        "appearance" -> AppearanceSettings()
        "performance" -> PerformanceSettings()
        "lyrics" -> LyricsSettings()
        "desktop" -> DesktopSettings()
        "data" -> DataSettings()
        "about" -> AboutSettings()
        "licenses" -> LicensesScreen()
        "account" -> AccountSettings()
        else -> SettingsScreen()
    }
}

@Composable
private fun GeneralSettings() {
    LargeTitleScreen(tr("Umum", "General"), actions = {}) {
        item {
            SGroup {
                SChoice(R.drawable.ic_languages, tr("Bahasa", "Language"), Prefs.language, listOf("en" to "English", "ms" to "Bahasa Melayu")) {
                    Lang.set(it); App.applyLocale(); PageCache.clear(); Nav.languageTick++
                }
                SChoice(R.drawable.ic_globe, tr("Rantau kandungan", "Content region"), Prefs.region, regions) { App.applyLocale(); PageCache.clear() }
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
                SToggle(R.drawable.ic_search, tr("Simpan sejarah carian", "Keep search history"), Prefs.keepSearches, divider = false)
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

@Composable
private fun PlaybackSettings() {
    LargeTitleScreen(tr("Main balik", "Playback"), actions = {}) {
        item {
            SLabel(tr("Audio", "Audio"))
            SGroup {
                SChoice(R.drawable.ic_wifi, tr("Kualiti audio", "Audio quality"), Prefs.quality, qualityOptions) { PlayerConn.reloadStream() }
                SChoice(R.drawable.ic_download, tr("Kualiti muat turun", "Download quality"), Prefs.qualityDownload, qualityOptions.filter { it.first != "saver" })
                SToggle(R.drawable.ic_audio_lines, tr("Seimbangkan kelantangan", "Normalise volume"), Prefs.normalize, tr("Lagu kuat diperlahankan sedikit", "Loud masters are turned down a little"))
                SRow(R.drawable.ic_sliders_horizontal, tr("Studio bunyi", "Sound studio"), tr("Equalizer, spatial, resonans, karaoke, 8D", "Equalizer, spatial, resonance, karaoke, 8D")) { Nav.push(Route.Equalizer) }
                SRow(R.drawable.ic_sparkles, tr("Gaya bunyi", "Sound style"), AudioFx.styleLabel(Prefs.soundStyle.value)) { Actions.soundStyle() }
                SIntSlider(R.drawable.ic_blend, tr("Peralihan licin", "Smooth transitions"), Prefs.fadeSecs, 0..10, labelOf = { if (it == 0) tr("Mati", "Off") else tr("Lagu pudar $it saat sebelum tamat, yang baharu naik perlahan", "Songs sink away over $it seconds and the next one rises") }, divider = false)
            }
            SLabel(tr("Barisan", "Queue"))
            SGroup {
                SToggle(R.drawable.ic_infinity, tr("Autoplay (radio tanpa henti)", "Autoplay (endless radio)"), Prefs.autoRadio)
                SToggle(R.drawable.ic_list_restart, tr("Ingat barisan", "Remember queue"), Prefs.persistQueue)
                SToggle(R.drawable.io_play, tr("Sambung main bila buka app", "Resume when the app opens"), Prefs.resumeOnStart, divider = false)
            }
            SLabel(tr("Pemasa", "Timer"))
            SGroup {
                SRow(R.drawable.ic_moon, tr("Pemasa tidur", "Sleep timer")) { Actions.sleepTimer() }
                SToggle(R.drawable.ic_waves_horizontal, tr("Pudar perlahan", "Fade out gently"), Prefs.sleepFade, divider = false)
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
                SChoice(R.drawable.ic_rectangle_horizontal, tr("Gaya pemain", "Player style"), Prefs.playerStyle, listOf("immersive" to tr("Imersif (artwork penuh)", "Immersive (full artwork)"), "card" to tr("Kad (klasik)", "Card (classic)")))
                SChoice(R.drawable.ic_blend, tr("Latar pemain", "Player background"), Prefs.playerBackground, listOf("flow" to tr("Aliran warna", "Colour flow"), "blur" to tr("Artwork kabur", "Blurred artwork"), "solid" to tr("Warna padu", "Solid colour")))
                SToggle(R.drawable.ic_badge_check, tr("Tunjuk lencana codec", "Show codec badge"), Prefs.showCodec)
                SToggle(R.drawable.ic_image, tr("Artwork HD", "HD artwork"), Prefs.hdArtwork, tr("Ambil resolusi asal dari pelayan", "Fetch the original resolution"), divider = false)
            }
            SLabel(tr("Ikon", "Icon"))
            SGroup {
                SChoice(R.drawable.ic_app_window, tr("Ikon app", "App icon"), Prefs.appIcon, com.mouara.music.core.IconSwitcher.icons.map { it.key to it.label }, divider = false) {
                    com.mouara.music.core.IconSwitcher.apply(it)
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
    var result by remember { mutableStateOf<String?>(null) }
    LargeTitleScreen(tr("Prestasi", "Performance"), actions = {}) {
        item {
            SLabel(tr("Kesan", "Effects"))
            SGroup {
                SChoice(R.drawable.ic_droplet, tr("Kaca cecair", "Liquid glass"), Prefs.glassLevel, listOf(
                    "auto" to tr("Automatik", "Automatic"),
                    "full" to tr("Penuh (kanta biasan)", "Full (refracting lens)"),
                    "blur" to tr("Kabur sahaja", "Blur only"),
                    "frosted" to tr("Beku (paling ringan)", "Frosted (lightest)"),
                ))
                SToggle(R.drawable.ic_waves_horizontal, tr("Latar beranimasi", "Animated backgrounds"), Prefs.animatedBackground, divider = false)
            }
            SLabel(tr("Gerakan", "Motion"))
            SGroup {
                SChoice(R.drawable.ic_move, tr("Animasi", "Animations"), Prefs.motion, listOf("full" to tr("Penuh", "Full"), "reduced" to tr("Dikurangkan", "Reduced")))
                SChoice(R.drawable.ic_droplet, tr("Animasi bila lagu ditekan", "Animation when a song is clicked"), Prefs.tapFx, com.mouara.music.ui.alive.TapFx.styles.map { it to com.mouara.music.ui.alive.TapFx.label(it) })
                SToggle(R.drawable.ic_sparkles, tr("Animasi pembukaan", "Opening animation"), Prefs.introAnim)
                SToggle(R.drawable.ic_volume_2, tr("Bunyi pembukaan", "Opening sound"), Prefs.introSound, divider = false)
            }
            SLabel(tr("Ujian PC", "PC test"))
            SGroup {
                SRow(R.drawable.ic_activity, tr("Uji PC ini", "Test this PC"), result ?: tr("Pilih kesan terbaik secara automatik", "Pick the best effects automatically"), divider = false) {
                    val r = PhoneTest.run()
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

/** Quick capability check: memory, cores and display refresh decide the effect level. */
object PhoneTest {
    data class Result(val score: Int, val glass: String, val animated: Boolean, val summary: String)

    fun run(): Result {
        val ramGb = runCatching {
            (java.lang.management.ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean).totalMemorySize / (1024.0 * 1024 * 1024)
        }.getOrDefault(8.0)
        val cores = Runtime.getRuntime().availableProcessors()
        val hz = runCatching {
            java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.displayMode.refreshRate.toFloat().takeIf { it > 0 }
        }.getOrNull() ?: 60f
        var score = 30
        score += when { ramGb >= 15 -> 30; ramGb >= 7.5 -> 24; ramGb >= 3.5 -> 12; else -> 4 }
        score += when { cores >= 8 -> 25; cores >= 4 -> 16; else -> 6 }
        score += if (hz >= 90f) 15 else 10
        val glass = when { score >= 70 -> "full"; score >= 50 -> "blur"; else -> "frosted" }
        val summary = tr("Skor $score/100 · %.0f GB RAM · $cores teras · %.0f Hz", "Score $score/100 · %.0f GB RAM · $cores cores · %.0f Hz").format(ramGb, hz)
        return Result(score, glass, score >= 50, summary)
    }
}

/** PC-only options: the floating mini player, the tray icon and keyboard media keys. */
@Composable
private fun DesktopSettings() {
    LargeTitleScreen(tr("Tetingkap & pemain mini", "Window & mini player"), actions = {}) {
        item {
            SLabel(tr("Pemain mini", "Mini player"))
            SGroup {
                SToggle(R.drawable.ic_app_window, tr("Tunjuk pemain mini", "Show the mini player"), Prefs.miniPlayer, tr("Pil kaca terapung dengan lirik dan kawalan", "A floating glass pill with lyrics and controls"))
                SToggle(R.drawable.ic_layers, tr("Sentiasa di atas tetingkap lain", "Always on top of other windows"), Prefs.miniOnTop, divider = false)
            }
            SLabel(tr("Tetingkap", "Window"))
            SGroup {
                SToggle(R.drawable.ic_x, tr("Tutup ke tray", "Close to tray"), Prefs.closeToTray, tr("Muzik terus main bila tetingkap ditutup", "Music keeps playing when the window is closed"))
                SToggle(R.drawable.ic_keyboard_music, tr("Kekunci media papan kekunci", "Keyboard media keys"), Prefs.mediaKeys, tr("Main/jeda, seterusnya dan sebelumnya dari mana-mana app", "Play/pause, next and previous from any app"), divider = false)
            }
            SLabel(tr("Pintasan", "Shortcuts"))
            SGroup {
                SRow(null, tr("Main / jeda", "Play / pause"), "Space", chevron = false)
                SRow(null, tr("Lagu seterusnya / sebelumnya", "Next / previous song"), "Ctrl + →  /  Ctrl + ←", chevron = false)
                SRow(null, tr("Kelantangan", "Volume"), "Ctrl + ↑  /  Ctrl + ↓", chevron = false)
                SRow(null, tr("Cari", "Search"), "Ctrl + F", chevron = false)
                SRow(null, tr("Kembali", "Back"), "Esc", chevron = false, divider = false)
            }
        }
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
    val scope = rememberCoroutineScope()
    val lib by Library.data.collectAsState()
    var cacheMb by remember { mutableStateOf(AudioCache.sizeBytes() / (1024 * 1024)) }
    fun export() = scope.launch {
        val f = withContext(Dispatchers.IO) { FileDialogs.save(tr("Eksport sandaran", "Export backup"), Backup.fileName()) } ?: return@launch
        Backup.writeTo(f).onSuccess { Overlay.toast(tr("Dieksport", "Exported")) }.onFailure { Overlay.toast(it.message ?: "Error") }
    }
    fun import() = scope.launch {
        val f = withContext(Dispatchers.IO) { FileDialogs.open(tr("Pilih fail sandaran Mouara", "Choose a Mouara backup file"), "json") } ?: return@launch
        Backup.readFrom(f).onSuccess { Overlay.toast(tr("Diimport", "Imported")) }.onFailure { Overlay.toast(it.message ?: "Error") }
    }
    LargeTitleScreen(tr("Data", "Data"), actions = {}) {
        item {
            SLabel(tr("Storan", "Storage"))
            SGroup {
                SRow(R.drawable.ic_download, tr("Muat turun", "Downloads"), "${lib.downloads.size} " + tr("lagu", "songs")) { Nav.push(Route.LibraryList("downloads")) }
                SRow(R.drawable.ic_database, tr("Cache lagu", "Song cache"), "$cacheMb MB") {
                    Overlay.confirm(tr("Kosongkan cache?", "Clear cache?"), tr("Lagu yang dimuat turun turut dibuang.", "Downloaded songs are removed too."), tr("Kosongkan", "Clear")) {
                        AudioCache.clear(); lib.downloads.forEach { Library.markDownloaded(it, false) }; cacheMb = 0
                    }
                }
                SRow(R.drawable.ic_image, tr("Cache imej", "Image cache"), divider = false) {
                    AppDirs.cache.resolve("images").deleteRecursively(); Overlay.toast(tr("Dikosongkan", "Cleared"))
                }
            }
            SLabel(tr("Sandaran", "Backup"))
            SGroup {
                SRow(R.drawable.ic_file_up, tr("Eksport ke fail", "Export to file")) { export() }
                SRow(R.drawable.ic_file_down, tr("Import dari fail", "Import from file")) { import() }
                SRow(R.drawable.ic_qr_code, tr("Pindah ke telefon guna kod QR", "Transfer to your phone with a QR code"), divider = false) { Nav.push(Route.SyncPc) }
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
                com.mouara.music.ui.components.AppIconArt(size = 96.dp)
                Spacer(Modifier.height(12.dp))
                Text("Mouara", style = M.t.title1, color = c.text)
                Text(tr("Versi ", "Version ") + AppDirs.VERSION + " · Windows", style = M.t.subhead, color = c.text2)
                Spacer(Modifier.height(6.dp))
                Text(tr("Pemain muzik selesa dengan kaca cecair, dikuasakan YouTube Music.", "A cozy liquid-glass music player powered by YouTube Music."), style = M.t.subhead, color = c.text2,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            SGroup {
                val update by Updater.state.collectAsState()
                SRow(R.drawable.ic_refresh_cw, tr("Semak kemas kini", "Check for updates"), UpdateText.row(update)) { onUpdateRow(update) }
                SToggle(R.drawable.ic_bell, tr("Beritahu versi baharu", "Tell me about new versions"), Prefs.updateAuto, tr("Semak laman Mouara sekali sehari", "Checks Mouara's website once a day"))
                SRow(R.drawable.ic_scroll_text, tr("Lesen sumber terbuka", "Open-source licences")) { Nav.push(Route.SettingsPage("licenses")) }
                SRow(R.drawable.ic_octagon_exclamation_point, tr("Buka log ranap", "Open crash log"), if (CrashLog.read().isBlank()) tr("Tiada", "None") else null, divider = false) {
                    val log = CrashLog.read()
                    if (log.isBlank()) Overlay.toast(tr("Tiada ranap direkod", "No crashes recorded")) else Desktop.openFile(CrashLog.file)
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
                            val text = remember(l.file) { runCatching { Licenses::class.java.classLoader.getResourceAsStream("licenses/" + l.file)!!.bufferedReader().readText() }.getOrDefault(l.license) }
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
        Lib("Compose Multiplatform, Skiko", "JetBrains, Google", "Apache-2.0", "jetbrains.com/compose-multiplatform", "Backdrop-Apache-2.0.txt"),
        Lib("Concentus (pure-Java Opus decoder)", "Logan Stromberg, Jared Dobson", "BSD-3-Clause", "github.com/lostromb/concentus", "Concentus-BSD-3.txt"),
        Lib("Kotlin, kotlinx.coroutines, kotlinx.serialization", "JetBrains", "Apache-2.0", "kotlinlang.org", "Backdrop-Apache-2.0.txt"),
        Lib("Ktor", "JetBrains", "Apache-2.0", "ktor.io", "Backdrop-Apache-2.0.txt"),
        Lib("OkHttp", "Square", "Apache-2.0", "square.github.io/okhttp", "Backdrop-Apache-2.0.txt"),
        Lib("Coil", "Coil Contributors", "Apache-2.0", "coil-kt.github.io/coil", "Backdrop-Apache-2.0.txt"),
        Lib("ZXing", "ZXing authors", "Apache-2.0", "github.com/zxing/zxing", "Backdrop-Apache-2.0.txt"),
        Lib("Lyrics: LRCLIB, KuGou, BetterLyrics, LyricsPlus (KPoe), BiniLyrics, Paxsenix, SimpMusic Lyrics", "Their respective providers", "Service terms", "lrclib.net · better-lyrics · youlyplus · simpmusic.org", "GPL-3.0.txt"),
        Lib("Real-ESRGAN (artwork enhancement inspiration)", "Xintao Wang", "BSD-3-Clause", "github.com/xinntao/Real-ESRGAN", "Backdrop-Apache-2.0.txt"),
    )
}
