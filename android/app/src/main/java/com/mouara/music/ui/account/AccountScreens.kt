package com.mouara.music.ui.account

import com.mouara.music.ui.glass.pane
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.account.Account
import com.mouara.music.account.Choices
import com.mouara.music.core.now
import com.mouara.music.account.GoogleSheet
import com.mouara.music.account.Keeper
import com.mouara.music.account.Pack
import com.mouara.music.account.Saver
import com.mouara.music.core.Haptic
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.geng.CloudError
import com.mouara.music.geng.Geng
import com.mouara.music.geng.GengPrefs
import com.mouara.music.geng.Person
import com.mouara.music.geng.Pictures
import com.mouara.music.playback.Downloads
import com.mouara.music.ui.alive.Spinner
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.geng.Avatar
import com.mouara.music.ui.geng.ToneRow
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.settings.SDivider
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SLabel
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.settings.SToggle
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Something with the account that takes a moment. [busy] keeps a second tap from doing it twice. */
private fun trying(busy: MutableState<Boolean>, block: suspend () -> Unit) {
    if (busy.value) return
    busy.value = true
    App.scope.launch {
        try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Overlay.toast(Geng.explain(e), R.drawable.ic_octagon_exclamation_point) } finally { busy.value = false }
    }
}

@Composable
internal fun Entry(
    text: String, hint: String, type: ContentType?, modifier: Modifier = Modifier, keyboard: KeyboardType = KeyboardType.Text, secret: Boolean = false,
    last: Boolean = false, onDone: () -> Unit = {}, onChange: (String) -> Unit,
) {
    val c = M.c; val focus = LocalFocusManager.current; var open by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().pane(RoundedRectangle(23.dp)).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).padding(vertical = 13.dp)) {
            if (text.isEmpty()) Text(hint, style = M.t.body, color = c.text3)
            BasicTextField(
                text, onChange, singleLine = true, textStyle = M.t.body.copy(color = c.text), cursorBrush = SolidColor(c.accent),
                visualTransformation = if (secret && !open) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    capitalization = if (keyboard == KeyboardType.Text) KeyboardCapitalization.Words else KeyboardCapitalization.None, autoCorrectEnabled = false,
                    keyboardType = keyboard, imeAction = if (last) ImeAction.Done else ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); onDone() }),
                modifier = Modifier.fillMaxWidth().then(if (type != null) Modifier.semantics { contentType = type } else Modifier),
            )
        }
        if (secret) Box(Modifier.size(44.dp).pressable({ open = !open }), contentAlignment = Alignment.Center) {
            Icon(painterResource(if (open) R.drawable.ic_lock_open else R.drawable.ic_eye_off), if (open) tr("Sorok kata laluan", "Hide password") else tr("Tunjuk kata laluan", "Show password"), tint = c.text2, modifier = Modifier.size(19.dp))
        } else Spacer(Modifier.width(10.dp))
    }
}

