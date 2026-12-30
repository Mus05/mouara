package com.mouara.music.ui.library

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.backup.Backup
import com.mouara.music.core.Haptic
import com.mouara.music.core.Opt
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Covers
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.playback.Keep
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.Repair
import com.mouara.music.share.Codes
import com.mouara.music.share.Gathering
import com.mouara.music.share.ListImport
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.SliderBlock
import com.mouara.music.ui.components.SoftChip
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.screens.Group
import com.mouara.music.ui.screens.GroupLabel
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.screens.LibRow
import com.mouara.music.ui.shell.Ask
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import com.mouara.music.yt.YtItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

// ---------------------------------------------------------------- the list of playlists: folders, archive

/** Own and saved playlists that are not put away. [folder]: only those in it; null: those in none. */
fun listed(d: LibraryData, folder: String?): List<YtItem> = (d.playlists.map { it.asPlaylist() } + d.savedPlaylists).filter { it.key !in d.archived && d.folders[it.key] == folder }
fun folders(d: LibraryData): List<Pair<String, Int>> = (d.playlists.map { it.asPlaylist().key } + d.savedPlaylists.map { it.key }).filter { it !in d.archived }.mapNotNull { d.folders[it] }.groupingBy { it }.eachCount().toList().sortedBy { it.first.lowercase() }

@Composable
fun FolderRows(d: LibraryData) {
    val all = remember(d.playlists, d.savedPlaylists, d.folders, d.archived) { folders(d) }; val put = d.archived.count { k -> d.playlists.any { "playlist:${it.id}" == k } || d.savedPlaylists.any { it.key == k } }
    if (all.isEmpty() && put == 0) return
    Group {
        all.forEachIndexed { i, (n, c) -> LibRow(R.drawable.ic_folder, n, "$c", last = i == all.lastIndex && put == 0) { Nav.push(Route.Folder(n)) } }
        if (put > 0) LibRow(R.drawable.ic_layers, tr("Arkib", "Archive"), "$put", last = true) { Nav.push(Route.Folder(null)) }
    }
    Spacer(Modifier.height(10.dp))
}

/** One folder; without a name, the archive. */
@Composable
fun FolderScreen(name: String?, rows: LazyListScope.(List<YtItem>) -> Unit) {
    val lib by Library.data.collectAsState()
    val all = remember(lib.playlists, lib.savedPlaylists, lib.folders, lib.archived) { if (name != null) listed(lib, name) else { val by = (lib.playlists.map { it.asPlaylist() } + lib.savedPlaylists).associateBy { it.key }; lib.archived.mapNotNull { by[it] } } }
    LargeTitleScreen(name ?: tr("Arkib", "Archive"), actions = {
        if (name != null) com.mouara.music.ui.glass.GlassIconButton(R.drawable.ic_ellipsis, { folderMenu(name) }, size = 40.dp, iconSize = 20.dp, contentDescription = tr("Pilihan", "Options"))
    }) {
        if (all.isEmpty()) item { EmptyState(R.drawable.ic_folder, tr("Tiada playlist di sini", "No playlists here")) } else rows(all)
    }
}

private fun folderMenu(name: String) = Overlay.sheet { dismiss ->
    SheetTitle(name)
    MenuItem(tr("Tukar nama", "Rename"), R.drawable.ic_pencil) { dismiss(); Overlay.prompt(tr("Nama folder", "Name of the folder"), "", name) { n -> Library.renameFolder(name, n); Nav.pop(); Nav.push(Route.Folder(n.trim().take(40))) } }
    MenuItem(tr("Buang folder", "Remove the folder"), R.drawable.ic_trash, danger = true) { dismiss(); Overlay.confirm(tr("Buang folder?", "Remove the folder?"), tr("Playlist di dalamnya kekal.", "The playlists in it stay."), tr("Buang", "Remove")) { Library.renameFolder(name, null); Nav.pop() } }
    Spacer(Modifier.height(6.dp))
}

