package com.mouara.music.ui.geng

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.account.Account
import com.mouara.music.backup.Backup
import com.mouara.music.core.Haptic
import com.mouara.music.core.tr
import com.mouara.music.geng.Codes
import com.mouara.music.geng.Door
import com.mouara.music.geng.Friend
import com.mouara.music.geng.Gang
import com.mouara.music.geng.Geng
import com.mouara.music.geng.GengClient
import com.mouara.music.geng.GengPrefs
import com.mouara.music.geng.Inbox
import com.mouara.music.geng.Jams
import com.mouara.music.geng.Lists
import com.mouara.music.geng.Member
import com.mouara.music.geng.Person
import com.mouara.music.geng.Pictures
import com.mouara.music.geng.Place
import com.mouara.music.ui.alive.Spinner
import com.mouara.music.ui.alive.reveal
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.MenuDivider
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.screens.Group
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.settings.SChoice
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.settings.SToggle
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.launch

/** Does something with the gang and says so when it fails. */
internal fun attempt(done: String? = null, block: suspend () -> Unit) {
    App.scope.launch { try { com.mouara.music.geng.Line.hold { block() }; if (done != null) Overlay.toast(done, R.drawable.ic_check) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Overlay.toast(Geng.explain(e), R.drawable.ic_octagon_exclamation_point) } }
}

/** The gang being looked at. */
@Composable
internal fun currentGang(c: GengClient): Pair<String, Gang>? {
    val all by c.gangs.collectAsState(); val here by GengPrefs.here.flow.collectAsState()
    val g = all ?: return null
    return (g.entries.firstOrNull { it.key == here } ?: g.entries.firstOrNull())?.toPair()
}

@Composable
fun GengScreen() {
    val state by Geng.state.collectAsState(); val c = Geng.client
    when {
        state == Geng.State.NoProject || c == null -> LargeTitleScreen("Geng", showBack = false) { item { com.mouara.music.ui.account.NoAccounts() } }
        state != Geng.State.In -> Welcome()
        GengPrefs.name.flow.collectAsState().value.isBlank() -> WhoAreYou()
        else -> {
            val all by c.gangs.collectAsState(); val here = currentGang(c)
            if (all == null) LargeTitleScreen("Geng", showBack = false, actions = { MeButton() }) { item { Waiting(c) } }
            else if (here == null) NoGang(c) else GangHome(c, here.first, here.second)
        }
    }
}

// -------------------------------------------------------------------- the first time

@Composable
internal fun Field(text: String, hint: String, modifier: Modifier = Modifier, lines: Int = 1, big: Boolean = false, onChange: (String) -> Unit) {
    val c = M.c; val style = if (big) M.t.title3 else M.t.body
    Box(modifier.fillMaxWidth().clip(RoundedRectangle(14.dp)).background(c.chip).padding(horizontal = 16.dp, vertical = 13.dp)) {
        if (text.isEmpty()) Text(hint, style = style, color = c.text3)
        BasicTextField(text, onChange, singleLine = lines == 1, maxLines = lines, textStyle = style.copy(color = c.text), cursorBrush = SolidColor(c.accent), modifier = Modifier.fillMaxWidth())
    }
}

/** While the line is being opened; says so when it does not come. The free plan has a hundred places for everybody. */
@Composable
private fun Waiting(client: GengClient) {
    val on by client.cloud.online.collectAsState(); var long by remember { mutableStateOf(false) }
    LaunchedEffect(on) { long = false; if (!on) { kotlinx.coroutines.delay(12_000); long = true } }
    if (long) EmptyState(R.drawable.ic_wifi, tr("Belum dapat sambung", "Not connected yet"), tr("Semak internet kau. Jika internet okey, Geng mungkin penuh sekejap; app akan terus mencuba.", "Check your internet. If that is fine, the gangs may be full for a moment; the app keeps trying.")) else Loading()
}

