package com.mouara.music.ui.library

import com.mouara.music.ui.glass.pane
import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.account.Choices
import com.mouara.music.core.Changes
import com.mouara.music.core.Commands
import com.mouara.music.core.Haptic
import com.mouara.music.core.Lang
import com.mouara.music.core.Net
import com.mouara.music.core.Opt
import com.mouara.music.core.Prefs
import com.mouara.music.core.Profile
import com.mouara.music.core.Profiles
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.PlayerConn
import com.mouara.music.share.Codes
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.ItemArt
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SLabel
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------- profiles

private fun iconOf(k: String) = when (k) { "car" -> R.drawable.ic_car; "night" -> R.drawable.ic_moon; "work" -> R.drawable.ic_briefcase; else -> R.drawable.ic_house }

@Composable
fun ProfilesScreen() {
    Profiles.flow.collectAsState().value; val all = Profiles.all; val on = Profiles.active.now(); val c = M.c
    LargeTitleScreen(tr("Profil tetapan", "Settings profiles"), actions = {}) {
        item(key = "p") { Column {
            Text(tr("Satu profil ingat bunyi, rupa dan cara main. Apa yang kau ubah semasa ia hidup disimpan dalam profil itu.", "A profile remembers sound, look and playback. What you change while it is on stays in it."), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            SGroup {
                SRow(R.drawable.ic_smartphone, tr("Biasa", "Ordinary"), tr("Tetapan tanpa profil", "Settings without a profile"), chevron = false, trailing = if (on.isEmpty()) ({ Tick() }) else null) { Profiles.leave(); Haptic.tap() }
                all.forEachIndexed { i, p -> SRow(iconOf(p.icon), p.name, listOfNotNull(if (p.timed) "%02d:00 – %02d:00".format(p.from, p.to) else null, if (p.devices.isEmpty()) null else tr("${p.devices.size} peranti", "${p.devices.size} devices")).joinToString(" · ").ifEmpty { tr("Dihidupkan dengan tangan", "Switched on by hand") }, chevron = false, divider = i < all.lastIndex, trailing = { Row { if (p.name == on) Tick(); Icon(painterResource(R.drawable.ic_ellipsis), tr("Pilihan", "Options"), tint = c.text2, modifier = Modifier.size(36.dp).pressable({ profileMenu(p) }).padding(8.dp)) } }) { Profiles.use(p.name); Haptic.tap(); Overlay.toast(tr("Profil: ${p.name}", "Profile: ${p.name}"), iconOf(p.icon)) } }
            }
            Row(Modifier.padding(16.dp)) { AccentButton(tr("Simpan tetapan sekarang sebagai…", "Keep the present settings as…"), R.drawable.ic_plus, { newProfile() }, Modifier.weight(1f), filled = false) }
        } }
    }
}
@Composable private fun Tick() = Icon(painterResource(R.drawable.ic_check), tr("Hidup", "On"), tint = M.c.accent, modifier = Modifier.size(36.dp).padding(8.dp))

private fun newProfile() = Overlay.sheet { dismiss ->
    SheetTitle(tr("Profil baharu", "New profile"))
    listOf(Triple(tr("Rumah", "Home"), "home", 0 to 0), Triple(tr("Kereta", "Car"), "car", 0 to 0), Triple(tr("Malam", "Night"), "night", 22 to 6)).filter { x -> Profiles.all.none { it.name == x.first } }.forEach { (n, icon, h) -> MenuItem(n, iconOf(icon), value = if (h.first != h.second) "22:00 – 06:00" else null) { dismiss(); Profiles.save(Profile(n, icon, Profiles.take(), h.first, h.second)); Haptic.tap() } }
    MenuItem(tr("Nama lain…", "Another name…"), R.drawable.ic_pencil) { dismiss(); Overlay.prompt(tr("Nama profil", "Name of the profile"), "") { Profiles.save(Profile(it.take(24), "work", Profiles.take())) } }
    Spacer(Modifier.height(6.dp))
}

private fun profileMenu(p: Profile) = Overlay.sheet { dismiss ->
    SheetTitle(p.name)
    MenuItem(tr("Hidup ikut masa", "Switch on by time"), R.drawable.ic_clock, value = if (p.timed) "%02d – %02d".format(p.from, p.to) else tr("Mati", "Off")) { dismiss(); val hours = (0..23).map { it to "%02d:00".format(it) }
        Overlay.choose(tr("Dari", "From"), listOf(-1 to tr("Tanpa masa", "Not by time")) + hours, if (p.timed) p.from else -1) { a -> if (a < 0) Profiles.save(p.copy(from = 0, to = 0)) else Overlay.choose(tr("Hingga", "Until"), hours, p.to) { b -> Profiles.save(p.copy(from = a, to = b)) } } }
    val here = Profiles.deviceNow.collectAsState().value
    if (here != null && here != "speaker") { val inside = here in p.devices; MenuItem(if (inside) tr("Lupakan peranti ini", "Forget this device") else tr("Hidup dengan peranti yang disambung", "Switch on with the connected device"), R.drawable.ic_headphones, value = here.substringAfter(':').take(16)) { dismiss(); Profiles.save(p.copy(devices = if (inside) p.devices - here else p.devices + here)) } }
    else if (p.devices.isNotEmpty()) MenuItem(tr("Lupakan semua peranti", "Forget all devices"), R.drawable.ic_headphones) { dismiss(); Profiles.save(p.copy(devices = emptyList())) }
    else Text(tr("Sambung fon kepala atau kereta dahulu untuk memilihnya di sini.", "Connect headphones or the car first to choose them here."), style = M.t.footnote, color = M.c.text3, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
    MenuItem(tr("Padam profil", "Delete the profile"), R.drawable.ic_trash, danger = true) { dismiss(); Profiles.drop(p.name) }
    Spacer(Modifier.height(6.dp))
}

// ---------------------------------------------------------------- the look as a code, and what was changed

private val lookPrefs by lazy { Choices.Own.Look.keys + Choices.Own.Effects.keys + listOf(Prefs.visualizer, Prefs.glassLevel, Prefs.navLabels, Prefs.cornerScale) }
private val type = kotlinx.serialization.builtins.MapSerializer(kotlinx.serialization.serializer<String>(), kotlinx.serialization.serializer<String>())
fun shareLook() = codeSheet(tr("Rupa Mouara aku", "My Mouara look"), listOf(Codes.look(Net.json.encodeToString(type, lookPrefs.distinct().filter { it.raw() != it.def.toString() }.associate { it.key to it.raw() }))), tr("Imbas dalam Mouara: Tetapan, Rupa, Imbas rupa", "Scan it in Mouara: Settings, Appearance, Scan a look"))

fun scannedLook(json: String) {
    val m = runCatching { Net.json.decodeFromString(type, json) }.getOrNull()?.filterValues { it.length < 60 }
    if (m == null) { Overlay.toast(tr("Kod ini rosak", "That code is damaged")); return }
    Overlay.confirm(tr("Guna rupa ini?", "Use this look?"), tr("Tema, warna dan kesan kau akan diganti. Boleh dibatalkan.", "Your theme, colours and effects are replaced. It can be undone."), tr("Guna", "Use")) {
        val all = lookPrefs.distinct(); val was = all.associate { it.key to it.raw() }
        all.forEach { p -> val v = m[p.key]; if (v == null) p.reset() else p.setRaw(v) }
        Overlay.toast(tr("Rupa ditukar", "Look changed"), R.drawable.ic_palette, tr("Batal", "Undo")) { all.forEach { p -> p.setRaw(was.getValue(p.key)) } }
    }
}

@Composable
fun ChangesScreen() {
    val l by Changes.list.collectAsState(); val c = M.c
    LargeTitleScreen(tr("Baru ditukar", "Recently changed"), actions = {}) {
        if (l.isEmpty()) item { EmptyState(R.drawable.ic_rotate_ccw, tr("Belum ada perubahan", "No changes yet"), tr("Tetapan yang kau tukar sejak app dibuka muncul di sini.", "What you change in the settings since the app was opened appears here.")) }
        else item(key = "l") { SGroup { l.forEachIndexed { i, x -> SRow(null, Changes.names[x.key] ?: x.key, Changes.say(x.key, x.old) + " → " + Changes.say(x.key, x.new), chevron = false, divider = i < l.lastIndex, trailing = { Text(tr("Batal", "Undo"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.accent, modifier = Modifier.pressable({ Haptic.tap(); Changes.undo(x) })) }) } } }
        item(key = "n") { Text(tr("Untuk perubahan yang lebih lama: Data, Guna tetapan hari sebelumnya.", "For older changes: Data, Use the settings of an earlier day."), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 10.dp)) }
    }
}

// ---------------------------------------------------------------- for small hands

/** Only large covers of the playlists that were chosen; everything else is out of reach until a grown-up opens it again. */
object Kids {
    val on: Boolean get() = Opt.kidsOn.value
    fun lists() = Library.data.value.playlists.filter { it.id in Opt.kidsLists.value.split(',') }
    fun start() { Opt.kidsOn.value = true; Nav.playerOpen = false; while (Overlay.dismissTop()) Unit }
    /** The phone's own lock where there is one; a sum for whoever has none. */
    fun leave(ctx: Context) {
        val sum = { val a = (12..29).random(); val b = (3..9).random(); Overlay.prompt("$a × $b = ?", tr("Untuk orang dewasa", "For grown-ups"), confirm = "OK") { if (it.trim() == "${a * b}") Opt.kidsOn.value = false else Overlay.toast(tr("Bukan itu", "Not quite")) } }
        val a = ctx as? android.app.Activity; val k = ctx.getSystemService(KeyguardManager::class.java)
        if (a != null && k?.isDeviceSecure == true && Build.VERSION.SDK_INT >= 30) runCatching {
            android.hardware.biometrics.BiometricPrompt.Builder(a).setTitle(tr("Keluar dari mod kanak-kanak", "Leave kids mode")).setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
                .authenticate(android.os.CancellationSignal(), a.mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() { override fun onAuthenticationSucceeded(r: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) { Opt.kidsOn.value = false } })
        }.onFailure { sum() } else sum()
    }
}

@Composable
fun KidsHost() {
    if (!Opt.kidsOn.now()) return
    BackHandler { }
    val lib by Library.data.collectAsState(); val l = remember(lib.playlists) { Kids.lists() }; val ctx = LocalContext.current; val song by NowPlaying.song.collectAsState(); val playing by NowPlaying.playing.collectAsState(); val c = M.c
    Box(Modifier.fillMaxSize().background(c.bg).clickable(remember { MutableInteractionSource() }, null) {}) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) { Text(tr("Nak dengar apa?", "What shall we hear?"), style = M.t.title1, color = c.text, modifier = Modifier.weight(1f)); Icon(painterResource(R.drawable.ic_lock), tr("Keluar", "Leave"), tint = c.text3, modifier = Modifier.size(48.dp).pressable({ Kids.leave(ctx) }).padding(12.dp)) }
            LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.weight(1f), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(l, key = { it.id }) { p -> Column(Modifier.pressable({ Haptic.tap(); val s = p.songs.filterNot { it.explicit }; if (s.isNotEmpty()) PlayerConn.play(s, 0, from = p.name, radio = false) })) { ItemArt(p.asPlaylist(), Modifier.fillMaxWidth().aspectRatio(1f), RoundedRectangle(26.dp), 400); Text(p.name, style = M.t.title3, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp)) } }
            }
            if (song != null) Row(Modifier.padding(16.dp).fillMaxWidth().pane(RoundedRectangle(32.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                com.mouara.music.ui.components.Artwork(song?.thumbnail, Modifier.size(64.dp), RoundedRectangle(18.dp), hdSize = 226); Text(song?.title.orEmpty(), style = M.t.title3, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 14.dp))
                listOf((if (playing) R.drawable.io_pause else R.drawable.io_play) to { PlayerConn.toggle() }, R.drawable.io_play_forward to { PlayerConn.next() }).forEach { (icon, go) -> Box(Modifier.padding(start = 8.dp).size(68.dp).clip(CircleShape).background(c.accent).pressable({ Haptic.tap(); go() }), contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, tint = c.onAccent, modifier = Modifier.size(30.dp)) } }
            }
        }
    }
}

