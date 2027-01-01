package com.mouara.music.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Fx
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.Downloads
import com.mouara.music.playback.PlayerConn
import androidx.compose.ui.platform.LocalConfiguration
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.ItemCard
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.glassEdge
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import androidx.compose.ui.res.painterResource
import com.mouara.music.ui.shell.LocalDesk
import com.mouara.music.ui.shell.TopHeight
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.poster
import com.mouara.music.yt.Mood
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import com.mouara.music.yt.YtItem
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/*
 * What the pages of 6.0 are made of, as on the PC: posters over the picture of the page, plain dark cards, words in a capsule of
 * which the chosen one is white. [LocalDesk] = the phone lies on its side and the page looks exactly as it does there.
 */

private val CardTone = Color(0xFF1C2024)

/** A card: plain and dark, no glass. */
fun Modifier.card(shape: Shape = RoundedRectangle(26.dp)): Modifier = clip(shape).background(CardTone.copy(alpha = 0.90f))

/** A few words in a capsule; the white pill runs to the one that is chosen. */
@Composable
fun <T> Segments(all: List<Pair<T, String>>, chosen: T, modifier: Modifier = Modifier, height: Dp = 41.dp, even: Boolean = false, onPick: (T) -> Unit) {
    val spots = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }; val at = all.indexOfFirst { it.first == chosen }; val spot = spots[at]; val moves = Fx.moves()
    val x by animateFloatAsState(spot?.first ?: 0f, if (moves && spot != null) spring(0.78f, 380f) else snap(), label = "x"); val w by animateFloatAsState(spot?.second ?: 0f, if (moves && spot != null) spring(0.82f, 420f) else snap(), label = "w")
    Row(
        modifier.height(height).clip(Capsule()).background(Color(0xFF0B0E13).copy(alpha = 0.30f)).background(Color.White.copy(alpha = 0.09f)).glassEdge(Capsule(), 0.45f).then(if (even) Modifier else Modifier.horizontalScroll(rememberScrollState())).padding(3.5.dp)
            .drawBehind { if (w > 0f) drawRoundRect(Color.White, Offset(x, 0f), Size(w, size.height), CornerRadius(size.height / 2f)) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        all.forEachIndexed { i, (k, name) ->
            val lit by animateFloatAsState(if (i == at) 1f else 0f, if (moves) spring(1f, 500f) else snap(), label = "ink")
            Box((if (even) Modifier.weight(1f) else Modifier).fillMaxHeight().onGloballyPositioned { spots[i] = it.positionInParent().x to it.size.width.toFloat() }.pressable({ if (i != at) Haptic.tick(); onPick(k) }).padding(horizontal = if (even) 4.dp else 17.dp), contentAlignment = Alignment.Center) { Text(name, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = lerp(Color.White, Ink, lit), maxLines = 1, softWrap = false) }
        }
    }
}

/** A switch without glass: white when on. */
@Composable
fun PlainToggle(on: Boolean) {
    val p by animateFloatAsState(if (on) 1f else 0f, if (Fx.moves()) spring(0.72f, 480f) else snap(), label = "toggle")
    Canvas(Modifier.size(45.dp, 27.dp)) {
        val r = size.height / 2f; drawRoundRect(lerp(Color.White.copy(alpha = 0.20f), Color.White, p), cornerRadius = CornerRadius(r)); val k = r - 3.dp.toPx()
        drawCircle(lerp(Color.White, Ink, p), k, Offset(r + (size.width - 2 * r) * p, r))
    }
}

/** How wide the rows of songs are beside the picture. */
@Composable
fun songsWidth(): Dp = if (!LocalDesk.current) Dp.Infinity else (LocalConfiguration.current.screenWidthDp * 0.64f).coerceIn(560f, 1040f).dp

// ------------------------------------------------------------------------------------------------ album, playlist, artist

/** Letters as large as the title allows: on a screen lying on its side by its height, otherwise by its width. */
@Composable
private fun sizeFor(text: String): Float { val conf = LocalConfiguration.current; val most = if (LocalDesk.current) (conf.screenHeightDp * 0.098f).coerceIn(46f, 104f) else (conf.screenWidthDp * 0.125f).coerceIn(40f, 72f); return most * when { text.length <= 16 -> 1f; text.length <= 30 -> 0.84f; text.length <= 54 -> 0.64f; else -> 0.48f } }