@Composable
private fun Welcome() {
    val c = M.c
    LargeTitleScreen("Geng", showBack = false) {
        item(key = "hero") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatars(listOf(Person("A", tone = 0), Person("S", tone = 2), Person("M", tone = 3)), 64.dp, c.bg)
                Spacer(Modifier.height(18.dp))
                Text(tr("Dengar bersama kawan", "Listen with your friends"), style = M.t.title2, color = c.text, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text(tr("Nampak lagu mereka, join pada saat yang sama, dan berbual. Hanya orang yang ada kod boleh masuk.", "See what they play, join at the very same moment, and talk. Only people with a code can come in."), style = M.t.subhead, color = c.text2, textAlign = TextAlign.Center)
            }
        }
        item(key = "go") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AccentButton(tr("Log masuk atau daftar", "Sign in or sign up"), R.drawable.ic_key_round, { Nav.push(Route.SignIn) }, Modifier.fillMaxWidth())
                Text(tr("Privasi: apa yang disimpan", "Privacy: what is kept"), style = M.t.footnote, color = c.text3, modifier = Modifier.pressable({ Nav.push(Route.Privacy) }).padding(14.dp))
            }
        }
    }
}

/** Came in with Google, or with an account that never told a name: friends need something to call them. */
@Composable
private fun WhoAreYou() {
    val c = M.c; var name by remember { mutableStateOf(com.mouara.music.core.Prefs.ytName.value.take(24)) }; var tone by remember { mutableIntStateOf((0..6).random()) }
    LargeTitleScreen("Geng", showBack = false) {
        item(key = "form") {
            Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedRectangle(26.dp)).background(c.card).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Avatar(Person(name.ifBlank { "?" }, tone = tone), 92.dp)
                Text(tr("Kawan panggil kau apa?", "What do your friends call you?"), style = M.t.headline, color = c.text)
                Field(name, tr("Nama kau", "Your name"), big = true) { name = it.take(24) }
                ToneRow(tone) { tone = it; Haptic.tick() }
                AccentButton(tr("Mula", "Start"), R.drawable.ic_check, { if (name.isBlank()) Overlay.toast(tr("Isi nama dahulu", "Enter a name first")) else attempt { Account.introduce(Person(name.trim(), tone = tone)) } }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun NoGang(client: GengClient) {
    LargeTitleScreen("Geng", showBack = false, actions = { MeButton() }) {
        item { EmptyState(R.drawable.ic_users, tr("Belum ada geng", "No gang yet"), tr("Cipta geng dan hantar kod kepada kawan, atau masuk dengan kod mereka.", "Create one and send your friends the code, or come in with theirs.")) }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AccentButton(tr("Cipta geng", "Create a gang"), R.drawable.ic_plus, { createSheet(client) }, Modifier.fillMaxWidth())
                AccentButton(tr("Masuk dengan kod", "Join with a code"), R.drawable.ic_key_round, { joinSheet(client) }, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
}

// -------------------------------------------------------------------- the gang

@Composable
private fun MeButton() {
    val name by GengPrefs.name.flow.collectAsState(); val photo by GengPrefs.photo.flow.collectAsState(); val tone by GengPrefs.tone.flow.collectAsState()
    Avatar(Person(name, photo, tone), 36.dp, Modifier.pressable({ Nav.push(Route.GengMe) }))
}

@Composable
private fun GangHome(client: GengClient, g: String, gang: Gang) {
    val c = M.c
    val friends by remember(g) { client.friends(g) }.collectAsState(null)
    val channels by remember(g) { client.channels(g) }.collectAsState(emptyMap())
    val inbox = remember(client) { Inbox(client) }
    val news by remember(g) { inbox.channels(g) }.collectAsState(null); val direct by remember(client) { inbox.direct() }.collectAsState(null)
    val lists by remember(g) { Lists(client).gang(g) }.collectAsState(emptyMap())
    val asks by Jams.asks.collectAsState()
    val now = rememberNow(20_000)
    val me = client.me.orEmpty()
    val all = friends; val others = all.orEmpty().filter { it.id != me }
    val runs = all?.firstOrNull { it.id == me }?.member?.runs == true
    // One card for each session: whoever listens along is shown on the card of the one they listen with.
    val hosts = others.filter { it.live.listening && (it.live.with.isBlank() || all.orEmpty().none { h -> h.id == it.live.with && h.live.listening }) }
    val along = all.orEmpty().filter { it.live.on && it.live.with.isNotBlank() }.groupBy { it.live.with }

    LargeTitleScreen(gang.name, showBack = false, actions = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton(R.drawable.ic_user_plus, { inviteSheet(client, g, gang, runs) }, size = 38.dp, iconSize = 18.dp, contentDescription = tr("Jemput kawan", "Invite friends"))
        GlassIconButton(R.drawable.ic_chevron_down, { gangSheet(client, g, gang, runs) }, size = 38.dp, iconSize = 18.dp, contentDescription = tr("Tukar geng", "Switch gang"))
        MeButton()
        }
    }) {
        if (all == null) { item { Loading() }; return@LargeTitleScreen }
        asks.filter { it.gang == g }.forEach { a -> item(key = "ask-${a.who}") { AskRow(others.firstOrNull { it.id == a.who }?.person ?: Person("?"), { Jams.answer(a, true) }) { Jams.answer(a, false) } } }

        item(key = "now-title") { SectionHeader(tr("Tengah dengar", "Listening now")) }
        if (hosts.isEmpty()) item(key = "now-none") {
            Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedRectangle(24.dp)).background(c.card).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Sign(R.drawable.ic_headphones, c.accent, 46.dp); Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (others.isEmpty()) tr("Jemput kawan dahulu", "Invite a friend first") else tr("Sunyi sekarang", "Quiet right now"), style = M.t.headline, color = c.text)
                    Text(tr("Mainkan lagu. Kawan akan nampak dan boleh join kau.", "Play something. Your friends will see it and can join you."), style = M.t.footnote, color = c.text2)
                }
            }
        } else item(key = "now") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(hosts, key = { it.id }) { f -> ListeningCard(g, f, along[f.id].orEmpty().map { it.person }, Modifier.reveal("listen-${f.id}")) { Nav.push(Route.GengFriend(g, f.id)) } }
            }
        }

        item(key = "board") { Spacer(Modifier.height(14.dp)); Board(client, g, all, runs) }

        item(key = "ch-title") { TitleWithButton(tr("Channel", "Channels"), if (runs) R.drawable.ic_plus else null, tr("Channel baharu", "New channel")) { Overlay.prompt(tr("Channel baharu", "New channel"), tr("contohnya cadangan-lagu", "for example song-ideas"), confirm = tr("Cipta", "Create")) { n -> attempt { client.addChannel(g, n) } } } }
        item(key = "channels") {
            Group { channels.forEach { (id, ch) ->
                val l = news?.last?.get(id); val fresh = news?.unread?.contains(id) == true
                Line({ Sign(R.drawable.ic_hash, if (fresh) c.accent else c.text2) }, ch.name, l?.let { x -> (all.firstOrNull { it.id == x.by }?.person?.name?.let { "$it: " } ?: "") + x.text }, bold = fresh, onClick = { Nav.push(Route.GengChat(Place(g, id), ch.name)) }) {
                    if (l != null) Text(ago(l.at, now), style = M.t.caption, color = c.text3); Spacer(Modifier.width(8.dp)); Dot(fresh)
                }
            } }
        }

        val talks = direct?.last.orEmpty().filterKeys { k -> others.any { it.id == k } }
        if (talks.isNotEmpty()) {
            item(key = "dm-title") { SectionHeader(tr("Mesej peribadi", "Direct messages")) }
            item(key = "dms") {
                Group { talks.forEach { (u, l) ->
                    val f = others.first { it.id == u }; val fresh = u in direct?.unread.orEmpty()
                    Line({ Avatar(f.person, 42.dp, live = f.live, edge = c.card) }, f.person.name, (if (l.by == me) tr("Kau: ", "You: ") else "") + l.text, bold = fresh, onClick = { Nav.push(Route.GengChat(Place.between(g, me, u), f.person.name)) }) {
                        Text(ago(l.at, now), style = M.t.caption, color = c.text3); Spacer(Modifier.width(8.dp)); Dot(fresh)
                    }
                } }
            }
        }

        item(key = "pl-title") { TitleWithButton(tr("Playlist geng", "Gang playlists"), R.drawable.ic_plus, tr("Playlist baharu", "New playlist")) { Overlay.prompt(tr("Playlist geng baharu", "New gang playlist"), tr("Nama", "Name"), confirm = tr("Cipta", "Create")) { n -> attempt { Nav.push(Route.GengList(g, "", Lists(client).newGangList(g, n), n)) } } } }
        item(key = "lists") {
            Group {
                lists.forEach { (id, l) -> Line({ Sign(R.drawable.ic_list_music, c.accent) }, l.name, tr("Semua boleh tambah lagu", "Everybody can add songs"), onClick = { Nav.push(Route.GengList(g, "", id, l.name)) }) { Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.size(18.dp)) } }
                Line({ Sign(R.drawable.ic_trophy, Color(0xFFFFB300)) }, tr("Carta geng minggu ini", "The gang's chart this week"), tr("Lagu paling kerap dari semua orang", "What everybody plays most"), onClick = { Nav.push(Route.GengChart(g)) }) { Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.size(18.dp)) }
            }
        }

        people(g, all, me, now, client)
        item(key = "chat-set") { Spacer(Modifier.height(14.dp)); Group { Line({ Sign(R.drawable.ic_settings, c.text2) }, tr("Tetapan chat", "Chat settings"), tr("Jangan ganggu, tanda dah baca", "Do not disturb, read marks"), onClick = { chatSettings() }) { Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.size(18.dp)) } } }
    }
}