fun folderSheet(key: String) = Overlay.sheet { dismiss ->
    val lib by Library.data.collectAsState(); val here = lib.folders[key]
    SheetTitle(tr("Folder", "Folder"))
    MenuItem(tr("Folder baharu…", "New folder…"), R.drawable.ic_plus, tint = M.c.accent) { dismiss(); Overlay.prompt(tr("Folder baharu", "New folder"), tr("Nama", "Name")) { Library.putInFolder(key, it) } }
    folders(lib).forEach { (n, _) -> MenuItem(n, if (n == here) R.drawable.ic_check else R.drawable.ic_folder, tint = if (n == here) M.c.accent else M.c.text) { dismiss(); Library.putInFolder(key, n); Haptic.tap() } }
    if (here != null) MenuItem(tr("Keluarkan dari folder", "Take out of the folder"), R.drawable.ic_x) { dismiss(); Library.putInFolder(key, null) }
    Spacer(Modifier.height(6.dp))
}

// ---------------------------------------------------------------- everything a playlist of one's own can do

/** False, and said so, when the playlist is locked. */
fun free(id: String): Boolean {
    if (!Library.isLocked(id)) return true
    Haptic.tap(); Overlay.toast(tr("Playlist ini dikunci", "This playlist is locked"), R.drawable.ic_lock, tr("Buka kunci", "Unlock")) { Library.lockPlaylist(id, false) }
    return false
}

fun playlistMoreSheet(id: String) = Overlay.sheet { dismiss ->
    val lib by Library.data.collectAsState(); val p = lib.playlists.firstOrNull { it.id == id }
    if (p == null) { LaunchedEffect(Unit) { dismiss() }; return@sheet }
    val key = "playlist:$id"
    SheetTitle(p.name, tr("Lagi untuk playlist ini", "More for this playlist"))
    val undo = remember(lib.before, lib.playlists) { Library.canUndoList(id) }
    if (undo) MenuItem(tr("Batal perubahan terakhir", "Undo the last change"), R.drawable.ic_rotate_ccw) { Library.undoList(id); Haptic.tap(); dismiss(); Overlay.toast(tr("Playlist dikembalikan", "Playlist put back"), R.drawable.ic_rotate_ccw, tr("Buat semula", "Redo")) { Library.undoList(id) } }
    MenuItem(if (p.locked) tr("Buka kunci", "Unlock") else tr("Kunci playlist", "Lock the playlist"), if (p.locked) R.drawable.ic_lock_open else R.drawable.ic_lock) { Haptic.tap(); Library.lockPlaylist(id, !p.locked) }
    MenuItem(tr("Gambar dari galeri", "Picture from the gallery"), R.drawable.ic_image) { dismiss(); Ask.photo { u -> App.scope.launch { Overlay.toast(if (Covers.set(App.ctx, id, u)) tr("Gambar ditukar", "Picture changed") else tr("Gambar ini tak dapat dibuka", "That picture could not be opened"), R.drawable.ic_image) } } }
    if (Covers.of(id) != null) MenuItem(tr("Buang gambar sendiri", "Remove my picture"), R.drawable.ic_x) { Covers.drop(id); Haptic.tap() }
    MenuItem(tr("Penerangan", "Description"), R.drawable.ic_text_align_start) { dismiss(); if (free(id)) Overlay.write(tr("Penerangan", "Description"), tr("Tentang apa playlist ini?", "What is this playlist about?"), p.about) { t -> Library.editPlaylist(id) { it.copy(about = t.take(600)) } } }
    MenuItem("Folder", R.drawable.ic_folder, value = lib.folders[key]) { dismiss(); folderSheet(key) }
    MenuItem(if (key in lib.archived) tr("Keluarkan dari arkib", "Take out of the archive") else tr("Simpan dalam arkib", "Put in the archive"), R.drawable.ic_layers) { dismiss(); val on = key !in lib.archived; Library.toggleArchive(key); Overlay.toast(if (on) tr("Diarkibkan. Ada di bawah Playlist, Arkib.", "Archived. Find it under Playlists, Archive.") else tr("Kembali ke senarai", "Back in the list"), R.drawable.ic_layers) }
    if (p.rule != null) MenuItem(tr("Ubah peraturan", "Change the rules"), R.drawable.ic_sliders_horizontal) { dismiss(); if (free(id)) Nav.push(Route.SmartList(id)) }
    else {
        MenuItem(tr("Tambah sendiri daripada artis", "Add by itself from artists"), R.drawable.ic_heart, value = if (p.grow.isEmpty()) null else "${p.grow.size}") { dismiss(); if (free(id)) growSheet(id) }
        MenuItem(tr("Bahagi kepada dua", "Split in two"), R.drawable.ic_columns_2) { dismiss(); if (p.songs.size < 2) Overlay.toast(tr("Perlu sekurang-kurangnya dua lagu", "It needs at least two songs")) else if (free(id)) splitSheet(p) }
        MenuItem(tr("Cari ganti lagu yang tiada", "Replace songs that are gone"), R.drawable.ic_refresh_cw) { dismiss(); if (free(id)) Nav.push(Route.FixList(id)) }
    }
    MenuItem(tr("Pintasan di skrin telefon", "Shortcut on the home screen"), R.drawable.ic_smartphone) { dismiss(); App.scope.launch {
        val b = p.cover?.let { u -> runCatching { (coil.Coil.imageLoader(App.ctx).execute(coil.request.ImageRequest.Builder(App.ctx).data(com.mouara.music.yt.hdArt(u, 400)).size(400).allowHardware(false).build()).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.let { x -> val s = minOf(x.width, x.height); android.graphics.Bitmap.createBitmap(x, (x.width - s) / 2, (x.height - s) / 2, s, s) } }.getOrNull() }
        if (!com.mouara.music.core.Shortcuts.pinList(App.ctx, id, p.name, b)) Overlay.toast(tr("Pelancar telefon ini tak menyokong pintasan", "This phone's launcher does not take shortcuts"))
    } }
    MenuItem(tr("Banding dengan playlist lain", "Compare with another playlist"), R.drawable.ic_equal) { dismiss(); compareSheet(p) }
    val kept = Opt.has(Opt.keepLists.also { it.now() }, id)
    MenuItem(tr("Sentiasa muat turun", "Always keep downloaded"), if (kept) R.drawable.ic_check else R.drawable.ic_cloud_download, tint = if (kept) M.c.accent else M.c.text) { Haptic.tick(); Opt.flip(Opt.keepLists, id, !kept); if (!kept) Overlay.toast(tr("Lagu baharu akan dimuat turun sendiri", "New songs are downloaded by themselves"), R.drawable.ic_cloud_download) }
    if (p.songs.any { !it.isLocal }) {
        MenuItem(tr("Kongsi dengan kod QR", "Share as a QR code"), R.drawable.ic_qr_code) { dismiss(); codeSheet(p.name, Codes.list(p.name, p.songs)) }
        MenuItem(tr("Eksport ke M3U", "Export as M3U"), R.drawable.ic_file_up) { dismiss(); shareM3u(p) }
    }
    Spacer(Modifier.height(6.dp))
}

private fun shareM3u(p: LocalPlaylist) {
    App.scope.launch {
        val f = withContext(Dispatchers.IO) { File(App.ctx.cacheDir, "share").apply { mkdirs() }.resolve(p.name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(40).ifBlank { "Playlist" } + ".m3u8").also { it.writeText(ListImport.toM3u(p.name, p.songs)) } }
        val uri = FileProvider.getUriForFile(App.ctx, "${App.ctx.packageName}.files", f)
        App.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("audio/x-mpegurl").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), tr("Eksport playlist", "Export the playlist")))
    }
}

