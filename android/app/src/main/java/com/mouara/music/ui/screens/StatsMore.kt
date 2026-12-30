package com.mouara.music.ui.screens

import com.mouara.music.ui.glass.pane
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Lang
import com.mouara.music.core.formatMinutes
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.data.PlayEvent
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.SoftChip
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** What can be read out of the history besides the plain numbers of [Listening]. */
object Reading {
    private const val DAY = 24 * 3600_000L
    private fun who(e: PlayEvent) = e.song.artists.firstOrNull()?.name ?: e.song.artistText

    /** Minutes by weekday (Monday first) and hour. */
    fun week(l: List<PlayEvent>): Array<LongArray> { val a = Array(7) { LongArray(24) }; val c = Calendar.getInstance(); l.forEach { e -> c.timeInMillis = e.at; a[(c.get(Calendar.DAY_OF_WEEK) + 5) % 7][c.get(Calendar.HOUR_OF_DAY)] += e.ms }; a.forEach { r -> for (i in r.indices) r[i] = r[i] / 60_000 }; return a }

    /** The first moments of the last [n] months, oldest first, and of the one that comes next. */
    fun months(n: Int, now: Long): List<Long> { val c = Calendar.getInstance().apply { timeInMillis = Listening.startOfDay(now); set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, 1 - n) }; return List(n + 1) { c.timeInMillis.also { c.add(Calendar.MONTH, 1) } } }
    fun <T> byMonth(l: Iterable<T>, months: List<Long>, at: (T) -> Long, worth: (T) -> Long): List<Long> { val out = LongArray(months.size - 1); l.forEach { x -> val t = at(x); val i = months.indexOfLast { it <= t }; if (i in out.indices) out[i] += worth(x) }; return out.toList() }

    fun newSongs(d: LibraryData, now: Long = System.currentTimeMillis()): Pair<List<Long>, List<Long>> { val m = months(12, now); return m.dropLast(1) to byMonth(Library.firsts(d).values, m, { it }, { 1 }) }
    fun artist(d: LibraryData, name: String, now: Long = System.currentTimeMillis()): Pair<List<Long>, List<Long>> { val m = months(12, now); return m.dropLast(1) to byMonth(d.history.filter { e -> e.song.artists.any { it.name.equals(name, true) } }, m, { it.at }, { it.ms }).map { it / 60_000 } }

    /** How long the songs of each playlist were heard, wherever they were played from. */
    fun playlists(d: LibraryData, l: List<PlayEvent>): List<Triple<LocalPlaylist, Long, Int>> { val ms = HashMap<String, Long>(); val n = HashMap<String, Int>(); l.forEach { e -> ms[e.song.id] = (ms[e.song.id] ?: 0) + e.ms; if (e.ms > 30_000) n[e.song.id] = (n[e.song.id] ?: 0) + 1 }
        return d.playlists.map { p -> Triple(p, p.songs.sumOf { ms[it.id] ?: 0L }, p.songs.sumOf { n[it.id] ?: 0 }) }.filter { it.second > 0 }.sortedByDescending { it.second } }

    class Side(val ms: Long, val plays: Int, val songs: Int, val artists: Int, val top: String?, val new: Int)
    fun side(d: LibraryData, from: Long, to: Long): Side { val l = d.history.filter { it.at in from until to }; return Side(l.sumOf { it.ms }, l.count { it.ms > 30_000 }, l.map { it.song.id }.distinct().size, l.map(::who).distinct().size, l.groupBy(::who).maxByOrNull { (_, x) -> x.sumOf { it.ms } }?.key, Library.firsts(d).values.count { it in from until to }) }
    fun compare(d: LibraryData, days: Int, now: Long = System.currentTimeMillis()): Pair<Side, Side> = side(d, now - days * DAY, now + 1) to side(d, now - 2 * days * DAY, now - days * DAY)

    fun csv(l: List<PlayEvent>): String {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US); val time = SimpleDateFormat("HH:mm:ss", Locale.US)
        // A title that begins like a formula must not become one in a spreadsheet.
        fun q(s: String) = "\"" + (if (s.firstOrNull() in listOf('=', '+', '-', '@')) "'$s" else s).replace("\"", "\"\"") + "\""
        return buildString { append("\uFEFFDate,Time,Title,Artist,Album,Seconds,Video ID\r\n"); l.asReversed().forEach { e -> val t = Date(e.at); append(day.format(t)).append(',').append(time.format(t)).append(',').append(q(e.song.title)).append(',').append(q(e.song.artistText)).append(',').append(q(e.song.album?.title.orEmpty())).append(',').append(e.ms / 1000).append(',').append(q(if (e.song.isLocal) "" else e.song.id)).append("\r\n") } }
    }
    fun share(l: List<PlayEvent>) { App.scope.launch {
        val f = withContext(Dispatchers.IO) { File(App.ctx.cacheDir, "share").apply { mkdirs() }.resolve("mouara-statistik.csv").also { it.writeText(csv(l)) } }
        App.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(App.ctx, "${App.ctx.packageName}.files", f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), tr("Eksport statistik", "Export statistics")))
    } }
}

