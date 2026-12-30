package com.mouara.music.ui.screens

import com.mouara.music.ui.glass.pane
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.drawBehind
import com.mouara.music.ui.components.rowMotion
import com.mouara.music.core.now
import com.mouara.music.core.Fx
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.formatMinutes
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.LocalMusic
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Shelf
import com.mouara.music.yt.ShelfStyle
import com.mouara.music.yt.YtItem
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen() {
    val c = M.c
    val lib by Library.data.collectAsState()
    val name by Prefs.ytName.flow.collectAsState()
    LargeTitleScreen(tr("Pustaka", "Library"), actions = {
        GlassIconButton(R.drawable.ic_clock, { Nav.push(Route.LibraryList("history")) }, size = 36.dp, iconSize = 18.dp, contentDescription = tr("Sejarah", "History"))
        ProfileButton()
    }) {
        item(key = "stats") { ListeningCard(name) }
        if (lib.pins.isNotEmpty()) item(key = "pins") {
            val all = remember(lib) { (lib.playlists.map { it.asPlaylist() } + lib.savedPlaylists + lib.albums + lib.artists).associateBy { it.key } }
            val pinned = lib.pins.mapNotNull { all[it] }
            if (pinned.isNotEmpty()) Carousel(Shelf(tr("Disemat", "Pinned"), pinned))
        }
        item(key = "rows") {
            Spacer(Modifier.height(10.dp))
            Group {
                LibRow(R.drawable.ic_list_music, tr("Playlist", "Playlists"), "${lib.playlists.size + lib.savedPlaylists.size}") { Nav.push(Route.LibraryList("playlists")) }
                LibRow(R.drawable.ic_mic_vocal, tr("Artis", "Artists"), "${lib.artists.size}") { Nav.push(Route.LibraryList("artists")) }
                LibRow(R.drawable.ic_disc_album, tr("Album", "Albums"), "${lib.albums.size}") { Nav.push(Route.LibraryList("albums")) }
                if (lib.artists.isNotEmpty()) LibRow(R.drawable.ic_sparkles, tr("Keluaran baharu", "New releases")) { Nav.push(Route.Releases) }
                if (lib.notes.isNotEmpty()) LibRow(R.drawable.ic_tag, tr("Tag dan bintang", "Tags and stars"), "${lib.notes.size}") { Nav.push(Route.Tags) }
                LibRow(R.drawable.ic_heart, tr("Lagu disukai", "Liked songs"), "${lib.liked.size}") { Nav.push(Route.LibraryList("liked")) }
                LibRow(R.drawable.ic_download, tr("Dimuat turun", "Downloads"), "${lib.downloads.size}") { Nav.push(Route.LibraryList("downloads")) }
                LibRow(R.drawable.ic_folder, tr("Muzik tempatan", "Local music"), "${lib.local.size}") { Nav.push(Route.LibraryList("local")) }
                if (lib.lines.isNotEmpty()) LibRow(R.drawable.ic_message_square_quote, tr("Baris disimpan", "Kept lines"), "${lib.lines.size}") { Nav.push(Route.KeptLines) }
                val bin = remember(lib.trash) { Library.bin().size }
                LibRow(R.drawable.ic_audio_lines, tr("Lagu dikenal pasti", "Recognised songs"), "${lib.identified.size}", last = lib.later.isEmpty() && bin == 0) { Nav.push(Route.LibraryList("identified")) }
                if (lib.later.isNotEmpty()) LibRow(R.drawable.ic_list_clock, tr("Dengar kemudian", "Listen later"), "${lib.later.size}", last = bin == 0) { Nav.push(Route.LibraryList("later")) }
                if (bin > 0) LibRow(R.drawable.ic_trash, tr("Tong sampah", "Bin"), "$bin", last = true) { Nav.push(Route.Bin) }
            }
        }
        val recent: List<YtItem> = ((lib.playlists.map { it.asPlaylist() } + lib.savedPlaylists).filter { it.key !in lib.archived } + lib.albums + lib.artists).take(12)
        if (recent.isNotEmpty()) item(key = "recent") { Carousel(Shelf(tr("Baru ditambah", "Recently added"), recent)) }
        val history = Library.recentSongs(20)
        if (history.isNotEmpty()) shelf(Shelf(tr("Baru dimainkan", "Recently played"), history, style = ShelfStyle.List), "libh")
    }
}

