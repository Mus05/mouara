package com.mouara.music.ui.screens

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.rowMotion
import com.mouara.music.core.now
import com.mouara.music.core.Fx
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.shell.LocalChromePadding
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.SearchResult
import com.mouara.music.yt.Song
import com.mouara.music.yt.Suggestions
import com.mouara.music.yt.YouTube
import com.mouara.music.yt.YtItem
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Search state survives tab switches, like Apple Music. */
object SearchState {
    var query by mutableStateOf("")
    var submitted by mutableStateOf("")
    var filter by mutableStateOf(SearchFilter.All)
    var result by mutableStateOf<SearchResult?>(null)
    var loading by mutableStateOf(false)
    var error by mutableStateOf(false)
    var source by mutableStateOf(0) // 0 = YouTube Music, 1 = Library
    var suggestions by mutableStateOf<Suggestions?>(null)
    private val scope = MainScope()

    fun submit(q: String = query) {
        if (q.isBlank()) return
        query = q
        submitted = q
        Library.addSearch(q)
        run()
    }

    fun run() {
        val q = submitted
        if (q.isBlank()) return
        loading = true; error = false
        scope.launch {
            result = runCatching { YouTube.search(q, filter) }.onFailure { error = true }.getOrNull()
            loading = false
        }
    }

    fun more() {
        val r = result ?: return
        val c = r.continuation ?: return
        if (loading || filter == SearchFilter.All) return
        loading = true
        scope.launch {
            runCatching { YouTube.searchMore(c, filter) }.onSuccess { m ->
                result = r.copy(items = r.items + m.items, shelves = listOf(com.mouara.music.yt.Shelf(filter.label, r.items + m.items)), continuation = m.continuation)
            }
            loading = false
        }
    }
}

