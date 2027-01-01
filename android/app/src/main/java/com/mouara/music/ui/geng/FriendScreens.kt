package com.mouara.music.ui.geng

import com.mouara.music.ui.screens.card
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.formatMinutes
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.geng.Geng
import com.mouara.music.geng.Lists
import com.mouara.music.geng.Match
import com.mouara.music.geng.Place
import com.mouara.music.geng.Room
import com.mouara.music.geng.now
import com.mouara.music.geng.shareable
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.MenuDivider
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Mosaic
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.screens.CollectionScreen
import com.mouara.music.ui.screens.Group
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song

@Composable
fun GengFriendScreen(g: String, id: String) {
    val c = M.c; val client = Geng.client ?: return; val me = client.me.orEmpty()
    val friends by remember(g) { client.friends(g) }.collectAsState(null)
    val lists = remember(client) { Lists(client) }
    val shared by remember(g, id) { lists.of(g, id) }.collectAsState(null); val tastes by remember(g) { lists.tastes(g) }.collectAsState(emptyMap())
    val f = friends?.firstOrNull { it.id == id }; val now = rememberNow(20_000)
    LargeTitleScreen(f?.person?.name ?: "", actions = {}, header = {}) {
        if (f == null) { item { if (friends == null) Loading() else EmptyState(R.drawable.ic_user, tr("Dia dah tiada dalam geng ini", "No longer in this gang")) }; return@LargeTitleScreen }
        item(key = "head") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(f.person, 112.dp, live = f.live)
                Spacer(Modifier.height(14.dp)); Text(f.person.name, style = M.t.title1, color = c.text, textAlign = TextAlign.Center)
                if (f.person.bio.isNotBlank()) Text(f.person.bio, style = M.t.subhead, color = c.text2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                if (!f.live.listening) Text(statusOf(f.copy(person = f.person.copy(bio = "")), now), style = M.t.footnote, color = if (f.live.on) Online else c.text3, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(16.dp))
                AccentButton(tr("Mesej", "Message"), R.drawable.ic_message_circle, { Nav.push(Route.GengChat(Place.between(g, me, id), f.person.name)) }, Modifier.fillMaxWidth(), filled = !f.live.listening)
            }
        }
        if (f.live.listening) item(key = "live") { ListeningCard(g, f, friends.orEmpty().filter { it.live.on && it.live.with == id }.map { it.person }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()) { f.live.song?.let { Actions.songMenu(it) } } }

        val a = tastes[me]; val b = tastes[id]
        if (a != null && b != null) item(key = "match") {
            val p = remember(a, b) { Match.percent(a, b) }; val common = remember(a, b) { Match.common(a, b).take(4) }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().card(RoundedRectangle(26.dp)).padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ring(p ?: 0, f.person.tone, Modifier.size(84.dp)) { Text(if (p == null) "?" else "$p%", style = M.t.title3.copy(fontWeight = FontWeight.SemiBold), color = c.text) }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(when { p == null -> tr("Belum cukup data", "Not enough yet"); p >= 75 -> tr("Kembar muzik", "Musical twins"); p >= 45 -> tr("Selera yang serasi", "A good match"); p >= 20 -> tr("Ada yang sama", "Some in common"); else -> tr("Dunia berbeza", "Worlds apart") }, style = M.t.headline, color = c.text)
                        Text(if (common.isEmpty()) tr("Dengar lagi, nanti kita bandingkan", "Listen some more and compare") else tr("Sama-sama suka ", "You both like ") + common.joinToString(", "), style = M.t.footnote, color = c.text2, maxLines = 3)
                    }
                }
                val mix = remember(a, b) { Match.blend(a, b) }
                if (mix.size >= 6) { Spacer(Modifier.height(16.dp)); AccentButton(tr("Main mix kau dan ${f.person.name}", "Play a mix of you two"), R.drawable.ic_blend, { PlayerConn.play(mix, 0, from = tr("Kau + ${f.person.name}", "You + ${f.person.name}")) }, Modifier.fillMaxWidth()) }
            }
        }

        item(key = "pl-t") { SectionHeader(tr("Playlist ${f.person.name}", "${f.person.name}'s playlists")) }
        val l = shared
        if (l.isNullOrEmpty()) item(key = "pl-none") { Text(if (l == null) "…" else tr("Belum ada playlist yang dikongsi", "No shared playlists yet"), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 20.dp)) }
        else item(key = "pl") { Group { l.forEach { (pid, x) ->
            Line({ if (x.covers.size == 4) Mosaic(x.covers, Modifier.size(52.dp), RoundedRectangle(12.dp), 226) else Artwork(x.covers.firstOrNull(), Modifier.size(52.dp), RoundedRectangle(12.dp), 226) },
                if (pid == Geng.LIKED) tr("Lagu disukai", "Liked songs") else x.name, "${x.count} " + tr("lagu", "songs"), onClick = { Nav.push(Route.GengList(g, id, pid, x.name)) }) { Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.size(18.dp)) }
        } } }
        if (b != null && b.artists.isNotEmpty()) {
            item(key = "ar-t") { SectionHeader(tr("Paling kerap didengar", "Listens to most")) }
            item(key = "ar") { Group { b.artists.take(5).forEachIndexed { i, x -> Line({ Text("${i + 1}", style = M.t.headline, color = c.text3, modifier = Modifier.width(24.dp)) }, x.name, formatMinutes(x.w * 1000), onClick = { }) } } }
        }
    }
}

