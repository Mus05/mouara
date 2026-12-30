package com.mouara.music.ui.geng

import com.mouara.music.ui.glass.pane
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.formatTime
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.geng.Card
import com.mouara.music.geng.ChatPrefs
import com.mouara.music.geng.Circle
import com.mouara.music.geng.Friend
import com.mouara.music.geng.Geng
import com.mouara.music.geng.GengPrefs
import com.mouara.music.geng.Place
import com.mouara.music.geng.Room
import com.mouara.music.geng.Said
import com.mouara.music.geng.shareable
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.MenuDivider
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import com.mouara.music.yt.YtItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pulled to the left a message is answered; it springs back. */
internal fun Modifier.pullToAnswer(key: String, on: Boolean, answer: () -> Unit): Modifier = if (!on) this else composed {
    var x by remember(key) { mutableFloatStateOf(0f) }; val shown by androidx.compose.animation.core.animateFloatAsState(x, androidx.compose.animation.core.spring(0.7f, 700f), label = "answer")
    val now by rememberUpdatedState(answer)
    graphicsLayer { translationX = shown }.pointerInput(key) {
        var told = false; val far = 72.dp.toPx()
        detectHorizontalDragGestures(onDragStart = { told = false }, onDragEnd = { if (x < -far) now(); x = 0f }, onDragCancel = { x = 0f }) { c, d ->
            val to = (x + d * 0.7f).coerceIn(-far * 1.4f, 0f)
            // To the right it belongs to the page (going back).
            if (to < 0f || x < 0f) { c.consume(); x = to; if (x < -far && !told) { told = true; Haptic.tap() } }
        }
    }
}

// ---------------------------------------------------------------- polls

@Composable
internal fun PollOf(room: Room, s: Said, me: String) {
    val c = M.c; val votes = s.msg.poll.indices.map { s.reacts["v$it"].orEmpty() }; val all = votes.flatMapTo(HashSet()) { it }.size
    Column(Modifier.padding(top = 6.dp).widthIn(max = 320.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        s.msg.poll.forEachIndexed { i, t ->
            val n = votes[i].size; val mine = me in votes[i]; val part by androidx.compose.animation.core.animateFloatAsState(if (all == 0) 0f else n.toFloat() / all, label = "poll")
            Box(Modifier.fillMaxWidth().height(42.dp).pane(RoundedRectangle(14.dp)).pressable({ Haptic.tick(); attempt { room.vote(s, i) } })) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(part).background(c.accent.copy(alpha = if (mine) 0.32f else 0.16f)))
                Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (mine) { Icon(painterResource(R.drawable.ic_check), null, tint = c.accent, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)) }
                    Text(t, style = M.t.callout.copy(fontWeight = if (mine) FontWeight.SemiBold else FontWeight.Medium), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Text("$n", style = M.t.callout, color = c.text2)
                }
            }
        }
        Text(tr("$all undi", "$all votes"), style = M.t.caption, color = c.text3)
    }
}

internal fun pollSheet(room: Room) = Overlay.sheet { dismiss ->
    var q by remember { mutableStateOf("") }; val l = remember { mutableStateListOf("", "") }
    SheetTitle(tr("Undian baharu", "New poll"))
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field(q, tr("Soalan", "Question")) { q = it.take(200) }
        l.forEachIndexed { i, t -> Field(t, tr("Pilihan ${i + 1}", "Choice ${i + 1}")) { v -> l[i] = v.take(60); if (i == l.lastIndex && v.isNotBlank() && l.size < Room.MOST_CHOICES) l += "" } }
        val ok = q.isNotBlank() && l.map { it.trim() }.filter { it.isNotEmpty() }.distinct().size >= 2
        AccentButton(tr("Hantar undian", "Send the poll"), R.drawable.ic_chart_column, { if (ok) { dismiss(); attempt { room.ask(q, l.toList()) } } else Overlay.toast(tr("Perlu satu soalan dan dua pilihan", "It needs a question and two choices")) }, Modifier.fillMaxWidth())
    }
    Spacer(Modifier.height(6.dp))
}

// ---------------------------------------------------------------- a moment, a line

/** Plays the song of the card from the moment it is about. */
internal fun playMoment(s: Song, pos: Long) = com.mouara.music.ui.player.playFrom(s, pos)