@Composable
internal fun DeskHead(kind: String, title: String, line: String?, onLine: (() -> Unit)?, description: String?, more: () -> Unit, buttons: @Composable () -> Unit) {
    val c = M.c; val desk = LocalDesk.current
    Column(Modifier.fillMaxWidth().padding(start = if (desk) 18.dp else 20.dp, end = 18.dp, top = 12.dp, bottom = if (desk) 22.dp else 14.dp)) {
        // Held upright the picture stands above the words.
        if (!desk) Spacer(Modifier.height((LocalConfiguration.current.screenHeightDp * 0.20f).dp))
        Text(kind, style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold), color = lerp(c.accent, Color.White, 0.35f))
        Spacer(Modifier.height(if (desk) 10.dp else 8.dp)); val size = sizeFor(title)
        Text(title, style = poster(size), color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = (if (desk) Modifier.widthIn(max = songsWidth() + 120.dp) else Modifier).offset(x = (-size * 0.05f).dp))
        if (!line.isNullOrBlank()) Text(line, style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = Color.White.copy(alpha = 0.82f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (desk) 15.dp else 10.dp).then(if (onLine != null) Modifier.pressable(onLine) else Modifier))
        Row(Modifier.padding(top = if (desk) 19.dp else 15.dp), horizontalArrangement = Arrangement.spacedBy(if (desk) 10.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) { buttons() }
        if (!description.isNullOrBlank()) Text(description, style = M.t.subhead, color = Color.White.copy(alpha = 0.66f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (desk) 18.dp else 14.dp).then(if (desk) Modifier.widthIn(max = songsWidth()) else Modifier).pressable(more))
    }
}

/** The buttons of a list of songs. */
@Composable
internal fun SongButtons(songs: List<Song>, from: String, heart: Pair<Boolean, () -> Unit>?, pin: String?, onMore: () -> Unit) {
    val lib by Library.data.collectAsState(); val narrow = LocalConfiguration.current.screenWidthDp < 820
    PlayPill(tr("Main", "Play")) { if (songs.isNotEmpty()) PlayerConn.play(songs, 0, from = from) }
    RoundGlass(R.drawable.ic_shuffle, tr("Rawak", "Shuffle")) { if (songs.isNotEmpty()) PlayerConn.play(songs, 0, shuffle = true, from = from) }
    RoundGlass(R.drawable.ic_list_music, tr("Tambah ke barisan", "Add to queue")) { if (songs.isNotEmpty()) { PlayerConn.enqueue(songs); Overlay.toast(tr("${songs.size} lagu ditambah ke barisan", "${songs.size} songs added to the queue"), R.drawable.ic_list_music) } }
    if (!narrow) RoundGlass(R.drawable.ic_download, tr("Muat turun", "Download")) { if (songs.isNotEmpty()) { Downloads.start(songs); Overlay.toast(tr("Memuat turun ${songs.size} lagu…", "Downloading ${songs.size} songs…"), R.drawable.ic_download) } }
    heart?.let { (on, act) -> RoundGlass(if (on) R.drawable.io_heart else R.drawable.ic_heart, if (on) tr("Buang dari pustaka", "Remove from library") else tr("Simpan ke pustaka", "Add to library"), tint = if (on) M.c.accent else Color.White, onClick = act) }
    if (pin != null && !narrow) { val on = pin in lib.pins; RoundGlass(R.drawable.ic_pin, if (on) tr("Nyahsemat", "Unpin") else tr("Semat", "Pin"), tint = if (on) M.c.accent else Color.White) { Library.togglePin(pin) } }
    RoundGlass(R.drawable.ic_ellipsis, tr("Pilihan", "Options"), onClick = onMore)
}

// ------------------------------------------------------------------------------------------------ search

