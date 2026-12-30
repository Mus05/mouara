package com.mouara.music.share

import com.mouara.music.core.tr
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** Song lists that come as a file or as text: M3U, CSV (Exportify, TuneMyMusic, Google Takeout and the like) or one song a line. */
object ListImport {
    /** What is known of one song before it is found. [either]: which of the two is the title is only a guess. */
    data class Row(val id: String? = null, val title: String = "", val artist: String = "", val sec: Int = 0, val either: Boolean = false) { val shown: String get() = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" — ").ifBlank { id.orEmpty() } }
    class Result(val songs: List<Song>, val missing: List<Row>)

    /** How far it is: found so far and all. */
    val progress = MutableStateFlow<Pair<Int, Int>?>(null)
    const val MOST = 1000

    private val link = Regex("(?:v=|youtu\\.be/|/shorts/|/embed/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])")
    private val bareId = Regex("[A-Za-z0-9_-]{11}")

    fun parse(text: String): List<Row> {
        val t = text.removePrefix("\uFEFF").trim(); if (t.isEmpty()) return emptyList()
        val lines = t.lines()
        val rows = when {
            t.startsWith("#EXTM3U", true) || lines.any { it.startsWith("#EXTINF", true) } -> m3u(lines)
            else -> csv(t) ?: lines.mapNotNull(::line)
        }
        return rows.distinctBy { it.id ?: (it.title.lowercase() + "|" + it.artist.lowercase()) }.take(MOST)
    }

    private fun m3u(lines: List<String>): List<Row> {
        val out = ArrayList<Row>(); var said: Row? = null
        for (raw in lines) {
            val l = raw.trim()
            when {
                l.startsWith("#EXTINF", true) -> {
                    val sec = l.substringAfter(':', "").substringBefore(',').trim().substringBefore(' ').toDoubleOrNull()?.toInt() ?: 0
                    said = halves(l.substringAfter(',', "")).copy(sec = sec.coerceAtLeast(0))
                }
                l.isEmpty() || l.startsWith("#") -> Unit
                else -> {
                    val id = link.find(l)?.groupValues?.get(1)
                    // Without a line about it, the name of the file is all there is.
                    val row = said ?: if (id == null) halves(l.replace('\\', '/').substringAfterLast('/').substringBeforeLast('.').replace('_', ' ').replace(number, "")) else Row()
                    if (id != null || row.title.isNotBlank()) out += row.copy(id = id)
                    said = null
                }
            }
        }
        return out
    }

    /** "Artist - Title", the way players write it. */
    private fun halves(s: String): Row { val p = s.trim().split(dash, 2); return if (p.size == 2) Row(title = p[1].trim(), artist = p[0].trim(), either = true) else Row(title = s.trim()) }

    private val dash = Regex("\\s+[-–—]\\s+"); private val number = Regex("^\\s*(?:\\d{1,3}\\s*[.)\\]:-]|\\d{2}\\s+-|[-•*▪●])\\s*"); private val time = Regex("[\\[(]?\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b[\\])]?")

    private fun line(raw: String): Row? {
        val l = raw.trim(); if (l.isEmpty() || l.startsWith("#")) return null
        link.find(l)?.let { return Row(id = it.groupValues[1]) }
        if ("://" in l) return null
        val clean = l.replace(number, "").replace(time, " ").replace(Regex("\\s+"), " ").trim().trim('-', '–', '—', '|').trim()
        if (clean.length < 2 || clean.none { it.isLetterOrDigit() }) return null
        // Mouara itself writes "Title — Artist".
        val own = clean.split(" — ", limit = 2)
        if (own.size == 2) return Row(title = own[0].trim(), artist = own[1].trim(), either = true)
        clean.split('\t').filter { it.isNotBlank() }.let { if (it.size >= 2) return Row(title = it[0].trim(), artist = it[1].trim(), either = true) }
        return halves(clean)
    }

    // ---------------------------------------------------------------- CSV
    private val titles = setOf("track name", "title", "song", "song title", "track title", "track", "name", "tajuk", "lagu", "nama lagu", "song name")
    private val artists = setOf("artist name(s)", "artist name", "artist", "artists", "artis", "artist(s)", "track artist", "artist names")
    private val ids = setOf("video id", "videoid", "youtube id", "id", "song url", "url", "link", "pautan", "youtube url")
    private val lengths = setOf("track duration (ms)", "duration (ms)", "duration_ms", "duration", "length", "tempoh")

    /** Null: this is not a table. */
    private fun csv(t: String): List<Row>? {
        val head = t.lineSequence().firstOrNull { it.isNotBlank() } ?: return null
        val sep = listOf(',', ';', '\t').maxByOrNull { s -> head.count { it == s } }!!; val single = head.count { it == sep } == 0
        val table = table(t, sep); val names = table.firstOrNull()?.map { it.trim().lowercase() } ?: return null
        val ti = names.indexOfFirst { it in titles }; val ar = names.indexOfFirst { it in artists }; val le = names.indexOfFirst { it in lengths }
        val vi = names.indexOfFirst { it in ids && (it != "id" || ti < 0) }
        if (ti < 0 && vi < 0) return null
        if (single && ti >= 0 && names[0] !in setOf("title", "track name", "tajuk")) return null
        return table.drop(1).mapNotNull { r ->
            fun at(i: Int) = r.getOrNull(i)?.trim().orEmpty()
            val v = if (vi < 0) "" else at(vi); val id = link.find(v)?.groupValues?.get(1) ?: v.takeIf { bareId.matches(it) }
            val len = if (le < 0) "" else at(le); val sec = if (':' in len) len.split(':').fold(0) { a, x -> a * 60 + (x.toIntOrNull() ?: 0) } else len.toDoubleOrNull()?.let { if (it > 7200) it / 1000 else it }?.toInt() ?: 0
            val row = Row(id, if (ti < 0) "" else at(ti), if (ar < 0) "" else at(ar).replace(";", ", "), sec)
            row.takeIf { it.id != null || it.title.isNotBlank() }
        }
    }

    /** Fields may be in quotes, with separators, line breaks and doubled quotes inside. */
    internal fun table(t: String, sep: Char): List<List<String>> {
        val rows = ArrayList<List<String>>(); var row = ArrayList<String>(); val f = StringBuilder(); var quoted = false; var i = 0
        fun endRow() { row += f.toString(); f.clear(); if (row.any { it.isNotBlank() }) rows += row; row = ArrayList() }
        while (i < t.length) {
            val c = t[i]
            if (quoted) { if (c == '"') { if (t.getOrNull(i + 1) == '"') { f.append('"'); i++ } else quoted = false } else f.append(c) }
            else when (c) { '"' -> quoted = true; sep -> { row += f.toString(); f.clear() }; '\r' -> Unit; '\n' -> endRow(); else -> f.append(c) }
            i++
        }
        endRow()
        return rows
    }

    // ---------------------------------------------------------------- finding the songs

    suspend fun resolve(rows: List<Row>): Result = coroutineScope {
        val done = AtomicInteger(); progress.value = 0 to rows.size
        try {
            val known = rows.mapNotNull { it.id }.let { l -> if (l.isEmpty()) emptyMap() else runCatching { YouTube.songs(l) }.getOrDefault(emptyList()).associateBy { it.id } }
            val gate = Semaphore(4)
            val found = rows.map { r ->
                async {
                    val s = r.id?.let { known[it] } ?: if (r.title.isBlank()) null else gate.withPermit { find(r) }
                    progress.value = done.incrementAndGet() to rows.size
                    s
                }
            }.awaitAll()
            Result(found.filterNotNull().distinctBy { it.id }, rows.filterIndexed { i, _ -> found[i] == null })
        } finally { progress.value = null }
    }

    private suspend fun find(r: Row): Song? = runCatching { YouTube.search("${r.title} ${r.artist}".trim(), SearchFilter.Songs).items.filterIsInstance<Song>() }.getOrNull()?.let { best(r, it) }

    private fun words(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().split(' ').filter { it.isNotEmpty() }.toSet()
    private fun like(a: Set<String>, b: Set<String>) = if (a.isEmpty() || b.isEmpty()) 0f else a.count { it in b }.toFloat() / minOf(a.size, b.size)

    /** The first few answers, weighed. Null rather than a song that only shares a word. */
    internal fun best(r: Row, hits: List<Song>): Song? {
        val t = words(r.title); val a = words(r.artist)
        fun score(s: Song): Float {
            val st = words(s.title); val sa = words(s.artistText)
            val straight = like(t, st) + if (a.isEmpty()) 0.6f else like(a, sa)
            val turned = if (r.either && a.isNotEmpty()) like(a, st) + like(t, sa) else 0f
            val near = if (r.sec > 0 && s.durationSec != null) (0.4f - abs(s.durationSec - r.sec) / 60f).coerceAtLeast(-0.4f) else 0f
            return maxOf(straight, turned) + near
        }
        return hits.take(6).mapIndexed { i, s -> s to score(s) - i * 0.02f }.maxByOrNull { it.second }?.takeIf { it.second >= 0.9f }?.first
    }

    fun toM3u(name: String, songs: List<Song>): String = buildString {
        append("#EXTM3U\n#PLAYLIST:").append(name.replace('\n', ' ')).append('\n')
        songs.filter { !it.isLocal }.forEach { s -> append("#EXTINF:").append(s.durationSec ?: -1).append(',').append(s.artistText.replace('\n', ' ')).append(" - ").append(s.title.replace('\n', ' ')).append("\nhttps://music.youtube.com/watch?v=").append(s.id).append('\n') }
    }

    fun told(r: Result): String = if (r.missing.isEmpty()) tr("${r.songs.size} lagu dijumpai", "${r.songs.size} songs found") else tr("${r.songs.size} lagu dijumpai, ${r.missing.size} tiada", "${r.songs.size} songs found, ${r.missing.size} missing")
}
