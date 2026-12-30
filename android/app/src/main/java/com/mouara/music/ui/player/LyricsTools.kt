package com.mouara.music.ui.player

import com.mouara.music.ui.glass.pane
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Lang
import com.mouara.music.core.Opt
import com.mouara.music.core.formatTime
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.KeptLine
import com.mouara.music.data.Library
import com.mouara.music.data.Rules
import com.mouara.music.lyrics.Lyrics
import com.mouara.music.lyrics.LyricLine
import com.mouara.music.lyrics.LyricsEdit
import com.mouara.music.lyrics.LyricsRepo
import com.mouara.music.lyrics.Meaning
import com.mouara.music.lyrics.allLyricsProviders
import com.mouara.music.playback.Loop
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackClock
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.VideoMode
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.MenuSection
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.SliderBlock
import com.mouara.music.ui.components.SoftChip
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.components.marked
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.shell.Ask
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private fun mine() = tr("kau sendiri", "yourself")

/** Shows [l] at once if [s] is what plays. */
private fun show(s: Song, l: Lyrics?) { if (NowPlaying.song.value?.id == s.id) { NowPlaying.lyrics.value = l; NowPlaying.line.value = -1 } }
private fun keepOwn(s: Song, l: Lyrics) { App.scope.launch(Dispatchers.IO) { LyricsRepo.saveOwn(s.id, l) }; show(s, l) }

/** Everything that can be done with the words of one song. */
fun lyricsToolsSheet(s: Song) = Overlay.sheet { dismiss ->
    val l by NowPlaying.lyrics.collectAsState(); val lib by Library.data.collectAsState(); val here = NowPlaying.song.collectAsState().value?.id == s.id
    val own = remember(l) { LyricsRepo.hasOwn(s.id) }; val words = if (here) l else null
    SheetTitle(tr("Alat lirik", "Lyrics tools"), words?.source?.let { tr("Lirik oleh ", "Lyrics by ") + it } ?: s.title)
    if (words != null) MenuItem(tr("Cari dalam lirik", "Find in the lyrics"), R.drawable.ic_search) { dismiss(); findInLyricsSheet(words) }
    if (words?.synced == true) {
        val late = lib.tweaks[s.id]?.words ?: 0
        SliderBlock(tr("Masa lirik lagu ini", "Timing for this song"), if (late == 0) tr("Seperti asal", "As it is") else "%+.1f s".format(late / 1000f), late.toFloat(), -3000f..3000f) { v -> val x = (v / 100).roundToInt() * 100; if (x != (Library.tweak(s.id).words)) Library.tweak(s.id) { it.copy(words = x) } }
    }
    MenuItem(if (words == null) tr("Tulis lirik", "Write the lyrics") else tr("Sunting lirik", "Edit the lyrics"), R.drawable.ic_pencil) { dismiss(); Nav.push(Route.LyricsEdit(s)) }
    if (words != null) MenuItem(tr("Selaraskan dengan mengetik", "Time it by tapping"), R.drawable.ic_mouse_pointer_click) { dismiss(); Nav.push(Route.LyricsSync(s)) }
    MenuItem(tr("Import fail LRC", "Import an LRC file"), R.drawable.ic_file_down) { dismiss(); Ask.file("*/*") { u -> App.scope.launch {
        val x = withContext(Dispatchers.IO) { runCatching { App.ctx.contentResolver.openInputStream(u)!!.use { i -> val b = ByteArray(1_000_000); var n = 0; while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) break; n += r }; LyricsEdit.read(String(b, 0, n), mine()) } }.getOrNull() }
        if (x == null) Overlay.toast(tr("Tiada lirik dalam fail ini", "There are no lyrics in that file")) else { keepOwn(s, x); Overlay.toast(tr("${x.lines.size} baris diimport", "${x.lines.size} lines imported"), R.drawable.ic_check) }
    } } }
    if (own) MenuItem(tr("Buang lirik sendiri", "Remove my own lyrics"), R.drawable.ic_trash, danger = true) { dismiss(); Overlay.confirm(tr("Buang lirik sendiri?", "Remove your own lyrics?"), tr("Lirik akan dicari semula di internet.", "The lyrics are looked for on the internet again."), tr("Buang", "Remove")) { LyricsRepo.dropOwn(s.id); again(s) } }
    MenuSection(tr("Sumber", "Source"))
    val fixed = lib.tweaks[s.id]?.source.orEmpty()
    allLyricsProviders.forEach { p -> MenuItem(p.label, if (fixed == p.id || (fixed.isEmpty() && !own && words?.source?.startsWith(p.label) == true)) R.drawable.ic_check else null, value = if (fixed == p.id) tr("Diingat", "Remembered") else null, tint = M.c.accent) { dismiss(); val go = { from(s, p.id, p.label) }; if (own) Overlay.confirm(tr("Ganti lirik sendiri?", "Replace your own lyrics?"), tr("Lirik yang kau tulis atau selaraskan akan hilang.", "What you wrote or timed is lost."), tr("Ganti", "Replace")) { LyricsRepo.dropOwn(s.id); go() } else go() } }
    if (!own) MenuItem(tr("Cari semula semua", "Search all again"), R.drawable.ic_refresh_cw) { dismiss(); if (fixed.isNotEmpty()) Library.tweak(s.id) { it.copy(source = "") }; again(s) }
    Spacer(Modifier.height(6.dp))
}