private fun LazyListScope.people(g: String, all: List<Friend>, me: String, now: Long, client: GengClient) {
    item(key = "people-title") { SectionHeader(tr("Ahli · ${all.size}", "Members · ${all.size}")) }
    item(key = "people") {
        val c = M.c; val runs = all.firstOrNull { it.id == me }?.member?.runs == true
        val said = statuses(client, g)
        Group { all.forEach { f ->
            Line({ Avatar(f.person, 42.dp, live = f.live, edge = c.card) }, f.person.name + if (f.id == me) tr(" (kau)", " (you)") else "", said[f.id]?.let { "💬 " + it.text } ?: statusOf(f, now),
                onLong = if (runs && f.id != me && f.member.role != Member.OWNER) ({ memberSheet(client, g, f) }) else null,
                onClick = { if (f.id == me) Nav.push(Route.GengMe) else Nav.push(Route.GengFriend(g, f.id)) }) {
                if (f.member.role == Member.OWNER) Icon(painterResource(R.drawable.ic_crown), tr("Tuan geng", "Owner"), tint = Color(0xFFFFB300), modifier = Modifier.size(17.dp))
                else if (f.member.role == Member.ADMIN) Icon(painterResource(R.drawable.ic_shield), "Admin", tint = c.text2, modifier = Modifier.size(17.dp))
            }
        } }
    }
}

