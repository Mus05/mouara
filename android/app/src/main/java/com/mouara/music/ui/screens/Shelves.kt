package com.mouara.music.ui.screens

import com.mouara.music.ui.theme.Gap
import com.mouara.music.ui.theme.Gutter
import com.mouara.music.ui.theme.wordsBelow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.alive.reveal
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.ItemCard
import com.mouara.music.ui.components.PictureTile
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.Scene
import com.mouara.music.ui.theme.ScenePicture
import com.mouara.music.ui.theme.card
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.Mood
import com.mouara.music.yt.Playlist
import com.mouara.music.yt.Shelf
import com.mouara.music.yt.ShelfStyle
import com.mouara.music.yt.Song
import com.mouara.music.yt.YtItem

/** What tapping any item does. Songs start a radio from that song (or play the list they came from). */
fun open(item: YtItem, context: List<YtItem> = emptyList(), from: String? = null) {
    when (item) {
        is Song -> {
            val songs = context.filterIsInstance<Song>()
            if (songs.size > 1) PlayerConn.play(songs, songs.indexOfFirst { it.id == item.id }.coerceAtLeast(0), from = from)
            else PlayerConn.playRadio(item)
        }
        is Album -> Nav.push(Route.AlbumPage(item.browseId, item))
        is Artist -> Nav.push(Route.ArtistPage(item.id, item))
        is Playlist -> if (item.local) Nav.push(Route.LocalPlaylistPage(item.id)) else Nav.push(Route.PlaylistPage(item.id, item))
        is Mood -> Nav.push(Route.Browse(item.title, item.browseId, item.params))
    }
}

fun longPress(item: YtItem) {
    when (item) {
        is Song -> Actions.songMenu(item)
        is Album -> Actions.albumMenu(item, emptyList())
        is Playlist -> Actions.playlistMenu(item, emptyList())
        else -> Unit
    }
}

fun LazyListScope.shelf(s: Shelf, keyPrefix: String) {
    when (s.style) {
        ShelfStyle.QuickPicks -> item(key = "$keyPrefix-${s.title}") { Box(Modifier.reveal("$keyPrefix-${s.title}")) { QuickPicks(s) } }
        ShelfStyle.Moods -> item(key = "$keyPrefix-${s.title}") { Box(Modifier.reveal("$keyPrefix-${s.title}")) { MoodGrid(s) } }
        ShelfStyle.List -> {
            item(key = "$keyPrefix-h-${s.title}") {
                SectionHeader(s.title, Modifier.reveal("$keyPrefix-h-${s.title}"), onMore = s.moreBrowseId?.let { id -> { moreOf(s, id) } })
            }
            items(s.items.take(8).size, key = { i -> "$keyPrefix-${s.title}-$i-${s.items[i].key}" }) { i ->
                val it = s.items[i]
                Box(Modifier.reveal("$keyPrefix-${s.title}-$i-${it.key}", delayMs = i * 35L)) {
                    if (it is Song) SongRow(it, { open(it, s.items, s.title) }, onMore = { Actions.songMenu(it) })
                    else CompactRow(it)
                }
            }
        }
        ShelfStyle.Carousel, ShelfStyle.Grid -> item(key = "$keyPrefix-${s.title}") { Box(Modifier.reveal("$keyPrefix-${s.title}")) { Carousel(s) } }
    }
}

private fun moreOf(s: Shelf, id: String) {
    if (id.startsWith("VL") || id.startsWith("PL") || id.startsWith("OLAK")) Nav.push(Route.PlaylistPage(id.removePrefix("VL")))
    else Nav.push(Route.Browse(s.title, id, s.moreParams))
}