/** A percentage as a ring that fills when it is first seen. */
@Composable
private fun Ring(p: Int, tone: Int, modifier: Modifier, content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }; LaunchedEffect(p) { a.animateTo(p / 100f, tween(if (com.mouara.music.core.Fx.moves) 1100 else 0, easing = FastOutSlowInEasing)) }
    val off = M.c.chip; val (x, y) = tone(tone)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 8.dp.toPx(); val at = Offset(w / 2, w / 2); val s = Size(size.width - w, size.height - w)
            drawArc(off, 0f, 360f, false, at, s, style = Stroke(w)); if (a.value > 0.004f) drawArc(Brush.linearGradient(listOf(x, y)), -90f, 360f * a.value, false, at, s, style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

/** A friend's playlist, or one of the gang ([user] is empty). */
@Composable
fun GengListScreen(r: Route.GengList) {
    val client = Geng.client ?: return; val lists = remember(client) { Lists(client) }; val gang = r.user.isEmpty()
    val friends by remember(r.gang) { client.friends(r.gang) }.collectAsState(emptyList())
    val slots by remember(r) { if (gang) lists.gangSongs(r.gang, r.id) else kotlinx.coroutines.flow.flowOf(null) }.collectAsState(null)
    val theirs by remember(r) { if (gang) kotlinx.coroutines.flow.flowOf(null) else lists.follow(r.gang, r.user, r.id) }.collectAsState(null)
    val infos by remember(r.gang) { lists.gang(r.gang) }.collectAsState(emptyMap())
    val songs = if (gang) slots?.map { it.song } else theirs
    val name = if (r.id == Geng.LIKED) tr("Lagu disukai", "Liked songs") else infos[r.id]?.name ?: r.name
    val all = songs.orEmpty(); val time = all.sumOf { (it.durationSec ?: 0) * 1000L }
    val by = slots.orEmpty().groupingBy { it.slot.by }.eachCount().entries.sortedByDescending { it.value }.mapNotNull { e -> friends.firstOrNull { it.id == e.key }?.person?.name }
    CollectionScreen(
        title = name, art = all.firstOrNull { it.thumbnail != null }?.thumbnail,
        line1 = if (gang) by.take(3).joinToString(", ").ifEmpty { tr("Playlist geng", "Gang playlist") } else friends.firstOrNull { it.id == r.user }?.person?.name, onLine1 = null,
        line2 = "${all.size} " + tr("lagu", "songs") + if (time > 60_000) " · " + formatMinutes(time) else "",
        covers = remember(all) { com.mouara.music.ui.components.fourCovers(all) }, description = null, songs = all, numbered = false,
        onMore = { listSheet(r, lists, name, all, gang, infos[r.id]?.by == client.me || friends.firstOrNull { it.id == client.me }?.member?.runs == true) },
        loading = songs == null, error = false, onRetry = {},
        onSongMore = { s ->
            val slot = slots?.firstOrNull { it.song.id == s.id }
            Actions.songMenu(s, extra = if (slot == null) null else Triple(tr("Buang dari playlist geng", "Remove from the gang playlist"), R.drawable.ic_trash) { attempt { lists.removeFromGangList(r.gang, r.id, slot.key) } })
        },
        trailingItems = {
            if (songs != null && all.isEmpty()) item { EmptyState(R.drawable.ic_list_plus, tr("Playlist kosong", "Empty playlist"), if (gang) tr("Tambah lagu melalui menu ⋯ pada mana-mana lagu, kemudian Hantar ke geng.", "Add songs from the ⋯ menu on any song, then Send to the gang.") else null) }
        },
    )
}

private fun listSheet(r: Route.GengList, lists: Lists, name: String, songs: List<Song>, gang: Boolean, may: Boolean) = Overlay.sheet { dismiss ->
    SheetTitle(name, "${songs.size} " + tr("lagu", "songs"))
    MenuItem(tr("Main seterusnya", "Play next"), R.drawable.ic_list_ordered) { dismiss(); PlayerConn.playNext(songs) }
    MenuItem(tr("Tambah ke barisan", "Add to queue"), R.drawable.ic_list_music) { dismiss(); PlayerConn.enqueue(songs) }
    MenuItem(tr("Simpan ke pustaka aku", "Save to my library"), R.drawable.ic_copy) { dismiss(); Library.createPlaylist(name, songs); Overlay.toast(tr("Disimpan", "Saved"), R.drawable.ic_check) }
    if (gang) {
        MenuItem(tr("Tambah dari playlist aku", "Add from my playlists"), R.drawable.ic_plus) {
            dismiss(); Overlay.sheet { close -> val lib by Library.data.collectAsState()
                SheetTitle(tr("Tambah dari", "Add from"))
                lib.playlists.forEach { p -> MenuItem(p.name, null, value = "${p.songs.size}") { close(); attempt { val n = lists.addToGangList(r.gang, r.id, p.songs); Overlay.toast(tr("$n lagu ditambah", "$n songs added"), R.drawable.ic_check) } } }
            }
        }
        if (may) { MenuDivider()
            MenuItem(tr("Tukar nama", "Rename"), R.drawable.ic_pencil) { dismiss(); Overlay.prompt(tr("Nama playlist", "Playlist name"), "", name) { n -> attempt { lists.renameGangList(r.gang, r.id, n) } } }
            MenuItem(tr("Padam playlist", "Delete playlist"), R.drawable.ic_trash, danger = true) { dismiss(); Overlay.confirm(tr("Padam playlist geng?", "Delete the gang playlist?"), tr("$name hilang untuk semua orang.", "$name is gone for everybody."), tr("Padam", "Delete")) { attempt { lists.deleteGangList(r.gang, r.id); Nav.pop() } } }
        }
    }
}

@Composable
fun GengChartScreen(g: String) {
    val c = M.c; val client = Geng.client ?: return
    val friends by remember(g) { client.friends(g) }.collectAsState(emptyList()); val tastes by remember(g) { Lists(client).tastes(g) }.collectAsState(null)
    val chart = remember(tastes) { Match.chart(tastes.orEmpty(), client.cloud.now()) }; val songs = chart.map { it.first }; val title = tr("Carta geng", "Gang chart")
    LargeTitleScreen(title, actions = {}) {
        if (tastes == null) { item { Loading() }; return@LargeTitleScreen }
        if (chart.isEmpty()) { item { EmptyState(R.drawable.ic_trophy, tr("Belum ada carta", "No chart yet"), tr("Carta dibina daripada lagu yang geng dengar dalam 7 hari ini.", "It is made from what the gang plays in these 7 days.")) }; return@LargeTitleScreen }
        item(key = "top") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().card(RoundedRectangle(26.dp)).padding(18.dp)) {
                Text(tr("Paling banyak mendengar minggu ini", "Listened the most this week"), style = M.t.footnote, color = c.text2); Spacer(Modifier.height(12.dp))
                val best = tastes.orEmpty().filterValues { it.weekMs > 0 && client.cloud.now() - it.at < 7L * 86_400_000 }.entries.sortedByDescending { it.value.weekMs }.take(3); val most = best.firstOrNull()?.value?.weekMs ?: 1
                best.forEach { (u, t) -> val f = friends.firstOrNull { it.id == u } ?: return@forEach
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(f.person, 34.dp); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row { Text(f.person.name, style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold), color = c.text, modifier = Modifier.weight(1f)); Text(formatMinutes(t.weekMs), style = M.t.footnote, color = c.text2) }
                            Spacer(Modifier.height(5.dp)); Box(Modifier.fillMaxWidth(t.weekMs.toFloat() / most).height(6.dp).clip(RoundedRectangle(3.dp)).background(toneBrush(f.person.tone)))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp)); AccentButton(tr("Main carta", "Play the chart"), R.drawable.ic_play, { PlayerConn.play(songs, 0, from = title) }, Modifier.fillMaxWidth())
            }
        }
        itemsIndexed(chart, key = { _, x -> x.first.id }) { i, (s, by) ->
            SongRow(s, { PlayerConn.play(songs, i, from = title) }, index = i + 1, showArt = true, subtitle = s.artistText, onMore = { Actions.songMenu(s) }, trailing = { Avatars(by.keys.mapNotNull { u -> friends.firstOrNull { it.id == u }?.person }, 24.dp, c.bg, most = 3) })
        }
    }
}

