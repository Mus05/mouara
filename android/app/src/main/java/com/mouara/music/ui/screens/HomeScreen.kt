package com.mouara.music.ui.screens

import com.kyant.shapes.Capsule
import com.mouara.music.ui.theme.card
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.layout.height
import androidx.compose.ui.layout.boundsInRoot
import com.mouara.music.ui.alive.greeting
import com.mouara.music.ui.alive.loop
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.alive.GreetingLine
import com.mouara.music.ui.alive.LivingHeader
import com.mouara.music.ui.alive.Recap
import com.mouara.music.ui.alive.RecapBanner
import com.mouara.music.ui.alive.SkeletonShelves
import com.mouara.music.ui.alive.TapFx
import com.mouara.music.ui.alive.VibeRow
import com.mouara.music.ui.alive.recapSeason
import com.mouara.music.ui.alive.reveal
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.ChoiceChip
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.EqBars
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.PlayDot
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.shell.Chrome
import com.mouara.music.ui.theme.Gap
import com.mouara.music.ui.theme.Gutter
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.Scene
import com.mouara.music.ui.theme.ScenePicture
import com.mouara.music.ui.theme.lift
import com.mouara.music.yt.Chip
import com.mouara.music.yt.Page
import com.mouara.music.yt.ShelfStyle
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.launch

/** Outlives the page, like its scroll position: the filter is still on when you come back. */
private object HomeState { val chip = mutableStateOf<Chip?>(null) }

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
    val recent = remember(lib.history.size) { Library.recentSongs(16) }
    val mixes = remember(lib.history.size / 5, lib.liked.size / 5) { com.mouara.music.data.Mixes.build(lib) }

    val name by com.mouara.music.core.Prefs.ytName.flow.collectAsState()
    val headerFade = { if (state.firstVisibleItemIndex > 0) 1f else (state.firstVisibleItemScrollOffset / 700f).coerceIn(0f, 1f) }

    val shuffleAll = {
        val liked = Library.data.value.liked
        val fromPage = page?.shelves?.flatMap { it.items }?.filterIsInstance<Song>().orEmpty()
        val pool = liked.ifEmpty { fromPage }
        if (pool.isNotEmpty()) PlayerConn.play(pool.shuffled(), 0, from = tr("Rawak", "Shuffle"))
    }

    Box(Modifier.fillMaxSize()) {
        LivingHeader(headerFade)
        LargeTitleScreen(tr("Utama", "Home"), state = state, actions = { HomeActions(shuffleAll); ProfileButton() }, barActions = { ProfileButton() }) {
            item(key = "greet") { GreetingLine(name) }
            if (recapSeason()) item(key = "recap") { RecapBanner(Modifier.reveal("home-recap")) { Recap.open = true } }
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
                    if (quick != null) item(key = "quick") { Box(Modifier.reveal("home-quick")) { QuickPicks(quick) } }
                    if (mixes.isNotEmpty() && chip == null) item(key = "mixes") { Box(Modifier.reveal("home-mixes")) { MixRow(mixes) } }
                    if (chip == null) item(key = "vibes") { VibeRow() }
                    if (p.chips.isNotEmpty()) item(key = "chips") {
                        LazyRow(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(p.chips, key = { it.title }) { ch ->
                                val sel = chip?.title == ch.title
                                ChoiceChip(ch.title, sel) { chip = if (sel) null else ch }
                            }
                        }
                    }
                    if (recent.isNotEmpty() && chip == null) item(key = "keep") { Box(Modifier.reveal("home-keep")) { BigCards(tr("Teruskan", "Keep going"), recent) } }
                    p.shelves.filter { it !== quick }.forEachIndexed { i, s -> shelf(s, "home$i") }
                    if (loadingMore) item(key = "more") { Loading() }
                }
            }
        }
    }
}

/** Driving, recognise, shuffle: three signs in one capsule beside the title, where they cover nothing. */
@Composable
private fun HomeActions(shuffle: () -> Unit) {
    val c = M.c
    Row(Modifier.height(42.dp).card(Capsule()).padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        @Composable fun Sign(icon: Int, label: String, onClick: () -> Unit) = Box(Modifier.size(40.dp, 42.dp).pressable(onClick), contentAlignment = Alignment.Center) { Icon(painterResource(icon), label, tint = c.text, modifier = Modifier.size(20.dp)) }
        Sign(R.drawable.ic_steering_wheel, tr("Mod memandu", "Driving mode")) { com.mouara.music.drive.Drive.start() }
        Sign(R.drawable.ic_mic, tr("Kenal lagu", "Recognise a song")) { Nav.push(Route.Identify) }
        Sign(R.drawable.ic_shuffle, tr("Main rawak", "Shuffle"), shuffle)
    }
}

/** "Made for you": one cover per mix, two in view, each on its small pile. */
@Composable
internal fun MixRow(mixes: List<com.mouara.music.data.Mix>) {
    var busy by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val c = M.c
    val conf = LocalConfiguration.current
    val side = if (conf.screenWidthDp >= 600) 176.dp else (conf.screenWidthDp.dp - Gutter * 2 - Gap) / 2 - 8.dp
    Column {
        SectionHeader(tr("Dicipta untuk kau", "Made for you"))
        LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(Gap)) {
            itemsIndexed(mixes, key = { _, it -> it.key }) { i, m ->
                Column(
                    Modifier.width(side).pressable({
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
                    // A cover with two more behind it: a mix is a pile of records.
                    Box(Modifier.padding(top = 11.dp).size(side)) {
                        Box(Modifier.align(Alignment.TopCenter).offset(y = (-11).dp).size(side * 0.76f, 40.dp).clip(Round.s).background(c.text.copy(alpha = 0.09f)))
                        Box(Modifier.align(Alignment.TopCenter).offset(y = (-6).dp).size(side * 0.88f, 40.dp).clip(Round.s).background(lerp(c.bg, c.text, 0.18f)))
                        val covers = m.covers
                        // Never the same picture twice in a row of mixes that share an artist.
                        if (covers.isNotEmpty()) Artwork(covers[i % covers.size], Modifier.fillMaxSize(), Round.m, hdSize = 544) else ScenePicture(Scene.at(i), Modifier.fillMaxSize())
                        if (busy == m.key) Box(Modifier.fillMaxSize().clip(Round.m).background(Color(0xFF0A0A0E).copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { com.mouara.music.ui.alive.DropsLoading(Color.White) }
                    }
                    Text(m.title, style = M.t.callout, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 11.dp))
                    Text(m.sub, style = M.t.footnote, color = c.text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
