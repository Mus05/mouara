package com.mouara.music.ui.geng

import com.mouara.music.ui.screens.card
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.backup.Backup
import com.mouara.music.core.Haptic
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.geng.Circle
import com.mouara.music.geng.Friend
import com.mouara.music.geng.Geng
import com.mouara.music.geng.JamLog
import com.mouara.music.geng.JamSession
import com.mouara.music.geng.JamSet
import com.mouara.music.geng.Jams
import com.mouara.music.geng.Moment
import com.mouara.music.geng.Person
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.MenuDivider
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

internal const val JAM_LINK = "mouara://jam/"
internal fun jamLink(s: JamSession) = "$JAM_LINK${s.gang}/${s.host}"
/** Scanned from a friend's phone: into their session, if we are in that gang. */
internal suspend fun joinByLink(text: String): Boolean {
    val (g, h) = text.trim().takeIf { it.startsWith(JAM_LINK) }?.removePrefix(JAM_LINK)?.split('/')?.takeIf { it.size == 2 } ?: return false
    val c = Geng.client ?: return true
    if (c.gangs.value?.containsKey(g) != true) { Overlay.toast(tr("Sesi ini milik geng lain. Masuk geng itu dahulu dengan kodnya.", "This session belongs to another gang. Join that gang with its code first."), R.drawable.ic_users); return true }
    val f = com.mouara.music.geng.Friend(h, Person(), com.mouara.music.geng.Member(), com.mouara.music.geng.Live(true, playing = true)); Jams.join(g, f); return true
}

private fun JamSession.guestsUp(): List<String> = people.value

// ---------------------------------------------------------------- what the host decides

