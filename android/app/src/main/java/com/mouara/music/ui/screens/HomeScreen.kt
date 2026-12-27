package com.mouara.music.ui.screens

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
import com.mouara.music.ui.components.QuickTile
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

    val playing by NowPlaying.song.collectAsState()
    // While the large card is in view the dock keeps quiet about the song.
    val heroShown by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.any { it.key == "hero" && it.offset + it.size > 220 } } }
    LaunchedEffect(heroShown, playing == null) { Chrome.heroVisible = heroShown && playing != null }
    DisposableEffect(Unit) { onDispose { Chrome.heroVisible = false } }

    Box(Modifier.fillMaxSize()) {
        LivingHeader(headerFade)
        LargeTitleScreen(greeting(name), barTitle = tr("Utama", "Home"), state = state) {
            item(key = "greet") { GreetingLine() }
            if (chip == null) item(key = "hero") { ResumeHero(recent) }
            item(key = "quick-tiles") {
                Row(Modifier.padding(start = Gutter, end = Gutter, top = Gap), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    QuickTile(R.drawable.ic_shuffle, tr("Rawak", "Shuffle"), Modifier.weight(1f)) {
                        val liked = Library.data.value.liked
                        val fromPage = page?.shelves?.flatMap { it.items }?.filterIsInstance<Song>().orEmpty()
                        val pool = liked.ifEmpty { fromPage }
                        if (pool.isNotEmpty()) PlayerConn.play(pool.shuffled(), 0, from = tr("Rawak", "Shuffle"))
                    }
                    QuickTile(R.drawable.ic_mic, tr("Kenal lagu", "Recognise"), Modifier.weight(1f)) { Nav.push(Route.Identify) }
                    QuickTile(R.drawable.ic_steering_wheel, tr("Memandu", "Driving"), Modifier.weight(1f)) { com.mouara.music.drive.Drive.start() }
                }
            }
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
                    if (recent.size > 1 && chip == null) item(key = "keep") { Box(Modifier.reveal("home-keep")) { SongColumns(tr("Baru didengar", "Recently heard"), recent.drop(1)) } }
                    p.shelves.filter { it !== quick }.forEachIndexed { i, s -> shelf(s, "home$i") }
                    if (loadingMore) item(key = "more") { Loading() }
                }
            }
        }
    }
}

/** The one large card on Home: what is playing now, or the last song, ready to go on. */
@Composable
internal fun ResumeHero(recent: List<Song>) {
    val c = M.c
    val now by NowPlaying.song.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val s = now ?: recent.firstOrNull() ?: return
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val label = if (now != null && playing) tr("Sedang dimainkan", "Now playing") else tr("Teruskan", "Keep going")
    val on = now != null && playing
    val drift by loop(0f, 1f, 16_000, rest = 0f, reverse = true)
    val go = { if (now != null) Nav.playerOpen = true else open(s, recent, label) }
    val shape = Round.xl
    Box(Modifier.padding(horizontal = Gutter).fillMaxWidth().reveal("home-hero").lift(shape).clip(shape).background(c.card).pressable(go, { longPress(s) }).padding(12.dp)) {
        val picture = @Composable { m: Modifier ->
            Box(m.clip(Round.m).onGloballyPositioned { p -> if (Chrome.heroVisible) TapFx.target = p.boundsInRoot().center }) {
                // The picture drifts a little while the music plays: alive, never busy.
                val move = Modifier.fillMaxSize().graphicsLayer { val z = 1.03f + 0.05f * drift; scaleX = z; scaleY = z }
                if (s.thumbnail != null) Artwork(s.thumbnail, move, RectangleShape, hdSize = 1080) else ScenePicture(Scene.Lamp, move, RectangleShape)
            }
        }
        val words = @Composable { m: Modifier ->
            Row(m, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (on) { EqBars(true, c.accent, Modifier.size(13.dp, 11.dp)); Spacer(Modifier.width(6.dp)) }
                        Text(label, style = M.t.caption, color = c.text2)
                    }
                    Text(s.title, style = M.t.title2, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    Text(s.artistText, style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(14.dp))
                PlayDot(58.dp, icon = if (on) R.drawable.io_pause else R.drawable.io_play) { if (now != null) PlayerConn.toggle() else open(s, recent, label) }
            }
        }
        if (wide) Row(verticalAlignment = Alignment.CenterVertically) {
            picture(Modifier.size(150.dp)); words(Modifier.weight(1f).padding(horizontal = 20.dp))
        } else Column {
            picture(Modifier.fillMaxWidth().aspectRatio(1.38f)); words(Modifier.padding(start = 8.dp, end = 4.dp, top = 14.dp, bottom = 4.dp))
        }
    }
}

/** "Made for you": one cover per mix, two in view, with the sign of the mix on a small cushion. */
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
                    Box(Modifier.size(side)) {
                        val covers = m.covers
                        // Never the same picture twice in a row of mixes that share an artist.
                        if (covers.isNotEmpty()) Artwork(covers[i % covers.size], Modifier.fillMaxSize(), Round.m, hdSize = 544) else ScenePicture(Scene.at(i), Modifier.fillMaxSize())
                        Box(Modifier.padding(10.dp).size(38.dp).clip(CircleShape).background(c.card), contentAlignment = Alignment.Center) {
                            if (busy == m.key) androidx.compose.material3.CircularProgressIndicator(color = c.text, strokeWidth = 1.8.dp, modifier = Modifier.size(17.dp))
                            else Icon(painterResource(m.icon), null, tint = c.text, modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(m.title, style = M.t.callout, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 11.dp))
                    Text(m.sub, style = M.t.footnote, color = c.text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