/** The field is the title of the page. */
@Composable
internal fun SearchHead(asks: FocusRequester, onFocus: (Boolean) -> Unit, go: () -> Unit, speak: () -> Unit, filters: List<Pair<com.mouara.music.yt.SearchFilter, String>>) {
    val style = poster((LocalConfiguration.current.screenWidthDp * 0.046f).coerceIn(38f, 60f))
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (SearchState.query.isEmpty()) Text(tr("Cari lagu, artis atau lirik", "Songs, artists or lyrics"), style = style, color = Color.White.copy(alpha = 0.42f), maxLines = 1, softWrap = false)
                BasicTextField(
                    SearchState.query, { SearchState.query = it }, singleLine = true, textStyle = style.copy(color = Color.White), cursorBrush = SolidColor(Color.White), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { go() }), modifier = Modifier.fillMaxWidth().focusRequester(asks).onFocusChanged { onFocus(it.isFocused) },
                )
            }
            if (SearchState.query.isEmpty()) RoundGlass(R.drawable.ic_mic, tr("Cari dengan suara", "Search by voice"), 41.dp, onClick = speak)
            if (SearchState.query.isNotEmpty()) RoundGlass(R.drawable.ic_x, tr("Kosongkan", "Clear"), 41.dp) { SearchState.query = ""; SearchState.submitted = ""; SearchState.result = null }
        }
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Segments(listOf(0 to "YouTube Music", 1 to tr("Pustaka", "Library")), SearchState.source) { SearchState.source = it }
            if (SearchState.source == 0) Segments(filters, SearchState.filter, Modifier.weight(1f, fill = false)) { SearchState.filter = it; SearchState.run() }
        }
    }
}

private val asking = Semaphore(3)

/** A mood or a list of YouTube Music as a tile of its first covers; until they are there, in its colour. */
@Composable
internal fun MoodStrip(m: Mood, sub: String? = null, modifier: Modifier = Modifier, height: Dp = 131.dp) {
    val load = rememberLoad("strip:${m.browseId}:${m.params}") { asking.withPermit { YouTube.browsePage(m.browseId, m.params).shelves.flatMap { it.items }.filter { it !is Mood }.mapNotNull { it.thumbnail }.distinct().take(4) } }
    val covers = (load.value as? Load.Ok)?.value.orEmpty(); val tone = m.color?.let { Color(it.toInt() or 0xFF000000.toInt()) } ?: Color(0xFF2A4C8F)
    if (covers.size >= 3) StripTile(m.title, sub, covers, modifier, height, lerp(Color(0xFF04060C), tone, 0.22f)) { open(m) }
    else Box(modifier.height(height).clip(RoundedRectangle(22.dp)).background(Brush.linearGradient(listOf(lerp(CardTone, tone, 0.42f), lerp(CardTone, tone, 0.12f)))).pressable({ open(m) })) {
        Text(m.title, style = poster(18.5f, 600), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp, vertical = 12.dp))
    }
}

/** Rows of such tiles. */
@Composable
internal fun MoodStrips(title: String?, all: List<Mood>, across: Int, height: Dp = 131.dp) {
    Column { if (title != null) DeskTitle(title)
        Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { all.chunked(across).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { row.forEach { MoodStrip(it, null, Modifier.weight(1f), height) }; repeat(across - row.size) { Spacer(Modifier.weight(1f)) } } } } }
}

@Composable
fun DeskTitle(text: String, modifier: Modifier = Modifier) = Text(text, style = poster(if (LocalDesk.current) 22.5f else 21f, 600), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.padding(start = 18.dp, end = 18.dp, top = 26.dp, bottom = 13.dp))

/** What the search page offers before anything is asked. */
@Composable
internal fun SearchBrowse() {
    val high = if (LocalDesk.current) 131.dp else 112.dp
    val w = LocalConfiguration.current.screenWidthDp; val explore = rememberLoad("explore") { YouTube.explore() }; val moods = rememberLoad("moods") { YouTube.moodsAndGenres() }
    val doors = (explore.value as? Load.Ok)?.value?.shelves?.firstOrNull { it.style == com.mouara.music.yt.ShelfStyle.Moods && it.title.isBlank() }?.items?.filterIsInstance<Mood>().orEmpty().take(2); val across = (w / 212).coerceIn(2, 7)
    Column {
        if (doors.isNotEmpty()) { DeskTitle(tr("Jelajah", "Look around")); MoodStrips(null, doors, 2, high) }
        (moods.value as? Load.Ok)?.value?.shelves?.forEachIndexed { i, s -> val l = s.items.filterIsInstance<Mood>(); if (l.isNotEmpty()) {
            val name = s.title.ifBlank { tr("Suasana dan momen", "Moods and moments") }
            // The first ones show their covers; asking for every genre as well would be dozens of pages at once.
            if (i == 0) MoodStrips(name, l, across, high) else { DeskTitle(name); GenreTiles(l, across) }
        } }
    }
}