fun kidsSheet() = Overlay.sheet { dismiss ->
    val lib by Library.data.collectAsState(); val on = Opt.kidsLists.now().split(',').filter { it.isNotBlank() }
    SheetTitle(tr("Mod kanak-kanak", "Kids mode"), tr("Pilih playlist yang boleh dimainkan. Untuk keluar, kunci telefon kau diperlukan.", "Choose what may be played. Leaving needs your phone's lock."))
    lib.playlists.filter { it.songs.isNotEmpty() }.forEach { p -> val yes = p.id in on; MenuItem(p.name, if (yes) R.drawable.ic_check else null, value = "${p.songs.size}", tint = M.c.accent) { Haptic.tick(); Opt.flip(Opt.kidsLists, p.id, !yes) } }
    if (lib.playlists.none { it.songs.isNotEmpty() }) EmptyState(R.drawable.ic_list_music, tr("Buat playlist dahulu", "Make a playlist first"))
    Row(Modifier.padding(20.dp)) { AccentButton(tr("Mula", "Start"), R.drawable.ic_lock, { if (Kids.lists().isEmpty()) Overlay.toast(tr("Pilih sekurang-kurangnya satu playlist", "Choose at least one playlist")) else { dismiss(); Kids.start() } }, Modifier.weight(1f)) }
}

