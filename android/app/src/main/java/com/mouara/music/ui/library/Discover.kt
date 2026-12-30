package com.mouara.music.ui.library

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Lang
import com.mouara.music.core.Opt
import com.mouara.music.core.Prefs
import com.mouara.music.core.formatTime
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.RadioMaker
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Loading
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.SliderBlock
import com.mouara.music.ui.components.SoftChip
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.screens.ErrorRetry
import com.mouara.music.ui.screens.Group
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.screens.LibRow
import com.mouara.music.ui.screens.Load
import com.mouara.music.ui.screens.PlayShuffleRow
import com.mouara.music.ui.screens.homeOrder
import com.mouara.music.ui.screens.homeParts
import com.mouara.music.ui.screens.rememberLoad
import com.mouara.music.ui.screens.shelf
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SToggle
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Starts a radio of one's own; a tap while one is being put together does nothing more. */
fun startMade(o: RadioMaker.Order) {
    if (making) return
    making = true
    Overlay.toast(tr("Menyusun ${o.name}…", "Putting together ${o.name}…"), R.drawable.ic_radio)
    App.scope.launch {
        val l = try { runCatching { withContext(Dispatchers.Default) { RadioMaker.build(o, Library.data.value) } }.getOrDefault(emptyList()) } finally { making = false }
        if (l.isEmpty()) { Overlay.toast(tr("Tiada lagu yang sepadan. Longgarkan pilihan.", "No songs fit. Loosen the choices.")); return@launch }
        // The player asks for more of the same near the end; a mix with a length simply ends.
        PlaybackService.nextMade = o
        PlayerConn.play(l, 0, from = o.name, radio = false)
    }
}
private var making by mutableStateOf(false)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RadioMakerScreen(first: List<Song>) {
    val lib by Library.data.collectAsState(); val c = M.c; val seeds = remember { mutableStateListOf<Song>().apply { addAll(first) } }
    var known by remember { mutableStateOf(40) }; var noLiked by remember { mutableStateOf(Opt.radioNoLiked.value) }; var minutes by remember { mutableStateOf(0) }; var decade by remember { mutableStateOf(0) }
    LargeTitleScreen(tr("Radio sendiri", "Your own radio"), actions = {}) {
        item(key = "m") { Column {
            Text(tr("Bermula daripada", "Starting from"), style = M.t.headline, color = c.text, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                seeds.forEach { s -> SoftChip("${s.title.take(24)}  ×", true) { seeds.remove(s) } }
                SoftChip("+ " + tr("Lagu atau artis", "Song or artist"), false) { seedSheet { s -> if (seeds.none { it.id == s.id } && seeds.size < 5) seeds += s } }
            }
            if (seeds.isEmpty()) Text(tr("Tanpa pilihan, ia bermula daripada lagu yang paling kau suka.", "With nothing chosen it begins with what you like most."), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            SliderBlock(tr("Biasa atau baharu", "Familiar or new"), when { known <= 5 -> tr("Semua baharu", "All new"); known >= 95 -> tr("Semua pernah didengar", "All heard before"); else -> tr("$known% pernah didengar", "$known% heard before") }, known.toFloat(), 0f..100f) { known = (it / 10).roundToInt() * 10 }
            Text(tr("Panjang", "Length"), style = M.t.body, color = c.text, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(0, 15, 30, 60).forEach { m -> SoftChip(if (m == 0) tr("Tanpa henti", "Endless") else "$m " + tr("minit", "minutes"), minutes == m) { minutes = m; Haptic.tick() } } }
            Text(tr("Dekad", "Decade"), style = M.t.body, color = c.text, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { (listOf(0) + (2020 downTo 1960 step 10)).forEach { d -> SoftChip(if (d == 0) tr("Semua", "Any") else tr("${d}an", "${d}s"), decade == d) { decade = d; Haptic.tick() } } }
            Spacer(Modifier.height(8.dp))
            SGroup { SToggle(R.drawable.ic_heart_off, tr("Tanpa lagu yang dah disukai", "Without songs I already like"), Opt.radioNoLiked, tr("Juga untuk radio biasa", "Also for ordinary radio"), divider = false) { noLiked = it } }
            Row(Modifier.padding(16.dp)) { AccentButton(tr("Main", "Play"), R.drawable.io_play, { startMade(RadioMaker.Order(seeds.toList(), known, noLiked, minutes, decade)) }, Modifier.weight(1f)) }
            SectionHeader(tr("Terus main", "Quick start"))
            Group {
                LibRow(R.drawable.ic_timer, tr("Campuran 15 minit", "15-minute mix")) { startMade(RadioMaker.Order(minutes = 15)) }
                LibRow(R.drawable.ic_timer, tr("Campuran 30 minit", "30-minute mix")) { startMade(RadioMaker.Order(minutes = 30)) }
                LibRow(R.drawable.ic_timer, tr("Campuran 60 minit", "60-minute mix")) { startMade(RadioMaker.Order(minutes = 60)) }
                LibRow(R.drawable.ic_sparkles, tr("Artis kegemaran, belum pernah dengar", "Your artists, never heard"), last = true) { Nav.push(Route.Unheard) }
            }
        } }
    }
}

/** Finds one song, or an artist's best one, to begin a radio with. */
private fun seedSheet(add: (Song) -> Unit) = Overlay.sheet { dismiss ->
    var q by remember { mutableStateOf("") }; var hits by remember { mutableStateOf<List<Song>>(emptyList()) }; val lib by Library.data.collectAsState(); val c = M.c
    LaunchedEffect(q) { if (q.isBlank()) { hits = (Library.recentSongs(12) + lib.liked.take(20)).filter { !it.isLocal }.distinctBy { it.id }; return@LaunchedEffect }; delay(350); runCatching { YouTube.search(q, SearchFilter.Songs).items.filterIsInstance<Song>().take(15) }.onSuccess { hits = it } }
    SheetTitle(tr("Lagu atau artis", "Song or artist"), tr("Untuk artis, pilih mana-mana lagunya", "For an artist, choose any of their songs"))
    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(44.dp).then(Modifier), verticalAlignment = Alignment.CenterVertically) { com.mouara.music.ui.player.Field(q, tr("Cari", "Search")) { q = it } }
    hits.forEach { s -> SongRow(s, { add(s); Haptic.tap(); dismiss() }) }
    Spacer(Modifier.height(10.dp))
}

@Composable
fun UnheardScreen() {
    val lib by Library.data.collectAsState(); val load = rememberLoad("unheard") { withContext(Dispatchers.Default) { RadioMaker.unheard(Library.data.value) } }; val name = tr("Belum pernah dengar", "Never heard")
    LargeTitleScreen(name, actions = {}, onRefresh = { load.refresh() }) {
        when (val v = load.value) {
            is Load.Loading -> item { Loading() }
            is Load.Err -> item { ErrorRetry { load.reload() } }
            is Load.Ok -> {
                val all = v.value.flatMap { it.second }.filter { it.id !in lib.stats.songPlays }
                if (all.isEmpty()) item { EmptyState(R.drawable.ic_sparkles, tr("Tiada apa buat masa ini", "Nothing for now"), tr("Dengar atau ikut beberapa artis dahulu.", "Play or follow a few artists first.")) }
                else item(key = "play") { PlayShuffleRow({ PlayerConn.play(all, 0, from = name) }, { PlayerConn.play(all, 0, shuffle = true, from = name) }) }
                v.value.forEach { (who, l) -> item(key = "h-$who") { SectionHeader(who) }; items(l.size, key = { "$who-${l[it].id}" }) { i -> SongRow(l[i], { PlayerConn.play(l, i, from = who) }, onMore = { Actions.songMenu(l[i]) }) } }
            }
        }
    }
}

/** Countries YouTube Music has charts for. */
private val chartCountries = "AE AR AT AU BE BO BR CA CH CL CO CR CZ DE DK DO EC EE EG ES FI FR GB GT HK HN HU ID IE IL IN IS IT JP KE KR LU MX MY NG NI NL NO NZ PA PE PH PL PT PY RO RS RU SA SE SG SV TH TR TW TZ UA UG US UY VN ZA ZW".split(' ')
private fun country(code: String) = if (code == "ZZ") tr("Seluruh dunia", "Worldwide") else Locale("", code).getDisplayCountry(if (Lang.ms) Locale("ms", "MY") else Locale.ENGLISH)

@Composable
fun ChartsScreen() {
    val set = Opt.chartCountry.now(); val code = set.ifBlank { Prefs.region.value.takeIf { it in chartCountries } ?: "ZZ" }; val load = rememberLoad("charts:$code") { YouTube.chartsOf(code) }
    LargeTitleScreen(tr("Carta", "Charts"), actions = {}, onRefresh = { load.refresh() }) {
        item(key = "c") { Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf("ZZ", "MY", "ID", "SG", "KR", "JP", "US", "GB", "IN").let { if (code in it) it else listOf(code) + it }).forEach { k -> SoftChip(country(k), k == code) { Opt.chartCountry.value = k; Haptic.tick() } }
            SoftChip(tr("Negara lain…", "Other countries…"), false) { Overlay.choose(tr("Carta negara", "Charts of"), (listOf("ZZ") + chartCountries.sortedBy { country(it) }).map { it to country(it) }, code) { Opt.chartCountry.value = it } }
        } }
        when (val v = load.value) {
            is Load.Loading -> item { com.mouara.music.ui.alive.SkeletonShelves(quickPicks = false) }
            is Load.Err -> item { ErrorRetry { load.reload() } }
            is Load.Ok -> if (v.value.shelves.isEmpty()) item { EmptyState(R.drawable.ic_trending_up, tr("Tiada carta untuk negara ini", "No charts for this country")) } else v.value.shelves.forEachIndexed { i, s -> shelf(s, "ch$code$i") }
        }
    }
}

