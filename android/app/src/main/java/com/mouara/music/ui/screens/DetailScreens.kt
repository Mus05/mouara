package com.mouara.music.ui.screens

import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.graphicsLayer
import com.mouara.music.ui.shell.restOnChrome
import com.mouara.music.ui.alive.rememberPull
import com.mouara.music.ui.components.rowMotion
import com.mouara.music.ui.components.keysOf
import com.mouara.music.core.Fx
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.mouara.music.R
import com.mouara.music.core.formatMinutes
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.shell.LocalChromePadding
import com.mouara.music.ui.shell.LocalDesk
import com.mouara.music.ui.shell.TopHeight
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.Playlist
import com.mouara.music.yt.PlaylistPage
import com.mouara.music.yt.ShelfStyle
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.launch

/** Shared layout for album / playlist pages: centred artwork, titles, play & shuffle, tracks. */
@Composable
internal fun CollectionScreen(
    title: String,
    art: String?,
    line1: String?,
    onLine1: (() -> Unit)?,
    line2: String?,
    description: String?,
    songs: List<Song>,
    numbered: Boolean,
    onMore: () -> Unit,
    loading: Boolean,
    error: Boolean,
    onRetry: () -> Unit,
    footer: String? = null,
    trailingItems: LazyListScope.() -> Unit = {},
    onSongMore: (Song) -> Unit = { Actions.songMenu(it) },
    onEndReached: (() -> Unit)? = null,
    covers: List<String>? = null,
    kind: String = "",
    heart: Pair<Boolean, () -> Unit>? = null,
    pin: String? = null,
) {
    val c = M.c; val desk = LocalDesk.current
    com.mouara.music.ui.glass.HeroPicture(art ?: covers?.firstOrNull() ?: songs.firstOrNull()?.thumbnail)
    // Longer playlists can be searched and sorted; the queue then follows what is shown.
    val tools = !numbered && songs.size >= 15
    val look = remember(title) { ListLook() }
    val shown = remember(songs, look.query, look.sort) { if (tools) look.of(songs) else songs }
    val keys = remember(shown) { keysOf(shown, "t") }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val state = rememberLazyListState()
    val backdrop = rememberLayerBackdrop()
    Veil(state)
    val scrolled by remember { derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 420 } }
    val fade = androidx.compose.animation.core.animateFloatAsState(if (scrolled) 1f else 0f, label = "f")
    val rows = if (desk) Modifier.width(songsWidth()) else Modifier
    val reads = { com.mouara.music.ui.components.Overlay.sheet { _ -> com.mouara.music.ui.components.SheetTitle(title); Text(description.orEmpty(), style = M.t.body, color = M.c.text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)); Spacer(Modifier.height(10.dp)) } }
    if (onEndReached != null) {
        val near by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 5 } }
        LaunchedEffect(near) { if (near) onEndReached() }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
            contentPadding = PaddingValues(top = if (desk) TopHeight else top + 56.dp, bottom = LocalChromePadding.current + 16.dp),
        ) {
            item(key = "head") {
                Box(Modifier.headShrinks(state)) {
                    DeskHead(kind, title, listOfNotNull(line1, line2?.split(" · ")?.filter { it != kind }?.joinToString(", ")?.ifBlank { null }, if (numbered) footer else null).joinToString(", "), onLine1, description, { reads() }) { SongButtons(shown, title, heart, pin, onMore) }
                }
            }
            if (loading && songs.isEmpty()) item { Loading() }
            if (error && songs.isEmpty()) item { ErrorRetry(onRetry) }
            if (tools) item(key = "tools") { Box(rows) { ListTools(look) } }
            items(shown.size, key = { i -> keys[i] }) { i ->
                val s = shown[i]
                SongRow(s, { PlayerConn.play(shown, i, from = title) }, modifier = rowMotion().then(rows), index = if (numbered) i + 1 else null, showArt = !numbered, onMore = { onSongMore(s) }, highlight = look.query)
            }
            if (tools && shown.isEmpty()) item { EmptyState(R.drawable.ic_search, tr("Tiada padanan", "No matches")) }
            if (footer != null && !numbered) item { Text(footer, style = M.t.footnote, color = c.text2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) }
            trailingItems()
        }
        // Floating glass top bar with the title appearing once the header scrolls away.
        if (desk) TopShade { fade.value } else TopBlurBar(backdrop, { fade.value }, title, true) {
            GlassIconButton(R.drawable.ic_ellipsis, onMore, size = 40.dp, iconSize = 20.dp, contentDescription = tr("Pilihan", "Options"))
        }
        com.mouara.music.ui.alive.ToTop(state, Modifier.align(Alignment.BottomCenter).padding(bottom = LocalChromePadding.current + 6.dp).restOnChrome())
    }
}