/** Signing in and signing up on one page: what differs is a name. */
@Composable
fun SignInScreen() {
    val c = M.c; val ctx = LocalContext.current; val state by Account.state.collectAsState()
    var new by rememberSaveable { mutableStateOf(true) }
    var name by rememberSaveable { mutableStateOf(GengPrefs.name.value.ifBlank { com.mouara.music.core.Prefs.ytName.value }.take(24)) }
    // Not kept when Android puts the app away: a password is typed again.
    var mail by rememberSaveable { mutableStateOf("") }; var secret by remember { mutableStateOf("") }; val busy = remember { mutableStateOf(false) }
    LaunchedEffect(state) { if (state == Account.State.In && Nav.current == Route.SignIn) { Haptic.thump(); Nav.pop() } }

    fun go() = when {
        new && name.isBlank() -> Overlay.toast(tr("Isi nama dahulu", "Enter a name first"))
        new && secret.length < Account.SHORTEST -> Overlay.toast(tr("Kata laluan perlu sekurang-kurangnya ${Account.SHORTEST} aksara", "A password needs at least ${Account.SHORTEST} characters"))
        else -> trying(busy) { if (new) Account.signUp(name, (0..6).random(), mail, secret) else Account.signIn(mail, secret); secret = "" }
    }

    LargeTitleScreen(if (new) tr("Akaun Mouara", "Mouara account") else tr("Log masuk", "Sign in"), actions = {}) {
        if (state == Account.State.NoProject) { item { NoAccounts() }; return@LargeTitleScreen }
        item(key = "why") {
            Text(tr("Lagu, playlist, sejarah dan tetapan kau disimpan dalam akaun, dan muncul semula di telefon baharu.", "Your songs, playlists, history and settings are kept in your account and come back on a new phone."), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }
        item(key = "form") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().pane(RoundedRectangle(26.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (new) Entry(name, tr("Nama kau", "Your name"), ContentType.PersonFirstName) { name = it.take(24) }
                Entry(mail, tr("E-mel", "E-mail"), if (new) ContentType.NewUsername + ContentType.EmailAddress else ContentType.Username + ContentType.EmailAddress, keyboard = KeyboardType.Email) { mail = it.take(200).trim() }
                Entry(secret, if (new) tr("Kata laluan baharu", "New password") else tr("Kata laluan", "Password"), if (new) ContentType.NewPassword else ContentType.Password, keyboard = KeyboardType.Password, secret = true, last = true, onDone = ::go) { secret = it.take(200) }
                if (busy.value) Box(Modifier.fillMaxWidth().height(46.dp), contentAlignment = Alignment.Center) { Spinner(c.accent, 26.dp, 2.6.dp) }
                else AccentButton(if (new) tr("Daftar", "Sign up") else tr("Log masuk", "Sign in"), R.drawable.ic_check, ::go, Modifier.fillMaxWidth())
                if (GoogleSheet.offered) AccentButton(tr("Teruskan dengan Google", "Continue with Google"), R.drawable.ic_circle_user, {
                    trying(busy) { GoogleSheet.activity(ctx)?.let { GoogleSheet.token(it) }?.let { Account.google(it) } }
                }, Modifier.fillMaxWidth(), filled = false)
            }
        }
        item(key = "other") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (new) tr("Aku dah ada akaun", "I already have an account") else tr("Buat akaun baharu", "Create a new account"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.accent, modifier = Modifier.pressable({ new = !new }).padding(14.dp))
                if (!new) Text(tr("Lupa kata laluan?", "Forgot your password?"), style = M.t.callout, color = c.text2, modifier = Modifier.pressable({ forgot(mail, busy) }).padding(10.dp))
                Text(tr("Privasi: apa yang disimpan", "Privacy: what is kept"), style = M.t.footnote, color = c.text3, textAlign = TextAlign.Center, modifier = Modifier.pressable({ Nav.push(Route.Privacy) }).padding(12.dp))
            }
        }
    }
}

private fun forgot(mail: String, busy: MutableState<Boolean>) = Overlay.prompt(tr("Lupa kata laluan", "Forgotten password"), tr("E-mel akaun kau", "Your account's e-mail"), mail, tr("Hantar pautan", "Send a link")) { m ->
    trying(busy) { Account.forgot(m); Overlay.toast(tr("Kalau e-mel itu ada akaun, pautan dah dihantar. Semak Spam juga.", "If that e-mail has an account, a link is on its way. Look in Spam too."), R.drawable.ic_send) }
}

@Composable
internal fun NoAccounts() = EmptyState(R.drawable.ic_circle_user, tr("Akaun belum disediakan", "Accounts are not set up yet"), tr("Versi ini dibina tanpa pelayan akaun. Muzik berfungsi seperti biasa.", "This version was built without an account server. Music works as always."))

internal fun whenSaved(at: Long): String = if (at <= 0) tr("Belum disimpan", "Not saved yet") else SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(at))

/** One line about how things stand with the saved library. */
@Composable
internal fun savedLine(): String {
    val s by Saver.state.collectAsState(); val on by Saver.on.flow.collectAsState()
    return when {
        s.ask != null -> tr("Perlu pilihan kau", "Needs your choice"); s.working -> tr("Menyimpan…", "Saving…")
        s.problem != null -> Saver.explain(s.problem!!); !on -> tr("Simpanan dimatikan", "Saving is off"); else -> tr("Disimpan ", "Saved ") + whenSaved(s.at)
    }
}

