package com.mouara.music.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Opt
import com.mouara.music.core.formatTime
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.Mix
import com.mouara.music.data.Mixes
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.alive.DayPart
import com.mouara.music.ui.alive.VibeRow
import com.mouara.music.ui.alive.dayPart
import com.mouara.music.ui.alive.greetingFor
import com.mouara.music.ui.components.AppIconArt
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SoftChip
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.components.subtitleOf
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.glass.glassEdge
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.shell.LocalChromePadding
import com.mouara.music.ui.shell.LocalDesk
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.poster
import com.mouara.music.yt.Chip
import com.mouara.music.yt.Mood
import com.mouara.music.yt.Page
import com.mouara.music.yt.ShelfStyle
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import com.mouara.music.yt.YtItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Home (6.0), as on the PC: the greeting, what suits the hour and one shelf fill the screen, over the cover of the song. The names
 * of the other shelves stand in a line above it. The covers of a shelf stand like the backs of records; the one in front is open,
 * and a finger that pulls the shelf along opens one after another.
 */

/** One record on the shelf. */
internal class Strip(val key: String, val title: String, val sub: String, val art: String?, val menu: (() -> Unit)?, val play: (() -> Unit)?, val open: () -> Unit)
internal class Rack(val key: String, val title: String, val strips: List<Strip>, val count: String)

private object Stage {
    /** The chosen shelf and the record that stood open on each, also when one comes back to the page. */
    var rack by mutableStateOf<String?>(null)
    val opened = HashMap<String, Int>()
    val chip = mutableStateOf<Chip?>(null)
    val mixes = mutableStateOf<List<Mix>>(emptyList())
}

internal class HomeData(val racks: List<Rack>, val hour: List<Song>, val chips: List<Chip>, val load: LoadHandle<Page>)

@Composable
internal fun homeData(): HomeData {
    val chip by Stage.chip
    val load = rememberLoad("home:${chip?.params}") {
        // The first page is short for guests; pull a couple of continuations right away.
        var page = YouTube.home(params = chip?.params); var n = 0
        while (page.continuation != null && page.shelves.size < 12 && n < 4) { val more = runCatching { YouTube.home(continuation = page.continuation) }.getOrNull() ?: break; page = Page(page.shelves + more.shelves, page.chips.ifEmpty { more.chips }, more.continuation); n++ }
        page
    }
    val lib by Library.data.collectAsState(); val page = (load.value as? Load.Ok)?.value; var mixes by Stage.mixes; val scope = rememberCoroutineScope()
    // Goes through the whole history, so it is worked out aside; meanwhile the last ones stay.
    LaunchedEffect(lib.history.size / 5, lib.liked.size / 5) { mixes = withContext(Dispatchers.Default) { Mixes.build(lib) } }
    val recent = remember(lib.history.size, lib.history.firstOrNull()?.at) { Library.recentSongs(24) }
    val hidden = Fx.homeHidden.now().split(',').toSet(); val order = homeOrder(Opt.homeOrder.now()); val pinsOn = Opt.homePins.now(); val words = tr("ms", "en")
    val pinned = remember(lib.pins, lib.playlists, lib.savedPlaylists, lib.albums, lib.artists, pinsOn) { if (!pinsOn || lib.pins.isEmpty()) emptyList() else { val all = (lib.playlists.map { it.asPlaylist() } + lib.savedPlaylists + lib.albums + lib.artists).associateBy { it.key }; lib.pins.mapNotNull { all[it] } } }
    val racks = remember(page, mixes, recent, hidden, order, pinned, words) {
        val out = ArrayList<Rack>(); val quick = page?.shelves?.firstOrNull { it.style == ShelfStyle.QuickPicks }
        fun rack(k: String, title: String, l: List<YtItem>) { val good = l.filter { it !is Mood && it.thumbnail != null }; if (good.size >= 3 || (good.isNotEmpty() && k == "pins")) out += Rack(k, title, good.distinctBy { it.key }.take(40).map { strip(it, good, title) }, countOf(good)) }
        order.forEach { part -> when (part) {
            "keep" -> if (chip == null && "keep" !in hidden) rack("keep", tr("Baru didengar", "Just heard"), recent)
            "pins" -> if (chip == null) rack("pins", tr("Disemat", "Pinned"), pinned)
            "quick" -> if (quick != null && "quick" !in hidden) rack("quick", quick.title, quick.items)
            "mixes" -> if (mixes.isNotEmpty() && chip == null && "mixes" !in hidden) out += Rack("mixes", tr("Dicipta untuk kau", "Made for you"), mixes.map { m -> val go = { playMix(m, scope) }; Strip("mix-" + m.key, m.title, m.sub, m.covers.firstOrNull(), null, go, go) }, tr("${mixes.size} mix", "${mixes.size} mixes"))
            "shelves" -> if ("shelves" !in hidden) page?.shelves?.filter { it !== quick }?.forEachIndexed { i, s -> rack("yt$i-${s.title}", s.title, s.items) }
        } }
        out.distinctBy { it.title }
    }
    val quickSongs = remember(page) { page?.shelves?.flatMap { it.items }?.filterIsInstance<Song>()?.distinctBy { it.id }.orEmpty() }
    val hour = remember(mixes, recent, quickSongs) { mixes.firstOrNull { it.key == "hour" }?.own?.takeIf { it.size >= 6 } ?: (recent.take(8) + quickSongs).distinctBy { it.id }.take(30) }
    return HomeData(racks, hour, page?.chips.orEmpty(), load)
}

