package com.mouara.music.ui.screens

import androidx.compose.ui.draw.blur
import com.mouara.music.ui.glass.glassEdge
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.graphicsLayer
import com.mouara.music.ui.shell.restOnChrome
import com.mouara.music.ui.alive.rememberPull
import com.mouara.music.ui.components.rowMotion
import com.mouara.music.ui.components.keysOf
import com.mouara.music.core.Fx
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.formatMinutes
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.glass.GlassPill
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.shell.LocalChromePadding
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
) {
    val c = M.c
    val shrink = Fx.on(Fx.headShrink)
    // Longer playlists can be searched and sorted; the queue then follows what is shown.
    val tools = !numbered && songs.size >= 15
    val look = remember(title) { ListLook() }
    val shown = remember(songs, look.query, look.sort) { if (tools) look.of(songs) else songs }
    val keys = remember(shown) { keysOf(shown, "t") }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val state = rememberLazyListState()
    val backdrop = rememberLayerBackdrop()
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val scrolled by remember { derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 420 } }
    val fade = androidx.compose.animation.core.animateFloatAsState(if (scrolled) 1f else 0f, label = "f")
    var expanded by remember { mutableStateOf(false) }
    if (onEndReached != null) {
        val near by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 5 } }
        LaunchedEffect(near) { if (near) onEndReached() }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
            contentPadding = PaddingValues(top = top + 56.dp, bottom = LocalChromePadding.current + 16.dp),
        ) {
            item(key = "head") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val big = Modifier.then(if (!shrink) Modifier else Modifier.graphicsLayer {
                        val y = if (state.firstVisibleItemIndex == 0) state.firstVisibleItemScrollOffset.toFloat() else size.height; val p = (y / size.height).coerceIn(0f, 1f)
                        translationY = y * 0.42f; scaleX = 1f - 0.34f * p; scaleY = scaleX; alpha = 1f - p * p
                    }).size(if (wide) 300.dp else 252.dp).shadow(28.dp, RoundedRectangle(34.dp), ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.35f))
                    Box(contentAlignment = Alignment.Center) {
                        // Its own colours, blurred, as a glow round it (Android 12+).
                        if (android.os.Build.VERSION.SDK_INT >= 31 && Fx.on(Fx.artGlow)) Artwork(art ?: covers?.firstOrNull(), big.blur(54.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded).graphicsLayer { alpha = 0.62f }, RoundedRectangle(34.dp), hdSize = 226)
                        if (covers != null) com.mouara.music.ui.components.Mosaic(covers, big.glassEdge(RoundedRectangle(34.dp), 0.8f), RoundedRectangle(34.dp), 900)
                        else Artwork(art, big.glassEdge(RoundedRectangle(34.dp), 0.8f), RoundedRectangle(34.dp), hdSize = 900)
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(title, style = M.t.title2, color = c.text, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (line1 != null) Text(
                        line1, style = M.t.title3.copy(fontWeight = FontWeight.Medium), color = c.accent, textAlign = TextAlign.Center, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = if (onLine1 != null) Modifier.pressable(onLine1) else Modifier,
                    )
                    if (line2 != null) Text(line2, style = M.t.footnote, color = c.text2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        com.mouara.music.ui.components.AccentButton(tr("Main", "Play"), R.drawable.io_play, { if (shown.isNotEmpty()) PlayerConn.play(shown, 0, from = title) }, Modifier.weight(1f))
                        com.mouara.music.ui.components.AccentButton(tr("Rawak", "Shuffle"), R.drawable.ic_shuffle, { if (shown.isNotEmpty()) PlayerConn.play(shown, 0, shuffle = true, from = title) }, Modifier.weight(1f), filled = false)
                    }
                    if (!description.isNullOrBlank()) {
                        Text(
                            description, style = M.t.subhead, color = c.text2, maxLines = if (expanded) 40 else 3, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 14.dp).fillMaxWidth().pressable({ expanded = !expanded }),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
            if (loading && songs.isEmpty()) item { Loading() }
            if (error && songs.isEmpty()) item { ErrorRetry(onRetry) }
            if (tools) item(key = "tools") { ListTools(look) }
            items(shown.size, key = { i -> keys[i] }) { i ->
                val s = shown[i]
                SongRow(s, { PlayerConn.play(shown, i, from = title) }, modifier = rowMotion(), index = if (numbered) i + 1 else null, showArt = !numbered, onMore = { onSongMore(s) }, highlight = look.query)
            }
            if (tools && shown.isEmpty()) item { EmptyState(R.drawable.ic_search, tr("Tiada padanan", "No matches")) }
            if (footer != null) item { Text(footer, style = M.t.footnote, color = c.text2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) }
            trailingItems()
        }
        // Floating glass top bar with the title appearing once the header scrolls away.
        TopBlurBar(backdrop, { fade.value }, title, true) {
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
    val stretch = if (Fx.on(Fx.heroStretch)) rememberPull { } else null
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val head = rememberArtistHead({ if (state.firstVisibleItemIndex > 0) 4000f else state.firstVisibleItemScrollOffset.toFloat() }, stretch)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = state, modifier = Modifier.fillMaxSize().then(if (stretch != null) Modifier.nestedScroll(stretch.stretch) else Modifier).layerBackdrop(backdrop), contentPadding = PaddingValues(bottom = LocalChromePadding.current + 16.dp)) {
            item(key = "hero") {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ArtistRoom(head, top)
                    Text(name, style = M.t.largeTitle, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
                    page?.subscribers?.let { Text(it, style = M.t.subhead, color = c.text2, modifier = Modifier.padding(top = 2.dp)) }
                }
            }
            item(key = "actions") {
                Row(Modifier.padding(horizontal = 16.dp).padding(top = 18.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.mouara.music.ui.components.AccentButton(tr("Main", "Play"), R.drawable.io_play, {
                        val radio = page?.radioEndpoint
                        when {
                            topSongs.isNotEmpty() -> PlayerConn.play(topSongs, 0, from = name)
                            radio?.first != null -> PlayerConn.playRadio(Song(radio.first!!, name), "$name Radio")
                        }
                    }, Modifier.weight(1f))
                    com.mouara.music.ui.components.AccentButton(if (followed) tr("Diikuti", "Following") else tr("Ikut", "Follow"), if (followed) R.drawable.ic_check else R.drawable.ic_plus, { (page?.artist ?: r.seed)?.let { Library.toggleArtist(it.copy(title = name)) } }, Modifier.weight(1f), filled = false)
                    page?.radioEndpoint?.first?.let { vid ->
                        GlassIconButton(R.drawable.ic_radio, { PlayerConn.playRadio(Song(vid, name), "$name Radio") }, size = 48.dp, iconSize = 20.dp, contentDescription = "Radio")
                    }
                }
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
        TopBlurBar(backdrop, { fade.value }, name, true, back = false)
        ArtistPicture(head, page?.banner, r.seed?.thumbnail ?: page?.artist?.thumbnail, top)
        TopBlurBar(backdrop, { 0f }, "", true) {
            page?.artist?.let { a -> GlassIconButton(R.drawable.ic_ellipsis, { artistMenu(a.copy(title = name)) }, size = 40.dp, iconSize = 20.dp, contentDescription = tr("Pilihan", "Options")) }
        }
    }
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
