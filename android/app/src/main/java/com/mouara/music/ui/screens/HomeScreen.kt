package com.mouara.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.alive.GreetingKicker
import com.mouara.music.ui.alive.GreetingLine
import com.mouara.music.ui.alive.LivingHeader
import com.mouara.music.ui.alive.Recap
import com.mouara.music.ui.alive.RecapBanner
import com.mouara.music.ui.alive.SkeletonShelves
import com.mouara.music.ui.alive.VibeRow
import com.mouara.music.ui.alive.recapSeason
import com.mouara.music.ui.alive.reveal
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.ChoiceChip
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.PlayDot
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.shell.LocalChromePadding
import com.mouara.music.ui.theme.Ink
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Pearl
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.Tone
import com.mouara.music.ui.theme.Tones
import com.mouara.music.ui.theme.edge
import com.mouara.music.ui.theme.ripples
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

    Box(Modifier.fillMaxSize()) {
        // Living aurora behind the top of the page; it melts away as you scroll.
        LivingHeader(headerFade)
        LargeTitleScreen(tr("Utama", "Home"), state = state, kicker = { GreetingKicker(name) }) {
            item(key = "greet") { GreetingLine() }
            if (chip == null) item(key = "hero") { ResumeHero(recent) }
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
                        LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(p.chips, key = { it.title }) { ch ->
                                val sel = chip?.title == ch.title
                                ChoiceChip(ch.title, sel) { chip = if (sel) null else ch }
                            }
                        }
                    }
                    if (recent.size > 1 && chip == null) item(key = "keep") { Box(Modifier.reveal("home-keep")) { BigCards(tr("Baru didengar", "Recently heard"), recent.drop(1)) } }
                    p.shelves.filter { it !== quick }.forEachIndexed { i, s -> shelf(s, "home$i") }
                    if (loadingMore) item(key = "more") { Loading() }
                }
            }
        }
        // Floating glass actions (driving mode, recognise music, shuffle) in one slim piece of glass.
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = LocalChromePadding.current + 6.dp).glass(Capsule(), lens = 12.dp, lensAmount = 18.dp).padding(vertical = 4.dp)) {
            FloatAction(R.drawable.ic_steering_wheel, tr("Mod memandu", "Driving mode")) { com.mouara.music.drive.Drive.start() }
            FloatAction(R.drawable.ic_mic, tr("Kenal pasti lagu", "Recognise a song")) { Nav.push(Route.Identify) }
            FloatAction(R.drawable.ic_shuffle, tr("Rawak", "Shuffle")) {
                val liked = Library.data.value.liked
                val fromPage = page?.shelves?.flatMap { it.items }?.filterIsInstance<Song>().orEmpty()
                val pool = liked.ifEmpty { fromPage }
                if (pool.isNotEmpty()) PlayerConn.play(pool.shuffled(), 0, from = tr("Rawak", "Shuffle"))
            }
        }
    }
}

@Composable
private fun FloatAction(icon: Int, label: String, onClick: () -> Unit) {
    Box(Modifier.size(50.dp).pressable(onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, tint = M.c.text, modifier = Modifier.size(20.dp))
    }
}

/** The one large picture on Home: what is playing now, or the last song, ready to go on. */
@Composable
internal fun ResumeHero(recent: List<Song>) {
    val now by NowPlaying.song.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val s = now ?: recent.firstOrNull() ?: return
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val label = when { now != null && playing -> tr("Sedang dimainkan", "Now playing"); else -> tr("Teruskan", "Keep going") }
    Box(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(if (wide) 190.dp else 226.dp).reveal("home-hero").clip(Round.l).edge(Round.l)
            .pressable({ if (now != null) Nav.playerOpen = true else open(s, recent, label) }, { longPress(s) }),
    ) {
        if (s.thumbnail != null) Artwork(s.thumbnail, Modifier.fillMaxSize(), RectangleShape, hdSize = 1080)
        else Box(Modifier.fillMaxSize().ripples(Tones.garnet, 0))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xE60B0A0C))))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 18.dp, end = if (wide) 84.dp else 16.dp, bottom = 16.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(label, style = M.t.footnote, color = Pearl.copy(alpha = 0.78f))
                Text(s.title, style = M.t.title2, color = Pearl, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.artistText, style = M.t.subhead, color = Pearl.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(14.dp))
            PlayDot(50.dp, fill = Pearl, ink = Ink, icon = if (now != null && playing) R.drawable.io_pause else R.drawable.io_play) { if (now != null) PlayerConn.toggle() else open(s, recent, label) }
        }
    }
}

@Composable
fun SmallHeaderSpacer() = Spacer(Modifier.height(8.dp))

@Composable
fun StationTile(title: String, subtitle: String?, tone: Tone, place: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.pressable(onClick)) {
        Box(Modifier.fillMaxWidth().height(158.dp).clip(Round.l).ripples(tone, place).edge(Round.l)) {
            Icon(painterResource(R.drawable.ic_radio), null, tint = Pearl.copy(alpha = 0.9f), modifier = Modifier.padding(16.dp).size(20.dp))
            Text(title, style = M.t.headline, color = Pearl, modifier = Modifier.align(Alignment.BottomStart).padding(16.dp))
        }
        if (subtitle != null) Text(subtitle, style = M.t.footnote, color = M.c.text2, modifier = Modifier.padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "Made for you": one cover per mix, with a glimpse of the songs in it. */
@Composable
internal fun MixRow(mixes: List<com.mouara.music.data.Mix>) {
    var busy by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val c = M.c
    Column {
        com.mouara.music.ui.components.SectionHeader(tr("Dicipta untuk kau", "Made for you"))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(mixes, key = { _, it -> it.key }) { i, m ->
                Column(
                    Modifier.width(156.dp).pressable({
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
                    Box(Modifier.size(156.dp).clip(Round.m).ripples(Tones.at(i + 1), i + 1).edge(Round.m)) {
                        if (busy == m.key) androidx.compose.material3.CircularProgressIndicator(color = Pearl, strokeWidth = 1.6.dp, modifier = Modifier.padding(14.dp).size(18.dp))
                        else Icon(painterResource(m.icon), null, tint = Pearl.copy(alpha = 0.9f), modifier = Modifier.padding(14.dp).size(18.dp))
                        Row(Modifier.align(Alignment.BottomStart).padding(12.dp), horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                            m.covers.forEach { url -> Artwork(url, Modifier.size(34.dp).border(1.5.dp, Tones.at(i + 1).deep, CircleShape), CircleShape, hdSize = 120) }
                        }
                    }
                    Text(m.title, style = M.t.callout, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                    Text(m.sub, style = M.t.footnote, color = c.text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