private fun countOf(l: List<YtItem>): String { val n = l.distinctBy { it.key }.size; return when { l.all { it is Song } -> tr("$n lagu", if (n == 1) "1 song" else "$n songs"); l.all { it is com.mouara.music.yt.Artist } -> tr("$n artis", "$n artists"); l.all { it is com.mouara.music.yt.Playlist } -> "$n playlist"; l.all { it is com.mouara.music.yt.Album } -> "$n album"; else -> tr("$n pilihan", "$n items") } }

private fun strip(it: YtItem, all: List<YtItem>, from: String) = Strip(it.key, it.title, subtitleOf(it), it.thumbnail, { longPress(it) }, if (it is Song) ({ open(it, all, from) }) else null) { open(it, all, from) }

private fun playMix(m: Mix, scope: CoroutineScope) {
    Overlay.toast(tr("Menyusun ${m.title}…", "Putting ${m.title} together…"), m.icon)
    scope.launch { val songs = runCatching { Mixes.songs(m) }.getOrDefault(m.own); if (songs.isNotEmpty()) PlayerConn.play(songs, 0, from = m.title) else Overlay.toast(tr("Tak dapat susun mix. Semak internet.", "Could not build the mix. Check the internet.")) }
}

/** How high the records stand on a screen of this height, lying on its side. */
internal fun deskShelf(h: Dp): Dp = (h * 0.268f).coerceIn(118.dp, 320.dp)

/** Lying on its side Home is the one of the PC: nothing scrolls down, everything fills the screen. */
@Composable
internal fun HomeDesk() {
    val d = homeData(); val c = M.c; val hidden = Fx.homeHidden.now().split(',').toSet(); val song by NowPlaying.song.collectAsState(); val lib by Library.data.collectAsState()
    val rack = d.racks.firstOrNull { it.key == Stage.rack } ?: d.racks.firstOrNull { it.key != "keep" } ?: d.racks.firstOrNull()
    if (song == null && lib.history.isEmpty()) com.mouara.music.ui.glass.HeroPicture(rack?.strips?.getOrNull(1)?.art ?: rack?.strips?.firstOrNull()?.art)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val h = maxHeight; val shelf = deskShelf(h); val low = h < 640.dp; val big = if (low) (h.value * 0.090f).coerceIn(38f, 58f) else (h.value * 0.104f).coerceIn(58f, 118f)
        Column(Modifier.fillMaxSize().padding(top = com.mouara.music.ui.shell.TopHeight + if (low) 0.dp else h * 0.03f, bottom = LocalChromePadding.current)) {
            if ("greet" !in hidden) Greeting(d.hour, big, Modifier.padding(start = 18.dp), tight = low) else Spacer(Modifier.height(1.dp))
            Spacer(Modifier.weight(1f))
            when {
                rack != null -> { ShelfNames(d.racks, rack); Spacer(Modifier.height(if (low) 5.dp else 11.dp)); key(rack.key) { Records(rack, shelf) } }
                d.load.value is Load.Err -> Row(Modifier.padding(start = 18.dp, bottom = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Tak dapat sambung. Semak internet kau.", "Can't connect. Check your connection."), style = M.t.callout, color = c.text2); Spacer(Modifier.width(16.dp)); SmallPill(tr("Cuba lagi", "Try again"), R.drawable.ic_refresh_cw) { d.load.reload() }
                }
                else -> Waiting(shelf)
            }
        }
    }
}

