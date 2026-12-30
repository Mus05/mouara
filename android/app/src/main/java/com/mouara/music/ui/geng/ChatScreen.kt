package com.mouara.music.ui.geng

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Lang
import com.mouara.music.core.formatTime
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.core.now
import com.mouara.music.geng.Card
import com.mouara.music.geng.ChatPrefs
import com.mouara.music.geng.Friend
import com.mouara.music.geng.Geng
import com.mouara.music.geng.Lists
import com.mouara.music.geng.Msg
import com.mouara.music.geng.Pictures
import com.mouara.music.geng.Place
import com.mouara.music.geng.Recorder
import com.mouara.music.geng.Room
import com.mouara.music.geng.Said
import com.mouara.music.geng.VoicePlayer
import com.mouara.music.geng.mentioned
import com.mouara.music.geng.shareable
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.alive.DropsLoading
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.ItemArt
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.MenuDivider
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.components.subtitleOf
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.glass.LocalBackdrop
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.screens.TopBlurBar
import com.mouara.music.ui.shell.Chrome
import com.mouara.music.ui.shell.LocalChromePadding
import com.mouara.music.ui.shell.restOnChrome
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.Playlist
import com.mouara.music.yt.Song
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val quick = listOf("❤️", "😂", "🔥", "👍", "😮", "😢")
private val moreFaces = listOf("🎶", "🎧", "💃", "🕺", "🤘", "😍", "😭", "💀", "🙏", "👏", "🎉", "💯", "👀", "🤔", "😴", "👎", "🫶", "✨")

/** Messages by the same person within this time stand under one name. */
private const val TOGETHER = 5 * 60_000L

