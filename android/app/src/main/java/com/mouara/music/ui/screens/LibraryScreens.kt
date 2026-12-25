package com.mouara.music.ui.screens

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
        GlassIconButton(R.drawable.ic_clock, { Nav.push(Route.LibraryList("history")) }, size = 36.dp, iconSize = 18.dp)
        ProfileButton()
    }) {
        if (com.mouara.music.ui.alive.recapSeason()) item(key = "recap") { com.mouara.music.ui.alive.RecapBanner { com.mouara.music.ui.alive.Recap.open = true } }
        item(key = "stats") { ListeningCard(name) }
        item(key = "rows") {
            Spacer(Modifier.height(10.dp))
            Group {
                LibRow(R.drawable.ic_list_music, tr("Playlist", "Playlists"), "${lib.playlists.size + lib.savedPlaylists.size}") { Nav.push(Route.LibraryList("playlists")) }
                LibRow(R.drawable.ic_mic_vocal, tr("Artis", "Artists"), "${lib.artists.size}") { Nav.push(Route.LibraryList("artists")) }
                LibRow(R.drawable.ic_disc_album, tr("Album", "Albums"), "${lib.albums.size}") { Nav.push(Route.LibraryList("albums")) }
                LibRow(R.drawable.ic_heart, tr("Lagu disukai", "Liked songs"), "${lib.liked.size}") { Nav.push(Route.LibraryList("liked")) }
                LibRow(R.drawable.ic_download, tr("Dimuat turun", "Downloads"), "${lib.downloads.size}") { Nav.push(Route.LibraryList("downloads")) }
                LibRow(R.drawable.ic_folder, tr("Muzik tempatan", "Local music"), "${lib.local.size}") { Nav.push(Route.LibraryList("local")) }
                LibRow(R.drawable.ic_audio_lines, tr("Lagu dikenal pasti", "Recognised songs"), "${lib.identified.size}", last = true) { Nav.push(Route.LibraryList("identified")) }
            }
        }
        val recent: List<YtItem> = (lib.playlists.map { it.asPlaylist() } + lib.savedPlaylists + lib.albums + lib.artists).take(12)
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
    val since = remember(Prefs.installedAt.value) { SimpleDateFormat("MM/yy", Locale.US).format(Date(Prefs.installedAt.value)) }
    Box(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(170.dp).clip(RoundedRectangle(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF8E2DE2), Color(0xFFFF375F), Color(0xFFFF8A5B))))
            .pressable({ Nav.push(Route.Stats) }),
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(tr("PENGALAMAN MENDENGAR ANDA", "YOUR LISTENING EXPERIENCE"), style = M.t.caption2, color = Color.White.copy(alpha = 0.85f))
            Spacer(Modifier.height(14.dp))
            Text("${st.totalMs / 60_000}", style = M.t.largeTitle.copy(fontSize = 42.sp), color = Color.White)
            Text(tr("MINIT DIDENGAR", "MINUTES LISTENED"), style = M.t.caption2, color = Color.White.copy(alpha = 0.85f))
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text((name.ifBlank { "Mouara" }).uppercase(), style = M.t.callout.copy(fontWeight = FontWeight.ExtraBold), color = Color.White)
                Text(tr("${st.plays} main · ${st.days.size} hari aktif", "${st.plays} plays · ${st.days.size} active days"), style = M.t.footnote, color = Color.White.copy(alpha = 0.85f))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(tr("AHLI SEJAK", "MEMBER SINCE"), style = M.t.caption2.copy(fontSize = 9.sp), color = Color.White.copy(alpha = 0.8f))
                Text(since, style = M.t.headline.copy(fontWeight = FontWeight.Bold), color = Color.White)
            }
        }
    }
}

