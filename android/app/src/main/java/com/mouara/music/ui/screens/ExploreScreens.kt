package com.mouara.music.ui.screens

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.RectangleShape
import com.mouara.music.ui.alive.loop
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.PictureTile
import com.mouara.music.ui.components.PlayDot
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.theme.Gap
import com.mouara.music.ui.theme.Gutter
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.Scene
import com.mouara.music.ui.theme.ScenePicture
import com.mouara.music.ui.theme.lift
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

/** The three doors of Explore (new, charts, moods), each with its own picture. */
@Composable
private fun ExploreButtons(s: Shelf) {
    val scenes = listOf(Scene.Tea, Scene.Lamp, Scene.Silk)
    Row(Modifier.padding(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        s.items.filterIsInstance<Mood>().take(3).forEachIndexed { i, m -> PictureTile(m.title, Modifier.weight(1f).height(88.dp), onClick = { open(m) }) { ScenePicture(scenes[i % 3], it, RectangleShape) } }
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
    val stations = remember(lib, topArtists) {
        buildList {
            add(Station(tr("Supermix saya", "My Supermix"), tr("Campuran tanpa henti", "An endless mix"), null, Scene.Hills) {
                val seed = (lib.history.map { it.song } + lib.liked).randomOrNull()
                if (seed != null) PlayerConn.playRadio(seed, tr("Supermix saya", "My Supermix")) else Nav.select(com.mouara.music.ui.nav.Tab.Explore)
            })
            add(Station(tr("Muzik disukai", "Liked Music"), tr("Dari lagu kegemaran", "From your likes"), null, Scene.Silk) {
                val seed = lib.liked.randomOrNull()
                if (seed != null) PlayerConn.play(listOf(seed) + lib.liked.shuffled().filter { it.id != seed.id }.take(30), 0, from = tr("Muzik disukai", "Liked Music"))
                else com.mouara.music.ui.components.Overlay.toast(tr("Suka beberapa lagu dahulu", "Like a few songs first"))
            })
            topArtists.forEach { name ->
                val seed = lib.history.firstOrNull { e -> e.song.artists.any { it.name == name } }?.song ?: return@forEach
                add(Station(name, tr("Radio artis", "Artist radio"), seed.thumbnail, Scene.Record) { PlayerConn.playRadio(seed, "$name Radio") })
            }
        }
    }
    LargeTitleScreen("Radio") {
        item(key = "stations") { StationDeck(stations) }
        if (mixes.isNotEmpty()) item(key = "mixes") { Carousel(Shelf(tr("Campuran anda", "Your Mixes"), mixes)) }
        when (val v = moods.value) {
            is Load.Ok -> v.value.shelves.forEachIndexed { i, s -> shelf(s, "rm$i") }
            is Load.Loading -> item { com.mouara.music.ui.alive.SkeletonShelves(quickPicks = false) }
            is Load.Err -> item { ErrorRetry { moods.reload() } }
        }
    }
}

private class Station(val name: String, val sub: String, val art: String?, val scene: Scene, val play: () -> Unit)

/** The house stations as two large pictures, then a round one for every artist you play often. */
@Composable
private fun StationDeck(stations: List<Station>) {
    val c = M.c
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val from by NowPlaying.queueName.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val (artists, house) = stations.partition { it.scene == Scene.Record }
    fun live(s: Station) = playing && from.startsWith(s.name)
    Column {
        Row(Modifier.padding(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(Gap)) {
            house.forEach { s ->
                PictureTile(s.name, Modifier.weight(1f).height(if (wide) 150.dp else 172.dp), sub = s.sub, live = live(s), shape = Round.l, onClick = { if (live(s)) PlayerConn.toggle() else s.play() }) { ScenePicture(s.scene, it, RectangleShape) }
            }
        }
        if (artists.isNotEmpty()) {
            SectionHeader(tr("Radio artis", "Artist radio"))
            LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(artists, key = { it.name }) { s ->
                    Column(Modifier.width(96.dp).pressable({ if (live(s)) PlayerConn.toggle() else s.play() }), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            Artwork(s.art, Modifier.size(96.dp), CircleShape, hdSize = 226)
                            if (live(s)) Box(Modifier.size(96.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { com.mouara.music.ui.components.EqBars(true, androidx.compose.ui.graphics.Color.White, Modifier.size(22.dp, 19.dp)) }
                        }
                        Text(s.name, style = M.t.footnote.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 9.dp))
                    }
                }
            }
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
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            s.items.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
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
