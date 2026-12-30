package com.mouara.music.playback

import com.mouara.music.App
import com.mouara.music.core.Opt
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.yt.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Downloads that look after themselves: chosen playlists stay complete on the phone, and all together stay within a limit. */
object Keep {
    const val LIKED = "liked"
    private var job: Job? = null

    fun start() {
        job?.cancel()
        job = App.scope.launch {
            combine(Opt.keepLists.flow, Library.data.map { it.playlists to it.liked }.distinctUntilChanged()) { on, _ -> on }.collect { on -> if (on.isNotBlank()) { delay(4000); fill() } }
        }
    }

    internal fun wanted(d: LibraryData, lists: String): List<Song> {
        val on = lists.split(',').filter { it.isNotBlank() }.toSet(); if (on.isEmpty()) return emptyList()
        return (d.playlists.filter { it.id in on }.flatMap { it.songs } + if (LIKED in on) d.liked else emptyList()).filter { !it.isLocal }.distinctBy { it.id }
    }

    /** Fetches what is missing, as far as the limit allows. Quietly: without Wi-Fi it simply waits for another time. */
    suspend fun fill() {
        if (PlaybackService.instance == null) return
        val d = withContext(Dispatchers.IO) { Library.data.value }; val have = d.downloads.mapTo(HashSet()) { it.id }
        val new = wanted(d, Opt.keepLists.value).filter { it.id !in have }; if (new.isEmpty()) return
        val cap = Opt.downloadCap.value * 1024L * 1024
        // About 4 MB a song: better to stop a little early than to throw away what was fetched a minute ago.
        val room = if (cap <= 0) Int.MAX_VALUE else ((cap - withContext(Dispatchers.IO) { MediaCache.downloadBytes() }) / (4L * 1024 * 1024)).toInt()
        if (room > 0) Downloads.start(new.take(room), quiet = true)
    }

    class Piece(val id: String, val bytes: Long, val last: Long)
    /** What has to go so that everything fits into [cap] again: whatever has not been touched for longest. */
    internal fun victims(all: List<Piece>, cap: Long): List<String> {
        var over = all.sumOf { it.bytes } - cap; val out = ArrayList<String>()
        for (p in all.sortedBy { it.last }) { if (over <= 0) break; if (p.bytes > 0) { out += p.id; over -= p.bytes } }
        return out
    }

    fun trim() {
        val cap = Opt.downloadCap.value * 1024L * 1024; if (cap <= 0) return
        App.scope.launch {
            val go = withContext(Dispatchers.IO) {
                if (MediaCache.downloadBytes() <= cap) return@withContext emptyList<Song>()
                val d = Library.data.value; val heard = HashMap<String, Long>(); d.history.forEach { e -> if (e.at > (heard[e.song.id] ?: 0)) heard[e.song.id] = e.at }
                // Playlists that are kept on purpose stay, and so does what plays now.
                val stay = wanted(d, Opt.keepLists.value).mapTo(HashSet()) { it.id }; NowPlaying.song.value?.let { stay += it.id }
                val all = d.downloads.map { s -> val (n, at) = MediaCache.sizeAndTime(s.id); Piece(s.id, n, if (s.id in stay) Long.MAX_VALUE else maxOf(at, heard[s.id] ?: 0)) }
                val out = victims(all, cap).filter { it !in stay }.toSet()
                d.downloads.filter { it.id in out }
            }
            if (go.isNotEmpty()) Downloads.remove(go)
        }
    }
}