// ---------------------------------------------------------------- everything about one song

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongPageScreen(s: Song) {
    val lib by Library.data.collectAsState(); val c = M.c; val note = lib.notes[s.id]; val n = lib.stats.songPlays[s.id] ?: 0; val day = remember(Lang.ms) { SimpleDateFormat("d MMM yyyy", if (Lang.ms) Locale("ms", "MY") else Locale.ENGLISH) }
    val plays = remember(lib.history, s.id) { lib.history.filter { it.song.id == s.id } }; val first = remember(lib.history, s.id) { Library.firsts(lib)[s.id] }
    val more = rememberLoad("versions:${s.id}") { RadioMaker.versions(s) }; val who = rememberLoad("credits:${s.id}") { YouTube.credits(s.id) }
    LargeTitleScreen(s.title, actions = { com.mouara.music.ui.glass.GlassIconButton(R.drawable.ic_ellipsis, { Actions.songMenu(s) }, size = 40.dp, iconSize = 20.dp, contentDescription = tr("Pilihan", "Options")) }) {
        item(key = "head") { Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(s.thumbnail, Modifier.size(116.dp).shadow(14.dp, RoundedRectangle(14.dp)), RoundedRectangle(14.dp), hdSize = 500); Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(s.artistText, style = M.t.title3, color = c.accent, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.pressable({ Actions.goArtist(s) }))
                Text(listOfNotNull(s.album?.title, s.year, s.durationSec?.let { formatTime(it * 1000L) }).joinToString(" · "), style = M.t.subhead, color = c.text2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Stars(note?.stars ?: 0, 24.dp, Modifier.padding(top = 10.dp)) { v -> Library.note(s) { it.copy(stars = v) } }
            }
        } }
        item(key = "go") { PlayShuffleRowOf(s) }
        item(key = "mine") { Column {
            if (!note?.tags.isNullOrEmpty()) FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { note!!.tags.forEach { t -> SoftChip("#$t", false) { Nav.push(Route.Tag(t)) } } }
            Group {
                LibRow(R.drawable.ic_pencil, note?.text?.ifBlank { null }?.lineSequence()?.first()?.take(40) ?: tr("Tag dan nota", "Tags and note"), last = true) { songNoteSheet(s) }
            }
            SectionHeader(tr("Kau dan lagu ini", "You and this song"))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.mouara.music.ui.screens.StatBox("$n", tr("Didengar", "Plays"), Modifier.weight(1f)); com.mouara.music.ui.screens.StatBox(first?.let { day.format(Date(it)) } ?: "–", tr("Kali pertama", "First time"), Modifier.weight(1.3f)); com.mouara.music.ui.screens.StatBox(plays.firstOrNull()?.let { day.format(Date(it.at)) } ?: "–", tr("Terakhir", "Last time"), Modifier.weight(1.3f))
            }
        } }
        val lines = lib.lines.filter { it.song.id == s.id }
        if (lines.isNotEmpty()) { item(key = "lh") { SectionHeader(tr("Baris disimpan", "Kept lines")) }; items(lines.size, key = { lines[it].key }) { i -> Text("\u201C${lines[i].text}\u201D", style = M.t.body, color = c.text, modifier = Modifier.pressable({ com.mouara.music.ui.player.playFrom(s, (lines[i].ms - 400).coerceAtLeast(0)) }).padding(horizontal = 16.dp, vertical = 6.dp)) } }
        val inside = lib.playlists.filter { p -> p.songs.any { it.id == s.id } }
        if (inside.isNotEmpty()) item(key = "in") { Column { SectionHeader(tr("Dalam playlist", "In playlists")); Group { inside.forEachIndexed { i, p -> LibRow(R.drawable.ic_list_music, p.name, last = i == inside.lastIndex) { Nav.push(Route.LocalPlaylistPage(p.id)) } } } } }
        when (val v = who.value) { is Load.Ok -> if (v.value.isNotEmpty()) item(key = "credits") { Column { SectionHeader(tr("Kredit", "Credits")); v.value.forEach { (role, names) -> Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) { Text(role, style = M.t.subhead, color = c.text2, modifier = Modifier.width(140.dp)); Text(names.joinToString(", "), style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = c.text, modifier = Modifier.weight(1f)) } } } } else item(key = "credits") { Column { SectionHeader(tr("Kredit", "Credits")); Text(tr("Label belum memberi kredit untuk lagu ini.", "The label has given no credits for this song."), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 16.dp)) } }; else -> Unit }
        when (val v = more.value) {
            is Load.Loading -> item(key = "vl") { Column { SectionHeader(tr("Versi lain", "Other versions")); Loading() } }
            is Load.Ok -> if (v.value.isEmpty()) item(key = "v0") { Column { SectionHeader(tr("Versi lain", "Other versions")); Text(tr("Tiada versi lain dijumpai.", "No other versions were found."), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 16.dp)) } }
                else v.value.forEach { (k, l) -> item(key = "v-$k") { SectionHeader(RadioMaker.label(k)) }; items(l.size, key = { "$k-${l[it].id}" }) { i -> SongRow(l[i], { PlayerConn.play(l, i, from = s.title) }, onMore = { Actions.songMenu(l[i]) }) } }
            else -> Unit
        }
    }
}