@Composable
fun AccountScreen() {
    val c = M.c; val ctx = LocalContext.current; val state by Account.state.collectAsState()
    val name by GengPrefs.name.flow.collectAsState(); val photo by GengPrefs.photo.flow.collectAsState(); val tone by GengPrefs.tone.flow.collectAsState(); val bio by GengPrefs.bio.flow.collectAsState()
    val me = Person(name, photo, tone, bio); val busy = remember { mutableStateOf(false) }
    val lib by Library.data.collectAsState(); val s by Saver.state.collectAsState()
    fun save(p: Person) = trying(busy) { Account.introduce(p) }
    val pick = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { u -> if (u != null) trying(busy) { Pictures.square(u, 160)?.let { Account.introduce(me.copy(photo = it)) } } }
    LargeTitleScreen(tr("Akaun Mouara", "Mouara account"), actions = {}) {
        if (state == Account.State.NoProject) { item { NoAccounts() }; return@LargeTitleScreen }
        if (state == Account.State.SignedOut) {
            item {
                EmptyState(R.drawable.ic_circle_user, tr("Belum log masuk", "Not signed in"), tr("Dengan akaun, lagu dan playlist kau selamat walaupun telefon hilang.", "With an account your songs and playlists are safe even if the phone is lost.")) {
                    AccentButton(tr("Log masuk atau daftar", "Sign in or sign up"), R.drawable.ic_key_round, { Nav.push(Route.SignIn) })
                }
            }
            return@LargeTitleScreen
        }
        item(key = "me") {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Avatar(me.copy(name = name.ifBlank { "?" }), 96.dp, Modifier.pressable({ pick.launch("image/*") }))
                Spacer(Modifier.height(4.dp))
                Text(name.ifBlank { tr("Tiada nama", "No name") }, style = M.t.title2, color = c.text); Text(Account.mail, style = M.t.subhead, color = c.text2)
                Spacer(Modifier.height(6.dp)); Box(Modifier.width(320.dp)) { ToneRow(tone) { Haptic.tick(); save(me.copy(tone = it)) } }
            }
        }
        s.ask?.let { h -> item(key = "ask") { Choice(h) } }
        item(key = "saved") {
            SLabel(tr("Simpanan", "Saving"))
            SGroup {
                SRow(R.drawable.ic_cloud_upload, tr("Simpan sekarang", "Save now"), savedLine(), trailing = if (s.working) ({ Spinner(c.accent, 20.dp, 2.dp) }) else null) { if (s.ask != null) Unit else Saver.now() }
                if (s.size > 0) SRow(R.drawable.ic_database, tr("Ruang digunakan", "Room used"), "${s.size * 3 / 4 / 1024} KB / ${Pack.ROOM * 3 / 4 / 1024} KB · ${lib.liked.size} " + tr("lagu disukai", "liked songs") + " · ${lib.playlists.size} playlist")
                SToggle(R.drawable.ic_refresh_cw, tr("Simpan sendiri", "Save by itself"), Saver.on, tr("Beberapa saat selepas kau menukar sesuatu", "A few seconds after you change something")) { if (it) Saver.now() }
                SRow(R.drawable.ic_list, tr("Apa yang disimpan", "What is kept"), Choices.parts(Choices.skip.now()).let { off -> if (off.isEmpty()) tr("Semua", "Everything") else tr("Kecuali ", "Except ") + off.joinToString { partName(it).lowercase() } }) { keptSheet() }
                SRow(R.drawable.ic_smartphone, tr("Tetapan telefon ini sahaja", "Settings of this phone only"), Choices.here.now().let { Choices.owns() }.let { own -> if (own.isEmpty()) tr("Tiada, semua tetapan ikut akaun", "None, every setting follows the account") else own.joinToString { ownName(it) } }) { ownSheet() }
                SRow(R.drawable.ic_rotate_ccw, tr("Salinan lama", "Older copies"), tr("Pulih lagu dan playlist seperti minggu lepas", "Bring back songs and playlists as they were last week")) { copiesSheet() }
                SToggle(R.drawable.ic_wifi, tr("Simpan melalui Wi-Fi sahaja", "Save on Wi-Fi only"), Saver.wifiOnly, divider = lib.elsewhere.isNotEmpty())
                if (lib.elsewhere.isNotEmpty()) SRow(R.drawable.ic_download, tr("Muat turun lagu dari telefon lain", "Download songs from your other phone"), tr("${lib.elsewhere.size} lagu dimuat turun di sana", "${lib.elsewhere.size} songs are downloaded there"), divider = false) {
                    if (Downloads.start(lib.elsewhere)) Overlay.toast(tr("Memuat turun ${lib.elsewhere.size} lagu…", "Downloading ${lib.elsewhere.size} songs…"), R.drawable.ic_download)
                }
            }
        }
        item(key = "profile") {
            SLabel(tr("Profil", "Profile"))
            SGroup {
                SRow(R.drawable.ic_pencil, tr("Nama", "Name"), name) { Overlay.prompt(tr("Nama", "Name"), tr("Nama kau", "Your name"), name) { save(me.copy(name = it.take(24))) } }
                SRow(R.drawable.ic_message_square_quote, tr("Tentang kau", "About you"), bio.ifBlank { tr("Kosong", "Empty") }) { Overlay.prompt(tr("Tentang kau", "About you"), tr("Satu ayat", "One line"), bio) { save(me.copy(bio = it.take(80))) } }
                SRow(R.drawable.ic_image, tr("Gambar", "Picture"), if (photo.isBlank()) tr("Tiada", "None") else tr("Buang gambar", "Remove picture"), divider = false) { if (photo.isBlank()) pick.launch("image/*") else save(me.copy(photo = "")) }
            }
        }
        item(key = "account") {
            SLabel(tr("Akaun", "Account"))
            SGroup {
                SRow(R.drawable.ic_smartphone, tr("Telefon kau", "Your phones"), tr("Sambung lagu dari telefon lain, atau log keluarkannya", "Continue from another phone, or sign it out")) { Nav.push(Route.Phones) }
                SRow(R.drawable.ic_shield, tr("Privasi", "Privacy"), tr("Apa yang disimpan dan siapa boleh lihat", "What is kept and who can see it")) { Nav.push(Route.Privacy) }
                if (Account.identity?.hasSecret == true) SRow(R.drawable.ic_key_round, tr("Tukar kata laluan", "Change password")) { secretSheet() }
                SRow(R.drawable.ic_log_out, tr("Log keluar", "Sign out")) { leaveSheet() }
                SRow(R.drawable.ic_trash, tr("Padam akaun", "Delete account"), danger = true, divider = false) { deleteSheet(GoogleSheet.activity(ctx)) }
            }
        }
    }
}