@Composable
private fun TitleWithButton(title: String, icon: Int?, label: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        SectionHeader(title)
        if (icon != null) Box(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 6.dp).size(36.dp).clip(CircleShape).pressable(onClick), contentAlignment = Alignment.Center) { Icon(painterResource(icon), label, tint = M.c.accent, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
private fun AskRow(p: Person, yes: () -> Unit, no: () -> Unit) {
    val c = M.c
    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedRectangle(22.dp)).background(c.card).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(p, 42.dp); Spacer(Modifier.width(12.dp))
        Text(tr("${p.name} nak join lagu kau", "${p.name} wants to listen along"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.text, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        GlassIconButton(R.drawable.ic_x, no, size = 40.dp, iconSize = 18.dp, contentDescription = tr("Tolak", "Decline")); Spacer(Modifier.width(8.dp))
        GlassIconButton(R.drawable.ic_check, yes, size = 40.dp, iconSize = 18.dp, tint = c.onAccent, surface = c.accent, contentDescription = tr("Benarkan", "Let in"))
    }
}

// -------------------------------------------------------------------- sheets

internal fun createSheet(client: GengClient) = Overlay.sheet { dismiss ->
    var name by remember { mutableStateOf("") }; var tone by remember { mutableIntStateOf((0..6).random()) }; var busy by remember { mutableStateOf(false) }
    SheetTitle(tr("Geng baharu", "New gang"))
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Field(name, tr("Nama geng", "Name of the gang"), big = true) { name = it.take(40) }
        ToneRow(tone) { tone = it; Haptic.tick() }
        AccentButton(if (busy) tr("Mencipta…", "Creating…") else tr("Cipta geng", "Create"), R.drawable.ic_users, {
            if (name.isNotBlank() && !busy) { busy = true; attempt { try { GengPrefs.here.value = client.create(name, tone, listOf(tr("umum", "general"), tr("lagu", "songs"))); dismiss() } finally { busy = false } } }
        }, Modifier.fillMaxWidth())
    }
}

internal fun joinSheet(client: GengClient, start: String = "") = Overlay.sheet { dismiss ->
    var text by remember { mutableStateOf(start) }
    fun go(t: String) {
        if (t.trim().startsWith(JAM_LINK)) { dismiss(); attempt { joinByLink(t) }; return }
        val code = Codes.parse(t) ?: run { Overlay.toast(tr("Kod ada 8 huruf dan nombor", "A code has 8 letters and digits")); return }
        attempt {
            val i = client.look(code)
            if (i == null) Overlay.toast(tr("Kod ini tak wujud atau dah ditukar", "This code does not exist or has been changed"))
            else { client.join(code)?.let { GengPrefs.here.value = it }; dismiss(); Haptic.thump(); Overlay.toast(tr("Selamat datang ke ${i.name}", "Welcome to ${i.name}"), R.drawable.ic_party_popper) }
        }
    }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r -> r.contents?.let(::go) }
    SheetTitle(tr("Masuk geng", "Join a gang"), tr("Minta kod daripada kawan kau", "Ask your friend for the code"))
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(text, "ABCD-2345", big = true) { text = it.take(60) }
        AccentButton(tr("Masuk", "Join"), R.drawable.ic_check, { go(text) }, Modifier.fillMaxWidth())
        AccentButton(tr("Imbas kod QR", "Scan QR code"), R.drawable.ic_scan, { scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt(tr("Imbas kod geng", "Scan the gang's code")).setBeepEnabled(false).setOrientationLocked(true)) }, Modifier.fillMaxWidth(), filled = false)
    }
}