/** Two calendars one after another: from this day to that one. */
internal fun askRange(ctx: Context, done: (LongRange) -> Unit) {
    fun pick(title: String, min: Long?, then: (Long) -> Unit) { val c = Calendar.getInstance(); DatePickerDialog(ctx, { _, y, m, d -> then(Calendar.getInstance().apply { clear(); set(y, m, d) }.timeInMillis) }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).apply { setTitle(title); datePicker.maxDate = System.currentTimeMillis(); if (min != null) datePicker.minDate = min }.show() }
    pick(tr("Dari", "From"), null) { a -> pick(tr("Hingga", "Until"), a) { b -> done(a..(b + 24 * 3600_000L - 1)) } }
}

/** Seven days by twenty-four hours: the stronger the colour, the more was heard. */
@Composable
internal fun WeekMap(l: List<PlayEvent>) {
    val c = M.c; val a = remember(l) { Reading.week(l) }; val most = a.maxOf { it.max() }.coerceAtLeast(1); var at by remember(l) { mutableStateOf<Pair<Int, Int>?>(null) }
    val names = if (Lang.ms) listOf("Isn", "Sel", "Rab", "Kha", "Jum", "Sab", "Ahd") else listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().pane(RoundedRectangle(20.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text(tr("Peta waktu", "When, by day and hour"), style = M.t.headline, color = c.text, modifier = Modifier.weight(1f)); at?.let { (d, h) -> Text("${names[d]} %02d:00 · ${formatMinutes(a[d][h] * 60_000)}".format(h), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text2) } }
        Row(Modifier.padding(top = 12.dp)) {
            Column(Modifier.width(34.dp).height(140.dp), verticalArrangement = Arrangement.SpaceAround) { names.forEach { Text(it, style = M.t.caption2, color = c.text3) } }
            Canvas(Modifier.weight(1f).height(140.dp).pointerInput(l) { detectTapGestures { o -> at = (o.y / size.height * 7).toInt().coerceIn(0, 6) to (o.x / size.width * 24).toInt().coerceIn(0, 23); Haptic.tick() } }) {
                val w = size.width / 24; val h = size.height / 7; val g = 1.5.dp.toPx()
                for (d in 0..6) for (x in 0..23) { val v = a[d][x]; drawRoundRect(if (v == 0L) c.chip else c.accent.copy(alpha = 0.22f + 0.78f * v / most), Offset(x * w + g / 2, d * h + g / 2), Size(w - g, h - g), CornerRadius(3.dp.toPx())) }
            }
        }
        Row(Modifier.padding(start = 34.dp, top = 6.dp).fillMaxWidth()) { listOf("00", "06", "12", "18").forEach { Text(it, style = M.t.caption, color = c.text3, modifier = Modifier.weight(1f)) } }
    }
}

private fun monthName(t: Long) = SimpleDateFormat("MMM", if (Lang.ms) Locale("ms", "MY") else Locale.ENGLISH).format(Date(t)).take(3)

@Composable
internal fun NewSongsChart(d: LibraryData) { val (m, n) = remember(d.first, d.history) { Reading.newSongs(d) }; if (n.sum() > 0) Chart(tr("Lagu baharu setiap bulan", "New songs each month"), n, m.map(::monthName), List(12) { true }) { v -> "$v " + tr("lagu", "songs") } }