@Composable
fun CompactRow(item: YtItem) {
    val c = M.c
    Row(
        Modifier.fillMaxWidth().pressable({ open(item) }, { longPress(item) }).padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(item.thumbnail, Modifier.size(58.dp), if (item is Artist) androidx.compose.foundation.shape.CircleShape else Round.s, hdSize = 226)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = M.t.body.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = com.mouara.music.ui.components.subtitleOf(item)
            Text(
                listOfNotNull(
                    when (item) { is Album -> item.kind ?: "Album"; is Artist -> "Artist"; is Playlist -> "Playlist"; else -> null },
                    sub.ifBlank { null },
                ).joinToString(" · "),
                style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun Carousel(s: Shelf, title: String = s.title) {
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    Column {
        SectionHeader(title, subtitle = s.subtitle, onMore = s.moreBrowseId?.let { id -> { moreOf(s, id) } })
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(s.items, key = { _, it -> it.key }) { i, item ->
                val video = item is Song && item.isVideo
                ItemCard(item, { open(item, s.items, s.title) }, modifier = Modifier.reveal("car-${s.title}-${item.key}", delayMs = (i.coerceAtMost(6)) * 55L), width = if (video) (if (wide) 300.dp else 248.dp) else (if (wide) 180.dp else 158.dp), onLongClick = { longPress(item) })
            }
        }
    }
}

/** "Quick picks": pages of 2×3 white cards with the cover flush on the left, like the Home reference. */
@Composable
fun QuickPicks(s: Shelf) {
    val c = M.c
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val cols = if (wide) 3 else 2
    val perPage = cols * 3
    val pages = s.items.chunked(perPage)
    val state = rememberPagerState { pages.size }
    Column {
        SectionHeader(s.title, subtitle = s.subtitle)
        HorizontalPager(state, contentPadding = PaddingValues(horizontal = 20.dp), pageSpacing = Gap) { p ->
            Column(verticalArrangement = Arrangement.spacedBy(Gap)) {
                pages[p].chunked(cols).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                        row.forEach { item ->
                            Row(
                                Modifier.weight(1f).height(60.dp).card(Round.s).pressable({ open(item, s.items, s.title) }, { longPress(item) }),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Artwork(item.thumbnail, Modifier.size(60.dp), androidx.compose.ui.graphics.RectangleShape, hdSize = 226)
                                Text(
                                    item.title, style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold, lineHeight = 18.sp), color = c.text, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 11.dp),
                                )
                            }
                        }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
fun MoodGrid(s: Shelf, title: String = s.title) {
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val cols = if (wide) 4 else 2
    val moods = remember(s) { s.items.filterIsInstance<Mood>() }
    // A picture that suits each name, but never one that was just used.
    val scenes = remember(moods) {
        val out = ArrayList<Scene>()
        moods.forEachIndexed { i, m ->
            val near = out.takeLast(5)
            out += Scene.forName(m.title, i).takeIf { it !in near } ?: (0 until Scene.entries.size).map { Scene.at(i + it) }.first { it !in near }
        }
        out
    }
    Column {
        if (title.isNotBlank()) SectionHeader(title)
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(Gap)) {
            moods.chunked(cols).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    row.forEachIndexed { i, m -> MoodTile(m, scenes[r * cols + i], Modifier.weight(1f)) }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun MoodTile(m: Mood, scene: Scene, modifier: Modifier = Modifier) {
    PictureTile(m.title, modifier.height(94.dp), onClick = { open(m) }) { ScenePicture(scene, it, androidx.compose.ui.graphics.RectangleShape) }
}

/** Big "Keep going" cards: tall covers with the name over a soft fade. */
@Composable
fun BigCards(title: String, items: List<YtItem>, subtitle: String? = null) {
    if (items.isEmpty()) return
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    Column {
        SectionHeader(title, subtitle = subtitle)
        LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(items, key = { _, it -> "big-" + it.key }) { _, item ->
                Box(Modifier.width(if (wide) 260.dp else 236.dp).aspectRatio(0.84f).pressable({ open(item, items, title) }, { longPress(item) }).clip(Round.l)) {
                    Artwork(item.thumbnail, Modifier.fillMaxSize(), androidx.compose.ui.graphics.RectangleShape, hdSize = 900)
                    Box(Modifier.fillMaxSize().wordsBelow(0.52f, 0.78f))
                    Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                        Text(item.title, style = M.t.title3.copy(lineHeight = 22.sp), color = androidx.compose.ui.graphics.Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val sub = com.mouara.music.ui.components.subtitleOf(item)
                        if (sub.isNotBlank()) Text(sub, style = M.t.subhead, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.84f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Songs three to a column, the next column peeking in from the side. */
@Composable
fun SongColumns(title: String, songs: List<Song>, subtitle: String? = null) {
    if (songs.isEmpty()) return
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val columns = remember(songs) { songs.chunked(3) }
    Column {
        SectionHeader(title, subtitle = subtitle)
        LazyRow(contentPadding = PaddingValues(horizontal = 4.dp)) {
            itemsIndexed(columns, key = { i, col -> "col-$i-${col.first().id}" }) { _, col ->
                Column(Modifier.width(if (columns.size == 1 && !wide) LocalConfiguration.current.screenWidthDp.dp - 8.dp else 330.dp)) {
                    col.forEach { s -> SongRow(s, { open(s, songs, title) }, onMore = { Actions.songMenu(s) }) }
                }
            }
        }
    }
}