/** "Send to the gang": into a channel, or onto one of the gang's playlists. */
internal fun sendSheet(songs: List<Song>) {
    val client = Geng.client; val ok = songs.mapNotNull { it.shareable() }
    if (client == null || client.me == null) { Overlay.toast(tr("Log masuk dalam tab Geng dahulu", "Sign in on the Geng tab first"), R.drawable.ic_users); return }
    if (ok.isEmpty()) { Overlay.toast(tr("Fail dari telefon tak boleh dikongsi", "Files from this phone cannot be shared")); return }
    Overlay.sheet { dismiss ->
        HoldLine()
        val here = currentGang(client); val g = here?.first
        SheetTitle(tr("Hantar ke geng", "Send to the gang"), if (ok.size == 1) ok[0].title else "${ok.size} " + tr("lagu", "songs"))
        if (g == null) EmptyState(R.drawable.ic_users, tr("Belum ada geng", "No gang yet"))
        else {
            val channels by remember(g) { client.channels(g) }.collectAsState(emptyMap()); val lists by remember(g) { Lists(client).gang(g) }.collectAsState(emptyMap())
            channels.forEach { (id, ch) -> MenuItem(ch.name, R.drawable.ic_hash) { dismiss(); attempt(tr("Dihantar ke #${ch.name}", "Sent to #${ch.name}")) { val room = Room(client, Place(g, id)); if (ok.size == 1) room.say("", card = com.mouara.music.geng.Card(ok[0])) else room.say("", card = playlistCard("mix", tr("${ok.size} lagu", "${ok.size} songs"), ok[0].thumbnail, ok)) } } }
            if (lists.isNotEmpty()) MenuDivider()
            lists.forEach { (id, l) -> MenuItem(l.name, R.drawable.ic_list_plus, value = tr("Playlist geng", "Gang playlist")) { dismiss(); attempt { val n = Lists(client).addToGangList(g, id, ok); Overlay.toast(if (n == 0) tr("Dah ada dalam ${l.name}", "Already in ${l.name}") else tr("Ditambah ke ${l.name}", "Added to ${l.name}"), R.drawable.ic_check) } } }
        }
        Spacer(Modifier.height(6.dp))
    }
}