/** The first time on a phone that already has music of its own. */
@Composable
private fun Choice(h: com.mouara.music.account.Head) {
    val c = M.c
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().pane(RoundedRectangle(24.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("Akaun dan telefon ini ada lagu berlainan", "Your account and this phone have different songs"), style = M.t.headline, color = c.text)
        Text(tr("Akaun: ${h.songs} lagu disukai, ${h.lists} playlist, disimpan ${whenSaved(h.at)}", "Account: ${h.songs} liked songs, ${h.lists} playlists, saved ${whenSaved(h.at)}") + if (h.phone.isNotBlank()) " · ${h.phone}" else "", style = M.t.subhead, color = c.text2)
        AccentButton(tr("Gabungkan kedua-duanya", "Bring both together"), R.drawable.ic_blend, { Saver.choose(Keeper.Choice.Both) }, Modifier.fillMaxWidth())
        AccentButton(tr("Guna yang dalam akaun", "Use the account's"), R.drawable.ic_cloud_download, {
            Overlay.confirm(tr("Ganti lagu di telefon ini?", "Replace what is on this phone?"), tr("Sandaran telefon ini disimpan dahulu (Tetapan, Data).", "A backup of this phone is kept first (Settings, Data)."), tr("Ganti", "Replace")) { Saver.choose(Keeper.Choice.Account) }
        }, Modifier.fillMaxWidth(), filled = false)
        AccentButton(tr("Guna yang dalam telefon ini", "Use this phone's"), R.drawable.ic_smartphone, {
            Overlay.confirm(tr("Ganti isi akaun?", "Replace what is in the account?"), tr("Lagu dan playlist yang hanya ada dalam akaun akan hilang.", "Songs and playlists that are only in the account will be lost."), tr("Ganti", "Replace")) { Saver.choose(Keeper.Choice.Phone) }
        }, Modifier.fillMaxWidth(), filled = false)
    }
}