/** From one source, now and whenever this song plays. */
private fun from(s: Song, id: String, label: String) {
    Overlay.toast(tr("Mencari di $label…", "Searching $label…"))
    App.scope.launch {
        val l = LyricsRepo.get(s, if (NowPlaying.song.value?.id == s.id) NowPlaying.duration.value else 0, only = id)
        if (l != null) { Library.tweak(s.id) { it.copy(source = id) }; show(s, l) } else Overlay.toast(tr("$label: tiada lirik", "$label: no lyrics"))
    }
}

private fun again(s: Song) {
    App.scope.launch {
        LyricsRepo.forget(s.id); val here = NowPlaying.song.value?.id == s.id
        if (here) NowPlaying.lyricsLoading.value = true
        val l = runCatching { LyricsRepo.get(s, if (here) NowPlaying.duration.value else 0, force = true) }.getOrNull()
        show(s, l); NowPlaying.lyricsLoading.value = false
    }
}

@Composable
internal fun Field(value: String, hint: String, modifier: Modifier = Modifier, set: (String) -> Unit) {
    val c = M.c
    Row(modifier.fillMaxWidth().height(44.dp).clip(Capsule()).background(c.chip).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_search), null, tint = c.text3, modifier = Modifier.size(17.dp)); Spacer(Modifier.size(9.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, style = M.t.callout, color = c.text3, maxLines = 1)
            BasicTextField(value, set, singleLine = true, textStyle = M.t.callout.copy(color = c.text), cursorBrush = SolidColor(c.accent), modifier = Modifier.fillMaxWidth())
        }
        if (value.isNotEmpty()) Icon(painterResource(R.drawable.ic_x), tr("Kosongkan", "Clear"), tint = c.text2, modifier = Modifier.size(18.dp).pressable({ set("") }))
    }
}