/** Shows one or more codes; long playlists need several, scanned one after another. */
fun codeSheet(title: String, codes: List<String>, note: String? = null) = Overlay.sheet { _ ->
    var i by remember { mutableIntStateOf(0) }; val c = M.c
    val pic = remember(i) { codes.getOrNull(i)?.let { runCatching { Backup.qr(it, 900).asImageBitmap() }.getOrNull() } }
    SheetTitle(title, note ?: if (codes.size > 1) tr("Imbas semua ${codes.size} kod, dalam apa-apa susunan", "Scan all ${codes.size} codes, in any order") else tr("Imbas dalam Mouara: Playlist, Import, Imbas kod QR", "Scan it in Mouara: Playlists, Import, Scan a QR code"))
    if (pic != null) Image(pic, tr("Kod QR", "QR code"), Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 28.dp, vertical = 10.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedRectangle(18.dp)))
    if (codes.size > 1) Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        com.mouara.music.ui.glass.GlassIconButton(R.drawable.ic_chevron_left, { if (i > 0) i-- }, size = 48.dp, iconSize = 22.dp, contentDescription = tr("Kod sebelum", "Previous code"))
        Text("${i + 1} / ${codes.size}", style = M.t.headline, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        com.mouara.music.ui.glass.GlassIconButton(R.drawable.ic_chevron_right, { if (i < codes.lastIndex) i++ }, size = 48.dp, iconSize = 22.dp, contentDescription = tr("Kod seterusnya", "Next code"))
    }
    Spacer(Modifier.height(10.dp))
}

