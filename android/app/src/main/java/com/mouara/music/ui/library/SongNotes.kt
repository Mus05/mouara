package com.mouara.music.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.SoftChip
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.components.rowMotion
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.screens.Group
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.screens.LibRow
import com.mouara.music.ui.screens.PlayShuffleRow
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song

/** Five stars to tap. The one that is already set takes them all away again. */
@Composable
fun Stars(n: Int, size: Dp = 30.dp, modifier: Modifier = Modifier, set: ((Int) -> Unit)? = null) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(size / 5)) {
        for (i in 1..5) Icon(
            painterResource(if (i <= n) R.drawable.io_star else R.drawable.ic_star), tr("$i bintang", "$i stars"), tint = if (i <= n) M.c.accent else M.c.text3,
            modifier = Modifier.size(size).then(if (set == null) Modifier else Modifier.pressable({ Haptic.tick(); set(if (n == i) 0 else i) })),
        )
    }
}

/** Stars, tags and a note for one song. */
@OptIn(ExperimentalLayoutApi::class)
fun songNoteSheet(s: Song) = Overlay.sheet { _ ->
    val lib by Library.data.collectAsState(); val n = lib.notes[s.id]; val c = M.c
    SheetTitle(tr("Bintang, tag dan nota", "Stars, tags and note"), s.title)
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) { Stars(n?.stars ?: 0, 36.dp) { v -> Library.note(s) { it.copy(stars = v) } } }
    val all = remember(lib.notes) { Library.tags(lib).map { it.first } }; val mine = n?.tags.orEmpty()
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (mine + all.filter { a -> mine.none { it.equals(a, true) } }.take(16)).forEach { t -> val on = mine.any { it.equals(t, true) }; SoftChip("#$t", on) { Haptic.tick(); Library.tag(listOf(s), t, !on) } }
        SoftChip("+ " + tr("Tag baharu", "New tag"), false) { newTag(listOf(s)) }
    }
    if (!n?.text.isNullOrBlank()) Text(n!!.text, style = M.t.body, color = c.text, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedRectangle(16.dp)).background(c.text.copy(alpha = 0.06f)).padding(14.dp))
    MenuItem(if (n?.text.isNullOrBlank()) tr("Tulis nota", "Write a note") else tr("Ubah nota", "Change the note"), R.drawable.ic_pencil) { Overlay.write(tr("Nota", "Note"), tr("Apa yang kau nak ingat tentang lagu ini?", "What do you want to remember about this song?"), n?.text.orEmpty()) { t -> Library.note(s) { it.copy(text = t.take(1000)) } } }
    if (all.isNotEmpty()) MenuItem(tr("Semua tag", "All tags"), R.drawable.ic_tag, value = "${all.size}") { Overlay.dismissTop(); Nav.push(Route.Tags) }
    Spacer(Modifier.height(6.dp))
}