@Composable
internal fun MomentOf(card: Card, pos: Long, line: String) {
    val c = M.c; val s = card.item as? Song ?: return
    Column(Modifier.padding(top = 6.dp).widthIn(max = 320.dp).fillMaxWidth().clip(RoundedRectangle(20.dp)).background(Brush.linearGradient(listOf(c.accent.copy(alpha = 0.30f), c.card))).pressable({ playMoment(s, pos) }).padding(14.dp)) {
        if (line.isNotEmpty()) Text("“$line”", style = M.t.title3.copy(fontWeight = FontWeight.SemiBold), color = c.text, modifier = Modifier.padding(bottom = 12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(s.thumbnail, Modifier.size(44.dp), androidx.compose.foundation.shape.CircleShape, hdSize = 226); Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) { Text(s.title, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(s.artistText, style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Row(Modifier.clip(Capsule()).background(c.accent).padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) { Icon(painterResource(R.drawable.io_play), null, tint = c.onAccent, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(5.dp)); Text(formatTime(pos), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.onAccent) }
        }
    }
}

/** Where to? The channels of the gang that is open. */
internal fun toChannel(title: String, sub: String?, send: suspend (Room) -> Unit) {
    val client = Geng.client
    if (client == null || client.me == null) { Overlay.toast(tr("Log masuk dalam tab Geng dahulu", "Sign in on the Geng tab first"), R.drawable.ic_users); return }
    Overlay.sheet { dismiss ->
        HoldLine(); val g = currentGang(client)?.first; SheetTitle(title, sub)
        if (g == null) EmptyState(R.drawable.ic_users, tr("Belum ada geng", "No gang yet"))
        else { val ch by remember(g) { client.channels(g) }.collectAsState(emptyMap()); ch.forEach { (id, x) -> MenuItem(x.name, R.drawable.ic_hash) { dismiss(); attempt(tr("Dihantar ke #${x.name}", "Sent to #${x.name}")) { send(Room(client, Place(g, id))) } } } }
        Spacer(Modifier.height(6.dp))
    }
}

fun sendMoment(s: Song, pos: Long, line: String = "") { val x = s.shareable() ?: run { Overlay.toast(tr("Fail dari telefon tak boleh dikongsi", "Files from this phone cannot be shared")); return }
    toChannel(if (line.isEmpty()) tr("Hantar saat ini", "Send this moment") else tr("Hantar baris ini", "Send this line"), line.ifEmpty { "${s.title} · ${formatTime(pos)}" }) { r -> r.say(if (line.isEmpty()) "🎵 ${formatTime(pos)}" else "“$line”", card = Card(x), pos = pos, line = line) } }

/** Albums and artists. */
fun sendItem(i: YtItem) = toChannel(tr("Hantar ke geng", "Send to the gang"), i.title) { r -> r.say("", card = Card(i)) }

// ---------------------------------------------------------------- search, pictures, songs

internal fun searchChat(room: Room, who: Map<String, Friend>) = Overlay.sheet { _ ->
    val c = M.c; var q by remember { mutableStateOf("") }; val all = remember { mutableStateListOf<Said>() }; var done by remember { mutableStateOf(false) }
    HoldLine(); LaunchedEffect(Unit) { runCatching { room.back { all.addAll(it) } }; done = true }
    SheetTitle(tr("Cari dalam chat", "Search the chat"), if (done) tr("${all.size} mesej", "${all.size} messages") else tr("Memuatkan mesej lama…", "Loading older messages…"))
    Box(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) { Field(q, tr("Perkataan, nama atau lagu", "A word, a name or a song")) { q = it } }
    val t = q.trim(); val hits = if (t.length < 2) emptyList() else all.filter { s -> !ChatPrefs.has(ChatPrefs.blocked, s.msg.by) && (s.msg.text.contains(t, true) || s.msg.card?.item?.title?.contains(t, true) == true || (s.msg.card?.item as? Song)?.artistText?.contains(t, true) == true || who[s.msg.by]?.person?.name?.contains(t, true) == true) }.take(60)
    hits.forEach { s -> SaidRow(s, who) }
    if (t.length >= 2 && hits.isEmpty() && done) Text(tr("Tiada mesej dengan perkataan itu", "No message with that word"), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(20.dp))
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SaidRow(s: Said, who: Map<String, Friend>) {
    val c = M.c; val fmt = remember { SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()) }
    Row(Modifier.fillMaxWidth().pressable({ s.msg.card?.let { k -> val i = k.item; if (i is Song) playMoment(i, s.msg.pos) } ?: com.mouara.music.ui.components.Actions.copy(s.msg.text) }).padding(horizontal = 20.dp, vertical = 9.dp)) {
        who[s.msg.by]?.let { Avatar(it.person, 34.dp) } ?: Spacer(Modifier.size(34.dp)); Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) { Text((who[s.msg.by]?.person?.name ?: "?") + "  " + fmt.format(Date(s.msg.at)), style = M.t.caption, color = c.text2); Text(s.msg.text.ifEmpty { "♪ " + s.msg.card?.item?.title.orEmpty() }, style = M.t.callout, color = c.text, maxLines = 4, overflow = TextOverflow.Ellipsis) }
    }
}

internal fun galleryOf(room: Room) = Overlay.sheet { _ ->
    val c = M.c; val all = remember { mutableStateListOf<Said>() }; var done by remember { mutableStateOf(false) }
    HoldLine(); LaunchedEffect(Unit) { runCatching { room.back { l -> all.addAll(l.filter { it.msg.media == Room.PIC && System.currentTimeMillis() - it.msg.at < Room.KEEP_MEDIA }) } }; done = true }
    SheetTitle(tr("Gambar", "Pictures"), tr("30 hari terakhir", "The last 30 days"))
    if (!done && all.isEmpty()) Loading() else if (all.isEmpty()) EmptyState(R.drawable.ic_image, tr("Belum ada gambar", "No pictures yet"))
    all.take(90).chunked(3).forEach { row -> Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        row.forEach { s ->
            val data by produceState<String?>(null, s.key) { value = runCatching { room.media(s.key) }.getOrNull() }; val pic = remember(data) { data?.let(::picture) }
            Box(Modifier.weight(1f).aspectRatio(1f).pane(RoundedRectangle(23.dp)).pressable({ if (pic != null) Overlay.dialog { Image(pic, null, Modifier.fillMaxWidth().aspectRatio(s.msg.ratio).clip(RoundedRectangle(16.dp))) } })) { if (pic != null) Image(pic, tr("Gambar", "Picture"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    } }
    Spacer(Modifier.height(8.dp))
}

/** Every song anybody sent here, newest first, each once. */
internal suspend fun songsOf(room: Room): List<Song> { val out = LinkedHashMap<String, Song>(); room.back { l -> l.forEach { s -> s.msg.card?.let { k -> (listOfNotNull(k.item as? Song) + k.songs).forEach { out.putIfAbsent(it.id, it) } } } }; return out.values.toList() }

// ---------------------------------------------------------------- the menu of a chat

internal val skies = listOf(emptyList(), listOf(0xFF3B1D5E, 0xFF120A24), listOf(0xFF0F4C5C, 0xFF06151B), listOf(0xFF6B2737, 0xFF1A0A10), listOf(0xFF1F4D2B, 0xFF08150C), listOf(0xFF5C3A12, 0xFF170E05), listOf(0xFF1E3A8A, 0xFF080F24))
@Composable
internal fun skyOf(mark: String): Brush? { ChatPrefs.skiesFlow.now(); val s = skies.getOrNull(ChatPrefs.sky(mark))?.takeIf { it.isNotEmpty() } ?: return null; val a = if (M.c.dark) 0.85f else 0.22f; return Brush.verticalGradient(s.map { Color(it).copy(alpha = a) }) }

internal fun chatMenu(room: Room, title: String, who: Map<String, Friend>, only: Boolean, pins: Int, openPins: () -> Unit) = Overlay.sheet { dismiss ->
    val c = M.c; val p = room.place; val me = Geng.client?.me.orEmpty(); val runs = who[me]?.member?.runs == true
    SheetTitle(if (p.private_) title else "# $title")
    if (pins > 0) MenuItem(tr("Mesej dipin", "Pinned messages"), R.drawable.ic_pin, value = "$pins") { dismiss(); openPins() }
    MenuItem(tr("Cari dalam chat", "Search the chat"), R.drawable.ic_search) { dismiss(); searchChat(room, who) }
    MenuItem(tr("Gambar", "Pictures"), R.drawable.ic_image) { dismiss(); galleryOf(room) }
    MenuItem(tr("Main semua lagu di sini", "Play every song in here"), R.drawable.io_play) { dismiss(); attempt { val l = songsOf(room); if (l.isEmpty()) Overlay.toast(tr("Belum ada lagu di sini", "No songs in here yet")) else PlayerConn.play(l, 0, from = "# $title") } }
    MenuItem(tr("Jadikan semua lagu playlist", "Make a playlist of all songs"), R.drawable.ic_list_plus) { dismiss(); attempt { val l = songsOf(room); if (l.isEmpty()) Overlay.toast(tr("Belum ada lagu di sini", "No songs in here yet")) else { Library.createPlaylist(title, l); Overlay.toast(tr("Playlist dengan ${l.size} lagu dicipta", "Playlist with ${l.size} songs created"), R.drawable.ic_check) } } }
    MenuDivider()
    ChatPrefs.muted.now(); val mute = ChatPrefs.has(ChatPrefs.muted, p.mark)
    MenuItem(tr("Senyapkan", "Mute"), if (mute) R.drawable.ic_check else R.drawable.ic_bell_off, value = if (mute) tr("Tiada notifikasi", "No notifications") else null) { Haptic.tick(); ChatPrefs.flip(ChatPrefs.muted, p.mark) }
    if (runs && !p.private_) MenuItem(tr("Hanya admin boleh menulis", "Only admins may write"), if (only) R.drawable.ic_check else R.drawable.ic_shield) { dismiss(); attempt(if (only) tr("Semua boleh menulis", "Everybody may write") else tr("Channel pengumuman", "An announcement channel")) { Circle(Geng.client!!).announce(p.gang, p.channel, !only) } }
    Text(tr("Latar chat ini", "Background of this chat"), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(start = 20.dp, top = 12.dp))
    ChatPrefs.skiesFlow.now(); val sky = ChatPrefs.sky(p.mark)
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) { skies.forEachIndexed { i, s -> Box(Modifier.size(38.dp).clip(CircleShape).background(if (s.isEmpty()) Brush.linearGradient(listOf(c.chip, c.chip)) else Brush.linearGradient(s.map { Color(it) })).pressable({ Haptic.tick(); ChatPrefs.sky(p.mark, i) }), contentAlignment = Alignment.Center) { if (i == sky) Icon(painterResource(R.drawable.ic_check), null, tint = if (s.isEmpty()) c.text else Color.White, modifier = Modifier.size(17.dp)) } } }
    val size = ChatPrefs.textSize.now()
    com.mouara.music.ui.components.SliderBlock(tr("Saiz teks", "Text size"), "$size%", size.toFloat(), 80f..150f) { ChatPrefs.textSize.value = (it / 5).toInt() * 5 }
    if (p.private_) who[p.other(me)]?.let { f -> BlockItem(f, dismiss) }
    Spacer(Modifier.height(6.dp))
}

@Composable
internal fun BlockItem(f: Friend, done: () -> Unit) {
    ChatPrefs.blocked.now(); val on = ChatPrefs.has(ChatPrefs.blocked, f.id)
    MenuItem(if (on) tr("Buang sekatan ${f.person.name}", "Unblock ${f.person.name}") else tr("Sekat ${f.person.name}", "Block ${f.person.name}"), R.drawable.ic_ban, danger = !on) {
        done()
        if (on) ChatPrefs.flip(ChatPrefs.blocked, f.id) else Overlay.confirm(tr("Sekat ${f.person.name}?", "Block ${f.person.name}?"), tr("Mesejnya disorok dan tiada notifikasi daripadanya di telefon ini. Dia tidak diberitahu, dan masih nampak mesej kau.", "Their messages are hidden and make no notification on this phone. They are not told, and can still see yours."), tr("Sekat", "Block")) { ChatPrefs.flip(ChatPrefs.blocked, f.id) }
    }
}

internal fun chatSettings() = Overlay.sheet { _ ->
    SheetTitle(tr("Tetapan chat", "Chat settings")); val quiet = ChatPrefs.quietOn.now(); val reads = ChatPrefs.showsReads.now(); val hours = (0..23).map { it to "%02d:00".format(it) }
    MenuItem(tr("Jangan ganggu ikut jadual", "Do not disturb, by the clock"), if (quiet) R.drawable.ic_check else null, tint = M.c.accent) { Haptic.tick(); ChatPrefs.quietOn.value = !quiet }
    if (quiet) { MenuItem(tr("Dari", "From"), R.drawable.ic_moon, value = "%02d:00".format(ChatPrefs.quietFrom.now())) { Overlay.choose(tr("Dari", "From"), hours, ChatPrefs.quietFrom.value) { ChatPrefs.quietFrom.value = it } }; MenuItem(tr("Hingga", "Until"), R.drawable.ic_sun, value = "%02d:00".format(ChatPrefs.quietTo.now())) { Overlay.choose(tr("Hingga", "Until"), hours, ChatPrefs.quietTo.value) { ChatPrefs.quietTo.value = it } } }
    MenuItem(tr("Tunjuk aku dah baca", "Show that I have read"), if (reads) R.drawable.ic_check else null, value = if (reads) null else tr("Kau pun tak nampak", "You don't see others' either"), tint = M.c.accent) { Haptic.tick(); ChatPrefs.showsReads.value = !reads }
    Spacer(Modifier.height(6.dp))
}