/** "Your listening experience" card from the reference video. */
@Composable
fun ListeningCard(name: String) {
    val lib by Library.data.collectAsState()
    val st = lib.stats
    val minutes = com.mouara.music.ui.components.rememberCount(st.totalMs / 60_000, "minutes")
    val tilts = Fx.on(Fx.tiltCard); val tilt = if (tilts) com.mouara.music.ui.player.rememberTilt() else null
    val since = remember(Prefs.installedAt.value) { SimpleDateFormat("MM/yy", Locale.US).format(Date(Prefs.installedAt.value)) }
    Box(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(158.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.6f)).pane(RoundedRectangle(34.dp), strength = 1.25f)
            .then(if (tilt == null) Modifier else Modifier.drawBehind {
                // Light that slides over the card as the phone is turned, like a bank card.
                val t = tilt.value; val x = size.width * (0.5f + t.x * 0.8f)
                drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.10f + 0.16f * kotlin.math.abs(t.x)), Color.White.copy(alpha = 0f)), androidx.compose.ui.geometry.Offset(x - size.width * 0.3f, 0f), androidx.compose.ui.geometry.Offset(x + size.width * 0.3f, size.height)))
            })
            .pressable({ Nav.push(Route.Stats) }),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text("%,d".format(minutes), style = M.t.largeTitle.copy(fontSize = 50.sp, lineHeight = 54.sp, fontWeight = FontWeight.Light, letterSpacing = (-2.5).sp), color = Color.White)
            Text(tr("minit didengar", "minutes listened"), style = M.t.subhead, color = M.c.text2)
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(name.ifBlank { "Mouara" }, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                Text(tr("${st.plays} main · ${st.days.size} hari aktif", "${st.plays} plays · ${st.days.size} active days"), style = M.t.footnote, color = M.c.text2)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(tr("Ahli sejak", "Member since"), style = M.t.footnote, color = M.c.text2)
                Text(since, style = M.t.headline.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
            }
        }
    }
}

@Composable
fun LibRow(icon: Int, title: String, value: String? = null, last: Boolean = false, onClick: () -> Unit) {
    val c = M.c
    Column(Modifier.fillMaxWidth().pressable(onClick)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            com.mouara.music.ui.glass.Gem(icon)
            Spacer(Modifier.width(14.dp))
            Text(title, style = M.t.body.copy(fontWeight = FontWeight.Medium), color = c.text, modifier = Modifier.weight(1f))
            if (value != null) Text(value, style = M.t.subhead, color = c.text3)
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.padding(start = 6.dp).size(18.dp))
        }
        if (!last) Box(Modifier.padding(start = 66.dp).fillMaxWidth().height(0.6.dp).background(c.line))
    }
}