@Composable
private fun PlayShuffleRowOf(s: Song) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    AccentButton(tr("Main", "Play"), R.drawable.io_play, { PlayerConn.playRadio(s) }, Modifier.weight(1f)); AccentButton(tr("Radio sendiri", "Own radio"), R.drawable.ic_radio, { Nav.push(Route.RadioMaker(listOf(s))) }, Modifier.weight(1f), filled = false)
}

// ---------------------------------------------------------------- the order of Home

@Composable
fun HomeOrderScreen() {
    val order = homeOrder(Opt.homeOrder.now()); val hidden = Fx.homeHidden.now().split(',').filter { it.isNotBlank() }.toSet(); val pins = Opt.homePins.now(); val names = homeParts.toMap(); val c = M.c
    LargeTitleScreen(tr("Bahagian Utama", "Parts of Home"), actions = {}) {
        item(key = "say") { Text(tr("Anak panah mengubah susunan. Tanda semak menunjuk atau menyorok.", "The arrows change the order. The tick shows or hides."), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
        item(key = "list") { SGroup { order.forEachIndexed { i, k ->
            val fixed = k == "shelves"; val on = if (k == "pins") pins else k !in hidden
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(names[k] ?: k, style = M.t.headline.copy(fontWeight = FontWeight.Medium), color = if (on || fixed) c.text else c.text3, modifier = Modifier.weight(1f))
                fun move(by: Int) { val j = i + by; if (j in order.indices) { Haptic.tick(); Opt.homeOrder.value = order.toMutableList().apply { add(j, removeAt(i)) }.joinToString(",") } }
                listOf(R.drawable.ic_arrow_up to -1, R.drawable.ic_arrow_down to 1).forEach { (icon, by) -> Box(Modifier.size(42.dp).pressable({ move(by) }), contentAlignment = Alignment.Center) { Icon(painterResource(icon), if (by < 0) tr("Naik", "Up") else tr("Turun", "Down"), tint = if (i + by in order.indices) c.text2 else c.text3.copy(alpha = 0.3f), modifier = Modifier.size(20.dp)) } }
                Box(Modifier.size(42.dp).then(if (fixed) Modifier else Modifier.pressable({ Haptic.tick(); if (k == "pins") Opt.homePins.value = !pins else Fx.homeHidden.value = (if (on) hidden + k else hidden - k).joinToString(",") })), contentAlignment = Alignment.Center) { if (!fixed) Icon(painterResource(if (on) R.drawable.ic_check else R.drawable.ic_eye_off), if (on) tr("Ditunjuk", "Shown") else tr("Disorok", "Hidden"), tint = if (on) c.accent else c.text3, modifier = Modifier.size(20.dp)) }
            }
        } } }
        item(key = "reset") { Row(Modifier.padding(16.dp)) { AccentButton(tr("Susunan asal", "Original order"), R.drawable.ic_rotate_ccw, { Opt.homeOrder.reset(); Opt.homePins.reset(); Fx.homeHidden.reset() }, Modifier.weight(1f), filled = false) } }
    }
}
