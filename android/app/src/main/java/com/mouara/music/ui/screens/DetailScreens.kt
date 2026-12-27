package com.mouara.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.formatMinutes
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.PlayDot
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.glass.GlassPill
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.shell.LocalChromePadding
import com.mouara.music.ui.theme.Gap
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.lift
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
private fun CollectionScreen(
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
) {
    val c = M.c
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val state = rememberLazyListState()
    val backdrop = rememberLayerBackdrop()
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val scrolled by remember { derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 420 } }
    val fade by androidx.compose.animation.core.animateFloatAsState(if (scrolled) 1f else 0f, label = "f")
    var expanded by remember { mutableStateOf(false) }
    if (onEndReached != null) {
        val near by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 5 } }
        LaunchedEffect(near) { if (near) onEndReached() }
    }
    Box(Modifier.fillMaxSize()) {
        CoverLight(art, state)
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
            contentPadding = PaddingValues(top = top + 60.dp, bottom = LocalChromePadding.current + 16.dp),
        ) {
            item(key = "head") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Artwork(
                        art,
                        Modifier.size(if (wide) 280.dp else 236.dp).lift(Round.l, 24.dp),
                        Round.l, hdSize = 900,
                    )
                    Spacer(Modifier.height(24.dp))
                    Text(title, style = M.t.title1, color = c.text, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (line1 != null) Text(
                        line1, style = M.t.headline, color = c.text2, textAlign = TextAlign.Center, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp).then(if (onLine1 != null) Modifier.pressable(onLine1) else Modifier),
                    )
                    if (line2 != null) Text(line2, style = M.t.footnote, color = c.text2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                        AccentButton(tr("Main", "Play"), R.drawable.io_play, { if (songs.isNotEmpty()) PlayerConn.play(songs, 0, from = title) }, Modifier.weight(1f))
                        AccentButton(tr("Rawak", "Shuffle"), R.drawable.ic_shuffle, { if (songs.isNotEmpty()) PlayerConn.play(songs, 0, shuffle = true, from = title) }, Modifier.weight(1f), filled = false)
                    }
                    if (!description.isNullOrBlank()) {
                        Text(
                            description, style = M.t.subhead, color = c.text2, maxLines = if (expanded) 40 else 3, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 14.dp).fillMaxWidth().pressable({ expanded = !expanded }),
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                }
            }
            if (loading && songs.isEmpty()) item { Loading() }
            if (error && songs.isEmpty()) item { ErrorRetry(onRetry) }
            items(songs.size, key = { i -> "t$i-${songs[i].id}" }) { i ->
                val s = songs[i]
                SongRow(s, { PlayerConn.play(songs, i, from = title) }, index = if (numbered) i + 1 else null, showArt = !numbered, onMore = { onSongMore(s) })
            }
            if (footer != null) item { Text(footer, style = M.t.footnote, color = c.text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) }
            trailingItems()
        }
        // Floating glass top bar with the title appearing once the header scrolls away.
        TopBlurBar(backdrop, fade, title, true) {
            GlassIconButton(R.drawable.ic_ellipsis, onMore, size = 44.dp, iconSize = 20.dp, surface = c.card.copy(alpha = 0.92f), contentDescription = tr("Lagi", "More"))
        }
    }
}