@OptIn(FlowPreview::class)
@Composable
fun SearchScreen() {
    val c = M.c
    val focus = LocalFocusManager.current
    val lib by Library.data.collectAsState()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val listState = rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }; val asks = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { if (Fx.searchKeyboard.value && SearchState.query.isEmpty()) { kotlinx.coroutines.delay(250); runCatching { asks.requestFocus() } } }
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
        if (said.isNotEmpty()) { SearchState.source = 0; SearchState.submit(said) }
    }
    fun speak() {
        val i = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, if (com.mouara.music.core.Lang.ms) "ms-MY" else java.util.Locale.getDefault().toLanguageTag()).putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, tr("Sebut nama lagu atau artis", "Say a song or artist"))
        runCatching { voice.launch(i) }.onFailure { com.mouara.music.ui.components.Overlay.toast(tr("Telefon ini tiada input suara", "This phone has no voice input"), R.drawable.ic_mic_off) }
    }
    val backdrop = rememberLayerBackdrop()
    LaunchedEffect(Unit) {
        snapshotFlow { SearchState.query }.debounce(250).distinctUntilChanged().collect { q ->
            SearchState.suggestions = if (q.isBlank() || q == SearchState.submitted) null else runCatching { YouTube.suggestions(q) }.getOrNull()
        }
    }
    val nearEnd by remember { derivedStateOf { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= listState.layoutInfo.totalItemsCount - 4 } }
    LaunchedEffect(nearEnd) { if (nearEnd) SearchState.more() }
    // A new search starts at the top; coming back to the old one does not move.
    val asked = SearchState.submitted + SearchState.filter.name
    val askedBefore = remember { arrayOf(asked) }
    LaunchedEffect(asked) { if (asked != askedBefore[0]) { askedBefore[0] = asked; listState.scrollToItem(0) } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
            contentPadding = PaddingValues(top = top + 132.dp, bottom = LocalChromePadding.current + 12.dp),
        ) {
            val typing = SearchState.query.isNotBlank() && SearchState.query != SearchState.submitted
            when {
                SearchState.source == 1 -> {
                    val q = SearchState.query.trim()
                    val sets = if (q.length < 2) emptyList() else (lib.playlists.map { it.asPlaylist() } + lib.savedPlaylists + lib.albums + lib.artists).filter { it.title.contains(q, true) || (it is Album && it.artistText.contains(q, true)) }
                    if (sets.isNotEmpty()) { item(key = "lib-sets-h") { SectionHeader(tr("Album, artis dan playlist", "Albums, artists and playlists") + " · ${sets.size}") }; items(sets, key = { "lib-" + it.key }) { CompactRow(it, q) } }
                    val all = (lib.liked + lib.local + lib.downloads + lib.playlists.flatMap { it.songs }).distinctBy { it.id }
                    val hits = if (q.isBlank()) all.take(50) else all.filter { it.title.contains(q, true) || it.artistText.contains(q, true) || it.album?.title?.contains(q, true) == true }
                    if (hits.isEmpty() && sets.isEmpty()) item { EmptyState(R.drawable.ic_search, tr("Tiada padanan dalam pustaka", "No matches in your library")) { if (q.isNotBlank()) AccentButton(tr("Cari di YouTube Music", "Search YouTube Music"), R.drawable.ic_search, { SearchState.source = 0; SearchState.submit(q) }) } }
                    if (hits.isNotEmpty() && q.isNotBlank()) item(key = "lib-n") { SectionHeader(tr("Lagu", "Songs") + " · ${hits.size}") }
                    items(hits.size, key = { "lib-${hits[it].id}" }) { i -> SongRow(hits[i], { com.mouara.music.playback.PlayerConn.play(hits, i) }, modifier = rowMotion(), onMore = { Actions.songMenu(hits[i]) }, highlight = q) }
                }
                typing -> {
                    if (SearchState.query.contains("https://") || SearchState.query.contains("youtu.be/")) item(key = "link") {
                        Row(Modifier.fillMaxWidth().pressable({ focus.clearFocus(); openLink(SearchState.query, scope) }).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ic_link), null, tint = c.accent, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp))
                            Text(tr("Buka pautan ini", "Open this link"), style = M.t.body.copy(fontWeight = FontWeight.SemiBold), color = c.accent)
                        }
                    }
                    val sug = SearchState.suggestions
                    if (sug != null) {
                        items(sug.queries, key = { "q-$it" }) { q ->
                            Row(Modifier.fillMaxWidth().pressable({ focus.clearFocus(); SearchState.submit(q) }).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(painterResource(R.drawable.ic_search), null, tint = c.text3, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(com.mouara.music.ui.components.marked(q, SearchState.query), style = M.t.body, color = c.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(painterResource(R.drawable.ic_arrow_up), null, tint = c.text3, modifier = Modifier.size(16.dp).pressable({ SearchState.query = q }))
                            }
                        }
                        items(sug.items, key = { "s-" + it.key }) { it -> ResultRow(it) }
                    }
                }
                SearchState.submitted.isBlank() -> {
                    if (lib.searches.isNotEmpty()) {
                        item(key = "recent-h") {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(tr("Carian terkini", "Recent searches"), style = M.t.title3.copy(fontWeight = FontWeight.Bold), color = c.text, modifier = Modifier.weight(1f))
                                Text(tr("Padam", "Clear"), style = M.t.callout, color = c.accent, modifier = Modifier.pressable({ Library.clearSearches() }))
                            }
                        }
                        items(lib.searches, key = { "r-$it" }) { q ->
                            Row(Modifier.fillMaxWidth().pressable({ SearchState.submit(q) }).padding(horizontal = 18.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(painterResource(R.drawable.ic_clock), null, tint = c.text3, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(q, style = M.t.body, color = c.text, modifier = Modifier.weight(1f), maxLines = 1)
                                Icon(painterResource(R.drawable.ic_x), null, tint = c.text3, modifier = Modifier.size(18.dp).pressable({ Library.removeSearch(q) }))
                            }
                        }
                    }
                    item(key = "browse") {
                        val moods = rememberLoad("moods") { YouTube.moodsAndGenres() }
                        (moods.value as? Load.Ok)?.value?.shelves?.firstOrNull()?.let { MoodGrid(it, tr("Layari kategori", "Browse categories")) }
                    }
                }
                else -> {
                    item(key = "filters") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(SearchFilter.entries, key = { it.name }) { f ->
                                val sel = SearchState.filter == f
                                com.mouara.music.ui.components.SoftChip(filterLabel(f), sel) { SearchState.filter = f; SearchState.run() }
                            }
                        }
                    }
                    val r = SearchState.result
                    if (SearchState.loading && r == null) item { Loading() }
                    else if (SearchState.error && r == null) item { ErrorRetry { SearchState.run() } }
                    else if (r != null) {
                        r.top?.let { t -> item(key = "top") { TopResult(t) } }
                        if (SearchState.filter == SearchFilter.All) r.shelves.forEachIndexed { i, s ->
                            item(key = "sh$i") { SectionHeader(s.title.ifBlank { tr("Keputusan", "Results") }) }
                            items(s.items.size, key = { j -> "sh$i-$j-${s.items[j].key}" }) { j -> ResultRow(s.items[j], s.items) }
                        } else {
                            items(r.items.size, key = { j -> "f-$j-${r.items[j].key}" }) { j -> ResultRow(r.items[j], r.items) }
                            if (SearchState.loading) item { Loading() }
                        }
                        if (r.items.isEmpty() && r.shelves.isEmpty() && r.top == null) item {
                            EmptyState(R.drawable.ic_search, tr("Tiada keputusan", "No results"), tr("Semak ejaan, atau cuba nama artis sahaja.", "Check the spelling, or try only the artist's name.")) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (SearchState.filter != SearchFilter.All) AccentButton(tr("Cari semua jenis", "Search everything"), null, { SearchState.filter = SearchFilter.All; SearchState.run() })
                                    AccentButton(tr("Cari dalam Pustaka", "Search my library"), null, { SearchState.source = 1 }, filled = false)
                                }
                            }
                        }
                    }
                }
            }
        }
        // Search header: glass field + source switch, floating over the list.
        Column(Modifier.fillMaxWidth().padding(top = top + 8.dp)) {
            Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).height(48.dp).then(if (Fx.searchGlow.now()) Modifier.glowing(focused, c.accent) else Modifier).glass(Capsule(), backdrop).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_search), null, tint = c.text2, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (SearchState.query.isEmpty()) Text(tr("Artis, Lagu, Lirik dan Lagi", "Artists, Songs, Lyrics and More"), style = M.t.body, color = c.text3, maxLines = 1)
                        BasicTextField(
                            SearchState.query, { SearchState.query = it }, singleLine = true,
                            textStyle = M.t.body.copy(color = c.text), cursorBrush = SolidColor(c.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); if (SearchState.query.contains("https://")) openLink(SearchState.query, scope) else SearchState.submit() }),
                            modifier = Modifier.fillMaxWidth().focusRequester(asks).onFocusChanged { focused = it.isFocused },
                        )
                    }
                    if (SearchState.query.isEmpty()) Icon(painterResource(R.drawable.ic_mic), tr("Cari dengan suara", "Search by voice"), tint = c.text2, modifier = Modifier.size(20.dp).clip(CircleShape).pressable({ com.mouara.music.core.Haptic.tap(); speak() }))
                    else Icon(
                        painterResource(R.drawable.ic_x), tr("Kosongkan", "Clear"), tint = c.text2,
                        modifier = Modifier.size(20.dp).clip(CircleShape).pressable({ SearchState.query = ""; SearchState.submitted = ""; SearchState.result = null }),
                    )
                }
                Spacer(Modifier.width(10.dp))
                ProfileButton()
            }
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth().height(40.dp).glass(Capsule(), backdrop).padding(4.dp)) {
                listOf("YouTube Music", tr("Pustaka", "Library")).forEachIndexed { i, label ->
                    val sel = SearchState.source == i
                    Box(
                        Modifier.weight(1f).fillMaxSize().clip(Capsule()).background(if (sel) c.text.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
                            .pressable({ SearchState.source = i }),
                        contentAlignment = Alignment.Center,
                    ) { Text(label, style = M.t.callout.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal), color = c.text) }
                }
            }
        }
    }
}