// ---------------------------------------------------------------- said aloud

/** Does what was said. False: it is no command, only something to search for. */
fun obey(said: String): Boolean {
    val o = Commands.read(said) ?: return false; val s = PlaybackService.instance; val am = App.ctx.getSystemService(AudioManager::class.java)
    fun done(t: String, icon: Int) = Overlay.toast(t, icon)
    when (o.what) {
        "pause" -> { if (NowPlaying.playing.value) PlayerConn.toggle(); done(tr("Dijeda", "Paused"), R.drawable.ic_circle_pause) }; "play" -> if (!NowPlaying.playing.value) PlayerConn.toggle(); "next" -> PlayerConn.next(); "previous" -> PlayerConn.prev()
        "like" -> NowPlaying.song.value?.let { if (!Library.isLiked(it.id)) s?.toggleLike(); done(tr("Disukai: ${it.title}", "Liked: ${it.title}"), R.drawable.ic_heart) }
        "sleep" -> { s?.setSleepTimer(o.number); done(tr("Pemasa: ${o.number} minit", "Timer: ${o.number} minutes"), R.drawable.ic_moon) }
        "drive" -> com.mouara.music.drive.Drive.start(); "karaoke" -> com.mouara.music.ui.player.Karaoke.start()
        "louder" -> am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); "quieter" -> am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
        "shuffle" -> Library.data.value.liked.let { if (it.isNotEmpty()) PlayerConn.play(it, 0, shuffle = true, from = tr("Lagu disukai", "Liked songs")) else done(tr("Belum ada lagu disukai", "No liked songs yet"), R.drawable.ic_heart) }
        "what" -> NowPlaying.song.value?.let { done("${it.title} · ${it.artistText}", R.drawable.io_musical_note) }
        "list" -> { val p = Library.data.value.playlists.let { l -> l.firstOrNull { it.name.equals(o.text, true) } ?: l.firstOrNull { it.name.contains(o.text, true) } }; if (p == null) done(tr("Tiada playlist \"${o.text}\"", "No playlist \"${o.text}\""), R.drawable.ic_list_music) else com.mouara.music.widget.MoreWidgets.playList(App.ctx, p.id) }
        "search" -> { com.mouara.music.ui.screens.SearchState.source = 0; com.mouara.music.ui.screens.SearchState.submit(o.text); if (Nav.tab != Tab.Search) Nav.select(Tab.Search) }
        "song" -> App.scope.launch { val x = runCatching { YouTube.search(o.text, SearchFilter.Songs).items.filterIsInstance<Song>().firstOrNull() }.getOrNull(); if (x == null) done(tr("Tak jumpa \"${o.text}\"", "Couldn't find \"${o.text}\""), R.drawable.ic_search) else PlayerConn.playRadio(x) }
        else -> return false
    }
    return true
}