@Composable
internal fun GenreTiles(all: List<Mood>, across: Int) = Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    all.chunked(across).forEachIndexed { r, row -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        row.forEachIndexed { i, m -> val tone = m.color?.let { Color(it.toInt() or 0xFF000000.toInt()) } ?: Color.hsv((r * across + i) * 47f % 360f, 0.55f, 0.8f)
            Box(Modifier.weight(1f).height(64.dp).clip(RoundedRectangle(18.dp)).background(Brush.horizontalGradient(listOf(lerp(CardTone, tone, 0.34f), lerp(CardTone, tone, 0.10f)))).pressable({ open(m) }).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) { Text(m.title, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
    } }
}

// ------------------------------------------------------------------------------------------------ library

private object Shelfs { var kind by mutableStateOf("all"); var query by mutableStateOf("") }

@Composable
fun LibraryScreen() {
    val lib by Library.data.collectAsState(); val desk = LocalDesk.current; val tall = LocalConfiguration.current.screenHeightDp; val w = LocalConfiguration.current.screenWidthDp - if (desk) 48 else 36; val kind = Shelfs.kind; val q = if (desk) Shelfs.query.trim() else ""
    val all: List<YtItem> = remember(lib, kind, q) {
        val lists = (lib.playlists.map { it.asPlaylist() } + lib.savedPlaylists).filter { it.key !in lib.archived }
        val found = when (kind) { "lists" -> lists; "albums" -> lib.albums; "artists" -> lib.artists; else -> lists + lib.albums + lib.artists }.filter { q.isEmpty() || it.title.contains(q, true) || com.mouara.music.ui.components.subtitleOf(it).contains(q, true) }
        // What is pinned comes first.
        if (lib.pins.isEmpty()) found else found.sortedBy { val i = lib.pins.indexOf(it.key); if (i < 0) Int.MAX_VALUE else i }
    }
    val kinds = listOf("all" to tr("Semua", "All"), "lists" to "Playlist", "albums" to "Album", "artists" to tr("Artis", "Artists"))
    fun create() = Overlay.prompt(tr("Playlist baharu", "New playlist"), tr("Nama", "Name")) { n -> Library.createPlaylist(n) }
    LargeTitleScreen(tr("Pustaka", "Library"), actions = {
        if (desk && w > 940) Row(Modifier.width(if (w > 1200) 226.dp else 160.dp).height(41.dp).clip(Capsule()).background(Color(0xFF0B0E13).copy(alpha = 0.30f)).background(Color.White.copy(alpha = 0.09f)).glassEdge(Capsule(), 0.45f).padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_search), null, tint = Color.White, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) { val s = M.t.footnote.copy(fontWeight = FontWeight.Medium); if (Shelfs.query.isEmpty()) Text(tr("Cari di Pustaka", "Search the library"), style = s, color = Color.White.copy(alpha = 0.84f), maxLines = 1); BasicTextField(Shelfs.query, { Shelfs.query = it }, singleLine = true, textStyle = s.copy(color = Color.White), cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth()) }
        }
        RoundGlass(R.drawable.ic_clock, tr("Sejarah", "History"), 42.dp) { Nav.push(Route.LibraryList("history")) }
        if (desk) { RoundGlass(R.drawable.ic_download, tr("Dimuat turun", "Downloads"), 42.dp) { Nav.push(Route.LibraryList("downloads")) }; RoundGlass(R.drawable.ic_file_down, tr("Import playlist", "Import playlists"), 42.dp) { com.mouara.music.ui.library.importSheet() } }
        RoundGlass(R.drawable.ic_plus, tr("Playlist baharu", "New playlist"), 42.dp) { create() }
        if (desk) Segments(kinds, kind) { Shelfs.kind = it } else ProfileButton()
    }) {
        val gap = 14f
        if (desk) {
            // The songs one likes stand large at the left, two rows high; everything else goes round them.
            val left = (w * 0.36f).coerceIn(280f, 452f); val right = w - left - 20f; 
            // Two rows of them end above the player, as far as the height allows.
            val room = (tall - 215f) / 2 - 50f; val cols = kotlin.math.floor((right + gap) / (room.coerceIn(106f, 196f) + gap)).toInt().coerceAtLeast(2); val one = (right - gap * (cols - 1)) / cols; val high = (one + 50f) * 2 + 14f
            item(key = "top") { Row(Modifier.padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                LikedCard(lib.liked, Modifier.width(left.dp).height(high.dp))
                if (all.isEmpty()) NothingKept(q, Modifier.weight(1f).padding(top = 8.dp)) { create() }
                else Column(Modifier.weight(1f).height(high.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { all.take(cols * 2).chunked(cols).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(gap.dp)) { row.forEach { x -> ItemCard(x, { open(x) }, width = one.dp, onLongClick = { longPress(x) }) } } } }
            } }
            val rest = all.drop(cols * 2); val wide = (w / 170).coerceAtLeast(3); val size = (w - gap * (wide - 1)) / wide
            rest.chunked(wide).forEachIndexed { i, row -> item(key = "rest$i") { Row(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp), horizontalArrangement = Arrangement.spacedBy(gap.dp)) { row.forEach { x -> ItemCard(x, { open(x) }, width = size.dp, onLongClick = { longPress(x) }) } } } }
        } else {
            item(key = "liked") { LikedCard(lib.liked, Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(246.dp)) }
            item(key = "kinds") { Box(Modifier.padding(horizontal = 18.dp).padding(top = 18.dp, bottom = 4.dp)) { Segments(kinds, kind, Modifier.fillMaxWidth(), height = 44.dp, even = true) { Shelfs.kind = it } } }
            if (all.isEmpty()) item(key = "none") { NothingKept("", Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) { create() } }
            val size = (w - gap) / 2
            all.chunked(2).forEachIndexed { i, row -> item(key = "two$i") { Row(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp), horizontalArrangement = Arrangement.spacedBy(gap.dp)) { row.forEach { x -> ItemCard(x, { open(x) }, width = size.dp, onLongClick = { longPress(x) }) } } } }
        }
        item(key = "more") { Column { DeskTitle(tr("Lagi dalam Pustaka", "More in the library")); MoreTiles(lib) } }
        item(key = "stats") { val name by com.mouara.music.core.Prefs.ytName.flow.collectAsState(); Column { DeskTitle(tr("Pendengaran kau", "Your listening")); ListeningCard(name) } }
        val history = Library.recentSongs(if (desk) 12 else 20)
        if (history.isNotEmpty()) shelf(com.mouara.music.yt.Shelf(tr("Baru dimainkan", "Recently played"), history, style = com.mouara.music.yt.ShelfStyle.List), "libh")
    }
}