@Composable
fun HomeStage() {
    val d = homeData(); val c = M.c; val hidden = Fx.homeHidden.now().split(',').toSet(); val state = rememberLazyListState()
    val song by NowPlaying.song.collectAsState(); val lib by Library.data.collectAsState()
    val rack = d.racks.firstOrNull { it.key == Stage.rack } ?: d.racks.firstOrNull { it.key != "keep" } ?: d.racks.firstOrNull()
    // A new phone has nothing played yet: the first record of the shelf gives the picture.
    if (song == null && lib.history.isEmpty()) com.mouara.music.ui.glass.HeroPicture(rack?.strips?.getOrNull(1)?.art ?: rack?.strips?.firstOrNull()?.art)
    Veil(state)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val h = maxHeight; val w = maxWidth; val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val shelf = (h * 0.25f).coerceIn(150.dp, 300.dp); val big = min(h.value * 0.072f, w.value * 0.158f).coerceIn(40f, 84f)
        // All of it stands above the bar at the foot, whatever the height; where that is too little, the page scrolls.
        val room = h - top - 8.dp - LocalChromePadding.current - 6.dp
        LargeTitleScreen("Mouara", state = state, onRefresh = { d.load.refresh() }, actions = { HomeSigns() }, header = {
            Column(Modifier.fillMaxWidth().heightIn(min = room)) {
                Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 18.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIconArt(Modifier.pressable({ Nav.push(Route.Settings) }), size = 30.dp); Spacer(Modifier.width(10.dp))
                    Text("Mouara", style = poster(20f, 600), color = Color.White, modifier = Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { HomeSigns() }
                }
                Spacer(Modifier.weight(1f))
                if ("greet" !in hidden) Greeting(d.hour, big, Modifier.padding(horizontal = Side))
                Spacer(Modifier.height(22.dp))
                when {
                    rack != null -> { ShelfNames(d.racks, rack); Spacer(Modifier.height(10.dp)); key(rack.key) { Records(rack, shelf) } }
                    d.load.value is Load.Err -> Row(Modifier.padding(horizontal = Side).padding(bottom = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Tak dapat sambung. Semak internet kau.", "Can't connect. Check your connection."), style = M.t.callout, color = c.text2, modifier = Modifier.weight(1f)); Spacer(Modifier.width(14.dp)); SmallPill(tr("Cuba lagi", "Try again"), R.drawable.ic_refresh_cw) { d.load.reload() }
                    }
                    else -> Waiting(shelf)
                }
            }
        }) {
            // Nothing of it shines through the glass at the foot before the page is scrolled.
            fun Modifier.comes() = graphicsLayer { alpha = if (state.firstVisibleItemIndex > 0) 1f else (state.firstVisibleItemScrollOffset / 90.dp.toPx()).coerceIn(0f, 1f) }
            item(key = "next") { NextCard(Modifier.comes().padding(horizontal = 16.dp).padding(top = 20.dp)) }
            if ("vibes" !in hidden) item(key = "vibes") { Box(Modifier.comes().padding(top = 8.dp)) { VibeRow() } }
        }
    }
}

/** The margin of the page. */
private val Side: Dp @Composable get() = if (LocalDesk.current) 18.dp else 20.dp

@Composable
private fun HomeSigns() {
    GlassIconButton(R.drawable.ic_mic, { Nav.push(Route.Identify) }, size = 42.dp, iconSize = 18.dp, contentDescription = tr("Kenal lagu", "Identify a song")); ProfileButton()
}

/** The picture behind the page steps back as the page is scrolled over it. */
@Composable
internal fun Veil(state: androidx.compose.foundation.lazy.LazyListState) {
    val veil = com.mouara.music.ui.glass.Hero
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { veil.veil = 0f } }
    LaunchedEffect(state) { snapshotFlow { if (state.firstVisibleItemIndex > 0) 1f else (state.firstVisibleItemScrollOffset / 900f).coerceIn(0f, 1f) }.collect { veil.veil = it * 0.74f } }
}

// ------------------------------------------------------------------------------------------------ greeting