@Composable
fun VoiceScreen() {
    val c = M.c; var said by remember { mutableStateOf("") }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()?.let { said = it; if (it.isNotEmpty() && !obey(it)) { com.mouara.music.ui.screens.SearchState.submit(it); Nav.select(Tab.Search) } } }
    LargeTitleScreen(tr("Arahan suara", "Voice commands"), actions = {}) {
        item(key = "v") { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(24.dp).size(120.dp).clip(CircleShape).background(c.accent).pressable({ Haptic.tap(); runCatching { ask.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (Lang.ms) "ms-MY" else java.util.Locale.getDefault().toLanguageTag())) }.onFailure { Overlay.toast(tr("Telefon ini tiada input suara", "This phone has no voice input"), R.drawable.ic_mic_off) } }), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_mic), tr("Cakap", "Speak"), tint = c.onAccent, modifier = Modifier.size(52.dp)) }
            Text(if (said.isEmpty()) tr("Ketik dan cakap", "Tap and speak") else "\u201C$said\u201D", style = M.t.headline, color = c.text)
        } }
        item(key = "e") { SLabel(tr("Contoh", "For example")); SGroup { val l = if (Lang.ms) listOf("Main Bukan Cinta Biasa", "Main playlist Malam Minggu", "Seterusnya", "Suka lagu ini", "Tidur 30 minit", "Mod memandu", "Rawak lagu disukai", "Cari M. Nasir") else listOf("Play Bohemian Rhapsody", "Play playlist Friday", "Next", "Like this song", "Sleep 30 minutes", "Driving mode", "Shuffle my likes", "Search for Adele"); l.forEachIndexed { i, x -> SRow(R.drawable.ic_message_square_quote, x, chevron = false, divider = i < l.lastIndex) } }
            Text(tr("Butang mikrofon dalam Cari dan mod memandu pun faham arahan ini.", "The microphone in Search understands these too."), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp)) }
    }
}

