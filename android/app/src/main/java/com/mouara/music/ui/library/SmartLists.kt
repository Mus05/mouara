package com.mouara.music.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Opt
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.Releases
import com.mouara.music.data.Rules
import com.mouara.music.data.SmartRule
import com.mouara.music.data.Want
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.screens.CompactRow
import com.mouara.music.ui.screens.GroupLabel
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.settings.SToggle
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Makes or changes a playlist that fills itself. Below the rules stands what they give right now. */
@Composable
fun SmartListScreen(id: String?) {
    val lib by Library.data.collectAsState(); val c = M.c
    val old = remember(id) { id?.let { Library.playlist(it) } }
    var rule by remember(id) { mutableStateOf(old?.rule ?: SmartRule(listOf(Want("liked")))) }
    val songs = remember(rule, lib) { Rules.songs(rule, lib) }
    LargeTitleScreen(old?.name ?: tr("Playlist pintar", "Smart playlist"), actions = {}) {
        item(key = "rules") {
            Column {
                Text(tr("Lagu yang memenuhi peraturan ini masuk dan keluar sendiri.", "Songs that meet these rules come and go by themselves."), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                SGroup {
                    rule.wants.forEachIndexed { i, w -> val k = Rules.kinds.firstOrNull { it.key == w.what }
                        SRow(k?.icon ?: R.drawable.ic_circle_dot, Rules.say(w), chevron = false) { wantMenu(w) { n -> rule = rule.copy(wants = if (n == null) rule.wants.filterIndexed { j, _ -> j != i } else rule.wants.mapIndexed { j, x -> if (j == i) n else x }) } }
                    }
                    SRow(R.drawable.ic_plus, tr("Tambah peraturan", "Add a rule"), chevron = false, divider = false) { addWant { w -> rule = rule.copy(wants = rule.wants + w) } }
                }
                SGroup {
                    if (rule.wants.size > 1) SRow(R.drawable.ic_equal, tr("Lagu mesti memenuhi", "A song must meet"), if (rule.any) tr("Mana-mana satu peraturan", "Any one of the rules") else tr("Semua peraturan", "All of the rules")) { rule = rule.copy(any = !rule.any); Haptic.tick() }
                    SRow(R.drawable.ic_arrow_up_down, tr("Susunan", "Order"), Rules.orders.firstOrNull { it.first == rule.order }?.second) { Overlay.choose(tr("Susunan", "Order"), Rules.orders, rule.order) { rule = rule.copy(order = it) } }
                    SRow(R.drawable.ic_list_ordered, tr("Paling banyak", "At most"), if (rule.limit == 0) tr("Tiada had", "No limit") else "${rule.limit} " + tr("lagu", "songs"), divider = false) { Overlay.choose(tr("Paling banyak", "At most"), listOf(25, 50, 100, 200, 500, 0).map { it to if (it == 0) tr("Tiada had", "No limit") else "$it " + tr("lagu", "songs") }, rule.limit) { rule = rule.copy(limit = it) } }
                }
                Row(Modifier.padding(16.dp)) { AccentButton(tr("Simpan", "Save"), R.drawable.ic_check, {
                    if (old != null) { Library.setRule(old.id, rule); Nav.pop() } else Overlay.prompt(tr("Playlist pintar", "Smart playlist"), tr("Nama", "Name"), Rules.say(rule).take(40)) { n -> val p = Library.createSmart(n, rule); Nav.pop(); Nav.push(Route.LocalPlaylistPage(p.id)) }
                }, Modifier.weight(1f)) }
                GroupLabel(tr("Sekarang: ${songs.size} lagu", "Right now: ${songs.size} songs"))
            }
        }
        if (songs.isEmpty()) item { EmptyState(R.drawable.ic_search, tr("Belum ada lagu yang sepadan", "No songs match yet")) }
        items(songs.size.coerceAtMost(30), key = { songs[it].id }) { i -> SongRow(songs[i], { PlayerConn.play(songs, i, from = old?.name ?: tr("Playlist pintar", "Smart playlist")) }, onMore = { Actions.songMenu(songs[i]) }) }
    }
}

private fun addWant(done: (Want) -> Unit) = Overlay.sheet { dismiss ->
    SheetTitle(tr("Tambah peraturan", "Add a rule"))
    Rules.kinds.forEach { k -> MenuItem(k.name, k.icon) { dismiss(); value(Want(k.key, k.start), done) } }
    Spacer(Modifier.height(6.dp))
}

private fun value(w: Want, done: (Want) -> Unit) {
    val k = Rules.kinds.firstOrNull { it.key == w.what } ?: return
    when (k.value) {
        Rules.Value.None -> done(w)
        Rules.Value.Number -> if (w.what == "stars") Overlay.choose(k.name, (1..5).map { "$it" to "$it" }, w.value) { done(w.copy(value = it)) } else Overlay.prompt(k.name, k.start, w.value, confirm = "OK") { t -> t.filter { it.isDigit() }.take(4).toIntOrNull()?.let { done(w.copy(value = "$it")) } }
        Rules.Value.Text -> Overlay.prompt(k.name, "", w.value, confirm = "OK") { done(w.copy(value = it)) }
        Rules.Value.Tag -> { val all = Library.tags().map { it.first }; if (all.isEmpty()) Overlay.toast(tr("Belum ada tag. Tag lagu dahulu melalui menu ⋯.", "No tags yet. Tag a song first in its ⋯ menu."), R.drawable.ic_tag) else Overlay.choose(k.name, all.map { it to "#$it" }, w.value) { done(w.copy(value = it)) } }
    }
}

private fun wantMenu(w: Want, done: (Want?) -> Unit) {
    val k = Rules.kinds.firstOrNull { it.key == w.what }
    Overlay.sheet { dismiss ->
        SheetTitle(Rules.say(w))
        if (k != null && k.value != Rules.Value.None) MenuItem(tr("Ubah", "Change"), R.drawable.ic_pencil) { dismiss(); value(w) { done(it) } }
        MenuItem(tr("Buang peraturan", "Remove the rule"), R.drawable.ic_trash, danger = true) { dismiss(); done(null) }
        Spacer(Modifier.height(6.dp))
    }
}

// ---------------------------------------------------------------- what followed artists brought out

@Composable
fun ReleasesScreen() {
    val s by Releases.state.collectAsState(); val busy by Releases.busy.collectAsState(); val lib by Library.data.collectAsState(); val c = M.c
    suspend fun look(force: Boolean) { runCatching { Releases.look(App.ctx, withContext(Dispatchers.IO) { Library.data.value.artists }, force) } }
    LaunchedEffect(Unit) { Releases.load(App.ctx); App.scope.launch { look(false); Releases.seen() } }
    val fresh = s.list.filter { it.fresh }; val rest = s.list.filter { !it.fresh }
    LargeTitleScreen(tr("Keluaran baharu", "New releases"), actions = {}, onRefresh = { look(true) }) {
        item(key = "opt") { SGroup { SToggle(R.drawable.ic_bell, tr("Beritahu bila ada yang baharu", "Tell me when there is something new"), Opt.releaseNotes, tr("Disemak dua kali sehari", "Looked up twice a day"), divider = false) { Releases.schedule(App.ctx) } } }
        if (lib.artists.isEmpty()) item { EmptyState(R.drawable.ic_mic_vocal, tr("Belum ikut artis", "No followed artists"), tr("Tekan Ikut pada halaman artis. Album dan single baharunya muncul di sini.", "Tap Follow on an artist's page. Their new albums and singles appear here.")) }
        else if (s.list.isEmpty()) item { if (busy) Loading() else EmptyState(R.drawable.ic_disc_album, tr("Tiada yang baharu tahun ini", "Nothing new this year")) }
        else if (busy) item(key = "busy") { Text(tr("Menyemak ${lib.artists.size} artis…", "Checking ${lib.artists.size} artists…"), style = M.t.footnote, color = c.text2, modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp)) }
        if (fresh.isNotEmpty()) { item(key = "f") { GroupLabel(tr("Baru keluar", "Just out")) }; items(fresh.size, key = { "f" + fresh[it].album.browseId }) { CompactRow(fresh[it].album) } }
        if (rest.isNotEmpty()) { item(key = "r") { GroupLabel(tr("Tahun ini", "This year")) }; items(rest.size, key = { "r" + rest[it].album.browseId }) { CompactRow(rest[it].album) } }
    }
}