@Composable
fun ArtistGraphScreen(name: String) {
    val lib by Library.data.collectAsState(); val (m, n) = remember(lib.history, name) { Reading.artist(lib, name) }; val total = lib.stats.artistMs[name] ?: 0
    LargeTitleScreen(name, actions = {}) {
        item { Column {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { StatBox(formatMinutes(total), tr("Sepanjang masa", "All time"), Modifier.weight(1f)); StatBox(formatMinutes(n.last() * 60_000), tr("Bulan ini", "This month"), Modifier.weight(1f)) }
            if (n.sum() == 0L) EmptyState(R.drawable.ic_chart_column, tr("Tiada dalam sejarah terkini", "Not in the recent history")) else Chart(tr("12 bulan lepas", "Last 12 months"), n, m.map(::monthName), List(12) { true })
            Text(tr("Graf dibuat daripada 3,000 main terakhir.", "The graph is made from the last 3,000 plays."), style = M.t.footnote, color = M.c.text3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp))
        } }
    }
}

@Composable
fun StatsCompareScreen() {
    val lib by Library.data.collectAsState(); var days by remember { mutableIntStateOf(7) }; val (now, before) = remember(lib.history, days) { Reading.compare(lib, days) }; val c = M.c
    LargeTitleScreen(tr("Banding tempoh", "Compare periods"), actions = {}) {
        item(key = "d") { Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(7, 14, 30, 90).forEach { d -> SoftChip("$d " + tr("hari", "days"), days == d) { days = d; Haptic.tick() } } } }
        item(key = "t") { Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().pane(RoundedRectangle(20.dp)).padding(16.dp)) {
            @Composable fun line(k: String, a: String, b: String, up: Int, head: Boolean = false) = Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(k, style = M.t.subhead, color = c.text2, modifier = Modifier.weight(1.1f)); Text(b, style = M.t.subhead, color = c.text2, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(a + if (head) "" else when { up > 0 -> "  ↑"; up < 0 -> "  ↓"; else -> "" }, style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold), color = if (up > 0 && !head) c.accent else c.text, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.1f))
            }
            line("", tr("$days hari ini", "Last $days"), tr("sebelumnya", "before"), 0, true)
            line(tr("Masa", "Time"), formatMinutes(now.ms), formatMinutes(before.ms), now.ms.compareTo(before.ms)); line(tr("Main", "Plays"), "${now.plays}", "${before.plays}", now.plays.compareTo(before.plays)); line(tr("Lagu berbeza", "Songs"), "${now.songs}", "${before.songs}", now.songs.compareTo(before.songs))
            line(tr("Artis", "Artists"), "${now.artists}", "${before.artists}", now.artists.compareTo(before.artists)); line(tr("Lagu baharu", "New songs"), "${now.new}", "${before.new}", now.new.compareTo(before.new)); line(tr("Artis utama", "Top artist"), now.top ?: "–", before.top ?: "–", 0)
        } }
    }
}

@Composable
fun StatsPlaylistsScreen() {
    val lib by Library.data.collectAsState(); var days by remember { mutableIntStateOf(30) }; val l = remember(lib.history, lib.playlists, days) { val from = System.currentTimeMillis() - days * 24 * 3600_000L; Reading.playlists(lib, lib.history.filter { it.at >= from }) }
    LargeTitleScreen(tr("Ikut playlist", "By playlist"), actions = {}) {
        item(key = "d") { Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(7, 30, 90, 365).forEach { d -> SoftChip("$d " + tr("hari", "days"), days == d) { days = d; Haptic.tick() } } } }
        if (l.isEmpty()) item { EmptyState(R.drawable.ic_list_music, tr("Lagu playlist belum didengar", "No playlist songs were heard"), tr("Kiraan ini ikut lagu, bukan dari mana ia dimainkan.", "It counts the songs, wherever they were played from.")) }
        items(l.size, key = { l[it].first.id }) { i -> val (p, ms, n) = l[i]; ShareRow(i, p.name + "  ·  $n×", ms, l[0].second) { Nav.push(Route.LocalPlaylistPage(p.id)) } }
    }
}
