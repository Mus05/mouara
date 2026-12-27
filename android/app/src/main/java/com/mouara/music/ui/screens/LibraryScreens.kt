package com.mouara.music.ui.screens

import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.mouara.music.ui.settings.IconChip
import com.mouara.music.ui.settings.SDivider
import com.mouara.music.ui.theme.Gap
import com.mouara.music.ui.theme.Gutter
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.card
import com.mouara.music.ui.theme.figures
import com.mouara.music.yt.Shelf
import com.mouara.music.yt.ShelfStyle
import com.mouara.music.yt.YtItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen() {
    val c = M.c
    val lib by Library.data.collectAsState()
    val name by Prefs.ytName.flow.collectAsState()
    LargeTitleScreen(tr("Pustaka", "Library"), actions = {
        GlassIconButton(R.drawable.ic_clock, { Nav.push(Route.LibraryList("history")) }, size = 46.dp, iconSize = 20.dp, surface = c.card.copy(alpha = 0.92f), contentDescription = tr("Sejarah", "History"))
        ProfileButton()
    }) {
        item(key = "tiles") {
            Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(Gap)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    LibTile(R.drawable.ic_heart, tr("Lagu disukai", "Liked songs"), lib.liked.size, Modifier.weight(1f), strong = true) { Nav.push(Route.LibraryList("liked")) }
                    LibTile(R.drawable.ic_list_music, tr("Playlist", "Playlists"), lib.playlists.size + lib.savedPlaylists.size, Modifier.weight(1f)) { Nav.push(Route.LibraryList("playlists")) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    LibTile(R.drawable.ic_disc_album, tr("Album", "Albums"), lib.albums.size, Modifier.weight(1f)) { Nav.push(Route.LibraryList("albums")) }
                    LibTile(R.drawable.ic_mic_vocal, tr("Artis", "Artists"), lib.artists.size, Modifier.weight(1f)) { Nav.push(Route.LibraryList("artists")) }
                }
            }
        }
        item(key = "rows") {
            Spacer(Modifier.height(Gap))
            Group {
                LibRow(R.drawable.ic_download, tr("Dimuat turun", "Downloads"), "${lib.downloads.size}") { Nav.push(Route.LibraryList("downloads")) }
                LibRow(R.drawable.ic_folder, tr("Muzik tempatan", "Local music"), "${lib.local.size}") { Nav.push(Route.LibraryList("local")) }
                LibRow(R.drawable.ic_audio_lines, tr("Lagu dikenal pasti", "Recognised songs"), "${lib.identified.size}", last = true) { Nav.push(Route.LibraryList("identified")) }
            }
        }
        val recent: List<YtItem> = (lib.playlists.map { it.asPlaylist() } + lib.savedPlaylists + lib.albums + lib.artists).take(12)
        if (recent.isNotEmpty()) item(key = "recent") { Carousel(Shelf(tr("Baru ditambah", "Recently added"), recent)) }
        item(key = "stats") { Spacer(Modifier.height(24.dp)); ListeningCard(name) }
        if (com.mouara.music.ui.alive.recapSeason()) item(key = "recap") { com.mouara.music.ui.alive.RecapBanner { com.mouara.music.ui.alive.Recap.open = true } }
        val history = Library.recentSongs(20)
        if (history.isNotEmpty()) shelf(Shelf(tr("Baru dimainkan", "Recently played"), history, style = ShelfStyle.List), "libh")
    }
}