@Composable
fun LibRow(icon: Int, title: String, value: String? = null, last: Boolean = false, onClick: () -> Unit) {
    val c = M.c
    Column(Modifier.fillMaxWidth().pressable(onClick)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, tint = c.accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text(title, style = M.t.body, color = c.text, modifier = Modifier.weight(1f))
            if (value != null) Text(value, style = M.t.subhead, color = c.text3)
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.padding(start = 6.dp).size(18.dp))
        }
        if (!last) Box(Modifier.padding(start = 52.dp).fillMaxWidth().height(0.6.dp).background(c.line))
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
        "identified" -> tr("Lagu dikenal pasti", "Recognised songs")
        else -> kind
    }
    LargeTitleScreen(title, actions = {}) {
        when (kind) {
            "liked", "downloads", "local", "history" -> {
                val songs = when (kind) {
                    "liked" -> lib.liked
                    "downloads" -> lib.downloads
                    "local" -> lib.local
                    else -> lib.history.map { it.song }
                }
                if (kind == "local") item(key = "local-actions") {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccentButton(tr("Imbas telefon", "Scan phone"), R.drawable.ic_scan, {
                            askAudio.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
                        }, Modifier.weight(1f))
                        AccentButton(tr("Pilih fail", "Pick files"), R.drawable.ic_file_up, { pickAudio.launch(arrayOf("audio/*")) }, Modifier.weight(1f), filled = false)
                    }
                }
                if (songs.isEmpty()) item { EmptyState(R.drawable.ic_list_music, tr("Belum ada lagu", "No songs yet")) }
                else {
                    item(key = "play") { PlayShuffleRow({ PlayerConn.play(songs, 0, from = title) }, { PlayerConn.play(songs, 0, shuffle = true, from = title) }) }
                    items(songs.size, key = { i -> "$kind-$i-${songs[i].id}" }) { i ->
                        val s = songs[i]
                        SongRow(s, { PlayerConn.play(songs, i, from = title) }, onMore = { Actions.songMenu(s) })
                    }
                    if (kind == "history") item { Box(Modifier.padding(16.dp)) { AccentButton(tr("Kosongkan sejarah", "Clear history"), R.drawable.ic_trash, { Library.clearHistory() }, filled = false) } }
                }
            }
            "playlists" -> {
                item(key = "new") {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccentButton(tr("Playlist baharu", "New playlist"), R.drawable.ic_plus, {
                            Overlay.prompt(tr("Playlist baharu", "New playlist"), tr("Nama", "Name")) { Library.createPlaylist(it) }
                        }, Modifier.weight(1f))
                        AccentButton(tr("Import", "Import"), R.drawable.ic_file_down, { Nav.push(Route.SettingsPage("account")) }, Modifier.weight(1f), filled = false)
                    }
                }
                val all: List<YtItem> = lib.playlists.map { it.asPlaylist() } + lib.savedPlaylists
                if (all.isEmpty()) item { EmptyState(R.drawable.ic_list_music, tr("Tiada playlist", "No playlists")) }
                items(all, key = { it.key }) { CompactRow(it) }
            }
            "albums" -> if (lib.albums.isEmpty()) item { EmptyState(R.drawable.ic_disc_album, tr("Tiada album disimpan", "No saved albums")) } else items(lib.albums, key = { it.key }) { CompactRow(it) }
            "artists" -> if (lib.artists.isEmpty()) item { EmptyState(R.drawable.ic_mic_vocal, tr("Belum ikut artis", "No followed artists")) } else items(lib.artists, key = { it.key }) { CompactRow(it) }
            "identified" -> {
                if (lib.identified.isEmpty()) item { EmptyState(R.drawable.ic_audio_lines, tr("Belum ada", "Nothing yet"), tr("Tekan butang mikrofon di Utama.", "Tap the mic button on Home.")) }
                items(lib.identified.size, key = { "id$it" }) { i ->
                    val it = lib.identified[i]
                    Row(Modifier.fillMaxWidth().pressable({ Nav.push(Route.Search); SearchState.query = "${it.title} ${it.artist}"; SearchState.submit() }).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        com.mouara.music.ui.components.Artwork(it.art, Modifier.size(50.dp), RoundedRectangle(8.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(it.title, style = M.t.body, color = c.text, maxLines = 1)
                            Text(it.artist, style = M.t.subhead, color = c.text2, maxLines = 1)
                        }
                    }
                }
            }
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

/** Listening stats ("Mouara Replay"). */
@Composable
fun StatsScreen() {
    val c = M.c
    val lib by Library.data.collectAsState()
    val st = lib.stats
    val topArtists = st.artistMs.entries.sortedByDescending { it.value }.take(10)
    val topSongs = st.songPlays.entries.sortedByDescending { it.value }.take(10).mapNotNull { e ->
        lib.history.firstOrNull { it.song.id == e.key }?.song?.let { it to e.value }
    }
    LargeTitleScreen("Mouara Replay", actions = {}) {
        item { com.mouara.music.ui.alive.RecapBanner { com.mouara.music.ui.alive.Recap.open = true } }
        item { ListeningCard(Prefs.ytName.value) }
        item {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatBox(formatMinutes(st.totalMs), tr("Masa mendengar", "Time listening"), Modifier.weight(1f))
                StatBox("${st.days.size}", tr("Hari aktif", "Active days"), Modifier.weight(1f))
                StatBox("${st.songPlays.size}", tr("Lagu berbeza", "Different songs"), Modifier.weight(1f))
            }
        }
        if (topArtists.isNotEmpty()) {
            item { SectionHeader(tr("Artis teratas", "Top artists")) }
            items(topArtists.size, key = { "ta$it" }) { i ->
                val e = topArtists[i]
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", style = M.t.title3, color = c.accent, modifier = Modifier.width(34.dp))
                    Text(e.key, style = M.t.body, color = c.text, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(formatMinutes(e.value), style = M.t.subhead, color = c.text2)
                }
            }
        }
        if (topSongs.isNotEmpty()) {
            item { SectionHeader(tr("Lagu teratas", "Top songs")) }
            items(topSongs.size, key = { "ts$it" }) { i ->
                val (s, n) = topSongs[i]
                SongRow(s, { PlayerConn.playRadio(s) }, subtitle = "${s.artistText} · $n " + tr("kali", "plays"))
            }
        }
    }
}

@Composable
fun StatBox(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedRectangle(18.dp)).background(M.c.card).padding(14.dp)) {
        Text(value, style = M.t.title3.copy(fontWeight = FontWeight.Bold), color = M.c.text, maxLines = 1)
        Text(label, style = M.t.footnote, color = M.c.text2, maxLines = 2)
    }
}