// ---------------------------------------------------------------- is everything all right?

private class Sign(val name: String, val good: Boolean?, val say: String, val fix: (() -> Unit)? = null)

@Composable
fun CheckupScreen() {
    val ctx = LocalContext.current; var turn by remember { mutableIntStateOf(0) }; var net by remember { mutableStateOf<List<Sign>?>(null) }
    LaunchedEffect(turn) { net = null; net = withContext(Dispatchers.IO) {
        suspend fun ask(n: String, f: suspend () -> Boolean): Sign { val t = System.currentTimeMillis(); val ok = runCatching { f() }.getOrDefault(false); return Sign(n, ok, if (ok) "${System.currentTimeMillis() - t} ms" else tr("Tiada jawapan", "No answer")) }
        listOf(ask("YouTube Music") { YouTube.suggestions("a").queries.isNotEmpty() }, ask(tr("Lirik (LRCLIB)", "Lyrics (LRCLIB)")) { Net.get("https://lrclib.net/api/search?q=a") != null }, ask(tr("Laman Mouara", "Mouara's website")) { Net.get("https://mouara.pages.dev/version.json")?.contains("android") == true })
    } }
    val local = remember(turn) { phoneSigns(ctx) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { turn++ }
    LargeTitleScreen(tr("Semakan app", "App check"), actions = {}) {
        item(key = "net") { SLabel(tr("Sambungan", "Connection")); SGroup { val l = net; if (l == null) SRow(R.drawable.ic_wifi, tr("Memeriksa…", "Checking…"), chevron = false, divider = false) else l.forEachIndexed { i, x -> SignRow(x, i < l.lastIndex) } } }
        item(key = "phone") { SLabel(tr("Telefon", "Phone")); SGroup { local.forEachIndexed { i, x -> SignRow(x, i < local.lastIndex) } } }
        item(key = "again") { Row(Modifier.padding(16.dp)) { AccentButton(tr("Periksa semula", "Check again"), R.drawable.ic_refresh_cw, { turn++ }, Modifier.weight(1f), filled = false) } }
    }
}
@Composable private fun SignRow(x: Sign, line: Boolean) = SRow(when (x.good) { true -> R.drawable.ic_check; false -> R.drawable.ic_octagon_exclamation_point; null -> R.drawable.ic_info }, x.name, x.say, chevron = x.fix != null, danger = x.good == false, divider = line, onClick = x.fix)

private fun phoneSigns(ctx: Context): List<Sign> {
    fun may(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    val app = Uri.parse("package:${ctx.packageName}")
    fun go(a: String, u: Uri? = null) = { runCatching { ctx.startActivity(Intent(a).apply { if (u != null) data = u }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; Unit }
    val ok = tr("Dibenarkan", "Allowed")
    val free = runCatching { ctx.filesDir.usableSpace / (1024 * 1024) }.getOrDefault(0L); val power = ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true; val over = Settings.canDrawOverlays(ctx); val alarm = com.mouara.music.playback.Alarms.allowed(ctx)
    return listOfNotNull(
        Sign(tr("Ruang kosong", "Free space"), free > 500, if (free > 2048) "${free / 1024} GB" else "$free MB", if (free > 500) null else ({ Nav.push(Route.SettingsPage("data")) })),
        if (Build.VERSION.SDK_INT >= 33) may(Manifest.permission.POST_NOTIFICATIONS).let { Sign(tr("Notifikasi", "Notifications"), it, if (it) ok else tr("Disekat: kawalan muzik dan mesej tak muncul", "Blocked: no music controls or messages"), if (it) null else go(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)) } else null,
        Sign(tr("Had bateri", "Battery limits"), if (power) true else null, if (power) tr("Tiada had", "No limits") else tr("Telefon mungkin menghentikan muzik di latar belakang", "The phone may stop music in the background"), if (power) null else ({ Nav.push(Route.SettingsPage("background")) })),
        Sign(tr("Papar atas app lain", "Display over other apps"), if (over) true else null, if (over) ok else tr("Hanya perlu untuk Dynamic Island dan bar memandu", "Only needed for the Dynamic Island and the driving bar"), if (over) null else go(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, app)),
        Sign(tr("Penggera tepat", "Exact alarms"), alarm, if (alarm) ok else tr("Penggera mungkin lewat", "Alarms may be late"), if (alarm || Build.VERSION.SDK_INT < 31) null else go(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app)),
        Sign(tr("Akaun YouTube Music", "YouTube Music account"), if (Prefs.ytCookie.value.isBlank()) null else !YouTube.accountBroken, if (Prefs.ytCookie.value.isBlank()) tr("Tidak log masuk", "Not signed in") else if (YouTube.accountBroken) tr("Log masuk tamat. Log masuk semula.", "The sign-in has expired. Sign in again.") else Prefs.ytName.value.ifBlank { tr("Log masuk", "Signed in") }, if (YouTube.accountBroken) ({ Nav.push(Route.Login) }) else null),
        Sign(tr("Versi", "Version"), true, com.mouara.music.BuildConfig.VERSION_NAME),
    )
}

// ---------------------------------------------------------------- what came with this version

private class New(val icon: Int, val name: String, val say: String, val go: () -> Unit)
private fun news(): List<Pair<String, List<New>>> = listOf(
    tr("Pustaka", "Library") to listOf(New(R.drawable.ic_wand_sparkles, tr("Playlist pintar", "Smart playlists"), tr("Isi sendiri ikut peraturan kau", "Fill themselves by your rules")) { Nav.push(Route.SmartList(null)) }, New(R.drawable.ic_tag, tr("Tag, nota dan bintang", "Tags, notes and stars"), tr("Dalam menu ⋯ setiap lagu", "In the ⋯ menu of every song")) { Nav.push(Route.Tags) }, New(R.drawable.ic_file_down, tr("Import playlist", "Import playlists"), tr("Kod QR, M3U, CSV atau teks", "QR code, M3U, CSV or text")) { importSheet() }, New(R.drawable.ic_disc_album, tr("Keluaran baharu", "New releases"), tr("Daripada artis yang kau ikut", "From the artists you follow")) { Nav.push(Route.Releases) }),
    tr("Lirik", "Lyrics") to listOf(New(R.drawable.ic_mic_vocal, tr("Karaoke skrin penuh", "Full-screen karaoke"), tr("Penyanyi diperlahankan sendiri", "The singer is turned down by itself")) { com.mouara.music.ui.player.Karaoke.start() }, New(R.drawable.ic_search, tr("Cari melalui lirik", "Find by lyrics"), tr("Ingat sebaris pun cukup", "One line is enough")) { Nav.push(Route.FindByLyrics) }, New(R.drawable.ic_image, tr("Kad lirik", "Lyrics cards"), tr("Tahan mana-mana baris lirik", "Hold any line of the lyrics")) { Nav.playerOpen = true; Nav.lyricsOpen = true }),
    tr("Bunyi", "Sound") to listOf(New(R.drawable.ic_activity, tr("Equalizer parametrik", "Parametric equalizer"), tr("Lima titik, dan import AutoEq", "Five points, and AutoEq import")) { Nav.push(Route.EqPoints) }, New(R.drawable.ic_cloud_rain, tr("Hujan, ombak dan kipas", "Rain, waves and a fan"), tr("Di bawah lagu atau sendirian", "Under the music or alone")) { Nav.push(Route.Ambience) }, New(R.drawable.ic_mic, tr("Laras ikut pendengaran", "Tune to your hearing"), tr("Ujian ringkas dengan fon kepala", "A short check with headphones")) { Nav.push(Route.Hearing) }),
    tr("Penemuan", "Discovery") to listOf(New(R.drawable.ic_radio, tr("Radio sendiri", "Your own radio"), tr("Pilih lagu, dekad dan panjangnya", "Choose songs, decade and length")) { Nav.push(Route.RadioMaker()) }, New(R.drawable.ic_trending_up, tr("Carta 68 negara", "Charts of 68 countries"), tr("Dan seluruh dunia", "And the whole world")) { Nav.push(Route.Charts) }, New(R.drawable.ic_layout_grid, tr("Susun Utama", "Arrange Home"), tr("Bahagian mana dahulu", "Which part comes first")) { Nav.push(Route.HomeOrder) }),
    tr("Telefon dan kereta", "Phone and car") to listOf(New(R.drawable.ic_square, tr("Lima widget baharu", "Five new widgets"), tr("Dan jubin pantas, penyelamat skrin, Tasker", "And tiles, a screen saver, Tasker")) { Nav.push(Route.SettingsPage("widgets")) }, New(R.drawable.ic_car, "Android Auto", tr("Pustaka kau di skrin kereta", "Your library on the car's screen")) { Nav.push(Route.SettingsPage("widgets")) }, New(R.drawable.ic_timer, tr("Jam flip dan pemasa fokus", "Flip clock and focus timer"), tr("Leret dalam mod meja", "Swipe in desk mode")) { com.mouara.music.ui.desk.Desk.open = true }),
    tr("Kemudahan", "Comfort") to listOf(New(R.drawable.ic_users, tr("Mod kanak-kanak", "Kids mode"), tr("Hanya playlist yang kau pilih", "Only the playlists you choose")) { kidsSheet() }, New(R.drawable.ic_mic, tr("Arahan suara", "Voice commands"), tr("\"Tidur 30 minit\", \"seterusnya\"", "\"Sleep 30 minutes\", \"next\"")) { Nav.push(Route.Voice) }, New(R.drawable.ic_sliders_horizontal, tr("Profil tetapan", "Settings profiles"), tr("Rumah, Kereta, Malam", "Home, car, night")) { Nav.push(Route.Profiles) }, New(R.drawable.ic_chart_column, tr("Statistik lebih dalam", "Deeper statistics"), tr("Peta waktu, banding tempoh, CSV", "A map of hours, comparisons, CSV")) { Nav.push(Route.Stats) }),
)

@Composable
fun GuideScreen() {
    val all = remember { news() }
    LargeTitleScreen(tr("Baharu dalam 4.2", "New in 4.2"), actions = {}) {
        all.forEach { (t, l) -> item(key = t) { Column { SLabel(t); SGroup { l.forEachIndexed { i, x -> SRow(x.icon, x.name, x.say, divider = i < l.lastIndex) { x.go() } } } } } }
    }
}