private fun leaveSheet() = Overlay.sheet { dismiss ->
    val busy = remember { mutableStateOf(false) }; val s by Saver.state.collectAsState()
    SheetTitle(tr("Log keluar?", "Sign out?"), if (s.at > 0) tr("Kali terakhir disimpan ", "Last saved ") + whenSaved(s.at) else tr("Pustaka ini belum disimpan dalam akaun", "This library has not been saved to the account yet"))
    MenuItem(tr("Kekalkan lagu di telefon ini", "Keep the songs on this phone"), R.drawable.ic_smartphone) { dismiss(); trying(busy) { Account.signOut(false); Overlay.toast(tr("Telah log keluar", "Signed out")) } }
    // Only when the account really has them: otherwise this would be the end of them.
    if (s.at > 0 && s.problem == null && s.ask == null) MenuItem(tr("Kosongkan pustaka telefon ini juga", "Clear this phone's library too"), R.drawable.ic_trash, danger = true) { dismiss(); trying(busy) { Account.signOut(true); Overlay.toast(tr("Telah log keluar", "Signed out")) } }
    Spacer(Modifier.height(6.dp))
}

private fun secretSheet() = Overlay.sheet { dismiss ->
    var old by remember { mutableStateOf("") }; var new by remember { mutableStateOf("") }; val busy = remember { mutableStateOf(false) }
    SheetTitle(tr("Tukar kata laluan", "Change password"))
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Entry(old, tr("Kata laluan sekarang", "Current password"), ContentType.Password, keyboard = KeyboardType.Password, secret = true) { old = it }
        Entry(new, tr("Kata laluan baharu", "New password"), ContentType.NewPassword, keyboard = KeyboardType.Password, secret = true, last = true) { new = it }
        AccentButton(if (busy.value) tr("Menukar…", "Changing…") else tr("Tukar", "Change"), R.drawable.ic_check, {
            trying(busy) {
                if (new.length < Account.SHORTEST) throw CloudError(CloudError.Kind.Weak)
                val id = Account.identity ?: return@trying
                id.confirm(old); id.changeSecret(new); dismiss(); Overlay.toast(tr("Kata laluan ditukar", "Password changed"), R.drawable.ic_check)
            }
        }, Modifier.fillMaxWidth())
    }
}

private fun deleteSheet(on: android.app.Activity?) = Overlay.sheet { dismiss ->
    val c = M.c; var secret by remember { mutableStateOf("") }; val busy = remember { mutableStateOf(false) }; val id = Account.identity
    val gangs = Geng.client?.gangs?.collectAsState()?.value.orEmpty().values.filter { it.owner == Geng.client?.me }
    fun end(confirm: suspend () -> Boolean) = trying(busy) { if (confirm()) { Account.delete(); dismiss(); Overlay.toast(tr("Akaun dipadam", "Account deleted"), R.drawable.ic_check) } }
    SheetTitle(tr("Padam akaun?", "Delete the account?"), tr("Ini tak boleh dibatalkan.", "This cannot be undone."))
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr("Simpanan awan, profil, gambar dan nota suara kau dipadam. Mesej dalam geng kekal tanpa nama kau. Lagu di telefon ini kekal.", "Your saved library, profile, pictures and voice notes are deleted. Messages in gangs stay without your name. The songs on this phone stay."), style = M.t.subhead, color = c.text2)
        if (gangs.isNotEmpty()) Text(tr("Geng kau (${gangs.joinToString { it.name }}) diserahkan kepada ahli paling lama, atau dipadam jika tiada ahli lain.", "Your gangs (${gangs.joinToString { it.name }}) pass to whoever has been in the longest, or are deleted if nobody else is in."), style = M.t.subhead, color = c.text2)
        if (busy.value) Box(Modifier.fillMaxWidth().height(46.dp), contentAlignment = Alignment.Center) { Spinner(c.danger, 26.dp, 2.6.dp) }
        else if (id?.hasSecret == true) {
            Entry(secret, tr("Kata laluan", "Password"), ContentType.Password, keyboard = KeyboardType.Password, secret = true, last = true) { secret = it }
            AccentButton(tr("Padam selama-lamanya", "Delete for good"), R.drawable.ic_trash, { if (secret.isNotEmpty()) end { id.confirm(secret); true } }, Modifier.fillMaxWidth())
        } else AccentButton(tr("Sahkan dengan Google dan padam", "Confirm with Google and delete"), R.drawable.ic_trash, { end { val t = on?.let { GoogleSheet.token(it) }; if (t != null) id?.confirmGoogle(t); t != null } }, Modifier.fillMaxWidth())
    }
}