@Composable
fun GengChatScreen(place: Place, title: String) {
    val c = M.c; val client = Geng.client ?: return; val me = client.me.orEmpty()
    val room = remember(place) { Room(client, place) }
    var count by remember(place) { mutableIntStateOf(60) }
    val said by remember(place, count) { room.messages(count) }.collectAsState(null)
    val friends by remember(place.gang) { client.friends(place.gang) }.collectAsState(emptyList())
    val who = remember(friends) { friends.associateBy { it.id } }
    val pins by remember(place) { room.pins }.collectAsState(emptyMap())
    var answering by remember(place) { mutableStateOf<Said?>(null) }; var editing by remember(place) { mutableStateOf<Said?>(null) }
    val list = rememberLazyListState(); val backdrop = rememberLayerBackdrop()
    // What was on screen stays there while older messages are fetched.
    var shown by remember(place) { mutableStateOf<List<Said>>(emptyList()) }; if (said != null) shown = said!!
    val new = shown.asReversed()
    // The bar makes room for what is being written.
    LaunchedEffect(place) { Chrome.collapsed = true; com.mouara.music.geng.Bell.quiet(place) }
    DisposableEffect(place) { onDispose { VoicePlayer.stop() } }
    val newest = shown.lastOrNull(); val scope = rememberCoroutineScope()
    val circle = remember(client) { com.mouara.music.geng.Circle(client) }; val readers by remember(place) { circle.readers(place) }.collectAsState(emptyMap()); val shows = ChatPrefs.showsReads.now()
    val channels by remember(place.gang) { client.channels(place.gang) }.collectAsState(emptyMap()); val only = channels[place.channel]?.only == true; val mayWrite = !only || who[me]?.member?.runs == true
    // Where reading stopped last time, asked before this visit counts as read.
    var stopped by remember(place) { mutableStateOf<Long?>(null) }; var toNew by remember(place) { mutableStateOf(true) }
    val old = stopped; val waiting = if (old == null || old == 0L) 0 else shown.count { it.msg.at > old && it.msg.by != me }
    ChatPrefs.blocked.now()
    LaunchedEffect(newest?.key) { if (newest != null) { if (stopped == null) stopped = runCatching { room.seen() }.getOrDefault(0L); runCatching { room.read(); if (shows) circle.haveRead(place) }; if (newest.msg.by == me || list.firstVisibleItemIndex < 3) list.animateScrollToItem(0) } }
    val oldest by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 } }
    LaunchedEffect(oldest, shown.size) { if (shown.size >= count && oldest > shown.size - 12 && count < 900) count += 60 }

    val density = LocalDensity.current
    val ime = WindowInsets.ime.getBottom(density); val typing = with(density) { ime.toDp() } > 60.dp
    var composer by remember { mutableIntStateOf(0) }
    val below = if (typing) with(density) { ime.toDp() } + 6.dp else LocalChromePadding.current + 2.dp

    val sky = skyOf(place.mark)
    Box(Modifier.fillMaxSize().then(if (sky != null) Modifier.background(sky) else Modifier)) {
        LazyColumn(
            state = list, reverseLayout = true, modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
            contentPadding = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 64.dp, bottom = below - (if (typing) 0.dp else 66.dp) + with(density) { composer.toDp() } + 10.dp),
        ) {
            item(key = "typing") { Typing(room, who) }
            itemsIndexed(new, key = { _, s -> s.key }) { i, s ->
                val before = new.getOrNull(i + 1)
                val day = before == null || !sameDay(before.msg.at, s.msg.at)
                val first = day || before!!.msg.by != s.msg.by || s.msg.at - before.msg.at > TOGETHER || s.msg.re.isNotEmpty()
                Column(Modifier.animateItem()) {
                    if (day) DayLine(s.msg.at)
                    if (waiting > 0 && old != null && s.msg.at > old && (before == null || before.msg.at <= old)) NewLine()
                    if (ChatPrefs.has(ChatPrefs.blocked, s.msg.by)) Text(tr("Mesej daripada orang yang kau sekat", "A message from somebody you blocked"), style = M.t.caption, color = c.text3, modifier = Modifier.padding(horizontal = 66.dp, vertical = 6.dp))
                    else Message(room, s, first, who, me, shown.firstOrNull { it.key == s.msg.re }?.msg, onMore = { messageSheet(room, s, who, me, s.key in pins, { answering = s; editing = null }) { editing = s; answering = null } }, mayWrite) { answering = s; editing = null }
                    // Under the last message each of them has seen.
                    if (shows) { val at = new.getOrNull(i - 1)?.msg?.at ?: Long.MAX_VALUE; val seen = readers.filter { (u, t) -> u != me && t >= s.msg.at && t < at }.keys.mapNotNull { who[it]?.person }; if (seen.isNotEmpty() && i < 12) Row(Modifier.fillMaxWidth().padding(end = 16.dp, top = 2.dp), horizontalArrangement = Arrangement.End) { Avatars(seen, 17.dp, c.bg, most = 6) } }
                }
            }
            if (said == null && shown.isEmpty()) item { Loading() }
            else if (new.isEmpty()) item { EmptyState(if (place.private_) R.drawable.ic_message_circle else R.drawable.ic_hash, if (place.private_) title else tr("Selamat datang ke #$title", "Welcome to #$title"), tr("Hantar mesej pertama, atau kongsi lagu.", "Say something first, or share a song.")) }
        }
        TopBlurBar(backdrop, { 1f }, if (place.private_) title else "# $title", true) {
            GlassIconButton(R.drawable.ic_ellipsis, { chatMenu(room, title, who, only, pins.size) { pinsSheet(pins, who) } }, size = 40.dp, iconSize = 18.dp, contentDescription = tr("Pilihan", "Options"))
            if (place.private_) Spacer(Modifier.width(8.dp))
            if (place.private_) who[place.other(me)]?.let { f -> Avatar(f.person, 36.dp, Modifier.pressable({ Nav.push(Route.GengFriend(place.gang, f.id)) }), live = f.live) }
        }
        // A long way up to where the new ones begin.
        AnimatedVisibility(toNew && waiting > 12 && oldest < waiting, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 58.dp), enter = fadeIn(), exit = fadeOut()) {
            Row(Modifier.clip(Capsule()).background(c.accent).pressable({ toNew = false; Haptic.tap(); if (count < waiting + 20) count = (waiting + 60).coerceAtMost(900); scope.launch { list.animateScrollToItem(waiting.coerceAtMost(new.size)) } }).padding(horizontal = 15.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_arrow_up), null, tint = c.onAccent, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(7.dp)); Text(tr("$waiting mesej baharu", "$waiting new messages"), style = M.t.footnote.copy(fontWeight = FontWeight.Bold), color = c.onAccent)
            }
        }
        if (!mayWrite) Text(tr("Hanya admin boleh menulis di sini", "Only admins may write here"), style = M.t.footnote, color = c.text2, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = below + 14.dp).restOnChrome())
        else CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Composer(
                room, friends.filter { it.id != me }, answering, editing, who, { answering = null; editing = null },
                Modifier.align(Alignment.BottomCenter).padding(bottom = below).then(if (typing) Modifier else Modifier.restOnChrome()).onSizeChanged { composer = it.height },
            )
        }
    }
}

