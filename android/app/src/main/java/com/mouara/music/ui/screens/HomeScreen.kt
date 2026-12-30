package com.mouara.music.ui.screens

import com.mouara.music.ui.components.onFinger
import com.mouara.music.core.now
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
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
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
import com.mouara.music.ui.shell.restOnChrome
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Chip
import com.mouara.music.yt.Page
import com.mouara.music.yt.ShelfStyle
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.mouara.music.ui.alive.GreetingBlock
import com.mouara.music.ui.alive.SkeletonShelves
import com.mouara.music.ui.alive.VibeRow
import com.mouara.music.ui.alive.reveal

/** Outlives the page, like its scroll position: the filter is still on when you come back. */
private object HomeState {
    val chip = mutableStateOf<Chip?>(null)
    val mixes = mutableStateOf<List<com.mouara.music.data.Mix>>(emptyList())
}

@Composable
fun HomeScreen() {
    val c = M.c
    var chip by HomeState.chip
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
    val recent = remember(lib.history.size, lib.history.firstOrNull()?.at) { Library.recentSongs(16) }
    // Goes through the whole history, so it is worked out aside; meanwhile the last ones stay.
    var mixes by HomeState.mixes
    LaunchedEffect(lib.history.size / 5, lib.liked.size / 5) { mixes = withContext(Dispatchers.Default) { com.mouara.music.data.Mixes.build(lib) } }

    val name by com.mouara.music.core.Prefs.ytName.flow.collectAsState()
    val hidden = com.mouara.music.core.Fx.homeHidden.now().split(',').toSet()
    val order = homeOrder(com.mouara.music.core.Opt.homeOrder.now()); val pinsOn = com.mouara.music.core.Opt.homePins.now()
    val pinned = remember(lib.pins, lib.playlists, lib.savedPlaylists, lib.albums, lib.artists, pinsOn) { if (!pinsOn || lib.pins.isEmpty()) emptyList() else { val all = (lib.playlists.map { it.asPlaylist() } + lib.savedPlaylists + lib.albums + lib.artists).associateBy { it.key }; lib.pins.mapNotNull { all[it] } } }

    Box(Modifier.fillMaxSize()) {
        LargeTitleScreen(tr("Utama", "Home"), state = state, onRefresh = { load.refresh() }, actions = {
            GlassIconButton(R.drawable.ic_mic, { Nav.push(Route.Identify) }, size = 44.dp, iconSize = 20.dp, contentDescription = tr("Kenal lagu", "Identify a song")); ProfileButton()
        }) {
            if ("greet" !in hidden && (order[0] == "greet" || load.value !is Load.Ok)) item(key = "greet") { GreetingBlock(name) }
            when (val v = load.value) {
                is Load.Loading -> item(key = "loading") { SkeletonShelves() }
                is Load.Err -> item(key = "err") {
                    EmptyState(R.drawable.ic_wifi, tr("Tak dapat sambung", "Can't connect"), tr("Semak internet kau dan cuba lagi.", "Check your connection and try again.")) {
                        AccentButton(tr("Cuba lagi", "Try again"), R.drawable.ic_refresh_cw, { load.reload() })
                    }
                }
                is Load.Ok -> {
                    val p = v.value
                    val quick = p.shelves.firstOrNull { it.style == ShelfStyle.QuickPicks }
                    order.forEachIndexed { place, part -> when (part) {
                    "greet" -> if (place > 0 && "greet" !in hidden) item(key = "greet") { GreetingBlock(name) }
                    "pins" -> if (pinned.isNotEmpty() && chip == null) item(key = "pins") { Carousel(com.mouara.music.yt.Shelf(tr("Disemat", "Pinned"), pinned)) }
                    "quick" -> if (quick != null && "quick" !in hidden) item(key = "quick") { Box(Modifier.reveal("home-quick")) { QuickPicks(quick) } }
                    "mixes" -> if (mixes.isNotEmpty() && chip == null && "mixes" !in hidden) item(key = "mixes") { Box(Modifier.reveal("home-mixes")) { MixRow(mixes) } }
                    "vibes" -> if (chip == null && "vibes" !in hidden) item(key = "vibes") { VibeRow() }
                    "chips" -> if (p.chips.isNotEmpty() && "chips" !in hidden) item(key = "chips") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(p.chips, key = { it.title }) { ch ->
                                val sel = chip?.title == ch.title
                                com.mouara.music.ui.components.SoftChip(ch.title, sel, 16.dp, 9.dp) { chip = if (sel) null else ch }
                            }
                        }
                    }
                    "keep" -> if (recent.isNotEmpty() && chip == null && "keep" !in hidden) item(key = "keep") { Box(Modifier.reveal("home-keep")) { BigCards(tr("Teruskan", "Keep going"), recent) } }
                    "shelves" -> p.shelves.filter { it !== quick }.forEachIndexed { i, s -> shelf(s, "home$i") }
                    } }
                    if (loadingMore) item(key = "more") { Loading() }
                }
            }
        }
        // Floating glass actions (recognise music, shuffle), as in the Home reference.
        if (com.mouara.music.core.Fx.homeFab.now()) Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = LocalChromePadding.current + 6.dp).restOnChrome(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassIconButton(R.drawable.ic_steering_wheel, { com.mouara.music.drive.Drive.start() }, Modifier.popsIn(0), size = 54.dp, iconSize = 24.dp, contentDescription = tr("Mod memandu", "Driving mode"))
            GlassIconButton(R.drawable.ic_mic, { Nav.push(Route.Identify) }, Modifier.popsIn(1), size = 54.dp, iconSize = 22.dp, contentDescription = tr("Kenal lagu", "Identify a song"))
            GlassIconButton(R.drawable.ic_shuffle, {
                val liked = Library.data.value.liked
                val fromPage = page?.shelves?.flatMap { it.items }?.filterIsInstance<Song>().orEmpty()
                val pool = liked.ifEmpty { fromPage }
                if (pool.isNotEmpty()) PlayerConn.play(pool.shuffled(), 0, from = tr("Rawak", "Shuffle"))
            }, Modifier.popsIn(2), size = 54.dp, iconSize = 22.dp, contentDescription = tr("Main rawak", "Shuffle play"))
        }
    }
}