@Composable
fun AlbumScreen(r: Route.AlbumPage) {
    val load = rememberLoad("album:${r.id}") { YouTube.album(r.id) }
    val page = (load.value as? Load.Ok)?.value
    val album = page?.album ?: r.seed ?: Album(r.id, "")
    val songs = page?.songs.orEmpty()
    val total = songs.sumOf { (it.durationSec ?: 0).toLong() } * 1000
    CollectionScreen(
        title = album.title,
        art = album.thumbnail,
        line1 = album.artistText.ifBlank { null },
        onLine1 = album.artists.firstOrNull { it.id != null }?.let { a -> { Nav.push(Route.ArtistPage(a.id!!, Artist(a.id, a.name))) } },
        line2 = listOfNotNull(album.kind, album.year).joinToString(" · ").ifBlank { null },
        description = page?.description,
        songs = songs,
        numbered = true,
        onMore = { Actions.albumMenu(album, songs) },
        loading = load.value is Load.Loading,
        error = load.value is Load.Err,
        onRetry = { load.reload() },
        footer = if (songs.isNotEmpty()) "${songs.size} " + tr("lagu", "songs") + ", " + formatMinutes(total) else null,
        kind = album.kind ?: "Album", pin = album.key, heart = Library.data.collectAsState().value.albums.any { it.browseId == album.browseId } to { com.mouara.music.core.Haptic.tap(); Library.toggleAlbum(album) },
        trailingItems = { page?.more?.forEachIndexed { i, s -> shelf(s, "am$i") } },
    )
}

@Composable
fun PlaylistScreen(r: Route.PlaylistPage) {
    val load = rememberLoad("playlist:${r.id}") { YouTube.playlist(r.id) }
    val page = (load.value as? Load.Ok)?.value
    var busy by remember { mutableStateOf(false) }
    val p = page?.playlist ?: r.seed ?: Playlist(r.id, "")
    val songs = page?.songs.orEmpty()
    CollectionScreen(
        title = p.title,
        art = p.thumbnail ?: songs.firstOrNull()?.thumbnail,
        line1 = p.author,
        onLine1 = null,
        line2 = page?.subtitle ?: p.countLabel,
        description = page?.description,
        songs = songs,
        numbered = false,
        onMore = { Actions.playlistMenu(p, songs) },
        kind = "Playlist", pin = p.key, heart = Library.data.collectAsState().value.savedPlaylists.any { it.id == p.id } to { com.mouara.music.core.Haptic.tap(); Library.togglePlaylist(p) },
        loading = load.value is Load.Loading,
        error = load.value is Load.Err,
        onRetry = { load.reload() },
        footer = if (songs.isNotEmpty()) "${songs.size} " + tr("lagu", "songs") + songs.sumOf { (it.durationSec ?: 0) * 1000L }.let { if (it > 60_000) ", " + formatMinutes(it) else "" } else null,
        onEndReached = {
            val c = page?.continuation
            if (c != null && !busy) {
                busy = true
                kotlinx.coroutines.MainScope().launchSafe {
                    try {
                        val (more, next) = YouTube.playlistMore(c)
                        load.set(page.copy(songs = page.songs + more, continuation = next))
                    } finally { busy = false }
                }
            }
        },
    )
}

private fun kotlinx.coroutines.CoroutineScope.launchSafe(block: suspend () -> Unit) {
    launch { runCatching { block() } }
}