/** Artists whose liked songs join this playlist from now on. */
private fun growSheet(id: String) = Overlay.sheet { _ ->
    val lib by Library.data.collectAsState(); val on = lib.playlists.firstOrNull { it.id == id }?.grow.orEmpty()
    SheetTitle(tr("Tambah sendiri daripada artis", "Add by itself from artists"), tr("Setiap lagu artis ini yang kau suka akan masuk ke playlist ini.", "Every song of these artists that you like joins this playlist."))
    val names = remember(lib.artists, lib.stats, lib.liked) { (lib.stats.artistMs.entries.sortedByDescending { it.value }.map { it.key } + lib.artists.map { it.title } + lib.liked.mapNotNull { it.artists.firstOrNull()?.name }).filter { it.isNotBlank() }.distinctBy { it.lowercase() }.take(40) }
    (on + names.filter { n -> on.none { it.equals(n, true) } }).forEach { n -> val yes = n in on
        MenuItem(n, if (yes) R.drawable.ic_check else null, tint = M.c.accent) { Haptic.tick(); Library.editPlaylist(id) { p -> val grow = if (yes) p.grow - n else p.grow + n
            // What is liked already comes in at once.
            val now = if (yes) emptyList() else lib.liked.filter { s -> s.artists.any { it.name.equals(n, true) } }
            p.copy(grow = grow, songs = (p.songs + now).distinctBy { it.id }) } }
    }
    if (names.isEmpty() && on.isEmpty()) EmptyState(R.drawable.ic_mic_vocal, tr("Belum ada artis", "No artists yet"), tr("Dengar atau suka beberapa lagu dahulu.", "Play or like a few songs first."))
    MenuItem(tr("Nama lain…", "Another name…"), R.drawable.ic_pencil) { Overlay.prompt(tr("Nama artis", "Name of the artist"), "") { n -> Library.editPlaylist(id) { p -> p.copy(grow = (p.grow + n).distinctBy { it.lowercase() }) } } }
    Spacer(Modifier.height(6.dp))
}