@Composable
fun LibraryListScreen(kind: String) {
    val c = M.c
    val lib by Library.data.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val songs = LocalMusic.fromUris(ctx, uris)
            Library.addLocal(songs)
            Overlay.toast(tr("${songs.size} lagu diimport", "Imported ${songs.size} songs"))
        }
    }
    val askAudio = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) scope.launch {
            val songs = LocalMusic.scan(ctx)
            Library.setLocal(songs)
            Overlay.toast(tr("${songs.size} lagu dijumpai", "Found ${songs.size} songs"))
        }
    }
    val title = when (kind) {
        "liked" -> tr("Lagu disukai", "Liked songs")
        "playlists" -> tr("Playlist", "Playlists")
        "albums" -> tr("Album", "Albums")
        "artists" -> tr("Artis", "Artists")
        "downloads" -> tr("Dimuat turun", "Downloads")
        "local" -> tr("Muzik tempatan", "Local music")
        "history" -> tr("Sejarah", "History")
        "later" -> tr("Dengar kemudian", "Listen later")
        "identified" -> tr("Lagu dikenal pasti", "Recognised songs")
        else -> Smart.title(kind)
    }
    val base = when (kind) { "liked" -> lib.liked; "downloads" -> lib.downloads; "local" -> lib.local; "later" -> lib.later; "history" -> lib.history.map { it.song }; else -> if (kind.startsWith("smart-")) remember(lib) { Smart.songs(kind, lib) } else emptyList() }
    val look = remember(kind) { ListLook(sortOf(kind)) { keepSort(kind, it) } }
    val songs = remember(base, look.query, look.sort) { look.of(base) }
    val keys = remember(songs) { com.mouara.music.ui.components.keysOf(songs, kind) }
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    val letters = (look.sort == "title" || look.sort == "artist") && songs.size > 30
    val byArtist = com.mouara.music.core.Opt.albumGroups.now(); val grid = Fx.listGrid.now(); val shapes = kind in listOf("playlists", "albums", "artists")
    Box(Modifier.fillMaxSize()) {
    LargeTitleScreen(title, state = state, actions = {
        if (kind == "albums" && lib.albums.size > 3) { val by = com.mouara.music.core.Opt.albumGroups.now(); GlassIconButton(R.drawable.ic_mic_vocal, { com.mouara.music.core.Opt.albumGroups.value = !by; com.mouara.music.core.Haptic.tap() }, size = 40.dp, iconSize = 19.dp, surface = if (by) c.accent.copy(alpha = 0.22f) else c.text.copy(alpha = 0.06f), contentDescription = tr("Kumpul ikut artis", "Group by artist")); Spacer(Modifier.width(8.dp)) }
        if (shapes) GlassIconButton(if (grid) R.drawable.ic_list else R.drawable.ic_layout_grid, { Fx.listGrid.value = !grid; com.mouara.music.core.Haptic.tap() }, size = 40.dp, iconSize = 19.dp, contentDescription = if (grid) tr("Senarai", "List") else "Grid")
    }) {
        when (kind) {
            "history" -> history(lib.history, look)
            "liked", "downloads", "local", "later", "smart-top", "smart-lost", "smart-new" -> {
                if (kind == "downloads") item(key = "dl-head") { DownloadsHead(lib.downloads) }
                if (kind == "local") item(key = "local-actions") {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccentButton(tr("Imbas telefon", "Scan phone"), R.drawable.ic_scan, {
                            askAudio.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
                        }, Modifier.weight(1f))
                        AccentButton(tr("Pilih fail", "Pick files"), R.drawable.ic_file_up, { pickAudio.launch(arrayOf("audio/*")) }, Modifier.weight(1f), filled = false)
                    }
                }
                if (base.size >= 8) item(key = "tools") { ListTools(look) }
                if (songs.isEmpty()) item { EmptyState(if (look.query.isBlank()) R.drawable.ic_list_music else R.drawable.ic_search, if (look.query.isBlank()) tr("Belum ada lagu", "No songs yet") else tr("Tiada padanan", "No matches")) }
                else {
                    item(key = "play") { PlayShuffleRow({ PlayerConn.play(songs, 0, from = title) }, { PlayerConn.play(songs, 0, shuffle = true, from = title) }) }
                    items(songs.size, key = { i -> keys[i] }) { i ->
                        val s = songs[i]
                        SongRow(s, { PlayerConn.play(songs, i, from = title) }, modifier = rowMotion().padding(end = if (letters) 14.dp else 0.dp), onMore = { Actions.songMenu(s) }, highlight = look.query)
                    }
                }
            }
            "playlists" -> {
                item(key = "new") {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccentButton(tr("Playlist baharu", "New playlist"), R.drawable.ic_plus, {
                            Overlay.sheet { dismiss ->
                                com.mouara.music.ui.components.SheetTitle(tr("Playlist baharu", "New playlist"))
                                com.mouara.music.ui.components.MenuItem(tr("Pilih lagu sendiri", "Choose the songs yourself"), R.drawable.ic_list_plus) { dismiss(); Overlay.prompt(tr("Playlist baharu", "New playlist"), tr("Nama", "Name")) { Library.createPlaylist(it) } }
                                com.mouara.music.ui.components.MenuItem(tr("Playlist pintar, isi sendiri", "Smart playlist, fills itself"), R.drawable.ic_wand_sparkles) { dismiss(); Nav.push(Route.SmartList(null)) }
                                Spacer(Modifier.height(6.dp))
                            }
                        }, Modifier.weight(1f))
                        AccentButton(tr("Import", "Import"), R.drawable.ic_file_down, { com.mouara.music.ui.library.importSheet() }, Modifier.weight(1f), filled = false)
                    }
                }
                val all: List<YtItem> = com.mouara.music.ui.library.listed(lib, null)
                if (lib.history.size > 5) item(key = "smart") {
                    Column {
                        com.mouara.music.ui.components.SectionHeader(tr("Senarai pintar", "Smart lists"))
                        Group { Smart.kinds.forEachIndexed { i, (k, name, icon) -> LibRow(icon, name, "${remember(lib, k) { Smart.songs(k, lib).size }}", last = i == 2) { Nav.push(Route.LibraryList(k)) } } }
                        com.mouara.music.ui.components.SectionHeader(tr("Playlist kau", "Your playlists"))
                    }
                }
                item(key = "folders") { com.mouara.music.ui.library.FolderRows(lib) }
                if (all.isEmpty() && lib.folders.isEmpty() && lib.archived.isEmpty()) item { EmptyState(R.drawable.ic_list_music, tr("Tiada playlist", "No playlists")) }
                shelfItems(all, grid)
            }
            "albums" -> if (lib.albums.isEmpty()) item { EmptyState(R.drawable.ic_disc_album, tr("Tiada album disimpan", "No saved albums")) }
                else if (!byArtist) shelfItems(lib.albums, grid)
                else lib.albums.groupBy { it.artists.firstOrNull()?.name ?: it.artistText.ifBlank { tr("Artis lain", "Other artists") } }.toSortedMap(String.CASE_INSENSITIVE_ORDER).forEach { (who, l) -> item(key = "who-$who") { GroupLabel(who) }; shelfItems(l.sortedByDescending { it.year }, grid) }
            "artists" -> if (lib.artists.isEmpty()) item { EmptyState(R.drawable.ic_mic_vocal, tr("Belum ikut artis", "No followed artists")) } else shelfItems(lib.artists, grid)
            "identified" -> {
                if (lib.identified.isEmpty()) item { EmptyState(R.drawable.ic_audio_lines, tr("Belum ada", "Nothing yet"), tr("Tekan butang mikrofon di Utama.", "Tap the mic button on Home.")) }
                items(lib.identified.size, key = { "id${lib.identified[it].at}-$it" }) { i ->
                    val it = lib.identified[i]
                    Row(rowMotion().fillMaxWidth().pressable({ Nav.push(Route.Search); SearchState.query = "${it.title} ${it.artist}"; SearchState.submit() }).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        com.mouara.music.ui.components.Artwork(it.art, Modifier.size(50.dp), androidx.compose.foundation.shape.CircleShape)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(it.title, style = M.t.body, color = c.text, maxLines = 1)
                            Text(it.artist, style = M.t.subhead, color = c.text2, maxLines = 1)
                        }
                        Icon(painterResource(R.drawable.ic_x), tr("Buang", "Remove"), tint = c.text3, modifier = Modifier.size(20.dp).pressable({ Library.removeIdentified(it) }))
                    }
                }
            }
        }
    }
    if (letters) LetterBar(songs.map { if (look.sort == "artist") it.artistText else it.title }, state, 3 + if (kind == "local" || kind == "downloads") 1 else 0, Modifier.align(Alignment.CenterEnd).padding(end = 2.dp, bottom = 60.dp))
    }
}