@Composable
fun LocalPlaylistScreen(r: Route.LocalPlaylistPage) {
    val lib by Library.data.collectAsState()
    val p = lib.playlists.firstOrNull { it.id == r.id }
    if (p == null) { EmptyState(R.drawable.ic_list_music, tr("Playlist tiada", "Playlist not found")); return }
    // What a rule gives changes with every song that is played.
    LaunchedEffect(r.id) { if (p.rule != null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Library.refill(r.id) } }
    val own = com.mouara.music.data.Covers.of(p.id)
    CollectionScreen(
        title = p.name,
        art = p.cover,
        line1 = if (p.rule != null) tr("Playlist pintar", "Smart playlist") else when (p.source) { "spotify" -> "Spotify"; "ytm" -> "YouTube Music"; else -> "Mouara" },
        onLine1 = null,
        line2 = "${p.songs.size} " + tr("lagu", "songs") + p.songs.sumOf { (it.durationSec ?: 0) * 1000L }.let { if (it > 60_000) " · " + formatMinutes(it) else "" },
        covers = if (own != null) null else remember(p.songs) { com.mouara.music.ui.components.fourCovers(p.songs) },
        description = listOfNotNull(p.about.ifBlank { null }, p.rule?.let { com.mouara.music.data.Rules.say(it) }).joinToString("\n\n").ifBlank { null },
        songs = p.songs,
        numbered = false,
        onMore = { Actions.playlistMenu(p.asPlaylist(), p.songs) },
        kind = "Playlist", pin = p.asPlaylist().key,
        loading = false, error = false, onRetry = {},
        onSongMore = { Actions.songMenu(it, playlistId = p.id.takeIf { p.rule == null }) },
        trailingItems = {
            if (p.songs.isEmpty() && p.rule != null) item { EmptyState(R.drawable.ic_wand_sparkles, tr("Belum ada lagu yang sepadan", "No songs match yet"), action = { com.mouara.music.ui.components.AccentButton(tr("Ubah peraturan", "Change the rules"), R.drawable.ic_sliders_horizontal, { Nav.push(Route.SmartList(p.id)) }) }) }
            else if (p.songs.isEmpty()) item { EmptyState(R.drawable.ic_list_plus, tr("Playlist kosong", "Empty playlist"), tr("Tambah lagu melalui menu ⋯ pada mana-mana lagu.", "Add songs from the ⋯ menu on any song.")) }
        },
    )
}

