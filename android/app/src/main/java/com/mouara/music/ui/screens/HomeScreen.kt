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
import com.mouara.music.ui.alive.LivingHeader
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
    val headerFade = { if (state.firstVisibleItemIndex > 0) 1f else (state.firstVisibleItemScrollOffset / 700f).coerceIn(0f, 1f) }

    Box(Modifier.fillMaxSize()) {
        // Living aurora behind the top of the page; it melts away as you scroll.
        LivingHeader(headerFade)
        LargeTitleScreen(tr("Utama", "Home"), state = state, onRefresh = { load.refresh() }) {
            if ("greet" !in hidden) item(key = "greet") { GreetingBlock(name) }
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
                    if (quick != null && "quick" !in hidden) item(key = "quick") { Box(Modifier.reveal("home-quick")) { QuickPicks(quick) } }
                    if (mixes.isNotEmpty() && chip == null && "mixes" !in hidden) item(key = "mixes") { Box(Modifier.reveal("home-mixes")) { MixRow(mixes) } }
                    if (chip == null && "vibes" !in hidden) item(key = "vibes") { VibeRow() }
                    if (p.chips.isNotEmpty() && "chips" !in hidden) item(key = "chips") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(p.chips, key = { it.title }) { ch ->
                                val sel = chip?.title == ch.title
                                com.mouara.music.ui.components.SoftChip(ch.title, sel, 16.dp, 9.dp) { chip = if (sel) null else ch }
                            }
                        }
                    }
                    if (recent.isNotEmpty() && chip == null && "keep" !in hidden) item(key = "keep") { Box(Modifier.reveal("home-keep")) { BigCards(tr("Teruskan", "Keep going"), recent) } }
                    p.shelves.filter { it !== quick }.forEachIndexed { i, s -> shelf(s, "home$i") }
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
)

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

/** "Made for you": covers fanned out like cards in a hand. */
@Composable
internal fun MixRow(mixes: List<com.mouara.music.data.Mix>) {
    var busy by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val white = androidx.compose.ui.graphics.Color.White
    Column {
        com.mouara.music.ui.components.SectionHeader(tr("Dicipta untuk kau", "Made for you"))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(mixes, key = { it.key }) { m ->
                val fan = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }; val fans = com.mouara.music.core.Fx.on(com.mouara.music.core.Fx.mixFan)
                Box(
                    Modifier.width(166.dp).height(212.dp).clip(RoundedRectangle(24.dp))
                        .then(if (!fans) Modifier else Modifier.onFinger({ scope.launch { fan.animateTo(1.55f, androidx.compose.animation.core.spring(0.5f, 420f)) } }) { scope.launch { fan.animateTo(1f, androidx.compose.animation.core.spring(0.45f, 260f)) } })
                        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color(m.a), androidx.compose.ui.graphics.Color(m.b))))
                        .pressable({
                            if (busy == null) {
                                busy = m.key
                                scope.launch {
                                    val songs = runCatching { com.mouara.music.data.Mixes.songs(m) }.getOrDefault(m.own)
                                    if (songs.isNotEmpty()) PlayerConn.play(songs, 0, from = m.title)
                                    else com.mouara.music.ui.components.Overlay.toast(tr("Tak dapat susun mix. Semak internet.", "Could not build the mix. Check the internet."))
                                    busy = null
                                }
                            }
                        }),
                ) {
                    m.covers.reversed().forEachIndexed { i, url ->
                        val k = m.covers.size - 1 - i // 0 = front
                        com.mouara.music.ui.components.Artwork(url, Modifier.align(Alignment.TopCenter).padding(top = 18.dp).size(88.dp).graphicsLayer {
                            val f = fan.value
                            rotationZ = when (k) { 0 -> 0f; 1 -> 13f; else -> -13f } * f
                            translationX = when (k) { 0 -> 0f; 1 -> 26.dp.toPx(); else -> -26.dp.toPx() } * f
                            translationY = if (k == 0) 0f else 7.dp.toPx()
                            scaleX = if (k == 0) 1f else 0.88f; scaleY = scaleX
                        }, RoundedRectangle(14.dp), hdSize = 226)
                    }
                    Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                        Text(m.title, style = M.t.headline.copy(fontWeight = FontWeight.ExtraBold), color = white, maxLines = 1)
                        Text(m.sub, style = M.t.caption, color = white.copy(alpha = 0.86f), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    if (busy == m.key) com.mouara.music.ui.alive.Spinner(white, 18.dp, 2.dp, Modifier.align(Alignment.TopEnd).padding(12.dp))
                    else Icon(painterResource(m.icon), null, tint = white.copy(alpha = 0.9f), modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(18.dp))
                }
            }
        }
    }
}