internal fun jamSettings(s: JamSession) = Overlay.sheet { dismiss ->
    val x = s.extra; val v by x.set.collectAsState(); val ac = M.c.accent
    fun set(f: (JamSet) -> JamSet) { Haptic.tick(); x.change(f) }
    @Composable fun sw(name: String, on: Boolean, more: String? = null, f: (JamSet) -> JamSet) = MenuItem(name, if (on) R.drawable.ic_check else null, value = more, tint = ac) { set(f) }
    SheetTitle(tr("Tetapan sesi", "Session settings"), v.name.ifBlank { null })
    MenuItem(tr("Nama sesi", "Name of the session"), R.drawable.ic_pencil, value = v.name.ifBlank { null }) { Overlay.prompt(tr("Nama sesi", "Name of the session"), tr("Contoh: Malam Minggu", "For example: Saturday Night"), v.name) { n -> set { it.copy(name = n.take(40)) } } }
    MenuItem(tr("Kira 3-2-1 dan main dari mula", "Count 3-2-1 and play from the start"), R.drawable.ic_timer) { dismiss(); x.countDown() }
    MenuItem(tr("Mula kuiz teka lagu", "Start a song quiz"), R.drawable.ic_brain) { dismiss(); attempt { if (!x.startQuiz(Jams.known(s))) Overlay.toast(tr("Belum cukup lagu untuk kuiz", "Not enough songs for a quiz yet")) } }
    MenuDivider()
    MenuItem(tr("DJ bergilir", "DJs in turn"), R.drawable.ic_rotate_cw, value = if (v.turn == 0) tr("Mati", "Off") else tr("${v.turn} lagu seorang", "${v.turn} songs each")) { Overlay.choose(tr("DJ bergilir", "DJs in turn"), listOf(0, 1, 2, 3, 5).map { it to if (it == 0) tr("Mati", "Off") else tr("$it lagu seorang", "$it songs each") }, v.turn) { n -> set { it.copy(turn = n) } } }
    sw(tr("Giliran nyanyi karaoke", "Karaoke in turn"), v.sing) { it.copy(sing = !it.sing) }
    sw(tr("Undi lagu seterusnya", "Vote for the next song"), v.pick, tr("3 pilihan", "3 choices")) { it.copy(pick = !it.pick) }
    sw(tr("Barisan adil", "A fair queue"), v.fair, tr("Lagu bergilir orang", "Songs person by person")) { it.copy(fair = !it.fair) }
    sw(tr("Elak lagu berulang", "No song twice"), v.fresh) { it.copy(fresh = !it.fresh) }
    MenuItem(tr("Had lagu menunggu seorang", "Songs waiting for each"), R.drawable.ic_list_music, value = if (v.each == 0) tr("Tiada", "No limit") else "${v.each}") { Overlay.choose(tr("Had lagu menunggu seorang", "Songs waiting for each"), listOf(0, 1, 2, 3, 5, 10).map { it to if (it == 0) tr("Tiada had", "No limit") else "$it" }, v.each) { n -> set { it.copy(each = n) } } }
    MenuItem(tr("Had orang", "People at most"), R.drawable.ic_users, value = if (v.most == 0) tr("Tiada", "No limit") else "${v.most}") { Overlay.choose(tr("Had orang", "People at most"), listOf(0, 2, 3, 5, 10, 20).map { it to if (it == 0) tr("Tiada had", "No limit") else "$it" }, v.most) { n -> set { it.copy(most = n) } } }
    MenuDivider()
    sw(tr("Mod parti: telefon ini sahaja berbunyi", "Party: only this phone sounds"), v.party) { it.copy(party = !it.party) }
    sw(tr("Radio geng bila barisan habis", "Gang radio when the queue ends"), v.mix) { it.copy(mix = !it.mix) }
    sw(tr("Sesi senyap", "A quiet session"), v.quiet, tr("Tiada notis masuk dan keluar", "No word of who comes and goes")) { it.copy(quiet = !it.quiet) }
    Text(tr("Kawan yang masih guna Mouara 4.0 boleh dengar, tetapi tak nampak semua ini.", "Friends with Mouara 4.0 can listen, but see none of this."), style = M.t.footnote, color = M.c.text3, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
}

internal fun jamCode(s: JamSession) = Overlay.sheet { _ ->
    SheetTitle(tr("Jemput dengan kod QR", "Invite with a QR code"), tr("Kawan segeng mengimbasnya di tab Geng", "A friend of the gang scans it on the Geng tab"))
    val qr = remember { runCatching { Backup.qr(jamLink(s)) }.getOrNull()?.asImageBitmap() }
    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { if (qr != null) Box(Modifier.clip(RoundedRectangle(24.dp)).background(Color.White).padding(12.dp)) { Image(qr, tr("Kod QR", "QR code"), Modifier.size(230.dp)) } }
}

/** What stands under the names in the session's sheet: how well each phone is in step. */
internal fun stepOf(ms: Long?): String? = ms?.let { val d = abs(it); when { d < 40 -> tr("Selaras", "In step"); d < 150 -> tr("Hampir selaras, $d ms", "Nearly in step, $d ms"); else -> tr("Tersasar $d ms", "$d ms off") } }

internal fun lagSheet() = Overlay.sheet { _ ->
    val v = Jams.lag.now()
    SheetTitle(tr("Lewat pembesar suara", "Speaker delay"), tr("Pembesar suara Bluetooth berbunyi lewat sedikit. Laras sampai sama dengan telefon kawan di sebelah.", "Bluetooth speakers sound a little late. Adjust until it matches the phone next to you."))
    com.mouara.music.ui.components.SliderBlock(tr("Lewat", "Delay"), "$v ms", v.toFloat(), 0f..600f) { Jams.lag.value = (it / 10).toInt() * 10 }
    if (v != 0) MenuItem(tr("Set semula", "Reset"), R.drawable.ic_rotate_ccw) { Jams.lag.value = 0 }
    Spacer(Modifier.height(6.dp))
}

// ---------------------------------------------------------------- in the player

/** Above the player's buttons while listening together: whose turn it is, what to vote on, what was said. */
@Composable
internal fun JamLive(s: JamSession, who: Map<String, Friend>, fg: Color) {
    val x = s.extra; val v by x.set.collectAsState(); val t by x.turn.collectAsState(); val people by s.people.collectAsState(); fun name(u: String) = if (u == s.me) tr("kau", "you") else who[u]?.person?.name ?: "…"
    val lines = listOfNotNull(
        if (v.wait) tr("Bilik menunggu · ${people.size} orang di sini", "Waiting room · ${people.size} here") else null, if (v.turn > 0 && t.dj.isNotEmpty()) "DJ: ${name(t.dj)}" else null,
        if (v.sing && t.singer.isNotEmpty()) tr("Giliran nyanyi: ${name(t.singer)}", "Singing now: ${name(t.singer)}") else null, if (v.party && !s.mine) tr("Bunyi di telefon ${name(s.host)}", "Sounding on ${name(s.host)}'s phone") else null,
    )
    if (lines.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
        Text(lines.joinToString("  ·  "), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = fg.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (v.wait && s.mine) Text(tr("Mula", "Begin"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = fg, modifier = Modifier.clip(Capsule()).background(fg.copy(alpha = 0.2f)).pressable({ Haptic.thump(); x.countDown() }).padding(horizontal = 16.dp, vertical = 7.dp))
        else if (v.turn > 0 && (t.dj == s.me || s.mine)) Text(tr("Beri giliran", "Pass it on"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = fg, modifier = Modifier.pressable({ Overlay.choose(tr("Giliran siapa?", "Whose turn?"), people.map { it to (who[it]?.person?.name ?: "…") }, t.dj) { x.giveTurn(it) } }).padding(6.dp))
    }
    val p by x.pick.collectAsState(); val picks by x.picks.collectAsState(); val entry = s.now.collectAsState().value?.entry
    p?.takeIf { it.entry == entry && it.options.size > 1 }?.let { n ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            n.options.forEachIndexed { i, o -> val mine = picks[s.me] == i; val c = picks.values.count { it == i }
                Column(Modifier.weight(1f).clip(RoundedRectangle(16.dp)).background(fg.copy(alpha = if (mine) 0.28f else 0.12f)).pressable({ Haptic.tap(); x.choose(i) }).padding(7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Artwork(o.thumbnail, Modifier.size(38.dp), androidx.compose.foundation.shape.CircleShape, hdSize = 226); Text(o.title, style = M.t.caption2.copy(fontWeight = FontWeight.SemiBold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)); Text(if (c == 0) tr("Undi", "Vote") else "$c", style = M.t.caption2, color = fg.copy(alpha = 0.7f))
                }
            }
        }
    }
    Said(s, who, fg)
}

/** The last thing said over the music; it goes after a while. */
@Composable
private fun Said(s: JamSession, who: Map<String, Friend>, fg: Color) {
    val all by s.extra.talk.collectAsState(); val now = rememberNow(2000); val l = all.filter { now - it.at < 25_000 }.takeLast(2)
    AnimatedVisibility(l.isNotEmpty(), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut()) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) { l.forEach { t -> Row(Modifier.clip(RoundedRectangle(16.dp)).background(Color.Black.copy(alpha = 0.34f)).pressable({ talkSheet(s) }).padding(horizontal = 11.dp, vertical = 7.dp)) {
            Text(who[t.by]?.person?.name ?: "?", style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = Color.White); Spacer(Modifier.width(7.dp)); Text(t.text, style = M.t.footnote, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        } } }
    }
}

internal fun talkSheet(s: JamSession) = Overlay.sheet { _ ->
    val all by s.extra.talk.collectAsState(); val who = friendsOf(s); var text by remember { mutableStateOf("") }
    SheetTitle(tr("Berbual sambil dengar", "Talk while listening"), tr("Hilang bila sesi tamat", "Gone when the session ends"))
    all.takeLast(12).forEach { t -> Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) { Avatar(who[t.by]?.person ?: Person("?"), 28.dp); Spacer(Modifier.width(10.dp)); Column { Text(who[t.by]?.person?.name ?: "?", style = M.t.caption, color = M.c.text2); Text(t.text, style = M.t.callout, color = M.c.text) } } }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Field(text, tr("Mesej", "Message"), Modifier.weight(1f)) { text = it.take(200) }; Spacer(Modifier.width(9.dp))
        Box(Modifier.size(46.dp).clip(CircleShape).background(M.c.accent).pressable({ if (text.isNotBlank()) { s.extra.say(text); text = ""; Haptic.tap() } }), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_arrow_up), tr("Hantar", "Send"), tint = M.c.onAccent, modifier = Modifier.size(20.dp)) }
    }
}

