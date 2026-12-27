package com.mouara.music.ui.screens

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.rememberLazyListState
import com.mouara.music.ui.components.rowMotion
import com.mouara.music.core.now
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import com.mouara.music.ui.alive.reveal
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.ItemCard
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.theme.M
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
        ShelfStyle.QuickPicks -> item(key = "$keyPrefix-${s.title}", contentType = "quick") { Box(Modifier.reveal("$keyPrefix-${s.title}")) { QuickPicks(s) } }
        ShelfStyle.Moods -> item(key = "$keyPrefix-${s.title}", contentType = "moods") { Box(Modifier.reveal("$keyPrefix-${s.title}")) { MoodGrid(s) } }
        ShelfStyle.List -> {
            item(key = "$keyPrefix-h-${s.title}", contentType = "header") {
                SectionHeader(s.title, Modifier.reveal("$keyPrefix-h-${s.title}"), onMore = s.moreBrowseId?.let { id -> { moreOf(s, id) } })
            }
            items(minOf(s.items.size, 8), key = { i -> "$keyPrefix-${s.title}-$i-${s.items[i].key}" }, contentType = { "row" }) { i ->
                val it = s.items[i]
                Box(rowMotion().reveal("$keyPrefix-${s.title}-$i-${it.key}", delayMs = i * 35L)) {
                    if (it is Song) SongRow(it, { open(it, s.items, s.title) }, onMore = { Actions.songMenu(it) })
                    else CompactRow(it)
                }
            }
        }
        ShelfStyle.Carousel, ShelfStyle.Grid -> item(key = "$keyPrefix-${s.title}", contentType = "carousel") { Box(Modifier.reveal("$keyPrefix-${s.title}")) { Carousel(s) } }
    }
}

private fun moreOf(s: Shelf, id: String) {
    if (id.startsWith("VL") || id.startsWith("PL") || id.startsWith("OLAK")) Nav.push(Route.PlaylistPage(id.removePrefix("VL")))
    else Nav.push(Route.Browse(s.title, id, s.moreParams))
}

@Composable
fun CompactRow(item: YtItem, highlight: String? = null) {
    val c = M.c
    Row(
        Modifier.fillMaxWidth().pressable({ open(item) }, { longPress(item) }).padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.mouara.music.ui.components.ItemArt(item, Modifier.size(54.dp), if (item is Artist) androidx.compose.foundation.shape.CircleShape else RoundedRectangle(8.dp), 226)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(com.mouara.music.ui.components.marked(item.title, highlight), style = M.t.body.copy(fontWeight = FontWeight.Medium), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(s.items, key = { _, it -> it.key }) { i, item ->
                val video = item is Song && item.isVideo
                ItemCard(item, { open(item, s.items, s.title) }, modifier = Modifier.reveal("car-${s.title}-${item.key}", delayMs = (i.coerceAtMost(6)) * 55L), width = if (video) (if (wide) 300.dp else 248.dp) else (if (wide) 180.dp else 152.dp), onLongClick = { longPress(item) })
            }
        }
    }
}

/** "Quick picks": pages of 2×3 rounded cards with artwork on the left, like the Home reference. */
@Composable
fun QuickPicks(s: Shelf) {
    val c = M.c
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val cols = if (wide) 3 else 2
    val perPage = cols * 3
    val pages = remember(s.items, perPage) { s.items.chunked(perPage) }
    val state = rememberPagerState { pages.size }
    Column {
        SectionHeader(s.title, subtitle = s.subtitle)
        HorizontalPager(state, contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 12.dp) { p ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                pages[p].chunked(cols).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { item ->
                            Row(
                                Modifier.weight(1f).height(64.dp).clip(RoundedRectangle(16.dp)).background(c.card)
                                    .pressable({ open(item, s.items, s.title) }, { longPress(item) }),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Artwork(item.thumbnail, Modifier.size(64.dp), RoundedRectangle(0.dp), hdSize = 226)
                                Text(
                                    item.title, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp),
                                )
                            }
                        }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (com.mouara.music.core.Fx.pageDots.now()) com.mouara.music.ui.components.PageDots(pages.size, { state.currentPage + state.currentPageOffsetFraction }, Modifier.padding(top = 12.dp))
    }
}

private val moodPalette = listOf(
    0xFFFF6B6B, 0xFFF7B731, 0xFF20BF6B, 0xFF0FB9B1, 0xFF4B7BEC, 0xFFA55EEA, 0xFFFD9644, 0xFFEB3B5A, 0xFF2D98DA, 0xFF8854D0,
)

@Composable
fun MoodGrid(s: Shelf, title: String = s.title) {
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val cols = if (wide) 4 else 2
    Column {
        if (title.isNotBlank()) SectionHeader(title)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            s.items.filterIsInstance<Mood>().chunked(cols).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEachIndexed { i, m -> MoodTile(m, (r * cols + i), Modifier.weight(1f)) }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
fun MoodTile(m: Mood, index: Int, modifier: Modifier = Modifier) {
    val base = m.color?.let { Color(it.toInt() or 0xFF000000.toInt()) } ?: Color(moodPalette[index % moodPalette.size])
    Box(
        modifier.aspectRatio(1.9f).clip(RoundedRectangle(16.dp))
            .background(Brush.linearGradient(listOf(base, base.copy(alpha = 0.72f).compositeOver(Color.Black))))
            .pressable({ open(m) }),
    ) {
        Text(
            m.title, style = M.t.headline.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 2,
            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
        )
    }
}

private fun Color.compositeOver(bg: Color): Color {
    val a = alpha
    return Color(red * a + bg.red * (1 - a), green * a + bg.green * (1 - a), blue * a + bg.blue * (1 - a), 1f)
}

/** Big "Keep going" cards: tall artwork with the title over a soft fade. */
@Composable
fun BigCards(title: String, items: List<YtItem>, subtitle: String? = null) {
    if (items.isEmpty()) return
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    Column {
        SectionHeader(title, subtitle = subtitle)
        val row = rememberLazyListState(); val deep = com.mouara.music.core.Fx.on(com.mouara.music.core.Fx.cardDepth)
        LazyRow(state = row, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(items, key = { _, it -> "big-" + it.key }) { at, item ->
                // -1 at the left edge of the screen, 0 where the first card rests, 1 one card further to the right.
                val place = { row.layoutInfo.visibleItemsInfo.firstOrNull { it.index == at }?.let { it.offset.toFloat() / it.size.coerceAtLeast(1) } ?: 0f }
                Box(
                    Modifier.width(if (wide) 300.dp else 264.dp).aspectRatio(0.82f)
                        .then(if (!deep) Modifier else Modifier.graphicsLayer { val far = kotlin.math.abs(place()).coerceIn(0f, 1f); val s = 1f - 0.055f * far; scaleX = s; scaleY = s }).clip(RoundedRectangle(24.dp))
                        .pressable({ open(item, items, title) }, { longPress(item) }),
                ) {
                    Artwork(item.thumbnail, Modifier.fillMaxSize().then(if (!deep) Modifier else Modifier.graphicsLayer { val p = place().coerceIn(-1.2f, 1.2f); scaleX = 1.16f; scaleY = 1.16f; translationX = -p * size.width * 0.065f }), RoundedRectangle(0.dp), hdSize = 900)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f))))
                    Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                        Text(item.title, style = M.t.title3.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val sub = com.mouara.music.ui.components.subtitleOf(item)
                        if (sub.isNotBlank()) Text(sub, style = M.t.subhead, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
