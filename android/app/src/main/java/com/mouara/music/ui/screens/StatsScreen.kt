package com.mouara.music.ui.screens

import com.mouara.music.ui.glass.pane
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Lang
import com.mouara.music.core.Prefs
import com.mouara.music.core.formatMinutes
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.PlayEvent
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.SoftChip
import com.mouara.music.ui.components.SongRow
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** The numbers behind "Mouara Replay". [span] in days; 0 = since the beginning, from the running totals. */
class Listening(d: LibraryData, span: Int, now: Long = System.currentTimeMillis(), range: LongRange? = null) {
    private val whole = span == 0 && range == null
    private val from = if (range != null) range.first else if (span == 0) 0L else startOfDay(now) - (span - 1) * DAY
    val ev: List<PlayEvent> = d.history.filter { it.at >= from && (range == null || it.at <= range.last) }
    val ms: Long = if (whole) d.stats.totalMs else ev.sumOf { it.ms }
    val days: Int = if (whole) d.stats.days.size else ev.map { startOfDay(it.at) }.distinct().size
    val songs: Int = if (whole) d.stats.songPlays.size else ev.map { it.song.id }.distinct().size
    val perDay: Long = if (days == 0) 0 else ms / days
    val artists: List<Pair<String, Long>> = (if (whole) d.stats.artistMs.entries.map { it.key to it.value } else ev.groupBy { it.song.artists.firstOrNull()?.name ?: it.song.artistText }.filterKeys { it.isNotBlank() }.map { (k, l) -> k to l.sumOf { it.ms } }).sortedByDescending { it.second }.take(10)
    val top: List<Pair<Song, Int>> = if (whole) { val by = (d.history.map { it.song } + d.liked).associateBy { it.id }; d.stats.songPlays.entries.sortedByDescending { it.value }.mapNotNull { e -> by[e.key]?.let { it to e.value } }.take(10) }
        else ev.filter { it.ms > 30_000 }.groupBy { it.song.id }.values.map { it.first().song to it.size }.sortedByDescending { it.second }.take(10)
    val albums: List<Pair<String, Long>> = ev.filter { !it.song.album?.title.isNullOrBlank() }.groupBy { it.song.album!!.title }.map { (k, l) -> k to l.sumOf { it.ms } }.sortedByDescending { it.second }.take(5)
    /** Minutes on each of the last seven days, today last. */
    val week: List<Pair<Long, Long>> = (6 downTo 0).map { startOfDay(now - it * DAY) }.map { day -> day to d.history.filter { startOfDay(it.at) == day }.sumOf { it.ms } / 60_000 }
    /** Minutes in each hour of the day. */
    val hours: List<Long> = LongArray(24).also { a -> val c = Calendar.getInstance(); ev.forEach { e -> c.timeInMillis = e.at; a[c.get(Calendar.HOUR_OF_DAY)] += e.ms } }.map { it / 60_000 }

    companion object {
        private const val DAY = 24 * 3600_000L
        fun startOfDay(t: Long): Long = Calendar.getInstance().run { timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); timeInMillis }
    }
}

/** Listening stats ("Mouara Replay"). */
@Composable
fun StatsScreen() {
    val c = M.c
    val lib by Library.data.collectAsState()
    var span by rememberSaveable { mutableStateOf(0) }
    var range by remember { mutableStateOf<LongRange?>(null) }; val ctx = androidx.compose.ui.platform.LocalContext.current; val day = remember(Lang.ms) { SimpleDateFormat("d MMM", if (Lang.ms) Locale("ms", "MY") else Locale.ENGLISH) }
    val s = remember(lib.history, lib.stats, span, range) { Listening(lib, span, range = range) }
    LargeTitleScreen("Mouara Replay", actions = {}) {
        item { ListeningCard(Prefs.ytName.value) }
        item(key = "span") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to tr("Semua", "All time"), 7 to tr("7 hari", "7 days"), 30 to tr("30 hari", "30 days"), 365 to tr("Setahun", "A year")).forEach { (d, t) -> SoftChip(t, span == d && range == null) { span = d; range = null; Haptic.tick() } }
                SoftChip(range?.let { day.format(Date(it.first)) + " – " + day.format(Date(it.last)) } ?: tr("Pilih tarikh…", "Choose dates…"), range != null) { askRange(ctx) { range = it } }
            }
        }
        item(key = "boxes") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { StatBox(formatMinutes(s.ms), tr("Masa mendengar", "Time listening"), Modifier.weight(1f)); StatBox(formatMinutes(s.perDay), tr("Purata sehari", "Average a day"), Modifier.weight(1f)) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { StatBox("${s.days}", tr("Hari aktif", "Active days"), Modifier.weight(1f)); StatBox("${s.songs}", tr("Lagu berbeza", "Different songs"), Modifier.weight(1f)) }
            }
        }
        if (lib.history.isEmpty()) item { EmptyState(R.drawable.ic_chart_column, tr("Belum ada sejarah", "No history yet"), tr("Dengar beberapa lagu dan graf akan muncul di sini.", "Play a few songs and the charts appear here.")) }
        else {
            item(key = "week") {
                val day = remember(Lang.ms) { SimpleDateFormat("EEE", if (Lang.ms) Locale("ms", "MY") else Locale.ENGLISH) }
                Chart(tr("7 hari lepas", "Last 7 days"), s.week.map { it.second }, s.week.map { day.format(Date(it.first)) }, List(7) { true })
            }
            item(key = "hours") { Chart(tr("Waktu kau mendengar", "When you listen"), s.hours, (0..23).map { "%02d".format(it) }, List(24) { it % 6 == 0 }) }
            item(key = "map") { WeekMap(s.ev) }
            item(key = "new") { NewSongsChart(lib) }
            item(key = "more") { Column { Spacer(Modifier.height(8.dp)); Group {
                LibRow(R.drawable.ic_equal, tr("Banding dua tempoh", "Compare two periods")) { com.mouara.music.ui.nav.Nav.push(com.mouara.music.ui.nav.Route.StatsCompare) }
                LibRow(R.drawable.ic_list_music, tr("Ikut playlist", "By playlist")) { com.mouara.music.ui.nav.Nav.push(com.mouara.music.ui.nav.Route.StatsPlaylists) }
                LibRow(R.drawable.ic_file_up, tr("Eksport ke CSV", "Export as CSV"), "${s.ev.size}", last = true) { Reading.share(s.ev) }
            } } }
        }
        if (s.artists.isNotEmpty()) {
            item { SectionHeader(tr("Artis teratas", "Top artists")) }
            items(s.artists.size, key = { "ta$span-$range-$it" }) { i -> ShareRow(i, s.artists[i].first, s.artists[i].second, s.artists[0].second) { com.mouara.music.ui.nav.Nav.push(com.mouara.music.ui.nav.Route.ArtistGraph(s.artists[i].first)) } }
        }
        if (s.albums.isNotEmpty()) {
            item { SectionHeader(tr("Album teratas", "Top albums")) }
            items(s.albums.size, key = { "al$span-$range-$it" }) { i -> ShareRow(i, s.albums[i].first, s.albums[i].second, s.albums[0].second) }
        }
        if (s.top.isNotEmpty()) {
            item { SectionHeader(tr("Lagu teratas", "Top songs")) }
            items(s.top.size, key = { "ts$span-$range-$it" }) { i -> val (song, n) = s.top[i]; SongRow(song, { PlayerConn.playRadio(song) }, subtitle = "${song.artistText} · $n " + tr("kali", "plays")) }
        }
    }
}

