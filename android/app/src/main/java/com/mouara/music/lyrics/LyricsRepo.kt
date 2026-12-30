package com.mouara.music.lyrics

import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.yt.Song
import com.mouara.music.yt.arr
import com.mouara.music.yt.get
import com.mouara.music.yt.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.URLEncoder

/**
 * Finds lyrics for a song: asks every enabled provider at once, then keeps the best answer in the
 * user's priority order (word-synced > line-synced > plain). Results are cached on disk.
 *
 * Before all that come the listener's own words ([own]): written, brought in as a file or timed by hand. And lyrics of
 * downloaded songs ([keep]) stand apart from the cache, which may be emptied at any time.
 */
object LyricsRepo {
    var cacheDir: File? = null
    /** For what must not be lost with the cache. */
    var filesDir: File? = null
    private val memory = object : LinkedHashMap<String, Lyrics>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Lyrics>?) = size > 40
    }

    private fun name(id: String) = "${id.replace('/', '_')}.json"
    private fun cacheFile(id: String) = cacheDir?.let { File(it, "lyrics").apply { mkdirs() }.resolve(name(id)) }
    private fun ownFile(id: String) = filesDir?.let { File(it, "lyrics-own").resolve(name(id)) }
    private fun keptFile(id: String) = filesDir?.let { File(it, "lyrics-kept").resolve(name(id)) }
    private fun read(f: File?): Lyrics? = f?.takeIf { it.exists() }?.let { runCatching { Net.json.decodeFromString(Lyrics.serializer(), it.readText()) }.getOrNull() }
    private fun write(f: File?, l: Lyrics) { runCatching { f?.parentFile?.mkdirs(); f?.writeText(Net.json.encodeToString(Lyrics.serializer(), l)) } }

    /** The listener's own version, if there is one. */
    fun own(id: String): Lyrics? = read(ownFile(id))
    fun hasOwn(id: String): Boolean = ownFile(id)?.exists() == true
    fun saveOwn(id: String, l: Lyrics) { write(ownFile(id), l); synchronized(memory) { memory.remove(id) } }
    fun dropOwn(id: String) { ownFile(id)?.delete() }

    fun cached(id: String): Lyrics? = own(id) ?: synchronized(memory) { memory[id] } ?: (read(cacheFile(id)) ?: read(keptFile(id)))?.also { synchronized(memory) { memory[id] = it } }

    fun forget(id: String) {
        synchronized(memory) { memory.remove(id) }
        cacheFile(id)?.delete(); keptFile(id)?.delete()
    }

    fun store(id: String, l: Lyrics) {
        synchronized(memory) { memory[id] = l }
        write(cacheFile(id), l)
        if (keptFile(id)?.exists() == true || (com.mouara.music.core.Opt.lyricsOffline.value && Library.isDownloaded(id))) write(keptFile(id), l)
        // Keep the folder small.
        cacheDir?.let { d ->
            val files = File(d, "lyrics").listFiles()?.sortedBy { it.lastModified() } ?: return@let
            if (files.size > 400) files.take(files.size - 400).forEach { it.delete() }
        }
    }

    /** Lyrics that stay on the phone with the song. True when there are some now. */
    suspend fun keep(song: Song): Boolean = withContext(Dispatchers.IO) {
        if (hasOwn(song.id) || keptFile(song.id)?.exists() == true) return@withContext true
        val l = cached(song.id) ?: runCatching { find(song, (song.durationSec ?: 0) * 1000L) }.getOrNull() ?: return@withContext false
        write(keptFile(song.id), l); true
    }
    fun unkeep(id: String) { keptFile(id)?.delete() }
    /** Songs whose words are on this phone. */
    fun known(): Set<String> = listOfNotNull(filesDir?.resolve("lyrics-own"), filesDir?.resolve("lyrics-kept"), cacheDir?.resolve("lyrics")).flatMap { it.list()?.toList().orEmpty() }.mapTo(HashSet()) { it.removeSuffix(".json") }

    /** Looks for [words] in all lyrics on this phone: song id and the line, best first. */
    fun search(words: String, most: Int = 60): List<Pair<String, LyricLine>> {
        val want = plain(words); if (want.length < 3) return emptyList()
        val first = want.split(' ').maxByOrNull { it.length }!!; val out = ArrayList<Triple<String, LyricLine, Int>>(); val seen = HashSet<String>()
        listOfNotNull(filesDir?.resolve("lyrics-own"), filesDir?.resolve("lyrics-kept"), cacheDir?.resolve("lyrics")).forEach { d ->
            d.listFiles()?.forEach { f ->
                val id = f.name.removeSuffix(".json"); if (!seen.add(id)) return@forEach
                // Most files do not have the word at all: that is seen without taking them apart.
                val raw = runCatching { f.readText() }.getOrNull() ?: return@forEach; if (!raw.contains(first, true)) return@forEach
                val l = runCatching { Net.json.decodeFromString(Lyrics.serializer(), raw) }.getOrNull() ?: return@forEach
                val lines = l.lines.map { plain(it.text) }
                var at = lines.indexOfFirst { want in it }; var score = 2
                // A line one remembers often runs over the end of a line.
                if (at < 0) { at = lines.indices.firstOrNull { i -> want in (lines[i] + " " + lines.getOrElse(i + 1) { "" }) } ?: -1; score = 1 }
                if (at >= 0) out += Triple(id, l.lines[at], score)
            }
        }
        return out.sortedByDescending { it.third }.take(most).map { it.first to it.second }
    }
    internal fun plain(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    suspend fun get(song: Song, durationMs: Long, force: Boolean = false, only: String? = null): Lyrics? = withContext(Dispatchers.IO) {
        if (!force && only == null) cached(song.id)?.let { return@withContext withExtras(it) }
        val lyrics = find(song, durationMs, only) ?: return@withContext null
        store(song.id, lyrics)
        withExtras(lyrics)
    }

    private suspend fun find(song: Song, durationMs: Long, only: String? = null): Lyrics? {
        // A source chosen for this song once is asked first; without an answer everybody is.
        val fixed = if (only == null) Library.tweak(song.id).source.ifBlank { null } else null
        if (fixed != null) find(song, durationMs, fixed)?.let { return it }
        val q = LyricsQuery(
            videoId = song.id,
            title = song.title,
            artist = song.artistText,
            album = song.album?.title,
            durationSec = ((if (durationMs > 0) durationMs else (song.durationSec ?: 0) * 1000L) / 1000).toInt(),
        )
        val order = if (only != null) listOf(only) else Prefs.lyricsOrder()
        val providers = order.mapNotNull { id -> allLyricsProviders.firstOrNull { it.id == id } }
            // Local files have no YouTube video id, so id-only providers are skipped for them.
            .filter { !song.isLocal || (it.id != "youtube" && it.id != "simpmusic") }
        val results = coroutineScope {
            providers.map { p ->
                async {
                    p.id to withTimeoutOrNull(9_000) { runCatching { p.fetch(q) }.getOrNull() }
                }
            }.awaitAll()
        }.toMap()
        val ranked = providers.mapNotNull { p -> results[p.id]?.let { p to it } }
        val preferWords = Prefs.lyricsWordSync.value
        val best = (if (preferWords) ranked.firstOrNull { it.second.synced && it.second.wordSynced } else null)
            ?: ranked.firstOrNull { it.second.synced }
            ?: ranked.firstOrNull()
        return best?.second
    }

    /** Adds translation / romanisation when switched on (Google Translate's free endpoint). */
    private fun withExtras(l: Lyrics): Lyrics {
        if (!Prefs.lyricsTranslate.value && !Prefs.lyricsRomanize.value) return l
        if (l.lines.any { it.translation != null || it.romanized != null }) return l
        val src = l.lines.map { it.text }
        val (tr, rom) = translate(src, Prefs.lyricsTranslateTo.value) ?: return l
        return l.copy(lines = l.lines.mapIndexed { i, line ->
            line.copy(
                translation = if (Prefs.lyricsTranslate.value) tr.getOrNull(i)?.takeIf { !it.equals(line.text, true) } else null,
                romanized = if (Prefs.lyricsRomanize.value) rom.getOrNull(i)?.takeIf { it.isNotBlank() && !it.equals(line.text, true) } else null,
            )
        })
    }

    private fun translate(lines: List<String>, to: String): Pair<List<String>, List<String>>? {
        if (lines.isEmpty()) return null
        val outTr = mutableListOf<String>()
        val outRom = mutableListOf<String>()
        // Batches keep the GET url short.
        for (chunk in lines.chunked(25)) {
            val q = URLEncoder.encode(chunk.joinToString("\n"), "UTF-8")
            val body = Net.get("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$to&dt=t&dt=rm&q=$q") ?: return null
            val j = runCatching { Net.json.parseToJsonElement(body) }.getOrNull() ?: return null
            val segs = j[0].arr
            val trText = segs.filter { it[0].str != null && it[1].str != null }.joinToString("") { it[0].str.orEmpty() }
            val romText = segs.lastOrNull { it[0].str == null && it[1].str == null }?.let { it[3].str ?: it[2].str }.orEmpty()
            val trLines = trText.split("\n")
            val romLines = romText.split("\n")
            chunk.indices.forEach { i ->
                outTr += trLines.getOrNull(i)?.trim().orEmpty()
                outRom += romLines.getOrNull(i)?.trim().orEmpty()
            }
        }
        return outTr to outRom
    }
}