@Composable
private fun NothingKept(q: String, modifier: Modifier, create: () -> Unit) = Column(modifier) {
    Text(if (q.isEmpty()) tr("Simpan album dan playlist", "Keep albums and playlists") else tr("Tiada padanan", "No matches"), style = poster(22.5f, 600), color = Color.White); Spacer(Modifier.height(5.dp))
    Text(tr("Album dan playlist yang disimpan muncul di sini.", "Albums and playlists you keep appear here."), style = M.t.subhead, color = Color.White.copy(alpha = 0.78f)); Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { PlayPill(tr("Cari album", "Find albums"), R.drawable.ic_search) { Nav.select(com.mouara.music.ui.nav.Tab.Search) }; SmallPill(tr("Playlist baharu", "New playlist"), R.drawable.ic_plus, create) }
}

@Composable
private fun LikedCard(songs: List<Song>, modifier: Modifier) {
    val art = songs.firstOrNull()?.thumbnail
    Box(modifier.clip(RoundedRectangle(30.dp)).background(Brush.verticalGradient(listOf(Color(0xFF34383C), Color(0xFF0A0B0D)))).pressable({ Nav.push(Route.LibraryList("liked")) })) {
        if (art != null) { Artwork(art, Modifier.fillMaxSize(), RoundedRectangle(0.dp), hdSize = 900); Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.1f to Color.Black.copy(alpha = 0.06f), 0.55f to Color.Black.copy(alpha = 0.34f), 1f to Color.Black.copy(alpha = 0.90f)))) }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(25.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) { Text(tr("Lagu yang\ndisukai", "Songs\nyou like"), style = poster(if (LocalDesk.current) 37f else 41f), color = Color.White); Spacer(Modifier.height(10.dp)); Text(tr("${songs.size} lagu", "${songs.size} songs"), style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = Color.White.copy(alpha = 0.88f)) }
            if (songs.isNotEmpty()) Box(Modifier.size(52.dp).clip(Capsule()).background(Color.White).pressable({ PlayerConn.play(songs, 0, from = tr("Lagu disukai", "Liked songs")) }), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.io_play), tr("Main", "Play"), tint = Ink, modifier = Modifier.size(19.dp)) }
        }
    }
}

