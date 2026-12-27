package com.mouara.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Pearl
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.Tones
import com.mouara.music.ui.theme.edge
import com.mouara.music.ui.theme.ripples
import com.mouara.music.yt.Mood
import com.mouara.music.yt.Page
import com.mouara.music.yt.Playlist
import com.mouara.music.yt.Shelf
import com.mouara.music.yt.ShelfStyle
import com.mouara.music.yt.YouTube

@Composable
fun ExploreScreen() {
    val load = rememberLoad("explore") { YouTube.explore() }
    LargeTitleScreen(tr("Teroka", "Explore")) {
        when (val v = load.value) {
            is Load.Loading -> item { com.mouara.music.ui.alive.SkeletonShelves(quickPicks = false) }
            is Load.Err -> item { ErrorRetry { load.reload() } }
            is Load.Ok -> {
                val shelves = v.value.shelves
                val nav = shelves.firstOrNull { it.style == ShelfStyle.Moods && it.title.isBlank() }
                if (nav != null) item(key = "nav") { ExploreButtons(nav) }
                shelves.filter { it !== nav }.forEachIndexed { i, s -> shelf(s, "ex$i") }
            }
        }
    }
}

@Composable
private fun ExploreButtons(s: Shelf) {
    val icons = listOf(R.drawable.ic_sparkles, R.drawable.ic_trending_up, R.drawable.ic_sun_moon)
    val tones = listOf(Tones.garnet, Tones.slate, Tones.moss)
    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        s.items.filterIsInstance<Mood>().take(3).forEachIndexed { i, m ->
            Column(
                Modifier.weight(1f).height(104.dp).clip(Round.m).ripples(tones[i % 3], i).edge(Round.m).pressable({ open(m) }).padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Icon(painterResource(icons[i % 3]), null, tint = Pearl.copy(alpha = 0.92f), modifier = Modifier.size(19.dp))
                Text(m.title, style = M.t.callout, color = Pearl, maxLines = 2)
            }
        }
    }
}

@Composable
fun ErrorRetry(onRetry: () -> Unit) {
    EmptyState(R.drawable.ic_wifi, tr("Tak dapat dimuat", "Couldn't load"), tr("Semak sambungan internet.", "Check your internet connection.")) {
        AccentButton(tr("Cuba lagi", "Try again"), R.drawable.ic_refresh_cw, onRetry)
    }
}

@Composable
fun RadioScreen() {
    val c = M.c
    val lib by Library.data.collectAsState()
    val home = rememberLoad("home:null") { YouTube.home() }
    val moods = rememberLoad("moods") { YouTube.moodsAndGenres() }
    val mixes = remember(home.value) {
        ((home.value as? Load.Ok)?.value?.shelves.orEmpty()).flatMap { it.items }.filterIsInstance<Playlist>()
            .filter { it.id.startsWith("RD") || it.title.contains("Mix", true) }.distinctBy { it.id }
    }
    val topArtists = remember(lib.stats) { lib.stats.artistMs.entries.sortedByDescending { it.value }.take(8).map { it.key } }
    LargeTitleScreen("Radio") {
        item(key = "stations") {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StationTile(tr("Supermix saya", "My Supermix"), tr("Campuran tanpa henti", "An endless mix"),
                    Tones.graphite, 0, Modifier.weight(1f)) {
                    val seed = (lib.history.map { it.song } + lib.liked).randomOrNull()
                    if (seed != null) PlayerConn.playRadio(seed, tr("Supermix saya", "My Supermix")) else Nav.select(com.mouara.music.ui.nav.Tab.Explore)
                }
                StationTile(tr("Muzik disukai", "Liked Music"), tr("Radio dari lagu kegemaran", "Radio from your likes"),
                    Tones.rosewood, 1, Modifier.weight(1f)) {
                    val seed = lib.liked.randomOrNull()
                    if (seed != null) PlayerConn.play(listOf(seed) + lib.liked.shuffled().filter { it.id != seed.id }.take(30), 0, from = tr("Muzik disukai", "Liked Music"))
                }
            }
        }
        if (mixes.isNotEmpty()) item(key = "mixes") { Carousel(Shelf(tr("Campuran anda", "Your Mixes"), mixes)) }
        if (topArtists.isNotEmpty()) item(key = "artists") {
            Column {
                SectionHeader(tr("Stesen artis kegemaran", "Stations from your artists"))
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(topArtists, key = { it }) { name ->
                        val seed = lib.history.firstOrNull { e -> e.song.artists.any { it.name == name } }?.song
                        Column(Modifier.width(136.dp).pressable({ seed?.let { PlayerConn.playRadio(it, "$name Radio") } })) {
                            Box(Modifier.size(136.dp).clip(Round.m)) {
                                com.mouara.music.ui.components.Artwork(seed?.thumbnail, Modifier.size(136.dp), Round.m, hdSize = 400)
                                Box(Modifier.size(136.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)))))
                                Icon(painterResource(R.drawable.ic_radio), null, tint = Pearl, modifier = Modifier.align(Alignment.BottomStart).padding(12.dp).size(17.dp))
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("$name Radio", style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = c.text, maxLines = 1)
                        }
                    }
                }
            }
        }
        when (val v = moods.value) {
            is Load.Ok -> v.value.shelves.forEachIndexed { i, s -> shelf(s, "rm$i") }
            is Load.Loading -> item { com.mouara.music.ui.alive.SkeletonShelves(quickPicks = false) }
            is Load.Err -> item { ErrorRetry { moods.reload() } }
        }
    }
}

@Composable
fun BrowseScreen(r: Route.Browse) {
    val load = rememberLoad("browse:${r.browseId}:${r.params}") { YouTube.browsePage(r.browseId, r.params) }
    LargeTitleScreen(r.title, actions = {}) {
        when (val v = load.value) {
            is Load.Loading -> item { com.mouara.music.ui.alive.SkeletonShelves(quickPicks = false) }
            is Load.Err -> item { ErrorRetry { load.reload() } }
            is Load.Ok -> {
                if (v.value.shelves.isEmpty()) item { EmptyState(R.drawable.ic_layout_grid, tr("Kosong", "Nothing here")) }
                v.value.shelves.forEachIndexed { i, s ->
                    if (s.style == ShelfStyle.Grid) item(key = "g$i") { GridShelf(s) } else shelf(s, "br$i")
                }
            }
        }
    }
}

@Composable
private fun GridShelf(s: Shelf) {
    val cols = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600) 4 else 2
    Column {
        if (s.title.isNotBlank()) SectionHeader(s.title)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            s.items.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { item ->
                        Box(Modifier.weight(1f)) {
                            com.mouara.music.ui.components.ItemCard(item, { open(item, s.items, s.title) }, Modifier.fillMaxWidth(), width = 400.dp, onLongClick = { longPress(item) })
                        }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Suppress("unused")
private fun Page.isEmpty() = shelves.isEmpty()