internal fun inviteSheet(client: GengClient, g: String, gang: Gang, runs: Boolean) = Overlay.sheet { _ ->
    val c = M.c
    val code by remember { client.invite(g) }.collectAsState(null)
    SheetTitle(tr("Jemput ke ${gang.name}", "Invite to ${gang.name}"), tr("Sesiapa yang ada kod ini boleh masuk", "Anybody with this code can come in"))
    val k = code
    if (k == null) Loading()
    else Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val qr = remember(k) { runCatching { Backup.qr(Codes.link(k)) }.getOrNull()?.asImageBitmap() }
        if (qr != null) Box(Modifier.clip(RoundedRectangle(24.dp)).background(Color.White).padding(12.dp)) { Image(qr, tr("Kod QR", "QR code"), Modifier.size(210.dp)) }
        Text(k.chunked(4).joinToString("-"), style = M.t.title1.copy(fontWeight = FontWeight.Bold, letterSpacing = 2.sp), color = c.text)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AccentButton(tr("Kongsi", "Share"), R.drawable.ic_share, { Actions.share(tr("Jom masuk geng \"${gang.name}\" dalam Mouara (mouara.pages.dev). Kod: ", "Join \"${gang.name}\" in Mouara (mouara.pages.dev). Code: ") + k.chunked(4).joinToString("-")) }, Modifier.weight(1f))
            AccentButton(tr("Salin", "Copy"), R.drawable.ic_copy, { Actions.copy(k) }, Modifier.weight(1f), filled = false)
        }
        if (runs) Text(tr("Tukar kod", "Change the code"), style = M.t.callout, color = c.accent, modifier = Modifier.pressable({ Overlay.confirm(tr("Tukar kod?", "Change the code?"), tr("Kod lama terus tak boleh dipakai. Ahli sedia ada kekal.", "The old code stops working at once. Members stay in."), tr("Tukar", "Change")) { attempt(tr("Kod baharu sedia", "New code ready")) { client.renewCode(g) } } }).padding(8.dp))
    }
}