/** What is kept, in plain words. The same text stands on the website (Website/privasi.html). */
@Composable
fun PrivacyScreen() = LargeTitleScreen(tr("Privasi", "Privacy"), actions = {}) {
    val parts = listOf(
        tr("Tanpa akaun", "Without an account") to tr("Pustaka, sejarah dan tetapan kau kekal dalam telefon ini.", "Your library, history and settings stay on this phone."),
        tr("Dengan akaun", "With an account") to tr(
            "Mouara menyimpan e-mel, nama dan gambar profil, lagu disukai, playlist, album, artis, bintang, tag dan nota, baris lirik yang disimpan, sejarah dengar, carian, statistik dan tetapan, serta nama telefon kau dan lagu terakhir yang dimainkan di situ. Kau boleh memilih apa yang disimpan. Kata laluan disimpan oleh Google Firebase dalam bentuk yang tak boleh dibaca.",
            "Mouara keeps your e-mail, name and profile picture, liked songs, playlists, albums, artists, stars, tags and notes, kept lines of lyrics, listening history, searches, statistics and settings, and the names of your phones with the last song played on each. You can choose what is kept. Google Firebase stores your password in a form nobody can read."),
        tr("Tidak disimpan", "Never kept") to tr("Fail lagu, muzik dari telefon kau, dan log masuk YouTube Music atau Spotify.", "Song files, music from your phone, and your YouTube Music or Spotify sign-in."),
        "Geng" to tr(
            "Ahli geng nampak nama, gambar, mesej, playlist yang kau kongsi, lagu dan artis yang paling kerap kau dengar, lagu yang sedang dimainkan, status 24 jam, undian, dan sampai mana kau dah baca (boleh dimatikan). Mesej yang kau laporkan ditunjuk kepada admin bersama nama kau. Kau boleh sorokkan lagu dan playlist dalam Profil geng. Gambar dan nota suara dipadam selepas 30 hari apabila app dibuka.",
            "People in your gang see your name, picture, messages, shared playlists, your most played songs and artists, what you are playing, your 24-hour status, votes, and how far you have read (can be switched off). A message you report is shown to the admins with your name. You can hide songs and playlists in your gang profile. Pictures and voice notes are removed after 30 days when the app is opened."),
        tr("Siapa boleh membaca", "Who can read it") to tr(
            "Simpanan dan chat berada di pelayan Google Firebase di Singapura; e-mel dan kata laluan diurus oleh Google. Data itu tidak disulitkan hujung ke hujung: pembuat Mouara boleh membaca simpanan dan chat. Jangan hantar rahsia dalam chat.",
            "What is saved and said is on Google Firebase servers in Singapore; Google handles e-mail and password. The data is not end-to-end encrypted: the maker of Mouara can read what is saved and said. Do not send secrets in the chat."),
        tr("Perkhidmatan lain", "Other services") to tr(
            "Untuk mencari lirik, tajuk dan artis lagu dihantar kepada sumber lirik. Bila kau minta maksud perkataan atau terjemahan lirik, teks itu dihantar kepada Google Translate, dan perkataan itu juga kepada Wiktionary. Ujian pendengaran, statistik dan playlist pintar dikira dalam telefon sahaja.",
            "To find lyrics, the song's title and artist go to the lyrics sources. When you ask for the meaning of a word or a translation, that text goes to Google Translate, and the word also to Wiktionary. The hearing check, statistics and smart playlists are worked out on the phone only."),
        tr("Padam", "Deleting") to tr("Akaun Mouara, Padam akaun. Simpanan, profil, gambar dan nota suara dipadam terus. Mesej dalam geng kekal tanpa nama kau.", "Mouara account, Delete account. Your saved library, profile, pictures and voice notes are deleted at once. Messages in gangs stay without your name."),
    )
    item {
        SGroup {
            parts.forEachIndexed { i, (t, x) ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text(t, style = M.t.headline, color = M.c.text); Spacer(Modifier.height(4.dp)); Text(x, style = M.t.subhead, color = M.c.text2)
                }
                if (i < parts.lastIndex) SDivider()
            }
        }
    }
}