/** The cover's own colours, far out of focus, behind the top of its page. Needs Android 12 for the blur. */
@Composable
private fun CoverLight(art: String?, state: LazyListState) {
    if (art == null || android.os.Build.VERSION.SDK_INT < 31) return
    val dark = M.c.dark
    Box(
        Modifier.fillMaxWidth().height(460.dp)
            .graphicsLayer {
                val gone = if (state.firstVisibleItemIndex > 0) 1f else (state.firstVisibleItemScrollOffset / 900f).coerceIn(0f, 1f)
                alpha = (1f - gone) * (if (dark) 0.34f else 0.30f); compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent { drawContent(); drawRect(Brush.verticalGradient(0f to Color.Black, 0.4f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn) },
    ) { Artwork(art, Modifier.fillMaxSize().blur(90.dp), RectangleShape, hdSize = 120) }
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
        line2 = listOfNotNull(album.kind, album.year, if (songs.isNotEmpty()) "${songs.size} " + tr("lagu", "songs") else null).joinToString(" · ").ifBlank { null },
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
        footer = if (songs.isNotEmpty()) "${songs.size} " + tr("lagu", "songs") else null,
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
    CollectionScreen(
        title = p.name,
        art = p.cover,
        line1 = when (p.source) { "spotify" -> "Spotify"; "ytm" -> "YouTube Music"; else -> "Mouara" },
        onLine1 = null,
        line2 = "${p.songs.size} " + tr("lagu", "songs"),
        description = null,
        songs = p.songs,
        numbered = false,
        onMore = { Actions.playlistMenu(p.asPlaylist(), p.songs) },
        loading = false, error = false, onRetry = {},
        onSongMore = { Actions.songMenu(it, playlistId = p.id) },
        trailingItems = {
            if (p.songs.isEmpty()) item { EmptyState(R.drawable.ic_list_plus, tr("Playlist kosong", "Empty playlist"), tr("Tambah lagu melalui menu ⋯ pada mana-mana lagu.", "Add songs from the ⋯ menu on any song.")) }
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
    val fade by androidx.compose.animation.core.animateFloatAsState(if (scrolled) 1f else 0f, label = "f")
    val topSongs = page?.shelves?.firstOrNull { it.style == ShelfStyle.List }?.items?.filterIsInstance<Song>().orEmpty()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = state, modifier = Modifier.fillMaxSize().layerBackdrop(backdrop), contentPadding = PaddingValues(bottom = LocalChromePadding.current + 16.dp)) {
            item(key = "hero") {
                Box(Modifier.fillMaxWidth().aspectRatio(if (LocalConfiguration.current.screenWidthDp >= 600) 2.2f else 1.05f)) {
                    Artwork(page?.banner ?: r.seed?.thumbnail, Modifier.fillMaxSize(), RoundedRectangle(0.dp), hdSize = 1440)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.40f to c.bg.copy(alpha = 0f), 0.84f to c.bg.copy(alpha = 0.86f), 1f to c.bg)))
                    Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, style = M.t.largeTitle, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        PlayDot(62.dp) {
                            val radio = page?.radioEndpoint
                            when {
                                topSongs.isNotEmpty() -> PlayerConn.play(topSongs, 0, from = name)
                                radio?.first != null -> PlayerConn.playRadio(Song(radio.first!!, name), "$name Radio")
                            }
                        }
                    }
                }
            }
            item(key = "actions") {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassPill({ (page?.artist ?: r.seed)?.let { Library.toggleArtist(it.copy(title = name)) } }, height = 46.dp, surface = if (followed) c.accent else c.card.copy(alpha = 0.92f)) {
                        Icon(painterResource(if (followed) R.drawable.ic_check else R.drawable.ic_plus), null, tint = if (followed) c.onAccent else c.text, modifier = Modifier.size(17.dp))
                        Text(if (followed) tr("Diikuti", "Following") else tr("Ikut", "Follow"), style = M.t.callout, color = if (followed) c.onAccent else c.text)
                    }
                    Spacer(Modifier.width(12.dp))
                    page?.subscribers?.let { Text(it, style = M.t.footnote, color = c.text2) }
                    Spacer(Modifier.weight(1f))
                    page?.radioEndpoint?.first?.let { vid ->
                        GlassIconButton(R.drawable.ic_radio, { PlayerConn.playRadio(Song(vid, name), "$name Radio") }, size = 46.dp, iconSize = 20.dp, surface = c.card.copy(alpha = 0.92f), contentDescription = "Radio")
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
                                Text(d, style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 20.dp), maxLines = 12, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.statusBarsPadding()) {}
        TopBlurBar(backdrop, fade, name, true) {}
    }
}