@Composable
private fun MoreTiles(lib: com.mouara.music.data.LibraryData) {
    val gone = remember(lib.trash) { Library.bin().size }; fun to(k: String): () -> Unit = { Nav.push(Route.LibraryList(k)) }
    Tiles(buildList {
        add(Tile(R.drawable.ic_list_music, tr("Semua playlist", "All playlists"), tr("Folder, pintar, arkib", "Folders, smart, archive"), to("playlists"))); add(Tile(R.drawable.ic_sparkles, tr("Keluaran baharu", "New releases"), tr("Daripada artis yang diikuti", "From artists you follow")) { Nav.push(Route.Releases) })
        add(Tile(R.drawable.ic_disc_album, tr("Semua album", "All albums"), "${lib.albums.size}", to("albums"))); add(Tile(R.drawable.ic_mic_vocal, tr("Semua artis", "All artists"), "${lib.artists.size}", to("artists")))
        add(Tile(R.drawable.ic_download, tr("Dimuat turun", "Downloads"), "${lib.downloads.size}", to("downloads"))); add(Tile(R.drawable.ic_folder, tr("Muzik tempatan", "Local music"), "${lib.local.size}", to("local")))
        add(Tile(R.drawable.ic_audio_lines, tr("Dikenal pasti", "Recognised"), "${lib.identified.size}", to("identified"))); add(Tile(R.drawable.ic_tag, tr("Tag dan bintang", "Tags and stars"), "${lib.notes.size}") { Nav.push(Route.Tags) })
        if (lib.lines.isNotEmpty()) add(Tile(R.drawable.ic_message_square_quote, tr("Baris disimpan", "Kept lines"), "${lib.lines.size}") { Nav.push(Route.KeptLines) })
        if (lib.later.isNotEmpty()) add(Tile(R.drawable.ic_list_clock, tr("Dengar kemudian", "Listen later"), "${lib.later.size}", to("later")))
        if (gone > 0) add(Tile(R.drawable.ic_trash, tr("Tong sampah", "Bin"), "$gone") { Nav.push(Route.Bin) })
    })
}

private class Tile(val icon: Int, val name: String, val count: String?, val go: () -> Unit)

/** The other parts of the library as cards. */
@Composable
private fun Tiles(all: List<Tile>) {
    val desk = LocalDesk.current; val across = if (desk) (LocalConfiguration.current.screenWidthDp / 240).coerceIn(3, 5) else 2; val gap = if (desk) 12.dp else 10.dp
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(gap)) { all.chunked(across).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
        row.forEach { t -> Row(Modifier.weight(1f).height(if (desk) 76.dp else 72.dp).card(RoundedRectangle(24.dp)).pressable(t.go).padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(t.icon), null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) { Text(t.name, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis); if (t.count != null) Text(t.count, style = M.t.footnote, color = M.c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } }
        repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
    } } }
}

// ------------------------------------------------------------------------------------------------ settings