@Composable
fun ArtistScreen(r: Route.ArtistPage) {
    val c = M.c
    val load = rememberLoad("artist:${r.id}") { YouTube.artist(r.id) }
    val page = (load.value as? Load.Ok)?.value
    val lib by Library.data.collectAsState()
    val followed = lib.artists.any { it.id == r.id }
    val name = page?.artist?.title ?: r.seed?.title ?: ""
    val state = rememberLazyListState()
    val backdrop = rememberLayerBackdrop()
    val scrolled by remember { derivedStateOf { state.firstVisibleItemIndex > 0 } }
    val fade = androidx.compose.animation.core.animateFloatAsState(if (scrolled) 1f else 0f, label = "f")
    val topSongs = page?.shelves?.firstOrNull { it.style == ShelfStyle.List }?.items?.filterIsInstance<Song>().orEmpty()
    val stretch = if (Fx.on(Fx.heroStretch)) rememberPull { } else null; val desk = LocalDesk.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    com.mouara.music.ui.glass.HeroPicture(page?.banner ?: r.seed?.thumbnail ?: page?.artist?.thumbnail)
    Veil(state)
    // Pulled down, the picture grows with the finger.
    if (stretch != null) { androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.mouara.music.ui.glass.Hero.pull = 0f } }; LaunchedEffect(stretch) { androidx.compose.runtime.snapshotFlow { stretch.y }.collect { com.mouara.music.ui.glass.Hero.pull = it } } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = state, modifier = Modifier.fillMaxSize().then(if (stretch != null) Modifier.nestedScroll(stretch.stretch) else Modifier).layerBackdrop(backdrop), contentPadding = PaddingValues(top = if (desk) TopHeight else top + 56.dp, bottom = LocalChromePadding.current + 16.dp)) {
            item(key = "hero") {
                // A bare number is the number of those who follow.
                val many = page?.subscribers?.let { if (Regex("[\\d.,]+\\s?\\p{L}{0,2}").matches(it)) it + tr(" pelanggan", " subscribers") else it }
                Box(Modifier.headShrinks(state)) { DeskHead(tr("Artis", "Artist"), name, many, null, null, {}) { ArtistButtons(name, page, r.seed, topSongs, followed) } }
            }
            when (load.value) {
                is Load.Loading -> item { Loading() }
                is Load.Err -> item { ErrorRetry { load.reload() } }
                is Load.Ok -> {
                    page?.shelves?.forEachIndexed { i, s -> shelf(s, "ar$i") }
                    page?.description?.let { d ->
                        item(key = "about") {
                            Column {
                                SectionHeader(tr("Tentang", "About"))
                                Text(d, style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 16.dp), maxLines = 12, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        if (desk) TopShade { fade.value } else TopBlurBar(backdrop, { fade.value }, name, true) {
            page?.artist?.let { a -> GlassIconButton(R.drawable.ic_ellipsis, { artistMenu(a.copy(title = name)) }, size = 40.dp, iconSize = 20.dp, contentDescription = tr("Pilihan", "Options")) }
        }
    }
}

/** The head goes up more slowly than the page and fades on its way. */
@Composable
private fun Modifier.headShrinks(state: androidx.compose.foundation.lazy.LazyListState): Modifier = if (!Fx.on(Fx.headShrink)) this else graphicsLayer {
    val y = if (state.firstVisibleItemIndex == 0) state.firstVisibleItemScrollOffset.toFloat() else size.height; val p = (y / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
    translationY = y * 0.26f; alpha = 1f - p * p
}

@Composable
private fun ArtistButtons(name: String, page: com.mouara.music.yt.ArtistPage?, seed: Artist?, topSongs: List<Song>, followed: Boolean) {
    val radio = page?.radioEndpoint?.first
    PlayPill(tr("Main", "Play")) { com.mouara.music.core.Haptic.tap(); if (topSongs.isNotEmpty()) PlayerConn.play(topSongs, 0, from = name) else if (radio != null) PlayerConn.playRadio(Song(radio, name), "$name Radio") }
    RoundGlass(R.drawable.ic_shuffle, tr("Rawak", "Shuffle")) { if (topSongs.isNotEmpty()) PlayerConn.play(topSongs, 0, shuffle = true, from = name) }
    if (radio != null) RoundGlass(R.drawable.ic_radio, "Radio") { PlayerConn.playRadio(Song(radio, name), "$name Radio") }
    RoundGlass(if (followed) R.drawable.io_heart else R.drawable.ic_heart, if (followed) tr("Diikuti", "Following") else tr("Ikut", "Follow"), tint = if (followed) M.c.accent else androidx.compose.ui.graphics.Color.White) { (page?.artist ?: seed)?.let { com.mouara.music.core.Haptic.tap(); Library.toggleArtist(it.copy(title = name)) } }
    RoundGlass(R.drawable.ic_ellipsis, tr("Pilihan", "Options")) { (page?.artist ?: seed)?.let { artistMenu(it.copy(title = name)) } }
}

private fun artistMenu(a: Artist) = com.mouara.music.ui.components.Overlay.sheet { dismiss ->
    com.mouara.music.ui.components.MenuHeader(a.title, tr("Artis", "Artist"), a.thumbnail)
    com.mouara.music.ui.components.PinItem(a.key)
    com.mouara.music.ui.components.MenuItem(tr("Hantar ke geng", "Send to the gang"), R.drawable.ic_users) { dismiss(); com.mouara.music.ui.geng.sendItem(a) }
    com.mouara.music.ui.components.MenuItem(tr("Kongsi", "Share"), R.drawable.ic_share) { dismiss(); Actions.share("${a.title}\nhttps://music.youtube.com/channel/${a.id}") }
    com.mouara.music.ui.components.MenuItem(tr("Jangan main artis ini lagi", "Don't play this artist again"), R.drawable.ic_ban) {
        dismiss(); Library.blockArtist(a.title)
        com.mouara.music.ui.components.Overlay.toast(tr("Takkan dimainkan lagi", "Won't be played again"), R.drawable.ic_ban, tr("Batal", "Undo")) { Library.unblockArtist(a.title) }
    }
    Spacer(Modifier.height(6.dp))
}