private fun gangSheet(client: GengClient, g: String, gang: Gang, runs: Boolean) = Overlay.sheet { dismiss ->
    val all by client.gangs.collectAsState()
    SheetTitle(tr("Geng kau", "Your gangs"))
    all.orEmpty().forEach { (id, x) -> MenuItem(x.name, if (id == g) R.drawable.ic_check else null, tint = M.c.accent) { GengPrefs.here.value = id; dismiss() } }
    MenuDivider()
    MenuItem(tr("Cipta geng", "Create a gang"), R.drawable.ic_plus) { dismiss(); createSheet(client) }
    MenuItem(tr("Masuk dengan kod", "Join with a code"), R.drawable.ic_key_round) { dismiss(); joinSheet(client) }
    if (gang.owner == client.me) {
        MenuItem(tr("Serahkan ${gang.name}", "Hand over ${gang.name}"), R.drawable.ic_crown) { dismiss(); handOverSheet(client, g, gang) }
        MenuItem(tr("Padam ${gang.name}", "Delete ${gang.name}"), R.drawable.ic_trash, danger = true) {
            dismiss(); Overlay.confirm(tr("Padam geng ini?", "Delete this gang?"), tr("Semua mesej, gambar dan playlist geng hilang untuk semua ahli. Ini tak boleh dibatalkan.", "All its messages, pictures and playlists are gone for every member. This cannot be undone."), tr("Padam", "Delete")) { attempt { Jams.leave(); client.erase(g) } }
        }
    } else MenuItem(tr("Keluar dari ${gang.name}", "Leave ${gang.name}"), R.drawable.ic_log_out, danger = true) {
        dismiss(); Overlay.confirm(tr("Keluar dari geng?", "Leave the gang?"), tr("Kau perlukan kod untuk masuk semula. Mesej kau kekal.", "You need the code to come back. Your messages stay."), tr("Keluar", "Leave")) { attempt { client.leave(g) } }
    }
}

private fun handOverSheet(client: GengClient, g: String, gang: Gang) = Overlay.sheet { dismiss ->
    val all by remember { client.friends(g) }.collectAsState(emptyList())
    val others = all.filter { it.id != client.me }
    SheetTitle(tr("Serahkan ${gang.name}", "Hand over ${gang.name}"), if (others.isEmpty()) tr("Belum ada ahli lain", "Nobody else is in it yet") else tr("Kau kekal sebagai admin", "You stay on as an admin"))
    others.forEach { f -> MenuItem(f.person.name, R.drawable.ic_user) { dismiss(); Overlay.confirm(tr("Serahkan kepada ${f.person.name}?", "Hand over to ${f.person.name}?"), tr("Hanya tuan baharu boleh memulangkannya.", "Only the new owner can give it back."), tr("Serahkan", "Hand over")) { attempt { client.handOver(g, f.id) } } } }
    Spacer(Modifier.height(6.dp))
}

private fun memberSheet(client: GengClient, g: String, f: Friend) = Overlay.sheet { dismiss ->
    SheetTitle(f.person.name)
    val admin = f.member.role == Member.ADMIN
    MenuItem(if (admin) tr("Jadikan ahli biasa", "Make an ordinary member") else tr("Jadikan admin", "Make an admin"), R.drawable.ic_shield) { dismiss(); attempt { client.setRole(g, f.id, if (admin) Member.MEMBER else Member.ADMIN) } }
    MenuItem(tr("Buang dari geng", "Remove from the gang"), R.drawable.ic_ban, danger = true) {
        dismiss(); Overlay.confirm(tr("Buang ${f.person.name}?", "Remove ${f.person.name}?"), tr("Kod jemputan akan ditukar supaya kod lama tak boleh dipakai.", "The invite code changes too, so the old one is of no use."), tr("Buang", "Remove")) { attempt { client.remove(g, f.id) } }
    }
}

// -------------------------------------------------------------------- myself