/** Name, time, and how that compares with the first one. */
@Composable
internal fun ShareRow(i: Int, name: String, ms: Long, most: Long, go: (() -> Unit)? = null) {
    val c = M.c; val grow = remember { Animatable(if (Fx.live(Fx.countUp)) 0f else 1f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(700, 40 * i, FastOutSlowInEasing)) }
    Row(Modifier.fillMaxWidth().then(if (go == null) Modifier else Modifier.pressable(go)).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${i + 1}", style = M.t.title3, color = c.accent, modifier = Modifier.width(34.dp))
        Column(Modifier.weight(1f)) {
            Row { Text(name, style = M.t.body, color = c.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis); Text(formatMinutes(ms), style = M.t.subhead, color = c.text2) }
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(5.dp).clip(Capsule()).background(c.chip)) { Box(Modifier.fillMaxWidth((ms.toFloat() / most.coerceAtLeast(1) * grow.value).coerceIn(0.01f, 1f)).height(5.dp).clip(Capsule()).background(c.accent)) }
        }
    }
}

/** Bars of one kind of thing in one colour. The highest carries its value; a tap shows any other. */
@Composable
internal fun Chart(title: String, values: List<Long>, names: List<String>, named: List<Boolean>, say: (Long) -> String = { formatMinutes(it * 60_000) }) {
    val c = M.c; val most = values.max().coerceAtLeast(1); val peak = values.indexOf(values.max())
    var chosen by remember(values) { mutableStateOf(-1) }
    val at = if (chosen >= 0) chosen else peak
    val grow = remember { Animatable(if (Fx.live(Fx.countUp)) 0f else 1f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(800, 80, FastOutSlowInEasing)) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().pane(RoundedRectangle(20.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = M.t.headline, color = c.text, modifier = Modifier.weight(1f))
            if (values[at] > 0) Text("${names[at]} · ${say(values[at])}", style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text2)
        }
        Spacer(Modifier.height(14.dp))
        Canvas(Modifier.fillMaxWidth().height(110.dp)
            .semantics { contentDescription = title + ": " + values.indices.filter { values[it] > 0 }.joinToString { names[it] + " " + say(values[it]) } }
            .pointerInput(values) { detectTapGestures { o -> val i = (o.x / size.width * values.size).toInt().coerceIn(0, values.size - 1); chosen = if (i == chosen) -1 else i; Haptic.tick() } }) {
            val step = size.width / values.size; val w = (step - 2.dp.toPx()).coerceAtMost(22.dp.toPx()).coerceAtMost(step * 0.72f); val r = CornerRadius(4.dp.toPx())
            drawLine(c.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            values.forEachIndexed { i, v ->
                if (v <= 0) return@forEachIndexed
                val h = (size.height * v / most * grow.value).coerceAtLeast(3.dp.toPx()); val x = i * step + (step - w) / 2
                drawPath(Path().apply { addRoundRect(RoundRect(Rect(x, size.height - h, x + w, size.height), r, r, CornerRadius.Zero, CornerRadius.Zero)) }, c.accent.copy(alpha = if (i == at) 1f else 0.45f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            names.forEachIndexed { i, n -> if (named.size > 12) { if (i % 6 == 0) Text(n, style = M.t.caption, color = c.text3, modifier = Modifier.weight(6f)) } else Text(n, style = M.t.caption, color = if (i == at) c.text else c.text3, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f)) }
        }
    }
}