@Composable
private fun NewLine() { val c = M.c; Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f).height(1.dp).background(c.accent.copy(alpha = 0.6f))); Text(tr("Baharu", "New"), style = M.t.caption.copy(fontWeight = FontWeight.Bold), color = c.accent, modifier = Modifier.padding(start = 10.dp)) } }

private fun sameDay(a: Long, b: Long): Boolean { val f = SimpleDateFormat("yyyyMMdd", Locale.US); return f.format(Date(a)) == f.format(Date(b)) }

@Composable
private fun DayLine(at: Long) {
    val c = M.c; val now = System.currentTimeMillis()
    val t = when { sameDay(at, now) -> tr("Hari ini", "Today"); sameDay(at, now - 86_400_000) -> tr("Semalam", "Yesterday"); else -> SimpleDateFormat("EEEE, d MMMM", if (Lang.ms) Locale("ms") else Locale.ENGLISH).format(Date(at)) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(0.7.dp).background(c.line)); Text(t, style = M.t.caption.copy(fontWeight = FontWeight.SemiBold), color = c.text3, modifier = Modifier.padding(horizontal = 12.dp)); Box(Modifier.weight(1f).height(0.7.dp).background(c.line))
    }
}

@Composable
private fun Message(room: Room, s: Said, first: Boolean, who: Map<String, Friend>, me: String, re: Msg?, onMore: () -> Unit, mayWrite: Boolean, onAnswer: () -> Unit) {
    val c = M.c; val m = s.msg; val f = who[m.by]; val name = f?.person?.name ?: tr("Bekas ahli", "Former member")
    val forMe = m.to.containsKey(me)
    Column(
        Modifier.fillMaxWidth().pullToAnswer(s.key, mayWrite, onAnswer).then(if (forMe) Modifier.background(c.accent.copy(alpha = 0.10f)) else Modifier).pressable({}, { Haptic.thump(); onMore() })
            .padding(start = 14.dp, end = 16.dp, top = if (first) 9.dp else 1.5.dp, bottom = 1.5.dp),
    ) {
        if (m.re.isNotEmpty()) Row(Modifier.padding(start = 52.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_reply), null, tint = c.text3, modifier = Modifier.size(13.dp).graphicsLayer { scaleX = -1f }); Spacer(Modifier.width(5.dp))
            Text(if (re == null) tr("mesej lama", "an older message") else (who[re.by]?.person?.name ?: "?") + "  " + gist(re), style = M.t.caption, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row {
            if (first) Avatar(f?.person ?: com.mouara.music.geng.Person(name), 40.dp, Modifier.pressable({ if (f != null && f.id != me) Nav.push(Route.GengFriend(room.place.gang, f.id)) }), live = f?.live) else Spacer(Modifier.width(40.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (first) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = M.t.callout.copy(fontWeight = FontWeight.Bold), color = tone(f?.person?.tone ?: 7).first, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(8.dp)); Text(clockOf(m.at), style = M.t.caption, color = c.text3)
                }
                val scale = ChatPrefs.textSize.now() / 100f
                if (m.sticker in 1..Sticker.all.size) Box(Modifier.padding(vertical = 4.dp)) { StickerView(m.sticker, 118.dp) }
                // The words next to a moment or a line only stand there for older versions.
                else if (m.text.isNotEmpty() && !(m.card?.item is Song && m.pos > 0)) {
                    // A few emoji alone are shown large.
                    val big = m.text.length <= 12 && m.text.none { it.isLetterOrDigit() || it in "?!.,()@#:;-_/\\\"'" }
                    Text(
                        remember(m.text, who, m.edited, c.accent) { dressed(m.text, who.values.map { it.person.name }, c.accent, if (m.edited) tr("  (diedit)", "  (edited)") else null, c.text3) },
                        style = M.t.body.copy(lineHeight = if (big) 44.sp else 22.sp * scale, fontSize = if (big) 36.sp else M.t.body.fontSize * scale), color = c.text,
                    )
                }
                if (m.media == Room.PIC) PictureOf(room, s)
                if (m.media == Room.VOICE) VoiceOf(room, s)
                m.card?.let { if (it.item is Song && m.pos > 0) MomentOf(it, m.pos, m.line) else CardOf(it) }
                if (m.poll.size >= 2) PollOf(room, s, me)
                val shown = if (m.poll.isEmpty()) s.reacts else s.reacts.filterKeys { !it.matches(Regex("v\\d")) }
                if (shown.isNotEmpty()) Row(Modifier.padding(top = 5.dp, bottom = 2.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    shown.entries.sortedByDescending { it.value.size }.forEach { (e, by) ->
                        val mine = me in by
                        Row(Modifier.clip(Capsule()).background(if (mine) c.accent.copy(alpha = 0.18f) else c.chip).then(if (mine) Modifier.border(1.dp, c.accent.copy(alpha = 0.6f), Capsule()) else Modifier).pressable({ Haptic.tick(); attempt { room.react(s.key, e, !mine) } }).padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(e, fontSize = 14.sp); Spacer(Modifier.width(5.dp)); Text("${by.size}", style = M.t.caption.copy(fontWeight = FontWeight.Bold), color = if (mine) c.accent else c.text2)
                        }
                    }
                }
            }
        }
    }
}

private fun gist(m: Msg) = m.text.ifEmpty { when { m.card != null -> "♪ " + m.card.item.title; m.media == Room.VOICE -> tr("Nota suara", "Voice note"); else -> tr("Gambar", "Picture") } }

/** Names that are called stand out, and links too. */
private fun dressed(text: String, names: List<String>, accent: Color, edited: String?, faint: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    names.filter { it.isNotBlank() }.forEach { n -> Regex("@" + Regex.escape(n) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).findAll(text).forEach { addStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold, background = accent.copy(alpha = 0.14f)), it.range.first, it.range.last + 1) } }
    Regex("https?://\\S+").findAll(text).forEach { m -> addLink(androidx.compose.ui.text.LinkAnnotation.Url(m.value, androidx.compose.ui.text.TextLinkStyles(SpanStyle(color = accent))), m.range.first, m.range.last + 1) }
    if (edited != null) { val at = length; append(edited); addStyle(SpanStyle(color = faint, fontSize = 11.sp), at, length) }
}