/** Hearts for a song that waits in the shared queue. */
@Composable
fun QueueHeart(s: JamSession, i: Int, fg: Color) {
    val q by s.queue.collectAsState(); val k = q.getOrNull(i)?.key ?: return; val h by s.extra.hearts.collectAsState(); val by = h[k].orEmpty(); val mine = s.me in by
    Row(Modifier.clip(Capsule()).pressable({ Haptic.tap(); s.extra.heart(k) }).padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(if (mine) R.drawable.io_heart else R.drawable.ic_heart), tr("Naikkan lagu ini", "Move this song up"), tint = if (mine) Color(0xFFFF375F) else fg.copy(alpha = 0.55f), modifier = Modifier.size(17.dp)); if (by.isNotEmpty()) { Spacer(Modifier.width(4.dp)); Text("${by.size}", style = M.t.caption, color = fg.copy(alpha = 0.8f)) }
    }
}

@Composable
fun slotNote(s: JamSession, i: Int): String? { val q by s.queue.collectAsState(); return q.getOrNull(i)?.slot?.note?.ifBlank { null } }

/** 3, 2, 1 for everybody at the same moment, over the player. */
@Composable
fun CountDown() {
    val session by Jams.session.collectAsState(); val s = session ?: return; val at by s.extra.count.collectAsState(); if (at == 0L) return
    var n by remember(at) { mutableIntStateOf(((at - s.extra.serverNow + 999) / 1000).toInt()) }
    LaunchedEffect(at) { while (true) { n = ((at - s.extra.serverNow + 999) / 1000).toInt(); if (n <= 0) break; delay(40) } }
    if (n !in 1..5) return
    val a = remember(n) { Animatable(0.3f) }; LaunchedEffect(n) { Haptic.thump(); a.animateTo(1f, spring(0.5f, 320f)) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { Text("$n", style = M.t.largeTitle.copy(fontSize = 170.sp, lineHeight = 180.sp, fontWeight = FontWeight.SemiBold), color = Color.White, modifier = Modifier.graphicsLayer { scaleX = a.value; scaleY = a.value; alpha = a.value.coerceIn(0f, 1f) }) }
}

/** The quiz covers the player, whose title would give the answer away. */
@Composable
fun QuizHost() {
    val session by Jams.session.collectAsState(); val s = session ?: return; val quiz by s.extra.quiz.collectAsState(); val q = quiz ?: return
    val given by s.extra.answers.collectAsState(); val who = friendsOf(s); val c = M.c; var hidden by remember(q.over) { mutableStateOf(false) }; if (hidden) return
    val left by produceState(20L, q.n, q.right) { while (q.right < 0) { value = ((q.ends - s.extra.serverNow + 999) / 1000).coerceAtLeast(0); delay(150) } }
    val mine = given[s.me]?.let { (it % 10).toInt() }
    Column(Modifier.fillMaxSize().background(c.bg).clickable(remember { MutableInteractionSource() }, null) {}.systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Lagu ${q.n} daripada ${q.of}", "Song ${q.n} of ${q.of}"), style = M.t.headline, color = c.text2, modifier = Modifier.weight(1f))
            if (s.mine && !q.over) Text(tr("Tamatkan", "End"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.danger, modifier = Modifier.pressable({ s.extra.endQuiz() }).padding(8.dp))
        }
        Text(if (q.right < 0) tr("Lagu apa ini?", "Which song is this?") else if (mine == q.right) tr("Betul!", "Right!") else tr("Jawapannya:", "It was:"), style = M.t.title1, color = c.text)
        Text(if (q.right < 0) "$left" else " ", style = M.t.largeTitle.copy(fontSize = 58.sp, lineHeight = 64.sp), color = if (left <= 5) c.danger else c.accent, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        q.options.forEachIndexed { i, o ->
            val good = q.right == i; val chosen = mine == i
            Row(Modifier.fillMaxWidth().clip(RoundedRectangle(18.dp)).background(when { good -> Color(0xFF2E9E57); chosen && q.right >= 0 -> c.danger.copy(alpha = 0.7f); chosen -> c.accent; else -> c.card }).pressable({ if (q.right < 0 && mine == null) { Haptic.tap(); s.extra.answer(i) } }).padding(horizontal = 18.dp, vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(o, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = if (good || chosen) Color.White else c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
        Text(tr("${given.size} daripada ${s.guestsUp().size} dah jawab", "${given.size} of ${s.guestsUp().size} have answered"), style = M.t.footnote, color = c.text3)
        if (q.score.isNotEmpty()) { Text(tr("Papan mata", "Scores"), style = M.t.headline, color = c.text, modifier = Modifier.padding(top = 10.dp))
            q.score.entries.sortedByDescending { it.value }.forEachIndexed { i, (u, p) -> Row(verticalAlignment = Alignment.CenterVertically) { Text("${i + 1}", style = M.t.headline, color = c.text3, modifier = Modifier.width(26.dp)); Avatar(who[u]?.person ?: Person("?"), 32.dp); Spacer(Modifier.width(11.dp)); Text((who[u]?.person?.name ?: "?") + if (u == s.me) tr(" (kau)", " (you)") else "", style = M.t.callout, color = c.text, modifier = Modifier.weight(1f)); Text("$p", style = M.t.headline, color = c.accent) } } }
        if (q.over) AccentButton(tr("Tutup", "Close"), R.drawable.ic_check, { if (s.mine) s.extra.endQuiz(); hidden = true }, Modifier.fillMaxWidth())
    }
}

// ---------------------------------------------------------------- faces at moments

/** What friends left at a moment of this song shows again when that moment comes round. Hearing is enough; a session is not needed. */
@Composable
fun MomentRain() {
    val c = Geng.client ?: return; val song by NowPlaying.song.collectAsState(); val s = song?.takeIf { !it.isLocal } ?: return; val online by c.cloud.online.collectAsState(); val g = currentGang(c)?.first
    if (!online || g == null) return
    val circle = remember(c) { Circle(c) }; val all by remember(g, s.id) { circle.moments(g, s.id) }.collectAsState(emptyMap()); if (all.isEmpty()) return
    val friends by remember(g) { c.friends(g) }.collectAsState(emptyList()); val up = remember(s.id) { mutableStateListOf<Pair<String, Moment>>() }; val seen = remember(s.id) { HashMap<String, Long>() }
    LaunchedEffect(s.id, all) { NowPlaying.position.collect { pos -> all.forEach { (k, m) -> val d = pos - m.pos; if (d in 0..900 && NowPlaying.playing.value && System.currentTimeMillis() - (seen[k] ?: 0) > 5000) { seen[k] = System.currentTimeMillis(); if (up.size < 6) up += k to m } } } }
    Box(Modifier.fillMaxSize()) { up.forEachIndexed { i, (k, m) -> key(k) {
        val a = remember { Animatable(0f) }; LaunchedEffect(Unit) { a.animateTo(1f, androidx.compose.animation.core.tween(2600)); up.removeAll { it.first == k } }
        Column(Modifier.align(Alignment.BottomStart).padding(start = (28 + i * 54).dp, bottom = 250.dp).graphicsLayer { translationY = -a.value * 120.dp.toPx(); alpha = ((1f - a.value) * 3f).coerceIn(0f, 1f) }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(m.what, fontSize = 34.sp); Text(friends.firstOrNull { it.id == m.by }?.person?.name.orEmpty(), style = M.t.caption2.copy(fontWeight = FontWeight.SemiBold), color = Color.White, modifier = Modifier.clip(Capsule()).background(Color.Black.copy(alpha = 0.42f)).padding(horizontal = 7.dp, vertical = 2.dp))
        }
    } } }
}

fun faceSheet() { val s = NowPlaying.song.value ?: return; val pos = NowPlaying.position.value; val c = Geng.client
    if (c?.me == null || s.isLocal) { Overlay.toast(tr("Log masuk dalam tab Geng dahulu", "Sign in on the Geng tab first"), R.drawable.ic_users); return }
    Overlay.sheet { dismiss -> val g = currentGang(c)?.first
        SheetTitle(tr("Reaksi pada ${com.mouara.music.core.formatTime(pos)}", "A face at ${com.mouara.music.core.formatTime(pos)}"), tr("Muncul bila geng kau sampai ke saat ini dalam lagu", "Shows when your gang reaches this moment of the song"))
        listOf(listOf("❤️", "🔥", "😂", "😮", "😢", "🎶"), listOf("💃", "🤘", "👏", "🥹", "💀", "✨")).forEach { r -> Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) { r.forEach { e -> Box(Modifier.size(48.dp).clip(CircleShape).background(M.c.chip).pressable({ dismiss(); Haptic.tap(); if (g != null) attempt(tr("Ditinggalkan pada saat ini", "Left at this moment")) { Circle(c).leave(g, s.id, e, pos) } }), contentAlignment = Alignment.Center) { Text(e, fontSize = 22.sp) } } } }
        Spacer(Modifier.height(8.dp))
    } }

// ---------------------------------------------------------------- history

@Composable
fun SessionsScreen() {
    val lib by Library.data.collectAsState(); val c = M.c; val fmt = remember { SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()) }
    LargeTitleScreen(tr("Sesi lepas", "Past sessions"), actions = {}) {
        if (lib.sessions.isEmpty()) item { EmptyState(R.drawable.ic_users, tr("Belum ada sesi", "No sessions yet"), tr("Sesi dengar bersama disimpan di sini, hanya di telefon ini.", "Sessions of listening together are kept here, only on this phone.")) }
        items(lib.sessions, key = { it.at }) { l -> Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().card(RoundedRectangle(22.dp)).pressable({ sessionSheet(l) }).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(l.songs.firstOrNull()?.thumbnail, Modifier.size(54.dp), RoundedRectangle(15.dp), hdSize = 226); Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) { Text(l.name, style = M.t.headline, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(l.people.joinToString(", "), style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(fmt.format(Date(l.at)) + " · ${l.songs.size} " + tr("lagu", "songs"), style = M.t.footnote, color = c.text3) }
        } }
    }
}

private fun sessionSheet(l: JamLog) = Overlay.sheet { dismiss ->
    SheetTitle(l.name, l.people.joinToString(", "))
    MenuItem(tr("Main semula", "Play again"), R.drawable.io_play) { dismiss(); PlayerConn.play(l.songs, 0, from = l.name) }
    MenuItem(tr("Simpan jadi playlist", "Save as a playlist"), R.drawable.ic_list_plus) { dismiss(); Library.createPlaylist(l.name, l.songs); Overlay.toast(tr("Playlist dicipta", "Playlist created"), R.drawable.ic_check) }
    MenuItem(tr("Padam dari sejarah", "Delete from the history"), R.drawable.ic_trash, danger = true) { dismiss(); Library.dropSession(l) }
    MenuDivider(); l.songs.forEachIndexed { i, s -> MenuItem(s.title, null, value = s.artistText.take(20)) { dismiss(); PlayerConn.play(l.songs, i, from = l.name) } }
}
