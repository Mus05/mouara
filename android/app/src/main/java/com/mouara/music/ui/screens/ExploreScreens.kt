package com.mouara.music.ui.screens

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
import com.mouara.music.ui.components.QuickTile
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
        item(key = "search") { SearchPill() }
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

/** Looks like the search field and opens it. */
@Composable
private fun SearchPill() {
    val c = M.c
    Row(
        Modifier.padding(horizontal = Gutter).fillMaxWidth().height(58.dp).clip(Capsule()).background(c.card).pressable({ Nav.select(com.mouara.music.ui.nav.Tab.Search) }).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.io_search), null, tint = c.text2, modifier = Modifier.size(20.dp))
        Text(tr("Artis, lagu atau lirik", "Artists, songs or lyrics"), style = M.t.body, color = c.text2, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun ExploreButtons(s: Shelf) {
    val icons = listOf(R.drawable.ic_sparkles, R.drawable.ic_trending_up, R.drawable.ic_sun_moon)
    Row(Modifier.padding(start = Gutter, end = Gutter, top = Gap), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        s.items.filterIsInstance<Mood>().take(3).forEachIndexed { i, m -> QuickTile(icons[i % 3], m.title, Modifier.weight(1f)) { open(m) } }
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
            add(Station(tr("Muzik disukai", "Liked Music"), tr("Radio dari lagu kegemaran", "Radio from your likes"), null, Scene.Silk) {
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

/** One station large and round like a dial, all of them below. The arrows look around; play and the tiles start one. */
@Composable
private fun StationDeck(stations: List<Station>) {
    val c = M.c
    var at by rememberSaveable { mutableIntStateOf(0) }
    val cur = at.coerceIn(0, stations.lastIndex)
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val from by NowPlaying.queueName.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    fun go(d: Int) { at = Math.floorMod(cur + d, stations.size) }
    @Composable fun Face(s: Station, m: Modifier) { if (s.art != null) Artwork(s.art, m, CircleShape, hdSize = 544) else ScenePicture(s.scene, m, CircleShape) }
    Column {
        Column(
            Modifier.padding(horizontal = Gutter).fillMaxWidth().lift(Round.xl).clip(Round.xl).background(c.card).padding(top = 26.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val on = playing && from.startsWith(stations[cur].name)
            val turn by loop(0f, 360f, 24_000, rest = 0f)
            AnimatedContent(cur, contentAlignment = Alignment.Center, label = "station", transitionSpec = {
                val d = if (targetState > initialState) 1 else -1
                (slideInHorizontally(spring(dampingRatio = 0.78f, stiffness = 260f)) { it / 2 * d } + fadeIn(tween(220)) + scaleIn(spring(dampingRatio = 0.78f, stiffness = 260f), initialScale = 0.8f)) togetherWith
                    (slideOutHorizontally(tween(240)) { -it / 2 * d } + fadeOut(tween(180)) + scaleOut(tween(240), targetScale = 0.8f)) using SizeTransform(clip = false)
            }) { i ->
                val s = stations[i.coerceIn(0, stations.lastIndex)]
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Face(s, Modifier.size(if (wide) 150.dp else 196.dp).graphicsLayer { rotationZ = if (on && i == cur) turn else 0f })
                    Text(s.name, style = M.t.title2, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp))
                    Text(s.sub, style = M.t.subhead, color = c.text2, maxLines = 1)
                }
            }
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                @Composable fun Arrow(icon: Int, label: String, d: Int) = Box(Modifier.size(50.dp).clip(CircleShape).pressable({ go(d) }), contentAlignment = Alignment.Center) { Icon(painterResource(icon), label, tint = c.text, modifier = Modifier.size(24.dp)) }
                Arrow(R.drawable.io_play_skip_back, tr("Stesen sebelum", "Previous station"), -1)
                PlayDot(66.dp, icon = if (on) R.drawable.io_pause else R.drawable.io_play) { if (on) PlayerConn.toggle() else stations[cur].play() }
                Arrow(R.drawable.io_play_skip_forward, tr("Stesen seterusnya", "Next station"), 1)
            }
        }
        SectionHeader(tr("Stesen kau", "Your stations"))
        Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(Gap)) {
            val cols = if (wide) 4 else 2
            stations.chunked(cols).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    row.forEachIndexed { k, s ->
                        val i = r * cols + k
                        PictureTile(s.name, Modifier.weight(1f), selected = i == cur, onClick = { at = i; s.play() }) { Face(s, it) }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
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