@Composable
private fun PictureOf(room: Room, s: Said) {
    val c = M.c
    val data by produceState<Pair<Boolean, String?>>(false to null, s.key) { value = true to runCatching { room.media(s.key) }.getOrNull() }
    val pic = remember(data.second) { data.second?.let(::picture) }
    Box(Modifier.padding(top = 6.dp).widthIn(max = 270.dp).fillMaxWidth().aspectRatio(s.msg.ratio.coerceIn(0.5f, 2.4f)).clip(RoundedRectangle(18.dp)).background(c.chip).pressable({ if (pic != null) Overlay.dialog { Image(pic, null, Modifier.fillMaxWidth().aspectRatio(s.msg.ratio).clip(RoundedRectangle(16.dp))) } }), contentAlignment = Alignment.Center) {
        if (pic != null) Image(pic, tr("Gambar", "Picture"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (data.first) Text(tr("Gambar ini dah dipadam (30 hari)", "This picture has been cleared (30 days)"), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(16.dp)) else DropsLoading()
    }
}

@Composable
private fun VoiceOf(room: Room, s: Said) {
    val c = M.c; val now by VoicePlayer.key.collectAsState(); val part = VoicePlayer.part.collectAsState(); val on = now == s.key
    Row(Modifier.padding(top = 6.dp).widthIn(max = 280.dp).fillMaxWidth().clip(RoundedRectangle(22.dp)).background(c.card).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(c.accent).pressable({ VoicePlayer.toggle(s.key, { room.media(s.key) }) { Overlay.toast(tr("Nota suara ini dah dipadam", "This voice note has been cleared")) } }), contentAlignment = Alignment.Center) {
            Icon(painterResource(if (on) R.drawable.io_pause else R.drawable.io_play), if (on) tr("Jeda", "Pause") else tr("Main", "Play"), tint = c.onAccent, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp)); Wave(s.msg.wave.ifEmpty { "3".repeat(40) }, { if (on) part.value else 0f }, c.accent, c.text3.copy(alpha = 0.55f), Modifier.weight(1f).height(26.dp))
        val speed by VoicePlayer.speed.collectAsState()
        if (on) Text("${speed}×".replace(".0×", "×"), style = M.t.caption.copy(fontWeight = FontWeight.Bold), color = c.accent, modifier = Modifier.pressable({ Haptic.tick(); VoicePlayer.faster() }).padding(horizontal = 9.dp, vertical = 8.dp))
        else Text(formatTime(s.msg.ms), style = M.t.caption, color = c.text2, modifier = Modifier.padding(horizontal = 8.dp))
    }
}

/** Something to play, as it stands in a message. */
@Composable
internal fun CardOf(card: Card, modifier: Modifier = Modifier) {
    val c = M.c; val i = card.item
    fun open() { when (i) {
        is Song -> PlayerConn.playRadio(i)
        is Album -> Nav.push(Route.AlbumPage(i.browseId, i)); is Artist -> Nav.push(Route.ArtistPage(i.id, i))
        is Playlist -> if (card.songs.isNotEmpty()) cardSheet(card) else Nav.push(Route.PlaylistPage(i.id, i))
        else -> Unit
    } }
    val current by NowPlaying.song.collectAsState(); val here = i is Song && current?.id == i.id
    Row(modifier.padding(top = 6.dp).widthIn(max = 320.dp).fillMaxWidth().clip(RoundedRectangle(20.dp)).background(c.card).pressable({ open() }, { if (i is Song) Actions.songMenu(i) }).padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
        ItemArt(if (i is Playlist) i.copy(local = false) else i, Modifier.size(56.dp), if (i is Artist) CircleShape else RoundedRectangle(13.dp), 226); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(i.title, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = if (here) c.accent else c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (card.songs.isNotEmpty()) tr("Playlist · ${card.songs.size} lagu", "Playlist · ${card.songs.size} songs") else subtitleOf(i), style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(36.dp).clip(CircleShape).background(c.chip), contentAlignment = Alignment.Center) { Icon(painterResource(if (i is Song) R.drawable.io_play else R.drawable.ic_chevron_right), null, tint = c.text, modifier = Modifier.size(16.dp)) }
    }
}

private fun cardSheet(card: Card) = Overlay.sheet { dismiss ->
    SheetTitle(card.item.title, tr("${card.songs.size} lagu", "${card.songs.size} songs"))
    MenuItem(tr("Main", "Play"), R.drawable.ic_play) { dismiss(); PlayerConn.play(card.songs, 0, from = card.item.title) }
    MenuItem(tr("Simpan ke pustaka aku", "Save to my library"), R.drawable.ic_list_plus) { dismiss(); Library.createPlaylist(card.item.title, card.songs); Overlay.toast(tr("Disimpan", "Saved"), R.drawable.ic_check) }
    MenuDivider()
    card.songs.take(100).forEachIndexed { i, s -> MenuItem(s.title, null, value = s.artistText.take(22)) { PlayerConn.play(card.songs, i, from = card.item.title); dismiss() } }
}

@Composable
private fun Typing(room: Room, who: Map<String, Friend>) {
    val t by remember(room) { room.typers }.collectAsState(emptyMap()); if (t.isEmpty()) return
    val now = rememberNow(1000); val names = t.filterValues { now - it < Room.TYPING }.keys.mapNotNull { who[it]?.person?.name }
    AnimatedVisibility(names.isNotEmpty(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Row(Modifier.padding(start = 20.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            DropsLoading(M.c.text2, width = 26.dp); Spacer(Modifier.width(10.dp))
            Text(if (names.size == 1) tr("${names[0]} sedang menaip…", "${names[0]} is typing…") else tr("${names.size} orang sedang menaip…", "${names.size} people are typing…"), style = M.t.footnote, color = M.c.text2)
        }
    }
}

// -------------------------------------------------------------------- writing

@Composable
private fun Composer(room: Room, others: List<Friend>, answering: Said?, editing: Said?, who: Map<String, Friend>, done: () -> Unit, modifier: Modifier) {
    val c = M.c; val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var text by rememberSaveable(room.place.mark) { mutableStateOf(ChatPrefs.draft(room.place.mark)) }
    val kept by rememberUpdatedState(if (editing == null) text else null)
    LaunchedEffect(text) { if (editing == null) { kotlinx.coroutines.delay(700); ChatPrefs.draft(room.place.mark, text) } }
    DisposableEffect(room.place.mark) { val m = room.place.mark; onDispose { kept?.let { ChatPrefs.draft(m, it) } } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(editing?.key) { editing?.let { text = it.msg.text; runCatching { focus.requestFocus() } } }
    LaunchedEffect(answering?.key) { if (answering != null) runCatching { focus.requestFocus() } }
    val rec = remember { Recorder(scope) }; var recording by remember { mutableStateOf(false) }
    DisposableEffect(room) { onDispose { rec.stop(false) } }

    fun send() {
        val t = text.trim(); if (t.isEmpty()) return
        val e = editing; val re = answering?.key.orEmpty(); text = ""; done(); Haptic.tap()
        attempt { if (e != null) room.edit(e.key, t) else room.say(t, re, to = mentioned(t, others.associate { it.id to it.person.name }, who[com.mouara.music.geng.Geng.client?.me]?.member?.runs == true)) }
    }
    fun finish(keep: Boolean) { val n = rec.stop(keep); recording = false; if (n != null) { val re = answering?.key.orEmpty(); done(); attempt { room.sayMedia(Room.VOICE, n.base64, re = re, ms = n.ms, wave = n.wave) } } else if (keep) Overlay.toast(tr("Terlalu pendek", "Too short")) }
    fun record() { VoicePlayer.stop(); if (rec.start(ctx) { finish(true) }) { recording = true; Haptic.thump() } else Overlay.toast(tr("Mikrofon tak dapat dibuka", "The microphone could not be opened")) }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) record() else Overlay.toast(tr("Mikrofon perlukan kebenaran", "The microphone needs permission")) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) { val t = text.trim(); text = ""; attempt { val p = Pictures.fit(u); if (p == null) Overlay.toast(tr("Gambar ini tak dapat dibuka", "This picture could not be opened")) else room.sayMedia(Room.PIC, p.base64, t, ratio = p.ratio) } } }

    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        // "@si" → who is meant?
        val word = text.substringAfterLast('@', "").takeIf { '@' in text && it.length < 20 && !it.contains('\n') }
        val hits = if (word == null || text.endsWith(" ") && others.any { word.trim().equals(it.person.name, true) }) emptyList() else others.filter { it.person.name.startsWith(word, true) }.take(5)
        AnimatedVisibility(hits.isNotEmpty()) {
            Row(Modifier.padding(bottom = 6.dp).glass(Capsule(), tint = c.glassTint).padding(6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                hits.forEach { f -> Row(Modifier.clip(Capsule()).pressable({ text = text.substringBeforeLast('@') + "@${f.person.name} " }).padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) { Avatar(f.person, 28.dp); Spacer(Modifier.width(7.dp)); Text(f.person.name, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text) } }
            }
        }
        Column(Modifier.fillMaxWidth().glass(RoundedRectangle(26.dp), tint = if (c.dark) Color(0xFF1C1C20).copy(0.66f) else Color.White.copy(0.70f), blur = 20.dp)) {
            val about = editing ?: answering
            AnimatedVisibility(about != null) {
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(if (editing != null) R.drawable.ic_pencil else R.drawable.ic_reply), null, tint = c.accent, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(8.dp))
                    Text(if (editing != null) tr("Edit mesej", "Editing") else (who[about?.msg?.by]?.person?.name ?: "") + "  " + (about?.msg?.let(::gist) ?: ""), style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Box(Modifier.size(32.dp).clip(CircleShape).pressable({ if (editing != null) text = ""; done() }), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_x), tr("Batal", "Cancel"), tint = c.text2, modifier = Modifier.size(15.dp)) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.Bottom) {
                if (recording) {
                    val ms by rec.ms.collectAsState(); val lv by rec.level.collectAsState()
                    RoundButton(R.drawable.ic_trash, tr("Buang", "Discard"), c.chip, c.danger) { finish(false) }
                    Row(Modifier.weight(1f).height(42.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).graphicsLayer { val k = 1f + lv * 1.3f; scaleX = k; scaleY = k }.clip(CircleShape).background(c.danger)); Spacer(Modifier.width(14.dp))
                        Text(formatTime(ms), style = M.t.body.copy(fontWeight = FontWeight.SemiBold), color = c.text); Spacer(Modifier.weight(1f)); Text(tr("Sampai 1 minit", "Up to 1 minute"), style = M.t.caption, color = c.text3)
                    }
                    RoundButton(R.drawable.ic_arrow_up, tr("Hantar", "Send"), c.accent, c.onAccent) { finish(true) }
                } else {
                    RoundButton(R.drawable.ic_plus, tr("Tambah", "Add"), c.chip, c.text) { addSheet(room, answering?.key.orEmpty(), done) { pick.launch("image/*") } }
                    Box(Modifier.weight(1f).heightIn(min = 42.dp).padding(horizontal = 12.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) Text(tr("Mesej", "Message"), style = M.t.body, color = c.text3)
                        BasicTextField(text, { text = it.take(Room.LONGEST); if (it.isNotBlank() && editing == null) attemptQuietly { room.typing() } }, maxLines = 6, textStyle = M.t.body.copy(color = c.text), cursorBrush = SolidColor(c.accent), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth().focusRequester(focus))
                    }
                    if (text.isBlank()) RoundButton(R.drawable.ic_mic, tr("Rakam nota suara", "Record a voice note"), c.chip, c.text) { if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) record() else mic.launch(Manifest.permission.RECORD_AUDIO) }
                    else RoundButton(if (editing != null) R.drawable.ic_check else R.drawable.ic_arrow_up, tr("Hantar", "Send"), c.accent, c.onAccent) { send() }
                }
            }
        }
    }
}