fun newTag(songs: List<Song>) = Overlay.prompt(tr("Tag baharu", "New tag"), tr("Contoh: hujan, gim, balik kampung", "For example: rain, gym, road trip")) { t -> Library.tag(songs, t); Overlay.toast(if (songs.size == 1) tr("Ditag #${t.removePrefix("#")}", "Tagged #${t.removePrefix("#")}") else tr("${songs.size} lagu ditag", "${songs.size} songs tagged"), R.drawable.ic_tag) }

/** One tag for several songs at once. */
@OptIn(ExperimentalLayoutApi::class)
fun tagSheet(songs: List<Song>) = Overlay.sheet { dismiss ->
    val lib by Library.data.collectAsState()
    SheetTitle(tr("Tag untuk", "Tag"), "${songs.size} " + tr("lagu", "songs"))
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Library.tags(lib).take(30).forEach { (t, _) -> SoftChip("#$t", false) { dismiss(); Library.tag(songs, t); Overlay.toast(tr("${songs.size} lagu ditag #$t", "${songs.size} songs tagged #$t"), R.drawable.ic_tag) } }
    }
    MenuItem(tr("Tag baharu", "New tag"), R.drawable.ic_plus, tint = M.c.accent) { dismiss(); newTag(songs) }
    Spacer(Modifier.height(6.dp))
}

/** Every tag; and what has stars or a note. */
@Composable
fun TagsScreen() {
    val lib by Library.data.collectAsState(); val tags = remember(lib.notes) { Library.tags(lib) }
    val starred = remember(lib.notes) { lib.notes.values.count { it.stars > 0 } }; val noted = remember(lib.notes) { lib.notes.values.count { it.text.isNotBlank() } }
    LargeTitleScreen(tr("Tag dan bintang", "Tags and stars"), actions = {}) {
        if (lib.notes.isEmpty()) item { EmptyState(R.drawable.ic_tag, tr("Belum ada tag", "No tags yet"), tr("Buka menu ⋯ pada mana-mana lagu dan pilih \"Bintang, tag dan nota\".", "Open the ⋯ menu of any song and choose \"Stars, tags and note\".")) }
        if (starred + noted > 0) item(key = "marks") {
            Spacer(Modifier.height(8.dp))
            Group {
                if (starred > 0) LibRow(R.drawable.ic_star, tr("Lagu berbintang", "Songs with stars"), "$starred", last = noted == 0) { Nav.push(Route.Tag(STARS)) }
                if (noted > 0) LibRow(R.drawable.ic_pencil, tr("Lagu bernota", "Songs with a note"), "$noted", last = true) { Nav.push(Route.Tag(NOTED)) }
            }
        }
        if (tags.isNotEmpty()) item(key = "tags") { Spacer(Modifier.height(14.dp)); Group { tags.forEachIndexed { i, (t, l) -> LibRow(R.drawable.ic_tag, t, "${l.size}", last = i == tags.lastIndex) { Nav.push(Route.Tag(t)) } } } }
    }
}

const val STARS = "*"
const val NOTED = "?"

@Composable
fun TagScreen(tag: String) {
    val lib by Library.data.collectAsState(); val c = M.c
    val notes = remember(lib.notes, tag) {
        when (tag) { STARS -> lib.notes.values.filter { it.stars > 0 }.sortedWith(compareByDescending<com.mouara.music.data.SongNote> { it.stars }.thenByDescending { it.at }); NOTED -> lib.notes.values.filter { it.text.isNotBlank() }.sortedByDescending { it.at }
            else -> lib.notes.values.filter { n -> n.tags.any { it.equals(tag, true) } }.sortedByDescending { it.at } }
    }
    val songs = remember(notes) { notes.map { it.song } }
    val name = when (tag) { STARS -> tr("Lagu berbintang", "Songs with stars"); NOTED -> tr("Lagu bernota", "Songs with a note"); else -> "#$tag" }
    LargeTitleScreen(name, actions = {
        if (tag != STARS && tag != NOTED) com.mouara.music.ui.glass.GlassIconButton(R.drawable.ic_ellipsis, { tagMenu(tag, songs) }, size = 40.dp, iconSize = 20.dp, contentDescription = tr("Pilihan", "Options"))
    }) {
        if (songs.isEmpty()) item { EmptyState(R.drawable.ic_tag, tr("Tiada lagu", "No songs")) }
        else item(key = "play") { PlayShuffleRow({ PlayerConn.play(songs, 0, from = name) }, { PlayerConn.play(songs, 0, shuffle = true, from = name) }) }
        items(notes.size, key = { notes[it].song.id }) { i ->
            val n = notes[i]
            Column(rowMotion()) {
                SongRow(n.song, { PlayerConn.play(songs, i, from = name) }, onMore = { Actions.songMenu(n.song) }, trailing = if (n.stars == 0) null else ({ Row(verticalAlignment = Alignment.CenterVertically) { Icon(painterResource(R.drawable.io_star), null, tint = c.accent, modifier = Modifier.size(13.dp)); Text(" ${n.stars}", style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text2) } }))
                if (n.text.isNotBlank() && tag == NOTED) Text(n.text, style = M.t.subhead, color = c.text2, modifier = Modifier.padding(start = 78.dp, end = 20.dp, bottom = 8.dp).pressable({ songNoteSheet(n.song) }))
            }
        }
    }
}

private fun tagMenu(tag: String, songs: List<Song>) = Overlay.sheet { dismiss ->
    SheetTitle("#$tag", "${songs.size} " + tr("lagu", "songs"))
    MenuItem(tr("Jadikan playlist", "Make it a playlist"), R.drawable.ic_list_plus) { dismiss(); Library.createPlaylist(tag, songs); Overlay.toast(tr("Playlist dicipta", "Playlist created"), R.drawable.ic_check) }
    MenuItem(tr("Tukar nama", "Rename"), R.drawable.ic_pencil) { dismiss(); Overlay.prompt(tr("Nama tag", "Name of the tag"), "", tag) { t -> Library.renameTag(tag, t); Nav.pop(); Nav.push(Route.Tag(t.removePrefix("#").trim().take(30))) } }
    MenuItem(tr("Padam tag", "Delete the tag"), R.drawable.ic_trash, danger = true) { dismiss(); Overlay.confirm(tr("Padam #$tag?", "Delete #$tag?"), tr("Lagunya kekal dalam pustaka.", "Its songs stay in your library."), tr("Padam", "Delete")) { Library.renameTag(tag, null); Nav.pop() } }
    Spacer(Modifier.height(6.dp))
}