private class Part(val key: String, val icon: Int, val name: String, val route: Route, val line: Boolean = false)
private val parts get() = listOf(
    Part("root", R.drawable.ic_user_round, tr("Akaun dan segerak", "Accounts and sync"), Route.Settings), Part("general", R.drawable.ic_globe, tr("Umum", "General"), Route.SettingsPage("general"), true),
    Part("appearance", R.drawable.ic_contrast, tr("Rupa", "Appearance"), Route.SettingsPage("appearance")), Part("effects", R.drawable.ic_sparkles, tr("Kesan & animasi", "Effects & animation"), Route.SettingsPage("effects")), Part("lyrics", R.drawable.ic_message_square_text, tr("Lirik", "Lyrics"), Route.SettingsPage("lyrics")), Part("desk", R.drawable.ic_clock, tr("Mod meja", "Desk mode"), Route.SettingsPage("desk"), true),
    Part("playback", R.drawable.io_play, tr("Main balik", "Playback"), Route.SettingsPage("playback")), Part("performance", R.drawable.ic_zap, tr("Prestasi", "Performance"), Route.SettingsPage("performance")), Part("battery", R.drawable.ic_leaf, tr("Bateri", "Battery"), Route.SettingsPage("battery"), true),
    Part("island", R.drawable.ic_smartphone, "Dynamic Island", Route.SettingsPage("island")), Part("drive", R.drawable.ic_steering_wheel, tr("Mod memandu", "Driving mode"), Route.SettingsPage("drive")), Part("widgets", R.drawable.ic_layout_grid, "Widget", Route.SettingsPage("widgets"), true),
    Part("data", R.drawable.ic_database, "Data", Route.SettingsPage("data")), Part("about", R.drawable.ic_info, tr("Tentang", "About"), Route.SettingsPage("about")),
)

/** Whether two pages are both settings: then only the right side changes. */
fun Route.isSettings() = this == Route.Settings || this is Route.SettingsPage

internal object SettingsFind { var query by mutableStateOf("") }