private fun findInLyricsSheet(l: Lyrics) = Overlay.sheet { dismiss ->
    var q by remember { mutableStateOf("") }; val c = M.c
    val hits = remember(q) { val w = LyricsRepo.plain(q); if (w.length < 2) emptyList() else l.lines.filter { w in LyricsRepo.plain(it.text) } }
    SheetTitle(tr("Cari dalam lirik", "Find in the lyrics"), if (LyricsRepo.plain(q).length < 2) null else tr("${hits.size} baris", "${hits.size} lines"))
    Field(q, tr("Perkataan", "Word"), Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { q = it }
    hits.take(40).forEach { x -> Row(Modifier.fillMaxWidth().pressable({ if (l.synced) { PlayerConn.seek(VideoMode.toVideo(x.start)); Haptic.tap(); dismiss() } }).padding(horizontal = 20.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(marked(x.text, q), style = M.t.body, color = c.text, modifier = Modifier.weight(1f)); if (l.synced) Text(formatTime(x.start), style = M.t.footnote, color = c.text2, modifier = Modifier.padding(start = 10.dp))
    } }
    Spacer(Modifier.height(10.dp))
}

/** Held for a moment, a line opens what can be done with it. */
internal fun lyricLineSheet(s: Song, l: Lyrics, i: Int) = Overlay.sheet { dismiss ->
    val x = l.lines.getOrNull(i) ?: return@sheet; val lib by Library.data.collectAsState(); val k = KeptLine(s, x.text, if (l.synced) x.start else 0); val kept = lib.lines.any { it.key == k.key }
    SheetTitle("\u201C${x.text}\u201D", s.title)
    if (l.synced && !com.mouara.music.geng.Jams.on) MenuItem(tr("Ulang baris ini", "Repeat this line"), R.drawable.ic_repeat_1) {
        dismiss(); val to = l.lines.drop(i + 1).firstOrNull { !it.background && it.start > x.start }?.start ?: maxOf(x.end, x.start + 3000)
        val late = com.mouara.music.core.Prefs.lyricsOffset.value + Library.tweak(s.id).words
        Loop.a.value = VideoMode.toVideo((x.start - late - 250).coerceAtLeast(0)); Loop.b.value = VideoMode.toVideo(to - late + 150); PlayerConn.seek(Loop.a.value!!)
        Overlay.toast(tr("Baris ini diulang", "Repeating this line"), R.drawable.ic_repeat_1, tr("Berhenti", "Stop")) { Loop.clear() }
    }
    MenuItem(if (kept) tr("Buang dari baris disimpan", "Remove from kept lines") else tr("Simpan baris ini", "Keep this line"), if (kept) R.drawable.io_heart else R.drawable.ic_heart) { Haptic.tick(); if (kept) Library.dropLine(lib.lines.first { it.key == k.key }) else Library.keepLine(k) }
    MenuItem(tr("Buat kad lirik", "Make a lyrics card"), R.drawable.ic_image) { dismiss(); lyricCardSheet(s, l.lines.filter { !it.background }.map { it.text }, l.lines.take(i).count { !it.background }) }
    MenuItem(tr("Maksud perkataan", "Meaning of a word"), R.drawable.ic_languages) { dismiss(); meaningSheet(x.text) }
    MenuItem(tr("Salin", "Copy"), R.drawable.ic_copy) { dismiss(); (App.ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Mouara", x.text)); Overlay.toast(tr("Disalin", "Copied"), R.drawable.ic_check) }
    if (com.mouara.music.geng.Geng.client?.me != null && !s.isLocal) MenuItem(tr("Hantar baris ini ke geng", "Send this line to the gang"), R.drawable.ic_users) { dismiss(); com.mouara.music.ui.geng.sendMoment(s, k.ms.coerceAtLeast(1), x.text) }
    Spacer(Modifier.height(6.dp))
}

/** Which word? Then what it means, in the language of the app. */
@OptIn(ExperimentalLayoutApi::class)
private fun meaningSheet(line: String) = Overlay.sheet { _ ->
    val words = remember(line) { line.split(Regex("[^\\p{L}\\p{M}'’-]+")).map { it.trim('\'', '’', '-') }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() } }; val c = M.c
    var word by remember { mutableStateOf(words.singleOrNull()) }; var got by remember { mutableStateOf<Meaning.Entry?>(null) }; var busy by remember { mutableStateOf(false) }
    SheetTitle(tr("Maksud perkataan", "Meaning of a word"), if (word == null) tr("Pilih satu perkataan", "Choose a word") else null)
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { words.forEach { w -> SoftChip(w, w == word) { word = w; Haptic.tick() } } }
    LaunchedEffect(word) { val w = word ?: return@LaunchedEffect; busy = true; got = null; got = runCatching { Meaning.of(w, if (Lang.ms) "ms" else "en") }.getOrNull(); busy = false }
    val e = got
    if (busy) Loading()
    else if (e != null) Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        if (e.translation != null) Text(e.translation, style = M.t.title2, color = c.text)
        e.senses.forEach { x -> Text((if (x.kind.isBlank()) "" else x.kind + ": ") + x.means.joinToString(", "), style = M.t.callout, color = c.text2, modifier = Modifier.padding(top = 6.dp)) }
        if (e.definitions.isNotEmpty()) Text("Wiktionary", style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text3, modifier = Modifier.padding(top = 14.dp))
        e.definitions.forEach { x -> x.means.forEachIndexed { i, m -> Text((if (i == 0 && x.kind.isNotBlank()) x.kind + ". " else "• ") + m, style = M.t.callout, color = c.text, modifier = Modifier.padding(top = 5.dp)) } }
        if (e.empty) Text(tr("Tiada maksud dijumpai untuk \"${e.word}\".", "No meaning was found for \"${e.word}\"."), style = M.t.callout, color = c.text2)
    }
    Spacer(Modifier.height(14.dp))
}

// ---------------------------------------------------------------- writing and timing

@Composable
fun LyricsEditScreen(s: Song) {
    val start = remember(s.id) { (if (NowPlaying.song.value?.id == s.id) NowPlaying.lyrics.value else null) ?: LyricsRepo.cached(s.id) }
    var text by rememberSaveable(s.id) { mutableStateOf(start?.lines?.filter { !it.background }?.joinToString("\n") { it.text }.orEmpty()) }; val c = M.c
    LargeTitleScreen(tr("Sunting lirik", "Edit the lyrics"), actions = {}) {
        item(key = "e") { Column(Modifier.padding(horizontal = 16.dp)) {
            Text(s.title + if (start?.synced == true) tr(". Baris yang tak diubah kekal masanya.", ". Lines you leave alone keep their times.") else "", style = M.t.subhead, color = c.text2)
            Box(Modifier.padding(vertical = 12.dp).fillMaxWidth().heightIn(min = 260.dp).pane(RoundedRectangle(18.dp)).padding(16.dp)) {
                if (text.isEmpty()) Text(tr("Tulis atau tampal lirik di sini, satu baris setiap baris lagu.", "Write or paste the lyrics here, one line for each line of the song."), style = M.t.body, color = c.text3)
                BasicTextField(text, { text = it }, textStyle = M.t.body.copy(color = c.text, lineHeight = M.t.body.fontSize * 1.6f), cursorBrush = SolidColor(c.accent), modifier = Modifier.fillMaxWidth())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                fun save(): Lyrics? = LyricsEdit.retext(start, text, mine(), (s.durationSec ?: 0) * 1000L)?.also { keepOwn(s, it) }
                AccentButton(tr("Simpan", "Save"), R.drawable.ic_check, { if (save() == null) Overlay.toast(tr("Belum ada teks", "There is no text yet")) else { Nav.pop(); Overlay.toast(tr("Lirik disimpan", "Lyrics saved"), R.drawable.ic_check) } }, Modifier.weight(1f))
                AccentButton(tr("Simpan dan selaraskan", "Save and time it"), null, { if (save() != null) { Nav.pop(); Nav.push(Route.LyricsSync(s)) } }, Modifier.weight(1.3f), filled = false)
            }
        } }
    }
}

/** The song plays, and a tap says "now" for each line. */
@Composable
fun LyricsSyncScreen(s: Song) {
    val now by NowPlaying.song.collectAsState(); val lines = remember(s.id) { ((if (NowPlaying.song.value?.id == s.id) NowPlaying.lyrics.value else null) ?: LyricsRepo.cached(s.id))?.lines?.filter { !it.background }?.map { it.text }.orEmpty() }
    val at = remember(s.id) { mutableStateListOf<Long>() }; val state = rememberLazyListState(); val c = M.c; val here = now?.id == s.id; val playing by NowPlaying.playing.collectAsState()
    // The song may be in the middle already: timing always begins with its first second.
    var begun by remember(s.id) { mutableStateOf(false) }
    LaunchedEffect(at.size) { if (at.size > 2) state.animateScrollToItem((at.size - 1).coerceAtLeast(0)) }
    fun go(ms: Long) { if (here) { PlayerConn.seek(VideoMode.toVideo(ms)); if (!playing) PlayerConn.toggle() } else playFrom(s, ms) }
    Box(Modifier.fillMaxWidth()) {
        LargeTitleScreen(tr("Selaraskan", "Time it"), state = state, actions = {}) {
            item(key = "how") { Text(if (at.isEmpty()) tr("Tekan Mula. Ketik butang besar tepat bila setiap baris mula dinyanyikan.", "Press Start. Tap the large button exactly when each line begins to be sung.") else "${at.size} / ${lines.size}", style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
            items(lines.size, key = { it }) { i -> val done = i < at.size; val next = i == at.size
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(lines[i], style = if (next) M.t.title3 else M.t.body, color = if (next) c.accent else if (done) c.text else c.text3, modifier = Modifier.weight(1f)); if (done) Text(formatTime(at[i]), style = M.t.footnote, color = c.text2)
                }
            }
            item(key = "room") { Spacer(Modifier.height(170.dp)) }
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).padding(bottom = com.mouara.music.ui.shell.LocalChromePadding.current + 6.dp).clip(RoundedRectangle(24.dp)).background(c.bgElevated).padding(12.dp)) {
            val finished = lines.isNotEmpty() && at.size >= lines.size
            fun save() { LyricsEdit.timed(lines, at.toList(), mine(), (s.durationSec ?: 0) * 1000L)?.let { keepOwn(s, it); Library.tweak(s.id) { t -> t.copy(words = 0) }; Nav.pop(); Overlay.toast(tr("Lirik diselaraskan", "Lyrics timed"), R.drawable.ic_check) } }
            // A finger is a little later than the ear.
            AccentButton(when { !begun -> tr("Mula dari awal lagu", "Start from the beginning"); finished -> tr("Simpan", "Save"); else -> tr("Sekarang", "Now") }, null, { when { !begun -> { begun = true; at.clear(); go(0) }; finished -> save(); else -> { at += (PlaybackClock.now() - 120).coerceAtLeast(at.lastOrNull()?.plus(50) ?: 0); Haptic.tap() } } }, Modifier.fillMaxWidth().height(64.dp))
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (begun) AccentButton(tr("Undur satu baris", "Back one line"), R.drawable.ic_rotate_ccw, { if (at.isNotEmpty()) { at.removeAt(at.lastIndex); go(((at.lastOrNull() ?: 0) - 1500).coerceAtLeast(0)) } }, Modifier.weight(1f), filled = false)
                if (at.size > 1 && !finished) AccentButton(tr("Simpan setakat ini", "Save so far"), R.drawable.ic_check, { save() }, Modifier.weight(1f), filled = false)
            }
        }
    }
}

// ---------------------------------------------------------------- lines that were kept, songs found by their words

@Composable
fun KeptLinesScreen() {
    val lib by Library.data.collectAsState(); val c = M.c
    LargeTitleScreen(tr("Baris disimpan", "Kept lines"), actions = {}) {
        if (lib.lines.isEmpty()) item { EmptyState(R.drawable.ic_message_square_quote, tr("Belum ada baris", "No lines yet"), tr("Tahan mana-mana baris lirik, kemudian pilih \"Simpan baris ini\".", "Hold any line of the lyrics, then choose \"Keep this line\".")) }
        items(lib.lines.size, key = { lib.lines[it].key }) { i -> val k = lib.lines[i]
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().pane(RoundedRectangle(20.dp)).pressable({ playFrom(k.song, (k.ms - 400).coerceAtLeast(0)) }, { keptMenu(k) }).padding(16.dp)) {
                Text("\u201C${k.text}\u201D", style = M.t.title3, color = c.text)
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Artwork(k.song.thumbnail, Modifier.size(34.dp), RoundedRectangle(6.dp), hdSize = 120); Spacer(Modifier.size(10.dp))
                    Text("${k.song.title} · ${k.song.artistText}", style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Icon(painterResource(R.drawable.ic_ellipsis), tr("Pilihan", "Options"), tint = c.text2, modifier = Modifier.size(34.dp).pressable({ keptMenu(k) }).padding(8.dp))
                }
            }
        }
    }
}