/** A pasted link: YouTube opens here, Spotify is imported. */
private fun openLink(text: String, scope: kotlinx.coroutines.CoroutineScope) {
    val t = text.trim()
    SearchState.query = ""; SearchState.submitted = ""; SearchState.result = null
    if ("open.spotify.com" in t) {
        com.mouara.music.ui.components.Overlay.toast(tr("Mengimport dari Spotify…", "Importing from Spotify…"), R.drawable.ic_download)
        com.mouara.music.App.scope.launch { com.mouara.music.sync.SpotifyImport.import(t).onSuccess { com.mouara.music.ui.components.Overlay.toast(tr("$it lagu diimport", "Imported $it songs"), R.drawable.ic_check) }.onFailure { com.mouara.music.ui.components.Overlay.toast(tr("Pautan Spotify tak dapat dibuka", "Couldn't open that Spotify link"), R.drawable.ic_octagon_exclamation_point) } }
    } else com.mouara.music.ui.nav.DeepLinks.open(if ("://" in t) t else "https://$t", com.mouara.music.App.scope)
}

/** A soft ring of the accent colour while the field is being typed in. */
@Composable
private fun Modifier.glowing(on: Boolean, color: androidx.compose.ui.graphics.Color): Modifier {
    val p = androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.spring(0.7f, 260f), label = "glow")
    return drawBehind {
        val v = p.value.coerceIn(0f, 1.2f); if (v < 0.01f) return@drawBehind
        for (i in 3 downTo 1) { val o = i * 2.6.dp.toPx() * v; drawRoundRect(color.copy(alpha = 0.16f * v.coerceAtMost(1f)), androidx.compose.ui.geometry.Offset(-o, -o), androidx.compose.ui.geometry.Size(size.width + 2 * o, size.height + 2 * o), androidx.compose.ui.geometry.CornerRadius(size.height / 2 + o)) }
    }
}

