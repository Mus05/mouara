package com.mouara.music.sync

import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import com.mouara.music.yt.arr
import com.mouara.music.yt.get
import com.mouara.music.yt.long
import com.mouara.music.yt.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Finds the YouTube Music song that best matches a title/artist from another service. */
suspend fun matchOnYouTube(title: String, artist: String, durationMs: Long = 0): Song? {
    val q = "$title $artist".trim()
    val songs = runCatching { YouTube.search(q, SearchFilter.Songs).items.filterIsInstance<Song>() }.getOrNull().orEmpty()
    if (songs.isEmpty()) return null
    val want = durationMs / 1000
    return songs.take(5).minByOrNull { s ->
        val t = if (s.title.contains(title, true) || title.contains(s.title, true)) 0 else 30
        val a = if (artist.isBlank() || s.artistText.contains(artist.split(",").first().trim(), true)) 0 else 20
        val d = if (want > 0 && s.durationSec != null) abs(s.durationSec - want).toInt().coerceAtMost(60) else 0
        t + a + d
    }
}

/**
 * Spotify: public playlists and albums are read from Spotify's embed page (no login needed),
 * then every track is matched on YouTube Music and saved as a Mouara playlist that can be re-synced.
 */
object SpotifyImport {
    val progress = MutableStateFlow("")

    private fun parse(link: String): Pair<String, String>? {
        val m = Regex("(playlist|album|track)[/:]([A-Za-z0-9]{16,})").find(link) ?: return null
        return m.groupValues[1] to m.groupValues[2]
    }

    data class Track(val title: String, val artist: String, val ms: Long)

    private fun fetch(kind: String, id: String): Pair<String, List<Track>> {
        val html = Net.get("https://open.spotify.com/embed/$kind/$id", timeoutSec = 20)
            ?: throw IllegalStateException(tr("Tak dapat buka Spotify", "Couldn't reach Spotify"))
        val raw = Regex("<script id=\"__NEXT_DATA__\" type=\"application/json\">(.*?)</script>", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1)
            ?: throw IllegalStateException(tr("Spotify tak beri senarai lagu (pautan peribadi?)", "Spotify didn't return a track list (private link?)"))
        val entity = Net.json.parseToJsonElement(raw)["props"]["pageProps"]["state"]["data"]["entity"]
        val name = entity["name"].str ?: entity["title"].str ?: "Spotify"
        val list = entity["trackList"].arr
        val tracks = if (list.isNotEmpty()) list.mapNotNull { t ->
            val title = t["title"].str ?: return@mapNotNull null
            Track(title, t["subtitle"].str?.replace(" ", " ") ?: "", t["duration"].long ?: 0)
        } else listOfNotNull(entity["name"].str?.let { Track(it, entity["artists"][0]["name"].str ?: "", entity["duration"].long ?: 0) })
        return name to tracks
    }

    suspend fun import(link: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val (kind, id) = parse(link) ?: throw IllegalArgumentException(tr("Pautan Spotify tidak sah", "That isn't a Spotify link"))
            progress.value = tr("Membaca senarai dari Spotify…", "Reading the list from Spotify…")
            val (name, tracks) = fetch(kind, id)
            if (tracks.isEmpty()) throw IllegalStateException(tr("Senarai kosong", "Empty list"))
            var done = 0
            val gate = Semaphore(4)
            val songs = coroutineScope {
                tracks.map { t ->
                    async {
                        gate.withPermit {
                            val s = matchOnYouTube(t.title, t.artist, t.ms)
                            done++
                            progress.value = tr("Padan di YouTube Music: $done/${tracks.size}", "Matching on YouTube Music: $done/${tracks.size}")
                            s
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            Library.upsertImported(name, songs, "spotify", link)
            progress.value = tr("Siap: ${songs.size}/${tracks.size} lagu dijumpai", "Done: ${songs.size}/${tracks.size} songs found")
            songs.size
        }.onFailure { progress.value = tr("Gagal: ${it.message}", "Failed: ${it.message}") }
    }

    /** Re-reads every Spotify playlist that was imported before. */
    suspend fun resyncAll() {
        Library.data.value.playlists.filter { it.source == "spotify" && it.sourceRef.isNotBlank() }.forEach { p ->
            // Account imports keep a spotify: URI (private lists, Liked Songs); public-link imports keep the link.
            if (p.sourceRef.startsWith("spotify:") && SpotifyAccount.signedIn) SpotifyAccount.import(SpotifyAccount.PlaylistMeta(p.sourceRef, p.name, null, null), alsoLike = p.sourceRef == SpotifyAccount.LIKED_URI)
            else if (!p.sourceRef.startsWith("spotify:collection")) import(p.sourceRef)
        }
    }
}

/** Two-way YouTube Music sync for a signed-in account: likes and playlists. */
object YtMusicSync {
    val progress = MutableStateFlow("")
    val busy = MutableStateFlow(false)

    suspend fun syncNow(): Result<Unit> = withContext(Dispatchers.IO) {
        if (Prefs.ytCookie.value.isBlank()) return@withContext Result.failure(IllegalStateException(tr("Belum log masuk", "Not signed in")))
        busy.value = true
        runCatching {
            progress.value = tr("Menyegerak lagu disukai…", "Syncing liked songs…")
            var page = YouTube.likedSongs()
            val liked = page.songs.toMutableList()
            var cont = page.continuation
            var guard = 0
            while (cont != null && guard++ < 40) {
                val (more, next) = YouTube.playlistMore(cont)
                liked += more
                cont = next
            }
            Library.mergeLiked(liked)
            // Push likes made in Mouara while offline.
            if (Prefs.ytPushLikes.value) {
                val remote = liked.map { it.id }.toHashSet()
                Library.data.value.liked.filter { !it.isLocal && it.id !in remote }.take(50).forEach { YouTube.like(it.id, true) }
            }
            progress.value = tr("Menyegerak playlist…", "Syncing playlists…")
            val lists = YouTube.libraryPlaylists()
            lists.forEach { p ->
                val pp = runCatching { YouTube.playlist(p.id) }.getOrNull() ?: return@forEach
                Library.upsertImported(p.title, pp.songs, "ytm", p.id)
            }
            Prefs.ytLastSync.value = System.currentTimeMillis()
            progress.value = tr("Siap · ${liked.size} lagu, ${lists.size} playlist", "Done · ${liked.size} songs, ${lists.size} playlists")
            Unit
        }.also { busy.value = false }.onFailure { progress.value = tr("Gagal: ${it.message}", "Failed: ${it.message}") }
    }

    /** Runs at most every 6 hours when auto-sync is on. */
    suspend fun maybeAutoSync() {
        if (!Prefs.ytAutoSync.value || Prefs.ytCookie.value.isBlank()) return
        if (System.currentTimeMillis() - Prefs.ytLastSync.value < 6 * 3600_000L) return
        syncNow()
    }
}
