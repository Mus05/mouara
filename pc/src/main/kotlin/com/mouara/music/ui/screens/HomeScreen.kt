package com.mouara.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.mouara.music.ui.components.ScrollRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.mouara.music.ui.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.shell.LocalChromePadding
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Chip
import com.mouara.music.yt.Page
import com.mouara.music.yt.ShelfStyle
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.launch

private fun greeting(): String {
    val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when (h) {
        in 5..11 -> tr("Selamat pagi", "Good morning")
        in 12..15 -> tr("Selamat tengah hari", "Good afternoon")
        in 16..18 -> tr("Selamat petang", "Good evening")
        else -> tr("Selamat malam", "Good night")
    }
}

@Composable
fun HomeScreen() {
    val c = M.c
    var chip by remember { mutableStateOf<Chip?>(null) }
    val load = rememberLoad("home:${chip?.params}") {
        // The first page is short for guests; pull a couple of continuations right away.
        var page = YouTube.home(params = chip?.params)
        var n = 0
        while (page.continuation != null && page.shelves.size < 8 && n < 3) {
            val more = runCatching { YouTube.home(continuation = page.continuation) }.getOrNull() ?: break
            page = Page(page.shelves + more.shelves, page.chips.ifEmpty { more.chips }, more.continuation)
            n++
        }
        page
    }
    val lib by Library.data.collectAsState()
    val state = rememberLazyListState()
    var loadingMore by remember { mutableStateOf(false) }
    val nearEnd by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 >= state.layoutInfo.totalItemsCount - 3 } }
    val page = (load.value as? Load.Ok)?.value
    LaunchedEffect(nearEnd, page?.continuation) {
        val p = page ?: return@LaunchedEffect
        if (nearEnd && p.continuation != null && !loadingMore) {
            loadingMore = true
            runCatching { YouTube.home(continuation = p.continuation) }.onSuccess { more ->
                load.set(Page(p.shelves + more.shelves, p.chips, more.continuation))
            }
            loadingMore = false
        }
    }
    val recent = remember(lib.history.size) { Library.recentSongs(16) }

    Box(Modifier.fillMaxSize()) {
        LargeTitleScreen(tr("Utama", "Home"), state = state) {
            item(key = "greet") {
                Text(greeting(), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
            }
            when (val v = load.value) {
                is Load.Loading -> item(key = "loading") { Loading() }
                is Load.Err -> item(key = "err") {
                    EmptyState(R.drawable.ic_wifi, tr("Tak dapat sambung", "Can't connect"), tr("Semak internet kau dan cuba lagi.", "Check your connection and try again.")) {
                        AccentButton(tr("Cuba lagi", "Try again"), R.drawable.ic_refresh_cw, { load.reload() })
                    }
                }
                is Load.Ok -> {
                    val p = v.value
                    val quick = p.shelves.firstOrNull { it.style == ShelfStyle.QuickPicks }
                    if (quick != null) item(key = "quick") { QuickPicks(quick) }
                    if (p.chips.isNotEmpty()) item(key = "chips") {
                        ScrollRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(p.chips, key = { it.title }) { ch ->
                                val sel = chip?.title == ch.title
                                Box(
                                    Modifier.clip(Capsule()).background(if (sel) c.text else c.chip)
                                        .pressable({ chip = if (sel) null else ch }).padding(horizontal = 16.dp, vertical = 9.dp),
                                ) { Text(ch.title, style = M.t.callout, color = if (sel) c.bg else c.text) }
                            }
                        }
                    }
                    if (recent.isNotEmpty() && chip == null) item(key = "keep") { BigCards(tr("Teruskan", "Keep going"), recent) }
                    p.shelves.filter { it !== quick }.forEachIndexed { i, s -> shelf(s, "home$i") }
                    if (loadingMore) item(key = "more") { Loading() }
                }
            }
        }
        // Floating glass actions (recognise music, shuffle), as in the Home reference.
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = LocalChromePadding.current + 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassIconButton(R.drawable.ic_mic, { Nav.push(Route.Identify) }, size = 54.dp, iconSize = 22.dp)
            GlassIconButton(R.drawable.ic_shuffle, {
                val liked = Library.data.value.liked
                val fromPage = page?.shelves?.flatMap { it.items }?.filterIsInstance<Song>().orEmpty()
                val pool = liked.ifEmpty { fromPage }
                if (pool.isNotEmpty()) PlayerConn.play(pool.shuffled(), 0, from = tr("Rawak", "Shuffle"))
            }, size = 54.dp, iconSize = 22.dp)
        }
    }
}

@Composable
fun SmallHeaderSpacer() = Spacer(Modifier.height(8.dp))

@Composable
fun StationTile(title: String, subtitle: String?, colors: List<androidx.compose.ui.graphics.Color>, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.pressable(onClick)) {
        Box(
            Modifier.fillMaxWidth().height(150.dp).clip(RoundedRectangle(18.dp))
                .background(androidx.compose.ui.graphics.Brush.linearGradient(colors)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.io_radio), null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(42.dp))
            Text(title, style = M.t.callout.copy(fontWeight = FontWeight.Bold), color = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
        }
        if (subtitle != null) Text(subtitle, style = M.t.footnote, color = M.c.text2, modifier = Modifier.padding(top = 6.dp), maxLines = 1)
        Spacer(Modifier.width(4.dp))
    }
}