private fun filterLabel(f: SearchFilter) = when (f) {
    SearchFilter.All -> tr("Semua", "All")
    SearchFilter.Songs -> tr("Lagu", "Songs")
    SearchFilter.Videos -> tr("Video", "Videos")
    SearchFilter.Albums -> tr("Album", "Albums")
    SearchFilter.Artists -> tr("Artis", "Artists")
    SearchFilter.Playlists -> tr("Playlist", "Playlists")
    SearchFilter.Community -> tr("Komuniti", "Community")
}

@Composable
private fun ResultRow(item: YtItem, context: List<YtItem> = emptyList()) {
    if (item is Song) SongRow(item, highlight = SearchState.submitted, onClick = { com.mouara.music.playback.PlayerConn.playRadio(item, tr("Main dari Carian", "Playing from Search")) }, onMore = { Actions.songMenu(item) },
        subtitle = listOfNotNull(if (item.isVideo) tr("Video", "Video") else tr("Lagu", "Song"), item.artistText.ifBlank { null }, item.playsLabel).joinToString(" · "))
    else CompactRow(item, SearchState.submitted)
}

@Composable
private fun TopResult(item: YtItem) {
    val c = M.c
    Row(
        Modifier.padding(16.dp).fillMaxWidth().clip(RoundedRectangle(22.dp)).background(c.card)
            .pressable({ if (item is Song) com.mouara.music.playback.PlayerConn.playRadio(item, tr("Main dari Carian", "Playing from Search")) else open(item) }, { longPress(item) })
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(item.thumbnail, Modifier.size(84.dp), if (item is Artist) CircleShape else RoundedRectangle(12.dp), hdSize = 400)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(tr("Keputusan teratas", "Top result").uppercase(), style = M.t.caption2, color = c.text2)
            Text(item.title, style = M.t.title3.copy(fontWeight = FontWeight.Bold), color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                when (item) { is Song -> item.artistText; is Album -> "Album · " + item.artistText; is Artist -> tr("Artis", "Artist"); else -> "" },
                style = M.t.subhead, color = c.text2, maxLines = 1,
            )
        }
        if (item is Song) Box(Modifier.size(44.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.io_play), null, tint = c.onAccent, modifier = Modifier.size(18.dp))
        }
    }
}