/** Minutes listened: one large number, and the quiet facts beside it. */
@Composable
fun ListeningCard(name: String) {
    val c = M.c
    val lib by Library.data.collectAsState()
    val st = lib.stats
    val since = remember(Prefs.installedAt.value) { SimpleDateFormat("MM/yy", Locale.US).format(Date(Prefs.installedAt.value)) }
    Row(
        Modifier.padding(horizontal = Gutter).fillMaxWidth().card().pressable({ Nav.push(Route.Stats) }).padding(start = 22.dp, end = 18.dp, top = 20.dp, bottom = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("%,d".format(st.totalMs / 60_000), style = M.t.largeTitle.copy(fontSize = 46.sp, lineHeight = 50.sp, letterSpacing = (-2).sp, fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1)
            Text(tr("minit didengar", "minutes listened"), style = M.t.callout, color = c.text)
            Text(tr("${st.plays} main · ${st.days.size} hari aktif", "${st.plays} plays · ${st.days.size} active days"), style = M.t.footnote, color = c.text2, modifier = Modifier.padding(top = 2.dp))
        }
        Column(horizontalAlignment = Alignment.End) {
            IconChip(R.drawable.ic_headphones, c.onAccent, 46.dp, c.accent)
            Text(name.ifBlank { "Mouara" }, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, modifier = Modifier.padding(top = 10.dp))
            Text(tr("sejak $since", "since $since"), style = M.t.footnote.figures(), color = c.text2)
        }
    }
}

/** A shelf of the library: sign, name and how much is on it. The first one carries the accent. */
@Composable
private fun LibTile(icon: Int, title: String, count: Int, modifier: Modifier, strong: Boolean = false, onClick: () -> Unit) {
    val c = M.c
    val ink = if (strong) c.onAccent else c.text
    Column(modifier.height(118.dp).clip(Round.m).background(if (strong) c.accent else c.card).pressable(onClick).padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Icon(painterResource(icon), null, tint = ink, modifier = Modifier.size(24.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(title, style = M.t.headline, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("$count", style = M.t.callout.figures(), color = ink.copy(alpha = 0.8f), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
fun LibRow(icon: Int, title: String, value: String? = null, last: Boolean = false, onClick: () -> Unit) {
    val c = M.c
    Column(Modifier.fillMaxWidth().pressable(onClick)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconChip(icon)
            Spacer(Modifier.width(14.dp))
            Text(title, style = M.t.body, color = c.text, modifier = Modifier.weight(1f))
            if (value != null) Text(value, style = M.t.subhead.figures(), color = c.text3)
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.padding(start = 6.dp).size(18.dp))
        }
        if (!last) SDivider()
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
                    Row(Modifier.padding(horizontal = Gutter, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(Gap)) {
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
                    if (kind == "history") item { Box(Modifier.padding(Gutter)) { AccentButton(tr("Kosongkan sejarah", "Clear history"), R.drawable.ic_trash, { Library.clearHistory() }, filled = false) } }
                }
            }
            "playlists" -> {
                item(key = "new") {
                    Row(Modifier.padding(horizontal = Gutter, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(Gap)) {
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
                    Row(Modifier.fillMaxWidth().pressable({ Nav.push(Route.Search); SearchState.query = "${it.title} ${it.artist}"; SearchState.submit() }).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        com.mouara.music.ui.components.Artwork(it.art, Modifier.size(54.dp), Round.s)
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
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AccentButton(tr("Main", "Play"), R.drawable.io_play, onPlay, Modifier.weight(1f))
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
            Row(Modifier.padding(horizontal = Gutter, vertical = Gap), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                StatBox(formatMinutes(st.totalMs), tr("Masa mendengar", "Time listening"), Modifier.weight(1f))
                StatBox("${st.days.size}", tr("Hari aktif", "Active days"), Modifier.weight(1f))
                StatBox("${st.songPlays.size}", tr("Lagu berbeza", "Different songs"), Modifier.weight(1f))
            }
        }
        if (topArtists.isNotEmpty()) {
            item { SectionHeader(tr("Artis teratas", "Top artists")) }
            items(topArtists.size, key = { "ta$it" }) { i ->
                val e = topArtists[i]
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", style = M.t.title1.figures(), color = c.text3, modifier = Modifier.width(40.dp))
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
    Column(modifier.heightIn(min = 104.dp).card(Round.m).padding(16.dp)) {
        Text(value, style = M.t.title2, color = M.c.text, maxLines = 1)
        Text(label, style = M.t.footnote, color = M.c.text2, maxLines = 2)
    }
}