private fun sortOf(kind: String): String = Fx.listSort.value.split(',').firstOrNull { it.startsWith("$kind=") }?.substringAfter('=') ?: "own"
private fun keepSort(kind: String, v: String) { Fx.listSort.value = (Fx.listSort.value.split(',').filter { it.isNotBlank() && !it.startsWith("$kind=") } + "$kind=$v").joinToString(",") }

/** Rows or a grid of covers, as chosen. */
internal fun androidx.compose.foundation.lazy.LazyListScope.shelfItems(all: List<YtItem>, grid: Boolean) {
    if (!grid) { items(all, key = { it.key }) { Box(rowMotion()) { CompactRow(it) } }; return }
    items(all.chunked(2), key = { "g" + it.first().key }) { two ->
        Row(rowMotion().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            two.forEach { i -> Box(Modifier.weight(1f)) { com.mouara.music.ui.components.ItemCard(i, { open(i) }, Modifier.fillMaxWidth(), width = 400.dp, onLongClick = { longPress(i) }) } }
            if (two.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** The history day by day. Any single play can be taken out of it. */
private fun androidx.compose.foundation.lazy.LazyListScope.history(events: List<com.mouara.music.data.PlayEvent>, look: ListLook) {
    val q = look.query.trim()
    val some = if (q.isEmpty()) events else events.filter { it.song.title.contains(q, true) || it.song.artistText.contains(q, true) }
    if (events.size >= 8) item(key = "h-find") { ListTools(look.also { if (it.sort != "own") it.sort = "own" }) }
    if (some.isEmpty()) { item { EmptyState(R.drawable.ic_clock, tr("Belum ada lagu", "No songs yet")) }; return }
    val songs = some.map { it.song }.distinctBy { it.id }
    item(key = "h-play") { PlayShuffleRow({ PlayerConn.play(songs, 0, from = tr("Sejarah", "History")) }, { PlayerConn.play(songs, 0, shuffle = true, from = tr("Sejarah", "History")) }) }
    val today = Listening.startOfDay(System.currentTimeMillis()); val fmt = SimpleDateFormat("EEEE, d MMMM", if (com.mouara.music.core.Lang.ms) Locale("ms", "MY") else Locale.ENGLISH); val clock = SimpleDateFormat("HH:mm", Locale.US)
    var day = -1L; val used = HashSet<String>()
    some.forEach { e ->
        val d = Listening.startOfDay(e.at)
        if (d != day) { day = d; val name = when (d) { today -> tr("Hari ini", "Today"); Listening.startOfDay(today - 3600_000L) -> tr("Semalam", "Yesterday"); else -> fmt.format(Date(d)) }; if (used.add("d$d")) item(key = "h-d$d") { GroupLabel(name) } }
        val k = "h-${e.at}-${e.song.id}"
        if (used.add(k)) item(key = k, contentType = "row") {
            SongRow(e.song, { PlayerConn.playRadio(e.song) }, modifier = rowMotion(), subtitle = clock.format(Date(e.at)) + " · " + e.song.artistText, highlight = look.query, onMore = {
                Actions.songMenu(e.song, extra = Triple(tr("Buang dari sejarah", "Remove from history"), R.drawable.ic_trash) { Library.removeHistory(e) })
            })
        }
    }
    item(key = "h-clear") { Box(Modifier.padding(16.dp)) { AccentButton(tr("Kosongkan sejarah", "Clear history"), R.drawable.ic_trash, { Overlay.confirm(tr("Kosongkan sejarah?", "Clear the history?"), tr("Semua lagu yang pernah didengar akan hilang dari senarai ini.", "Every song you played disappears from this list."), tr("Kosongkan", "Clear")) { Library.clearHistory() } }, filled = false) } }
}

/** How much is on the phone, what is on its way, and a way to stop or remove it. */
@Composable
private fun DownloadsHead(songs: List<com.mouara.music.yt.Song>) {
    val running = com.mouara.music.playback.Downloads.running
    val mb = remember(songs, running.size) { com.mouara.music.playback.MediaCache.downloadBytes() / (1024 * 1024) }
    if (songs.isEmpty() && running.isEmpty()) return
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(listOfNotNull("${songs.size} " + tr("lagu", "songs"), songs.sumOf { (it.durationSec ?: 0) * 1000L }.takeIf { it > 60_000 }?.let { com.mouara.music.core.formatMinutes(it) }, "$mb MB").joinToString(" · "), style = M.t.subhead, color = M.c.text2, modifier = Modifier.weight(1f))
            if (songs.isNotEmpty()) Text(tr("Padam semua", "Delete all"), style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold), color = M.c.danger, modifier = Modifier.pressable({
                Overlay.confirm(tr("Padam semua muat turun?", "Delete all downloads?"), tr("${songs.size} lagu akan dibuang dari telefon. Lagu kekal dalam pustaka.", "${songs.size} songs are removed from the phone. They stay in your library."), tr("Padam", "Delete")) { com.mouara.music.playback.Downloads.remove(songs) }
            }))
        }
        if (running.isNotEmpty()) Row(Modifier.padding(top = 10.dp).fillMaxWidth().pane(RoundedRectangle(16.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Memuat turun ${running.size} lagu", "Downloading ${running.size} songs"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = M.c.text)
                Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(5.dp).clip(com.kyant.shapes.Capsule()).background(M.c.chip)) { Box(Modifier.fillMaxWidth(running.values.average().toFloat().coerceIn(0.02f, 1f)).height(5.dp).clip(com.kyant.shapes.Capsule()).background(M.c.accent)) }
            }
            Text(tr("Batal", "Cancel"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = M.c.accent, modifier = Modifier.padding(start = 16.dp).pressable({ com.mouara.music.playback.Downloads.cancelAll() }))
        }
    }
}

@Composable
fun PlayShuffleRow(onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AccentButton(tr("Main", "Play"), R.drawable.io_play, onPlay, Modifier.weight(1f), filled = false)
        AccentButton(tr("Rawak", "Shuffle"), R.drawable.ic_shuffle, onShuffle, Modifier.weight(1f), filled = false)
    }
}

@Composable
fun StatBox(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.pane(RoundedRectangle(18.dp)).padding(14.dp)) {
        Text(value, style = M.t.title3.copy(fontWeight = FontWeight.SemiBold), color = M.c.text, maxLines = 1)
        Text(label, style = M.t.footnote, color = M.c.text2, maxLines = 2)
    }
}