@Composable
fun GengMeScreen() {
    val c = M.c; val client = Geng.client ?: return
    val name by GengPrefs.name.flow.collectAsState(); val photo by GengPrefs.photo.flow.collectAsState(); val tone by GengPrefs.tone.flow.collectAsState(); val bio by GengPrefs.bio.flow.collectAsState()
    val me = Person(name, photo, tone, bio)
    fun save(p: Person) = attempt { Account.introduce(p) }
    val pick = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { u -> if (u != null) attempt { Pictures.square(u, 160)?.let { save(me.copy(photo = it)) } } }
    LargeTitleScreen(tr("Profil geng", "Gang profile"), actions = {}) {
        item(key = "me") {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Avatar(me, 108.dp, Modifier.pressable({ pick.launch("image/*") }))
                Text(name, style = M.t.title2, color = c.text); if (bio.isNotBlank()) Text(bio, style = M.t.subhead, color = c.text2, textAlign = TextAlign.Center)
                Box(Modifier.width(320.dp)) { ToneRow(tone) { Haptic.tick(); save(me.copy(tone = it)) } }
            }
        }
        item(key = "edit") {
            SGroup {
                SRow(R.drawable.ic_message_circle, tr("Status 24 jam", "Status for 24 hours"), tr("Hilang sendiri selepas sehari", "Gone by itself after a day")) { statusSheet(client) }
                SRow(R.drawable.ic_pencil, tr("Nama", "Name"), name) { Overlay.prompt(tr("Nama", "Name"), tr("Nama kau", "Your name"), name) { save(me.copy(name = it.take(24))) } }
                SRow(R.drawable.ic_message_square_quote, tr("Tentang kau", "About you"), bio.ifBlank { tr("Kosong", "Empty") }) { Overlay.prompt(tr("Tentang kau", "About you"), tr("Satu ayat", "One line"), bio) { save(me.copy(bio = it.take(80))) } }
                SRow(R.drawable.ic_image, tr("Gambar", "Picture"), if (photo.isBlank()) tr("Tiada", "None") else tr("Buang gambar", "Remove picture"), divider = false) { if (photo.isBlank()) pick.launch("image/*") else save(me.copy(photo = "")) }
            }
        }
        item(key = "listen") {
            Spacer(Modifier.height(18.dp))
            SGroup {
                SToggle(R.drawable.ic_headphones, tr("Tunjuk lagu yang aku dengar", "Show what I listen to"), GengPrefs.shows)
                SChoice(R.drawable.ic_door_open, tr("Siapa boleh join lagu aku", "Who may join my music"), GengPrefs.door, listOf(Door.OPEN to tr("Semua dalam geng", "Everybody in the gang"), Door.ASK to tr("Minta izin dulu", "Ask me first"), Door.SHUT to tr("Tiada siapa", "Nobody")))
                SToggle(R.drawable.ic_sliders_horizontal, tr("Tetamu boleh tukar lagu", "Guests may change the song"), GengPrefs.free, tr("Jika mati, mereka boleh tambah lagu dan undi langkau", "When off, they can add songs and vote to skip"))
                SToggle(R.drawable.ic_list_music, tr("Tunjuk playlist aku", "Show my playlists"), GengPrefs.sharesLists)
                SToggle(R.drawable.ic_bell, tr("Notifikasi mesej", "Message notifications"), GengPrefs.rings, tr("Bila app ditutup, mungkin lambat 15 minit atau lebih", "With the app closed they may come 15 minutes late or more"))
                SRow(R.drawable.ic_eye_off, tr("Playlist yang disembunyikan", "Hidden playlists"), GengPrefs.hiddenLists().size.takeIf { it > 0 }?.toString(), divider = false) { hiddenSheet() }
            }
        }
        item(key = "account") {
            Spacer(Modifier.height(18.dp))
            SGroup { SRow(R.drawable.ic_circle_user, tr("Akaun Mouara", "Mouara account"), Account.mail, divider = false) { Nav.push(Route.Account) } }
        }
    }
}

private fun hiddenSheet() = Overlay.sheet { _ ->
    val lib by com.mouara.music.data.Library.data.collectAsState(); val raw by GengPrefs.hidden.flow.collectAsState()
    val off = remember(raw) { GengPrefs.hiddenLists() }
    SheetTitle(tr("Playlist", "Playlists"), tr("Yang bertanda boleh dilihat geng", "The gang sees the ones with a tick"))
    (listOf(Geng.LIKED to tr("Lagu disukai", "Liked songs")) + lib.playlists.map { it.id to it.name }).forEach { (id, n) ->
        MenuItem(n, if (id in off) null else R.drawable.ic_check, tint = M.c.accent) { GengPrefs.hidden.value = (if (id in off) off - id else off + id).joinToString(","); Haptic.tick() }
    }
}