/** The floating buttons rise one after another, once each time the app is opened. */
@Composable
private fun Modifier.popsIn(i: Int): Modifier {
    if (!com.mouara.music.core.Fx.on(com.mouara.music.core.Fx.fabIn)) return this
    val first = remember { com.mouara.music.ui.alive.Reveal.seen.add("fab$i") }
    val a = remember { androidx.compose.animation.core.Animatable(if (first) 0f else 1f) }
    LaunchedEffect(Unit) { if (a.value < 1f) { kotlinx.coroutines.delay(350L + 110L * (2 - i)); a.animateTo(1f, androidx.compose.animation.core.spring(0.55f, 320f)) } }
    return graphicsLayer { val v = a.value; scaleX = v.coerceAtLeast(0.01f); scaleY = scaleX; alpha = v.coerceIn(0f, 1f); translationY = (1f - v) * 30.dp.toPx() }
}

/** The parts of Home that can be left out (Settings, Appearance). */
val homeParts get() = listOf(
    "greet" to tr("Sapaan", "Greeting"), "quick" to tr("Pilihan pantas", "Quick picks"), "mixes" to tr("Dicipta untuk kau", "Made for you"),
    "vibes" to tr("Rasa hari ini", "Today's vibe"), "chips" to tr("Cip penapis", "Filter chips"), "keep" to tr("Teruskan", "Keep going"),
    "pins" to tr("Disemat", "Pinned"), "shelves" to tr("Cadangan YouTube Music", "From YouTube Music"),
)

private val homeUsual = listOf("greet", "keep", "pins", "quick", "mixes", "vibes", "chips", "shelves")
/** The parts of Home as arranged; what the arrangement does not know yet stands where it always did. */
fun homeOrder(s: String): List<String> {
    val out = s.split(',').filter { it in homeUsual }.distinct().toMutableList(); if (out.isEmpty()) return homeUsual
    homeUsual.forEachIndexed { i, k -> if (k !in out) out.add(i.coerceAtMost(out.size), k) }
    return out
}

@Composable
fun SmallHeaderSpacer() = Spacer(Modifier.height(8.dp))

/** A round station: its covers turn in a disc of glass. */
@Composable
fun StationTile(title: String, subtitle: String?, covers: List<String?>, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(modifier, contentAlignment = Alignment.TopCenter) { com.mouara.music.ui.components.DiscCard(covers, title, subtitle, size = size, onClick = onClick) }
}

/** "Made for you": discs of glass with the covers of the mix. */
@Composable
internal fun MixRow(mixes: List<com.mouara.music.data.Mix>) {
    var busy by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Column {
        com.mouara.music.ui.components.SectionHeader(tr("Dicipta untuk kau", "Made for you"))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(mixes, key = { it.key }) { m ->
                com.mouara.music.ui.components.DiscCard(m.covers, m.title, m.sub, busy = busy == m.key) {
                    if (busy == null) {
                        busy = m.key
                        scope.launch {
                            val songs = runCatching { com.mouara.music.data.Mixes.songs(m) }.getOrDefault(m.own)
                            if (songs.isNotEmpty()) PlayerConn.play(songs, 0, from = m.title)
                            else com.mouara.music.ui.components.Overlay.toast(tr("Tak dapat susun mix. Semak internet.", "Could not build the mix. Check the internet."))
                            busy = null
                        }
                    }
                }
            }
        }
    }
}