@Composable
private fun Greeting(songs: List<Song>, size: Float, modifier: Modifier, tight: Boolean = false) {
    val c = M.c; var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000 - System.currentTimeMillis() % 60_000 + 50); now = System.currentTimeMillis() } }
    val part = remember(now / 600_000) { dayPart() }; val lang = Locale.forLanguageTag(tr("ms-MY", "en-GB"))
    val day = remember(now, lang) { SimpleDateFormat("EEEE", lang).format(Date(now)) + " " + when (part) { DayPart.Morning -> tr("pagi", "morning"); DayPart.Noon -> tr("tengah hari", "midday"); DayPart.Evening -> tr("petang", "evening"); DayPart.Night -> tr("malam", "night") } + ", " + SimpleDateFormat("HH.mm", lang).format(Date(now)) }
    val moves = Fx.moves(); val rise = remember { Animatable(if (moves) 0f else 1f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, spring(0.86f, 130f)) }
    fun Modifier.step(i: Int) = graphicsLayer { val v = ((rise.value - i * 0.10f) / (1f - i * 0.10f)).coerceIn(0f, 1.2f); alpha = v.coerceIn(0f, 1f); translationY = (1f - v) * 26.dp.toPx() }
    Column(modifier) {
        Row(Modifier.step(0)) {
            Text(tr("Lagu waktu begini", "Songs for this hour"), style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold), color = androidx.compose.ui.graphics.lerp(c.accent, Color.White, 0.35f), maxLines = 1); Spacer(Modifier.width(10.dp))
            Text(day, style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = Color.White.copy(alpha = 0.84f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(if (tight) 4.dp else 8.dp))
        Text(greetingFor(part).replaceFirst(' ', '\n'), style = poster(size), color = Color.White, maxLines = 2, softWrap = false, modifier = Modifier.step(1).offset(x = (-size * 0.05f).dp))
        if (songs.isEmpty()) return@Column
        Spacer(Modifier.height(if (tight) 5.dp else 10.dp))
        val who = remember(songs) { songs.mapNotNull { it.artists.firstOrNull()?.name?.ifBlank { null } }.distinct() }
        val sub = who.take(3).joinToString(", ") + (if (who.size > 3) tr(", dan ${who.size - 3} lagi", ", and ${who.size - 3} more") else "") + ". " + tr("${songs.size} lagu", "${songs.size} songs") + "."
        Text(sub, style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = Color.White.copy(alpha = 0.80f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.step(2).widthIn(max = 620.dp))
        Spacer(Modifier.height(if (tight) 10.dp else 15.dp))
        val from = tr("Lagu waktu begini", "Songs for this hour")
        Row(Modifier.step(3), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PlayPill(tr("Main", "Play")) { Haptic.tap(); PlayerConn.play(songs, 0, from = from) }
            RoundGlass(R.drawable.ic_shuffle, tr("Rawak", "Shuffle")) { Haptic.tap(); PlayerConn.play(songs, 0, shuffle = true, from = from) }
            RoundGlass(R.drawable.ic_list_music, tr("Tambah ke barisan", "Add to queue")) { PlayerConn.enqueue(songs); Overlay.toast(tr("${songs.size} lagu ditambah ke barisan", "${songs.size} songs added to the queue"), R.drawable.ic_list_music) }
            RoundGlass(R.drawable.ic_plus, tr("Simpan sebagai playlist", "Save as a playlist")) { Overlay.prompt(tr("Playlist baharu", "New playlist"), from) { n -> Library.createPlaylist(n.ifBlank { from }, songs) } }
        }
    }
}

/** The one white button of a page. */
@Composable
fun PlayPill(text: String, icon: Int = R.drawable.io_play, onClick: () -> Unit) {
    Row(Modifier.height(48.dp).clip(Capsule()).background(Color.White).pressable(onClick).padding(start = 22.dp, end = 25.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, tint = Ink, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(9.dp)); Text(text, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = Ink, maxLines = 1)
    }
}
internal val Ink = Color(0xFF0A0B0F)

/** A round button of glass beside it. */
@Composable
fun RoundGlass(icon: Int, label: String, size: Dp = 48.dp, tint: Color = Color.White, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)).glassEdge(CircleShape, 0.55f).pressable(onClick), contentAlignment = Alignment.Center) { Icon(painterResource(icon), label, tint = tint, modifier = Modifier.size(size * 0.38f)) }
}

@Composable
fun SmallPill(text: String, icon: Int? = null, onClick: () -> Unit) {
    Row(Modifier.height(38.dp).clip(Capsule()).background(Color(0xFF0B0E13).copy(alpha = 0.38f)).background(Color.White.copy(alpha = 0.10f)).glassEdge(Capsule(), 0.55f).pressable(onClick).padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1)
    }
}