private fun splitSheet(p: LocalPlaylist) = Overlay.sheet { dismiss ->
    var at by remember { mutableFloatStateOf(p.songs.size / 2f) }; val n = at.roundToInt().coerceIn(1, p.songs.size - 1)
    SheetTitle(tr("Bahagi kepada dua", "Split in two"), p.name)
    SliderBlock(tr("Bahagian pertama", "First part"), "$n " + tr("lagu", "songs") + " · ${p.songs.size - n}", at, 1f..(p.songs.size - 1).toFloat().coerceAtLeast(1.01f)) { at = it }
    Text(tr("Bahagian kedua bermula dengan \"${p.songs[n].title}\".", "The second part begins with \"${p.songs[n].title}\"."), style = M.t.subhead, color = M.c.text2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
    Row(Modifier.padding(20.dp)) { AccentButton(tr("Bahagi", "Split"), R.drawable.ic_columns_2, {
        dismiss(); val made = Library.createPlaylist(p.name + " 2", p.songs.drop(n)); Library.editPlaylist(p.id) { it.copy(songs = it.songs.take(n)) }
        Overlay.toast(tr("\"${made.name}\" dicipta", "\"${made.name}\" created"), R.drawable.ic_check, tr("Batal", "Undo")) { Library.undoList(p.id); Library.deletePlaylist(made.id) }
    }, Modifier.weight(1f)) }
}

private fun compareSheet(p: LocalPlaylist) = Overlay.sheet { dismiss ->
    val others = Library.data.collectAsState().value.playlists.filter { it.id != p.id }
    SheetTitle(tr("Banding dengan", "Compare with"), p.name)
    others.forEach { o -> MenuItem(o.name, null, value = "${o.songs.size}") { dismiss(); Nav.push(Route.Compare(p.id, o.id)) } }
    if (others.isEmpty()) EmptyState(R.drawable.ic_list_music, tr("Belum ada playlist lain", "There is no other playlist yet"))
    Spacer(Modifier.height(6.dp))
}

/** The same song may be in the other list as another upload: title and first artist count. */
internal fun sameSong(s: Song) = s.title.lowercase().substringBefore(" (").trim() to s.artists.firstOrNull()?.name?.lowercase().orEmpty()

@Composable
fun CompareScreen(a: String, b: String) {
    val lib by Library.data.collectAsState(); val x = lib.playlists.firstOrNull { it.id == a }; val y = lib.playlists.firstOrNull { it.id == b }
    if (x == null || y == null) { EmptyState(R.drawable.ic_list_music, tr("Playlist tiada", "Playlist not found")); return }
    var tab by remember { mutableIntStateOf(0) }
    val inX = remember(x.songs) { x.songs.mapTo(HashSet(), ::sameSong) }; val inY = remember(y.songs) { y.songs.mapTo(HashSet(), ::sameSong) }
    val parts = remember(x.songs, y.songs) { listOf(x.songs.filter { sameSong(it) !in inY }, x.songs.filter { sameSong(it) in inY }, y.songs.filter { sameSong(it) !in inX }) }
    LargeTitleScreen(tr("Banding", "Compare"), actions = {}) {
        item(key = "tabs") { Column {
            Text("${x.name} · ${y.name}", style = M.t.subhead, color = M.c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(tr("Hanya pertama", "Only the first"), tr("Kedua-dua", "In both"), tr("Hanya kedua", "Only the second")).forEachIndexed { i, t -> SoftChip("$t ${parts[i].size}", tab == i) { tab = i; Haptic.tick() } }
            }
        } }
        val songs = parts[tab]; val to = if (tab == 0) y else x
        if (songs.isEmpty()) item { EmptyState(R.drawable.ic_equal, tr("Tiada lagu di sini", "No songs here")) }
        else if (tab != 1 && to.rule == null) item(key = "add") { Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { AccentButton(tr("Tambah semua ke ${to.name}", "Add all to ${to.name}"), R.drawable.ic_plus, { if (free(to.id)) { Library.addToPlaylist(to.id, songs); Overlay.toast(tr("${songs.size} lagu ditambah", "${songs.size} songs added"), R.drawable.ic_check, tr("Batal", "Undo")) { Library.undoList(to.id) } } }, Modifier.weight(1f), filled = false) } }
        items(songs.size, key = { "$tab-$it-${songs[it].id}" }) { i -> SongRow(songs[i], { PlayerConn.play(songs, i, from = tr("Banding", "Compare")) }, onMore = { Actions.songMenu(songs[i]) }) }
    }
}

// ---------------------------------------------------------------- songs that are gone

private class Fix(val old: Song, val new: Song?)

/** Asks YouTube which songs of a playlist no longer play here, and offers the same song from another upload. */
@Composable
fun FixListScreen(id: String) {
    val p = remember(id) { Library.playlist(id) }; var state by remember { mutableStateOf<List<Fix>?>(null) }; var failed by remember { mutableStateOf(false) }; var step by remember { mutableIntStateOf(0) }; var tries by remember { mutableIntStateOf(0) }
    val off = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    LaunchedEffect(tries) {
        failed = false; state = null; step = 0
        val songs = p?.songs.orEmpty().filter { !it.isLocal }
        val gone = runCatching { YouTube.lookUp(songs.map { it.id }).second }.getOrElse { failed = true; return@LaunchedEffect }
        val out = ArrayList<Fix>()
        songs.filter { it.id in gone }.forEach { s -> out += Fix(s, Repair.twin(s) ?: ListImport.resolve(listOf(ListImport.Row(title = s.title, artist = s.artistText, sec = s.durationSec ?: 0))).songs.firstOrNull { it.id !in gone }); step = out.size }
        state = out
    }
    val c = M.c; val all = state
    LargeTitleScreen(tr("Cari ganti", "Find replacements"), actions = {}) {
        when {
            failed -> item { EmptyState(R.drawable.ic_wifi, tr("Tak dapat bertanya YouTube Music", "Couldn't ask YouTube Music"), action = { AccentButton(tr("Cuba lagi", "Try again"), R.drawable.ic_refresh_cw, { tries++ }) }) }
            all == null -> item { Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) { Loading(); Text(if (step == 0) tr("Memeriksa ${p?.songs?.size ?: 0} lagu…", "Checking ${p?.songs?.size ?: 0} songs…") else tr("Mencari ganti: $step", "Looking for replacements: $step"), style = M.t.subhead, color = c.text2) } }
            all.isEmpty() -> item { EmptyState(R.drawable.ic_badge_check, tr("Semua lagu masih ada", "Every song is still there"), p?.name) }
            else -> {
                val ready = all.filter { it.new != null && it.old.id !in off }
                item(key = "head") { Column {
                    Text(tr("${all.size} lagu tak boleh dimainkan lagi, ${all.count { it.new != null }} ada gantinya.", "${all.size} songs no longer play, ${all.count { it.new != null }} have a replacement."), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                    if (ready.isNotEmpty()) Row(Modifier.padding(16.dp)) { AccentButton(tr("Ganti ${ready.size} lagu", "Replace ${ready.size} songs"), R.drawable.ic_refresh_cw, {
                        val by = ready.associate { it.old.id to it.new!! }; Library.editPlaylist(id) { l -> l.copy(songs = l.songs.map { by[it.id] ?: it }.distinctBy { it.id }) }
                        Nav.pop(); Overlay.toast(tr("${ready.size} lagu diganti", "${ready.size} songs replaced"), R.drawable.ic_check, tr("Batal", "Undo")) { Library.undoList(id) }
                    }, Modifier.weight(1f)) }
                } }
                items(all.size, key = { all[it].old.id }) { i -> val f = all[i]; val on = f.new != null && f.old.id !in off
                    Row(Modifier.fillMaxWidth().pressable({ if (f.new != null) { if (on) off += f.old.id else off -= f.old.id; Haptic.tick() } }).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Artwork(f.new?.thumbnail ?: f.old.thumbnail, Modifier.size(50.dp), androidx.compose.foundation.shape.CircleShape, hdSize = 226); Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.old.title, style = M.t.body.copy(fontWeight = FontWeight.Medium), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(f.new?.let { "→ ${it.title} · ${it.artistText}" } ?: tr("Tiada ganti dijumpai", "No replacement found"), style = M.t.subhead, color = if (f.new == null) c.text3 else c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (on) Icon(painterResource(R.drawable.ic_check), null, tint = c.accent, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- import

fun importSheet() = Overlay.sheet { dismiss ->
    SheetTitle(tr("Import playlist", "Import a playlist"))
    MenuItem(tr("Imbas kod QR Mouara", "Scan a Mouara QR code"), R.drawable.ic_qr_code) { dismiss(); scanCode() }
    MenuItem(tr("Fail M3U, CSV atau teks", "M3U, CSV or text file"), R.drawable.ic_file_down) { dismiss(); Ask.file("*/*") { u -> App.scope.launch {
        val got = withContext(Dispatchers.IO) { runCatching {
            val name = App.ctx.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            // A list of songs is never this large; a film picked by mistake is.
            val b = App.ctx.contentResolver.openInputStream(u)!!.use { i -> val o = java.io.ByteArrayOutputStream(); val buf = ByteArray(16_384); while (o.size() < 4_000_000) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n) }; o.toByteArray() }
            (name?.substringBeforeLast('.') ?: "Import") to String(b)
        }.getOrNull() }
        if (got == null) Overlay.toast(tr("Fail ini tak dapat dibaca", "That file could not be read")) else startImport(got.first, got.second)
    } } }
    MenuItem(tr("Tampal senarai lagu", "Paste a list of songs"), R.drawable.ic_text_cursor_input) { dismiss(); Overlay.write(tr("Tampal senarai lagu", "Paste a list of songs"), tr("Satu lagu setiap baris:\nArtis - Tajuk", "One song a line:\nArtist - Title"), confirm = tr("Cari", "Find")) { t -> startImport(tr("Senarai ditampal", "Pasted list"), t) } }
    MenuItem("Spotify, YouTube Music", R.drawable.ic_link) { dismiss(); Nav.push(Route.SettingsPage("account")) }
    Spacer(Modifier.height(6.dp))
}

private fun startImport(name: String, text: String) {
    val rows = ListImport.parse(text)
    if (rows.isEmpty()) { Overlay.toast(tr("Tiada lagu dijumpai di dalamnya", "No songs were found in it"), R.drawable.ic_search); return }
    Import.start(name, rows)
    Nav.push(Route.ImportList)
}

/** The import that is going on or was the last one. */
object Import {
    var name by mutableStateOf(""); private set
    var rows by mutableStateOf<List<ListImport.Row>>(emptyList()); private set
    var result by mutableStateOf<ListImport.Result?>(null); private set
    var failed by mutableStateOf(false); private set
    private var job: kotlinx.coroutines.Job? = null
    fun start(n: String, l: List<ListImport.Row>) { job?.cancel(); name = n; rows = l; result = null; failed = false; job = App.scope.launch { runCatching { ListImport.resolve(l) }.onSuccess { result = it; failed = it.songs.isEmpty() }.onFailure { failed = true } } }
    fun stop() { job?.cancel() }
}

@Composable
fun ImportScreen() {
    val r = Import.result; val at by ListImport.progress.collectAsState(); val c = M.c
    LargeTitleScreen(Import.name.ifBlank { "Import" }, actions = {}) {
        if (r == null && !Import.failed) item { Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Loading(); Text(tr("Mencari di YouTube Music: ", "Finding on YouTube Music: ") + "${at?.first ?: 0} / ${Import.rows.size}", style = M.t.subhead, color = c.text2)
            Spacer(Modifier.height(16.dp)); AccentButton(tr("Batal", "Cancel"), R.drawable.ic_x, { Import.stop(); Nav.pop() }, filled = false)
        } }
        if (Import.failed) item { EmptyState(R.drawable.ic_search, tr("Tiada lagu dijumpai", "No songs were found"), tr("Semak sambungan internet, atau tulis setiap baris sebagai Artis - Tajuk.", "Check the internet connection, or write each line as Artist - Title.")) }
        if (r != null && r.songs.isNotEmpty()) {
            item(key = "head") { Column {
                Text(ListImport.told(r), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccentButton(tr("Simpan playlist", "Save the playlist"), R.drawable.ic_check, { Overlay.prompt(tr("Playlist baharu", "New playlist"), tr("Nama", "Name"), Import.name) { n -> val p = Library.createPlaylist(n, r.songs); Nav.pop(); Nav.push(Route.LocalPlaylistPage(p.id)) } }, Modifier.weight(1f))
                    AccentButton(tr("Main", "Play"), R.drawable.io_play, { PlayerConn.play(r.songs, 0, from = Import.name) }, Modifier.weight(1f), filled = false)
                }
            } }
            items(r.songs.size, key = { r.songs[it].id }) { i -> SongRow(r.songs[i], { PlayerConn.play(r.songs, i, from = Import.name) }, onMore = { Actions.songMenu(r.songs[i]) }) }
        }
        if (r != null && r.missing.isNotEmpty()) {
            item(key = "miss") { GroupLabel(tr("Tak dijumpai", "Not found")) }
            items(r.missing.size, key = { "m$it" }) { i -> Text(r.missing[i].shown, style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 32.dp, vertical = 5.dp)) }
        }
    }
}

/** Reads one code after another until a playlist is whole. */
fun scanCode(so: Gathering = Gathering()) {
    val left = so.missing()
    Ask.scan(if (so.of == 0) tr("Halakan pada kod QR Mouara", "Point at a Mouara QR code") else tr("${so.have} daripada ${so.of}. Imbas kod ${left.firstOrNull()}", "${so.have} of ${so.of}. Scan code ${left.firstOrNull()}")) { t ->
        when (val c = Codes.read(t)) {
            is Codes.ListPart -> {
                if (!so.add(c)) { Overlay.toast(tr("Kod ini daripada playlist lain", "That code is from another playlist")); scanCode(so); return@scan }
                if (so.full) { Import.start(so.name, so.ids.map { ListImport.Row(id = it) }); Nav.push(Route.ImportList) } else App.scope.launch { delay(350); scanCode(so) }
            }
            is Codes.Sound -> com.mouara.music.ui.library.CodeHooks.sound(c.json)
            is Codes.Look -> com.mouara.music.ui.library.CodeHooks.look(c.json)
            null -> if (t.startsWith("http")) com.mouara.music.ui.nav.DeepLinks.open(t, App.scope) else Overlay.toast(tr("Ini bukan kod QR Mouara", "That is not a Mouara QR code"), R.drawable.ic_qr_code)
        }
    }
}

/** What the other kinds of code do when they are scanned here. */
object CodeHooks {
    var sound: (String) -> Unit = { com.mouara.music.ui.screens.scannedSound(it) }
    var look: (String) -> Unit = { scannedLook(it) }
}