private fun attemptQuietly(block: suspend () -> Unit) { com.mouara.music.App.scope.launch { runCatching { block() } } }

@Composable
private fun RoundButton(icon: Int, label: String, bg: Color, ink: Color, onClick: () -> Unit) {
    Box(Modifier.size(42.dp).clip(CircleShape).background(bg).pressable(onClick), contentAlignment = Alignment.Center) { Icon(painterResource(icon), label, tint = ink, modifier = Modifier.size(19.dp)) }
}

private fun addSheet(room: Room, re: String, done: () -> Unit, picture: () -> Unit) = Overlay.sheet { dismiss ->
    val song by NowPlaying.song.collectAsState(); val lib by Library.data.collectAsState()
    SheetTitle(tr("Tambah ke chat", "Add to the chat"))
    MenuItem(tr("Gambar", "Picture"), R.drawable.ic_image) { dismiss(); picture() }
    MenuItem(tr("Stiker", "Sticker"), R.drawable.ic_droplet) { dismiss(); stickerSheet(room, re, done) }
    MenuItem(tr("Undian", "Poll"), R.drawable.ic_chart_column) { dismiss(); pollSheet(room) }
    song?.shareable()?.let { s -> MenuItem(tr("Lagu sekarang", "The current song"), R.drawable.ic_disc_3, value = s.title.take(20)) { dismiss(); attempt { room.say("", card = Card(s)) } } }
    song?.shareable()?.let { s -> val pos by NowPlaying.position.collectAsState(); MenuItem(tr("Saat lagu ini", "This moment of it"), R.drawable.ic_map_pin, value = formatTime(pos)) { dismiss(); val at = NowPlaying.position.value; attempt { room.say("🎵 ${formatTime(at)}", card = Card(s), pos = at.coerceAtLeast(1)) } } }
    MenuItem(tr("Playlist aku", "One of my playlists"), R.drawable.ic_list_music) {
        dismiss(); Overlay.sheet { close ->
            SheetTitle(tr("Kongsi playlist", "Share a playlist"))
            lib.playlists.filter { it.songs.any { s -> !s.isLocal } }.forEach { p -> MenuItem(p.name, null, value = "${p.songs.size}") { close(); attempt { room.say("", card = playlistCard(p.id, p.name, p.cover, p.songs)) } } }
            if (lib.playlists.isEmpty()) EmptyState(R.drawable.ic_list_music, tr("Belum ada playlist", "No playlists yet"))
        }
    }
}