// ------------------------------------------------------------------------------------------------ the card of what comes next

@Composable
fun NextCard(modifier: Modifier = Modifier, floating: Boolean = false) {
    val queue by PlayerConn.queue.collectAsState(); val at by PlayerConn.index.collectAsState(); val playing by NowPlaying.playing.collectAsState(); val song by NowPlaying.song.collectAsState()
    val now = song ?: return; val next = queue.getOrNull(at + 1); val ahead = playing && next != null; val s = if (ahead) next!! else now
    if (playing && next == null) return
    val shape = RoundedRectangle(28.dp); val light = com.mouara.music.ui.glass.LocalLight.current
    Row(
        modifier.fillMaxWidth().height(90.dp).then(if (floating) Modifier.glass(shape, tint = Color(0xFF0B0E13).copy(alpha = 0.26f), blur = 12.dp, lens = 24.dp, lensAmount = 46.dp).clip(shape) else Modifier.clip(shape).background(Color.White.copy(alpha = 0.07f))).background(Brush.horizontalGradient(listOf(Color.Transparent, light.a.copy(alpha = 0.22f)))).then(if (floating) Modifier else Modifier.glassEdge(shape, 0.7f))
            .pressable({ Nav.queueOpen = ahead; Nav.lyricsOpen = false; Nav.playerOpen = true }).padding(start = 9.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fan = remember(s.id, queue, at) { queue.drop(at + if (ahead) 2 else 1).map { it.thumbnail }.distinct().filter { it != s.thumbnail }.take(2) }
        Box(Modifier.width(102.dp).height(72.dp)) {
            fan.reversed().forEachIndexed { i, a -> val k = fan.size - i; Artwork(a, Modifier.align(Alignment.CenterStart).offset(x = (k * 10).dp).size(80.dp, (72 - k * 8).dp).graphicsLayer { alpha = 1f - k * 0.22f }, RoundedRectangle(18.dp), hdSize = 544) }
            Artwork(s.thumbnail, Modifier.size(80.dp, 72.dp), RoundedRectangle(19.dp), hdSize = 544)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(if (ahead) tr("Seterusnya", "Next") + leftText() else tr("Belum habis", "Not finished"), style = M.t.caption, color = Color.White.copy(alpha = 0.86f), maxLines = 1)
            Text(s.title, style = M.t.headline.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (ahead) s.artistText else if (queue.size > 1) tr("Lagu ${at + 1} daripada ${queue.size}", "Song ${at + 1} of ${queue.size}") else s.artistText, style = M.t.caption, color = Color.White.copy(alpha = 0.86f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.size(46.dp).clip(CircleShape).background(Color.White).pressable({ Haptic.tap(); if (ahead) PlayerConn.next() else PlayerConn.toggle() }), contentAlignment = Alignment.Center) { Icon(painterResource(if (ahead) R.drawable.io_play_forward else R.drawable.io_play), if (ahead) tr("Lagu seterusnya", "Next song") else tr("Main", "Play"), tint = Ink, modifier = Modifier.size(18.dp)) }
    }
}

/** ", 3:12 left", a whole second at a time. */
@Composable
private fun leftText(): String {
    val pos = NowPlaying.position.collectAsState(); val dur = NowPlaying.duration.collectAsState()
    val left by remember { derivedStateOf { ((dur.value - pos.value) / 1000).coerceAtLeast(0) } }
    return if (dur.value <= 0) "" else ", " + formatTime(left * 1000) + tr(" lagi", " left")
}

// ------------------------------------------------------------------------------------------------ the names of the shelves

@Composable
private fun ShelfNames(racks: List<Rack>, chosen: Rack) {
    val state = rememberLazyListState(); val at = racks.indexOfFirst { it.key == chosen.key }
    LaunchedEffect(chosen.key) { val v = state.layoutInfo; val me = v.visibleItemsInfo.firstOrNull { it.index == at }; if (me == null || me.offset < 0 || me.offset + me.size > v.viewportEndOffset - 120) state.animateScrollToItem((at - 1).coerceAtLeast(0)) }
    val desk = LocalDesk.current
    Row(Modifier.fillMaxWidth().padding(end = if (desk) 30.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(
            state = state, contentPadding = PaddingValues(start = Side, end = 44.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); val w = 46.dp.toPx(); if (state.canScrollForward) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - w, size.width), Offset(size.width - w, 0f), Size(w, size.height), blendMode = BlendMode.DstIn) },
        ) {
            items(racks, key = { it.key }) { r ->
                val lit by animateFloatAsState(if (r.key == chosen.key) 1f else 0f, if (Fx.moves()) spring(1f, 380f) else snap(), label = "name")
                Text(r.title, style = poster(20f, 600), color = Color.White.copy(alpha = 0.58f + 0.42f * lit), maxLines = 1, modifier = Modifier.pressable({ if (Stage.rack != r.key) Haptic.tick(); Stage.rack = r.key }).padding(vertical = if (desk) 3.dp else 8.dp))
            }
        }
        if (LocalDesk.current) SmallPill(tr("Semua rak", "All shelves")) { Nav.push(Route.Shelves) }
        else RoundGlass(R.drawable.io_grid_outline, tr("Semua rak", "All shelves"), size = 38.dp) { Nav.push(Route.Shelves) }
    }
}

// ------------------------------------------------------------------------------------------------ the records

/**
 * Where the shelf stands. [at] is the record in front, between whole numbers while it moves; everything else follows from it, so the
 * finger, the widths and the places can never disagree. All of it is read while laying out: nothing is recomposed on the way.
 */
@Stable
internal class ShelfWay(val count: Int, start: Int, private val scope: CoroutineScope) {
    var at by mutableFloatStateOf(start.coerceIn(0, max(count - 1, 0)).toFloat()); private set
    private var job: Job? = null; private var speed = 0f
    /** Height of a record, the gap between two, the margin at the sides and the width there is, in pixels. */
    var tall = 1f; var gap = 0f; var side = 0f; var room by mutableFloatStateOf(0f)

    val front: Int get() = at.roundToInt().coerceIn(0, max(count - 1, 0))
    fun width(far: Float): Float { val d = abs(far); return tall * when { d <= 1f -> 1f + (NEXT - 1f) * d; d <= 2f -> NEXT + (THIRD - NEXT) * (d - 1f); d <= 3f -> THIRD + (SLIM - THIRD) * (d - 2f); else -> SLIM } }
    /** How far the finger goes from one record to the next. */
    val step: Float get() = tall * NEXT + gap

    /** Left edge of the first record. */
    fun start(): Float {
        val k = floor(at).toInt().coerceIn(0, max(count - 1, 0)); val t = at - k
        var before = t * step; for (i in 0 until k) before += width(at - i) + gap
        var all = -gap; for (i in 0 until count) all += width(i - at) + gap
        if (all <= room - side * 2) return side
        // One record stays to be seen to the left of the open one, more where there is room; at the ends the shelf lies against the margin.
        val rest = max(side + step, (room - tall) * 0.34f)
        return max(min(side + before, rest), room - side + before - all) - before
    }

    fun drag(dx: Float) { job?.cancel(); val to = at - dx / step.coerceAtLeast(1f); at = if (to < 0f || to > count - 1) at - dx / step * 0.3f else to; at = at.coerceIn(-0.3f, count - 0.7f) }
    fun hold() { job?.cancel() }
    fun go(to: Int, from: Float = 0f) {
        val goal = to.coerceIn(0, max(count - 1, 0)).toFloat(); job?.cancel()
        if (!Fx.moves) { at = goal; return }
        job = scope.launch { animate(at, goal, from, spring(0.84f, 210f, 0.0006f)) { v, s -> at = v; speed = s } }
    }
    /** Let go with this speed, in pixels a second. */
    fun fling(v: Float) { val s = -v / step.coerceAtLeast(1f); go((at + s * 0.17f).roundToInt(), s) }

    companion object { const val NEXT = 0.425f; const val THIRD = 0.325f; const val SLIM = 0.28f }
}

@Composable
internal fun Records(rack: Rack, height: Dp) {
    val scope = rememberCoroutineScope(); val moves = Fx.moves(); val density = LocalDensity.current
    val side = Side; val first = if (LocalDesk.current) 4 else 1
    val way = remember { ShelfWay(rack.strips.size, Stage.opened[rack.key] ?: first, scope) }
    with(density) { way.tall = height.toPx(); way.gap = 8.dp.toPx(); way.side = side.toPx() }
    LaunchedEffect(way) { snapshotFlow { way.front }.drop(1).collect { Stage.opened[rack.key] = it; Haptic.tick() } }
    // Only what can be seen is there; one more at each side, so nothing appears late.
    val seen by remember(way) { derivedStateOf {
        if (way.room <= 0f) 0..min(9, rack.strips.lastIndex) else {
            var x = way.start(); var a = -1; var b = 0
            for (i in rack.strips.indices) { val w = way.width(i - way.at); if (x + w > 0f && a < 0) a = i; if (x < way.room) b = i; x += w + way.gap }
            (a - 1).coerceAtLeast(0)..(b + 1).coerceAtMost(rack.strips.lastIndex)
        }
    } }
    // The shelf fills up from the left when it comes; records that are pulled in later are simply there.
    var settled by remember { mutableStateOf(!moves) }; LaunchedEffect(Unit) { delay(900); settled = true }
    Layout(
        modifier = Modifier.fillMaxWidth().height(height).clipToBounds().draggable(
            rememberDraggableState { way.drag(it) }, Orientation.Horizontal, onDragStarted = { way.hold() }, onDragStopped = { v -> way.fling(v) },
        ),
        content = {
            for (i in seen) key(rack.strips[i].key) {
                val s = rack.strips[i]; val rise = remember { Animatable(if (settled) 1f else 0f) }
                LaunchedEffect(Unit) { if (rise.value < 1f) { delay(i.coerceAtMost(9) * 34L); rise.animateTo(1f, spring(0.78f, 190f)) } }
                Record(s, height, { way.width(i - way.at) }, { way.front == i }, { way.go(i) }, Modifier.graphicsLayer { val v = rise.value; alpha = v.coerceIn(0f, 1f); translationY = (1f - v) * 54.dp.toPx() })
            }
        },
    ) { parts, c ->
        way.room = c.maxWidth.toFloat(); val from = seen.first; var x = way.start(); for (i in 0 until from) x += way.width(i - way.at) + way.gap
        val placed = parts.mapIndexed { k, m -> val w = way.width(from + k - way.at); val p = m.measure(Constraints.fixed(w.roundToInt().coerceAtLeast(1), c.maxHeight)); val at = x; x += w + way.gap; p to at }
        layout(c.maxWidth, c.maxHeight) { placed.forEach { (p, at) -> p.place(at.roundToInt(), 0) } }
    }
}

@Composable
private fun Record(s: Strip, height: Dp, width: () -> Float, front: () -> Boolean, bring: () -> Unit, modifier: Modifier) {
    val shape = RoundedRectangle(height * 0.095f); val tall = with(LocalDensity.current) { height.toPx() }
    fun openness() = ((width() - tall * 0.49f) / (tall * 0.51f)).coerceIn(0f, 1f)
    // The one in front opens what it is; the others come to the front first.
    Box(modifier.clip(shape).background(Color.White.copy(alpha = 0.06f)).pressable({ if (front()) { Haptic.tap(); s.open() } else bring() }, s.menu)) {
        // The cover keeps its size and is only uncovered, so nothing is loaded or scaled again while it opens.
        Artwork(s.art, Modifier.align(Alignment.Center).requiredSize(height * 1.01f), RoundedRectangle(0.dp), hdSize = 544)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color.Black.copy(alpha = 0.06f), 1f to Color.Black.copy(alpha = 0.66f))))
        // Shut: the title runs upwards along the left, as on the back of a record.
        Text(
            s.title, style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).graphicsLayer { alpha = (1f - openness() * 3f).coerceIn(0f, 1f) }.padding(start = 12.dp, bottom = 15.dp, top = 18.dp).upright(),
        )
        // Open: title, artist and the button.
        val low = height < 170.dp; val title: @Composable () -> Unit = { Text(s.title, style = poster((height.value * 0.089f).coerceIn(15f, 26f), 600), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        Column(Modifier.align(Alignment.BottomStart).asWideAs(height).graphicsLayer { val o = ((openness() - 0.45f) / 0.55f).coerceIn(0f, 1f); alpha = o; translationY = (1f - o) * 12.dp.toPx() }.padding(start = if (low) 13.dp else 16.dp, end = if (low) 11.dp else 14.dp, bottom = if (low) 10.dp else 14.dp)) {
          // On a low shelf the title needs the whole width.
          if (low) title()
          Row(verticalAlignment = if (low) Alignment.CenterVertically else Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                if (!low) title()
                if (s.sub.isNotBlank()) Text(s.sub, style = M.t.footnote, color = Color.White.copy(alpha = 0.88f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
            }
            Spacer(Modifier.width(10.dp))
            // Part of the picture: a touch anywhere on the open record does the same.
            Box(Modifier.size(if (low) 34.dp else 42.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { Icon(painterResource(if (s.play != null) R.drawable.io_play else R.drawable.ic_arrow_right), null, tint = Ink, modifier = Modifier.size(if (low) 13.dp else 16.dp)) }
          }
        }
    }
}

/** As wide as an open record, whatever the width is at the moment: the words do not break anew while it opens. */
private fun Modifier.asWideAs(w: Dp): Modifier = layout { m, _ -> val p = m.measure(Constraints(minWidth = w.roundToPx(), maxWidth = w.roundToPx())); layout(p.width, p.height) { p.place(0, 0) } }

/** Text that runs upwards. */
private fun Modifier.upright(): Modifier = layout { m, k ->
    val p = m.measure(Constraints(maxWidth = if (k.hasBoundedHeight) k.maxHeight else Constraints.Infinity))
    layout(p.height, p.width) { p.placeWithLayer((p.height - p.width) / 2, (p.width - p.height) / 2) { rotationZ = -90f } }
}

/** Empty backs while the shelves are fetched. */
@Composable
private fun Waiting(height: Dp) {
    val breath = com.mouara.music.ui.alive.loop(0.05f, 0.11f, 900, rest = 0.07f, reverse = true)
    Column {
        Box(Modifier.padding(start = Side, top = 8.dp, bottom = 20.dp).size(150.dp, 20.dp).clip(Capsule()).drawWithContent { drawRect(Color.White.copy(alpha = breath.value)) })
        Row(Modifier.fillMaxWidth().height(height).clipToBounds().padding(start = Side), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val open = if (LocalDesk.current) 4 else 1
            repeat(if (open == 4) 16 else 6) { i -> val far = abs(i - open); Box(Modifier.fillMaxHeight().width(height * when (far) { 0 -> 1f; 1 -> 0.425f; 2 -> 0.325f; else -> 0.28f }).clip(RoundedRectangle(height * 0.095f)).drawWithContent { drawRect(Color.White.copy(alpha = breath.value)) }) }
        }
    }
}

// ------------------------------------------------------------------------------------------------ all shelves

/** A tile made of the covers of what it holds: the first wide, the others as strips beside it. */
@Composable
fun StripTile(title: String, sub: String?, covers: List<String?>, modifier: Modifier = Modifier, height: Dp = 132.dp, tint: Color = Color(0xFF050B1E), onClick: () -> Unit) {
    Box(modifier.height(height).clip(RoundedRectangle(22.dp)).background(Color.White.copy(alpha = 0.06f)).pressable(onClick)) {
        Row(Modifier.fillMaxSize()) { covers.take(4).forEachIndexed { i, a -> if (i > 0) Spacer(Modifier.width(1.5.dp)); Box(Modifier.weight(if (i == 0) 1.42f else 0.5f).fillMaxHeight().clipToBounds(), contentAlignment = Alignment.Center) { Artwork(a, Modifier.fillMaxSize(), RoundedRectangle(0.dp), hdSize = 544) } } }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.15f to Color.Transparent, 1f to tint.copy(alpha = 0.90f))))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(title, style = poster(17.5f, 600), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!sub.isNullOrBlank()) Text(sub, style = M.t.caption, color = Color.White.copy(alpha = 0.90f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun ShelvesScreen() {
    val d = homeData(); var chip by Stage.chip; val across = (LocalConfiguration.current.screenWidthDp / 200).coerceIn(2, 5)
    LargeTitleScreen(tr("Semua rak", "All shelves"), onRefresh = { d.load.refresh() }, actions = { GlassIconButton(R.drawable.ic_settings, { Nav.push(Route.HomeOrder) }, size = 40.dp, iconSize = 18.dp, contentDescription = tr("Susun rak", "Arrange the shelves")) }) {
        if (d.chips.isNotEmpty()) item(key = "chips") { LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(d.chips, key = { it.title }) { ch -> val on = chip?.title == ch.title; SoftChip(ch.title, on, 16.dp, 9.dp) { chip = if (on) null else ch } } } }
        if (d.racks.isEmpty()) item(key = "wait") { com.mouara.music.ui.components.Loading() }
        d.racks.chunked(across).forEachIndexed { r, row -> item(key = "row$r") {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { k -> StripTile(k.title, k.count, k.strips.map { it.art }.distinct(), Modifier.weight(1f)) { Stage.rack = k.key; Nav.pop() } }
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        } }
    }
}