private fun keptMenu(k: KeptLine) = Overlay.sheet { dismiss ->
    SheetTitle("\u201C${k.text}\u201D", k.song.title)
    MenuItem(tr("Main dari baris ini", "Play from this line"), R.drawable.io_play) { dismiss(); playFrom(k.song, (k.ms - 400).coerceAtLeast(0)) }
    MenuItem(tr("Buat kad lirik", "Make a lyrics card"), R.drawable.ic_image) { dismiss(); lyricCardSheet(k.song, listOf(k.text), 0) }
    MenuItem(tr("Buang", "Remove"), R.drawable.ic_trash, danger = true) { dismiss(); Library.dropLine(k); Overlay.toast(tr("Baris dibuang", "Line removed"), R.drawable.ic_trash, tr("Batal", "Undo")) { Library.keepLine(k) } }
    Spacer(Modifier.height(6.dp))
}

@Composable
fun FindByLyricsScreen() {
    var q by rememberSaveable { mutableStateOf("") }; var hits by remember { mutableStateOf<List<Pair<Song, LyricLine>>>(emptyList()) }; var tick by remember { mutableIntStateOf(0) }; val c = M.c
    val lib by Library.data.collectAsState(); val busy = Fetching.left
    val pool = remember(lib.liked, lib.playlists, lib.downloads) { Rules.pool(lib).associateBy { it.id } }; var have by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(tick, busy == 0) { have = withContext(Dispatchers.IO) { LyricsRepo.known() } }
    LaunchedEffect(q, busy == 0) { delay(300); hits = withContext(Dispatchers.IO) { LyricsRepo.search(q).mapNotNull { (id, x) -> pool[id]?.let { it to x } } } }
    LargeTitleScreen(tr("Cari melalui lirik", "Find by lyrics"), actions = {}) {
        item(key = "q") { Field(q, tr("Tulis sebahagian lirik", "Write a part of the lyrics"), Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { q = it } }
        if (q.trim().length >= 3) {
            if (hits.isEmpty()) item(key = "none") { EmptyState(R.drawable.ic_search, tr("Tiada dalam telefon ini", "Not on this phone")) }
            items(hits.size, key = { hits[it].first.id }) { i -> val (s, x) = hits[i]; SongRow(s, { playFrom(s, if (x.start > 0) (x.start - 400).coerceAtLeast(0) else 0) }, subtitle = "\u201C${x.text}\u201D", onMore = { com.mouara.music.ui.components.Actions.songMenu(s) }) }
            item(key = "yt") { Row(Modifier.padding(16.dp)) { AccentButton(tr("Cari di YouTube Music", "Search YouTube Music"), R.drawable.ic_globe, { com.mouara.music.ui.screens.SearchState.submit(q.trim()); Nav.select(com.mouara.music.ui.nav.Tab.Search) }, Modifier.weight(1f), filled = false) } }
        } else item(key = "say") { Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            val miss = pool.values.filter { it.id !in have && (it.id in lib.likedAt || lib.downloads.any { d -> d.id == it.id }) }
            Text(tr("Mencari dalam lirik ${have.count { it in pool }} lagu yang ada di telefon ini.", "Searches the lyrics of ${have.count { it in pool }} songs that are on this phone."), style = M.t.subhead, color = c.text2)
            if (busy > 0) Text(tr("Mengambil lirik: $busy lagi", "Fetching lyrics: $busy to go"), style = M.t.subhead, color = c.accent, modifier = Modifier.padding(top = 10.dp).pressable({ Fetching.stop() }))
            else if (miss.isNotEmpty()) Row(Modifier.padding(top = 14.dp)) { AccentButton(tr("Ambil lirik ${miss.size.coerceAtMost(300)} lagu disukai", "Fetch the lyrics of ${miss.size.coerceAtMost(300)} liked songs"), R.drawable.ic_cloud_download, { Fetching.start(miss.take(300)) }, Modifier.weight(1f), filled = false) }
        } }
    }
}

/** Brings the words of many songs, two at a time. */
private object Fetching {
    var left by mutableIntStateOf(0); private set
    private var job: kotlinx.coroutines.Job? = null
    fun start(l: List<Song>) { job?.cancel(); left = l.size; job = App.scope.launch { val gate = Semaphore(2); try { kotlinx.coroutines.coroutineScope { l.forEach { s -> launch { gate.withPermit { runCatching { LyricsRepo.keep(s) }; left-- } } } } } finally { left = 0 } } }
    fun stop() { job?.cancel(); left = 0 }
}