/** The settings lying on their side: their parts stand at the left and stay there. */
@Composable
fun SettingsDesk(route: Route) {
    val conf = LocalConfiguration.current; val side = 263.dp; val here = when (route) { Route.Settings -> "root"; is Route.SettingsPage -> route.page; else -> "" }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(side + 18.dp).padding(start = 18.dp, top = TopHeight + 8.dp)) {
            Text(tr("Tetapan", "Settings"), style = poster(23f, 600), color = Color.White, modifier = Modifier.padding(start = 6.dp)); Spacer(Modifier.height(15.dp))
            Row(Modifier.fillMaxWidth().height(40.dp).clip(Capsule()).background(CardTone.copy(alpha = 0.90f)).padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_search), null, tint = Color.White.copy(alpha = 0.84f), modifier = Modifier.size(14.dp)); Spacer(Modifier.width(10.dp)); val s = M.t.footnote.copy(fontWeight = FontWeight.Medium)
                Box(Modifier.weight(1f)) { if (SettingsFind.query.isEmpty()) Text(tr("Cari dalam tetapan", "Search the settings"), style = s, color = Color.White.copy(alpha = 0.76f), maxLines = 1); BasicTextField(SettingsFind.query, { SettingsFind.query = it }, singleLine = true, textStyle = s.copy(color = Color.White), cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth()) }
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).clip(RoundedRectangle(24.dp)).background(CardTone.copy(alpha = 0.90f)).verticalScroll(rememberScrollState()).padding(6.dp)) {
                parts.forEach { p -> val on = p.key == here && SettingsFind.query.isBlank()
                    Row(Modifier.fillMaxWidth().height(38.dp).clip(Capsule()).background(if (on) Color.White else Color.Transparent).pressable({ SettingsFind.query = ""; Nav.swap(p.route) }).padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(p.icon), null, tint = if (on) Ink else Color.White, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(13.dp)); Text(p.name, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = if (on) Ink else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (p.line) Box(Modifier.padding(horizontal = 13.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
                }
            }
            Spacer(Modifier.height(com.mouara.music.ui.shell.LocalChromePadding.current))
        }
        CompositionLocalProvider(LocalConfiguration provides android.content.res.Configuration(conf).apply { screenWidthDp = (conf.screenWidthDp - side.value - 36).toInt() }) {
            Box(Modifier.weight(1f).fillMaxHeight().padding(start = 18.dp)) {
                if (SettingsFind.query.trim().length >= 2) LargeTitleScreen(tr("Carian", "Search"), actions = {}) { item(key = "hits") { com.mouara.music.ui.settings.SettingsHits(SettingsFind.query) } }
                else if (route is Route.SettingsPage) com.mouara.music.ui.settings.SettingsPage(route.page) else com.mouara.music.ui.settings.SettingsScreen()
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ sound

/** A ready-made sound as a card with its shape drawn on it; the chosen one is white. */
@Composable
internal fun SoundCard(key: String, name: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p by animateFloatAsState(if (on) 1f else 0f, if (Fx.moves()) spring(0.9f, 420f) else snap(), label = "sound"); val ink = lerp(Color.White, Ink, p)
    Column(modifier.height(112.dp).clip(RoundedRectangle(22.dp)).background(lerp(CardTone.copy(alpha = 0.92f), Color.White, p)).pressable(onClick).padding(horizontal = 15.dp, vertical = 13.dp)) {
        Canvas(Modifier.fillMaxWidth().weight(1f).padding(bottom = 8.dp)) { shapeOf(key, ink) }
        Row(verticalAlignment = Alignment.CenterVertically) { Text(name, style = M.t.subhead.copy(fontWeight = FontWeight.Bold), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); if (on) Icon(painterResource(R.drawable.ic_check), null, tint = ink, modifier = Modifier.size(15.dp)) }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.shapeOf(key: String, ink: Color) {
    val w = size.width; val h = size.height; val m = h * 0.55f; val line = 1.7.dp.toPx()
    fun draw(a: Float = 1f, thick: Float = line, f: (Float) -> Float) { val path = Path(); var x = 0f; path.moveTo(0f, m - f(0f) * h); while (x < w) { x = (x + 2f).coerceAtMost(w); path.lineTo(x, m - f(x / w) * h) }; drawPath(path, ink.copy(alpha = a), style = Stroke(thick, cap = StrokeCap.Round)) }
    fun wave(n: Float, amp: Float, shift: Float = 0f) = { t: Float -> sin((t * n + shift) * 2 * PI.toFloat()) * amp }
    fun rings(n: Int) { for (i in 1..n) { val k = i / n.toFloat(); val ry = h * 0.46f * k; val rx = (ry * 2.5f).coerceAtMost(w * 0.48f * k); drawOval(ink.copy(alpha = 1f - 0.72f * k * (n - 1) / n), Offset(w / 2 - rx, h / 2 - ry), Size(rx * 2, ry * 2), style = Stroke(line)) } }
    when (key) {
        "Normal" -> { drawLine(ink, Offset(0f, m), Offset(w, m), line); drawCircle(ink, 3.dp.toPx(), Offset(w / 2, m)) }
        "Superb" -> { draw(0.4f, f = wave(2f, 0.24f, 0.08f)); draw(0.65f, f = wave(2f, 0.24f, 0.04f)); draw(f = wave(2f, 0.24f)) }
        "Bass" -> draw(thick = line * 2f, f = wave(1.5f, 0.36f)); "Warm" -> draw(thick = line * 1.5f, f = wave(1.2f, 0.20f))
        "Bright" -> draw { t -> sin(t * 9f * 2 * PI.toFloat()) * (0.05f + 0.30f * t) }
        "Vocal" -> draw { t -> exp(-((t - 0.5f) * 9f).let { it * it }) * 0.52f - 0.1f }; "Karaoke" -> draw { t -> 0.16f - exp(-((t - 0.5f) * 7f).let { it * it }) * 0.44f }
        "Night" -> draw(f = wave(3f, 0.08f)); "Studio" -> draw { t -> val s = (t * 16).toInt() / 16f; sin(s * 2 * 2 * PI.toFloat()) * 0.24f }
        "Orbit" -> { drawOval(ink.copy(alpha = 0.55f), Offset(w * 0.22f, m - h * 0.20f), Size(w * 0.56f, h * 0.40f), style = Stroke(line)); drawCircle(ink.copy(alpha = 0.6f), 4.dp.toPx(), Offset(w / 2, m)); drawCircle(ink, 3.dp.toPx(), Offset(w * 0.72f, m + h * 0.13f)) }
        "Spatial" -> rings(3); "Concert", "Cinema" -> rings(4); "Stadium" -> rings(5)
        else -> draw(f = wave(2f, 0.2f))
    }
}
