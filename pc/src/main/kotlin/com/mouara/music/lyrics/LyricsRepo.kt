package com.mouara.music.lyrics

import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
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
 */
object LyricsRepo {
    var cacheDir: File? = null
    private val memory = object : LinkedHashMap<String, Lyrics>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Lyrics>?) = size > 40
    }

    private fun cacheFile(id: String) = cacheDir?.let { File(it, "lyrics").apply { mkdirs() }.resolve("${id.replace('/', '_')}.json") }

    fun cached(id: String): Lyrics? = synchronized(memory) { memory[id] } ?: cacheFile(id)?.takeIf { it.exists() }?.let {
        runCatching { Net.json.decodeFromString(Lyrics.serializer(), it.readText()) }.getOrNull()
    }?.also { synchronized(memory) { memory[id] = it } }

    fun forget(id: String) {
        synchronized(memory) { memory.remove(id) }
        cacheFile(id)?.delete()
    }

    fun store(id: String, l: Lyrics) {
        synchronized(memory) { memory[id] = l }
        runCatching { cacheFile(id)?.writeText(Net.json.encodeToString(Lyrics.serializer(), l)) }
        // Keep the folder small.
        cacheDir?.let { d ->
            val files = File(d, "lyrics").listFiles()?.sortedBy { it.lastModified() } ?: return@let
            if (files.size > 400) files.take(files.size - 400).forEach { it.delete() }
        }
    }

    suspend fun get(song: Song, durationMs: Long, force: Boolean = false, only: String? = null): Lyrics? = withContext(Dispatchers.IO) {
        if (!force && only == null) cached(song.id)?.let { return@withContext withExtras(it) }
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
        val lyrics = best?.second ?: return@withContext null
        store(song.id, lyrics)
        withExtras(lyrics)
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