internal fun playlistCard(id: String, name: String, cover: String?, songs: List<Song>): Card {
    val s = songs.mapNotNull { it.shareable() }.take(Lists.MOST / 4)
    return Card(Playlist(id, name, thumbnail = cover, countLabel = "${s.size}"), s)
}

// -------------------------------------------------------------------- what can be done with a message

private fun messageSheet(room: Room, s: Said, who: Map<String, Friend>, me: String, pinned: Boolean, onAnswer: () -> Unit, onEdit: () -> Unit) = Overlay.sheet { dismiss ->
    val c = M.c; var all by remember { mutableStateOf(false) }
    val runs = who[me]?.member?.runs == true
    @Composable fun faces(l: List<String>) = Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        l.forEach { e -> val mine = me in s.reacts[e].orEmpty(); Box(Modifier.size(48.dp).clip(CircleShape).background(if (mine) c.accent.copy(alpha = 0.22f) else c.chip).pressable({ Haptic.tap(); dismiss(); if (!mine) ChatPrefs.used(e); attempt { room.react(s.key, e, !mine) } }), contentAlignment = Alignment.Center) { Text(e, fontSize = 23.sp) } }
    }
    faces(remember { ChatPrefs.favourites(quick) })
    if (all) moreFaces.chunked(6).forEach { faces(it) } else Text(tr("Lagi", "More"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.accent, modifier = Modifier.align(Alignment.CenterHorizontally).pressable({ all = true }).padding(8.dp))
    MenuDivider()
    MenuItem(tr("Balas", "Reply"), R.drawable.ic_reply) { dismiss(); onAnswer() }
    if (s.msg.text.isNotEmpty()) MenuItem(tr("Salin", "Copy"), R.drawable.ic_copy) { dismiss(); Actions.copy(s.msg.text) }
    if (s.msg.by == me && s.msg.text.isNotEmpty()) MenuItem("Edit", R.drawable.ic_pencil) { dismiss(); onEdit() }
    if (!room.place.private_) MenuItem(if (pinned) tr("Buang pin", "Unpin") else "Pin", R.drawable.ic_pin) { dismiss(); attempt(if (pinned) tr("Pin dibuang", "Unpinned") else tr("Dipin", "Pinned")) { room.pin(s, !pinned) } }
    if (s.msg.by != me && !room.place.private_) MenuItem(tr("Lapor kepada admin", "Report to the admins"), R.drawable.ic_octagon_exclamation_point) { dismiss(); Overlay.confirm(tr("Lapor mesej ini?", "Report this message?"), tr("Admin geng nampak mesej ini dan nama kau.", "The gang's admins see this message and your name."), tr("Lapor", "Report")) { attempt(tr("Dilaporkan", "Reported")) { com.mouara.music.geng.Circle(com.mouara.music.geng.Geng.client!!).report(room.place.gang, room.place.channel, s) } } }
    if (s.msg.by != me) who[s.msg.by]?.let { BlockItem(it, dismiss) }
    s.reacts.filterKeys { s.msg.poll.isEmpty() || !it.matches(Regex("v\\d")) }.forEach { (e, by) -> Text("$e  " + by.joinToString(", ") { who[it]?.person?.name ?: "?" }, style = M.t.footnote, color = c.text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp)) }
    if (s.msg.by == me || (runs && !room.place.private_)) MenuItem(tr("Padam", "Delete"), R.drawable.ic_trash, danger = true) { dismiss(); Overlay.confirm(tr("Padam mesej?", "Delete the message?"), tr("Ia hilang untuk semua orang.", "It is gone for everybody."), tr("Padam", "Delete")) { attempt { room.delete(s) } } }
}

private fun pinsSheet(pins: Map<String, Msg>, who: Map<String, Friend>) = Overlay.sheet { _ ->
    SheetTitle(tr("Mesej dipin", "Pinned messages"))
    pins.values.sortedByDescending { it.at }.forEach { m ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp)) {
            who[m.by]?.let { Avatar(it.person, 34.dp) }; Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) { Text((who[m.by]?.person?.name ?: "?") + "  " + ago(m.at, System.currentTimeMillis()), style = M.t.caption, color = M.c.text2); if (m.text.isNotEmpty()) Text(m.text, style = M.t.callout, color = M.c.text); m.card?.let { CardOf(it) } }
        }
    }
}
