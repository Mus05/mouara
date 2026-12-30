package com.mouara.music.data

import android.content.Context
import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.Playlist
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Serializable
data class LocalPlaylist(
    val id: String = "mp_" + UUID.randomUUID().toString().take(12),
    val name: String,
    val songs: List<Song> = emptyList(),
    /** mouara | ytm | spotify */
    val source: String = "mouara",
    val sourceRef: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    // 4.2
    /** What the listener wrote about it. */
    val about: String = "",
    /** Nobody changes it by accident. */
    val locked: Boolean = false,
    /** Fills itself; [songs] is then what the rule last gave on this phone. */
    val rule: SmartRule? = null,
    /** Artists whose liked songs come in by themselves. */
    val grow: List<String> = emptyList(),
) {
    /** A picture chosen from the gallery, or the first cover there is. */
    val cover: String? get() = Covers.of(id) ?: songs.firstOrNull { it.thumbnail != null }?.thumbnail
    fun asPlaylist() = Playlist(id = id, title = name, author = "Mouara", thumbnail = cover, countLabel = "${songs.size} songs", local = true)
}

@Serializable
data class PlayEvent(val song: Song, val at: Long, val ms: Long)

@Serializable
data class Identified(val title: String, val artist: String, val art: String? = null, val songId: String? = null, val at: Long = System.currentTimeMillis())

@Serializable
data class Stats(
    val totalMs: Long = 0,
    val plays: Int = 0,
    val days: Set<String> = emptySet(),
    val artistMs: Map<String, Long> = emptyMap(),
    val songPlays: Map<String, Int> = emptyMap(),
    val firstAt: Long = 0,
)

/** What the listener wants of one song, every time it plays. Zero: as always. */
@Serializable
data class SongTweak(
    /** Where it starts and ends, in ms. */
    val from: Long = 0, val to: Long = 0,
    val speed: Float = 0f, val pitch: Float = 0f,
    /** Louder or quieter than the others, in percent of the volume. */
    val gain: Int = 0,
    /** Lyrics of this song: this much later (ms), and always from this source. */
    val words: Int = 0, val source: String = "",
) { val plain: Boolean get() = this == SongTweak() }

/** A queue and the place in it. */
@Serializable
data class QueueShot(val songs: List<Song>, val index: Int = 0, val pos: Long = 0, val name: String = "", val at: Long = System.currentTimeMillis())

/** A playlist that was deleted, or one song taken out of a playlist ([song]) with its [place]. */
@Serializable
data class Trashed(val at: Long, val list: LocalPlaylist, val song: Boolean = false, val place: Int = 0)

@Serializable
data class LibraryData(
    val liked: List<Song> = emptyList(),
    val likedAt: Map<String, Long> = emptyMap(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val savedPlaylists: List<Playlist> = emptyList(),
    val playlists: List<LocalPlaylist> = emptyList(),
    val history: List<PlayEvent> = emptyList(),
    val searches: List<String> = emptyList(),
    val identified: List<Identified> = emptyList(),
    val local: List<Song> = emptyList(),
    val downloads: List<Song> = emptyList(),
    val stats: Stats = Stats(),
    // 3.3
    /** Song id → moments (ms) the listener marked. */
    val marks: Map<String, List<Long>> = emptyMap(),
    /** Never picked by radio, mixes or shuffled lists. */
    val blocked: List<Song> = emptyList(),
    val blockedArtists: List<String> = emptyList(),
    /** Keys ("album:…", "playlist:…", "artist:…") kept at the top of the library. */
    val pins: List<String> = emptyList(),
    // 4.0
    /** Downloaded on another phone of the same account, so they can be fetched here too. */
    val elsewhere: List<Song> = emptyList(),
    // 4.1
    val tweaks: Map<String, SongTweak> = emptyMap(),
    /** Song id → where a long one was left. */
    val places: Map<String, Long> = emptyMap(),
    /** "Listen later". */
    val later: List<Song> = emptyList(),
    /** Only on this phone: what was thrown away in the last 30 days, and queues kept under a name. */
    val trash: List<Trashed> = emptyList(),
    val queues: List<QueueShot> = emptyList(),
    /** Sessions of listening together this phone was in, newest first. */
    val sessions: List<com.mouara.music.geng.JamLog> = emptyList(),
    // 4.2
    /** Song id → stars, tags and a note. */
    val notes: Map<String, SongNote> = emptyMap(),
    /** Key of a playlist ("playlist:…") → the folder it lies in. */
    val folders: Map<String, String> = emptyMap(),
    /** Keys of playlists put away, out of the ordinary list. */
    val archived: List<String> = emptyList(),
    val lines: List<KeptLine> = emptyList(),
    /** Only on this phone: playlists as they were before their last change, and when a song was heard for the first time. */
    val before: List<LocalPlaylist> = emptyList(),
    val first: Map<String, Long> = emptyMap(),
)

/** Everything the user keeps on the device. One JSON file, saved a moment after each change. */
object Library {
    private val _data = MutableStateFlow(LibraryData())
    val data: StateFlow<LibraryData> get() { ready(); return _data }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var file: File? = null
    private var saveJob: Job? = null
    @Volatile private var loading: Thread? = null
    /** What the file holds now. */
    @Volatile private var saved: LibraryData? = null

    /** Reads the file on a thread of its own while the app starts. Whoever needs the library first waits for it ([ready]). */
    fun init(ctx: Context) {
        val f = File(ctx.filesDir, "library.json")
        file = f
        if (!f.exists()) return
        loading = Thread({
            runCatching { Net.json.decodeFromString(LibraryData.serializer(), f.readText()) }.onSuccess { _data.value = it; saved = it }
        }, "library").apply { start() }
    }

    private fun ready() {
        val t = loading ?: return
        t.join()
        loading = null
    }

    private fun change(block: (LibraryData) -> LibraryData) {
        ready()
        _data.update(block)
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(1200)
            saveNow()
        }
    }

    /** One at a time: two of them writing the same temporary file at once would spoil it. */
    @Synchronized
    fun saveNow() {
        val f = file ?: return
        ready()
        val now = _data.value
        if (now === saved) return
        runCatching {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(Net.json.encodeToString(LibraryData.serializer(), now))
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            saved = now
        }
    }

    /** The same without making the screen wait for it. */
    fun saveSoon() { saveJob?.cancel(); saveJob = scope.launch { saveNow() } }

    fun replaceAll(d: LibraryData) = change { d }
    /** Brings in what an account knows. [block] may run more than once, when something changes at the same moment. */
    fun adopt(block: (LibraryData) -> LibraryData) = change(block)

    // ---------------------------------------------------------------- likes
    fun isLiked(id: String) = data.value.likedAt.containsKey(id)

    fun toggleLike(song: Song): Boolean {
        val now = !isLiked(song.id)
        setLiked(song, now)
        if (!song.isLocal && Prefs.ytCookie.value.isNotBlank() && Prefs.ytPushLikes.value) {
            scope.launch { YouTube.like(song.id, now) }
        }
        if (now) com.mouara.music.playback.Downloads.liked(song)
        return now
    }

    fun setLiked(song: Song, liked: Boolean) = change { d ->
        if (liked) {
            if (d.likedAt.containsKey(song.id)) d
            else grown(d.copy(liked = listOf(song) + d.liked, likedAt = d.likedAt + (song.id to System.currentTimeMillis())), listOf(song))
        } else d.copy(liked = d.liked.filterNot { it.id == song.id }, likedAt = d.likedAt - song.id)
    }

    /** Two-way merge used by YouTube Music sync: remote likes are added, local ones kept. */
    fun mergeLiked(remote: List<Song>) = change { d ->
        val have = d.likedAt.keys
        val add = remote.filter { it.id !in have }
        val now = System.currentTimeMillis()
        grown(d.copy(liked = d.liked + add, likedAt = d.likedAt + add.mapIndexed { i, s -> s.id to now - i }), add)
    }

    /** Playlists that take in what is liked of some artists. */
    private fun grown(d: LibraryData, songs: List<Song>): LibraryData = if (songs.isEmpty() || d.playlists.none { it.grow.isNotEmpty() && !it.locked }) d else d.copy(playlists = d.playlists.map { p ->
        val new = if (p.grow.isEmpty() || p.locked) emptyList() else songs.filter { s -> s.artists.any { a -> p.grow.any { it.equals(a.name, true) } } && p.songs.none { it.id == s.id } }
        if (new.isEmpty()) p else p.copy(songs = p.songs + new, updatedAt = System.currentTimeMillis())
    })

    // ---------------------------------------------------------------- saved items
    fun isAlbumSaved(id: String) = data.value.albums.any { it.browseId == id }
    fun toggleAlbum(a: Album) = change { d ->
        if (d.albums.any { it.browseId == a.browseId }) d.copy(albums = d.albums.filterNot { it.browseId == a.browseId })
        else d.copy(albums = listOf(a) + d.albums)
    }

    fun isArtistFollowed(id: String) = data.value.artists.any { it.id == id }
    fun toggleArtist(a: Artist) = change { d ->
        if (d.artists.any { it.id == a.id }) d.copy(artists = d.artists.filterNot { it.id == a.id })
        else d.copy(artists = listOf(a) + d.artists)
    }

    fun isPlaylistSaved(id: String) = data.value.savedPlaylists.any { it.id == id }
    fun togglePlaylist(p: Playlist) = change { d ->
        if (d.savedPlaylists.any { it.id == p.id }) d.copy(savedPlaylists = d.savedPlaylists.filterNot { it.id == p.id })
        else d.copy(savedPlaylists = listOf(p) + d.savedPlaylists)
    }

    // ---------------------------------------------------------------- own playlists
    fun createPlaylist(name: String, songs: List<Song> = emptyList(), source: String = "mouara", ref: String = ""): LocalPlaylist {
        val p = LocalPlaylist(name = name.ifBlank { "Playlist" }, songs = songs.distinctBy { it.id }, source = source, sourceRef = ref)
        change { d -> d.copy(playlists = listOf(p) + d.playlists) }
        return p
    }

    fun upsertImported(name: String, songs: List<Song>, source: String, ref: String) = change { d ->
        val existing = d.playlists.firstOrNull { it.source == source && it.sourceRef == ref && ref.isNotBlank() }
        if (existing?.locked == true) d
        else if (existing != null) d.copy(playlists = d.playlists.map {
            if (it.id == existing.id) it.copy(name = name, songs = songs.distinctBy { s -> s.id }, updatedAt = System.currentTimeMillis()) else it
        })
        else d.copy(playlists = listOf(LocalPlaylist(name = name, songs = songs.distinctBy { it.id }, source = source, sourceRef = ref)) + d.playlists)
    }

    fun playlist(id: String) = data.value.playlists.firstOrNull { it.id == id }

    fun isLocked(id: String) = playlist(id)?.locked == true

    /** One playlist changed. What it was stays for [undoList]; a locked one is left alone. */
    private fun edit(d: LibraryData, id: String, f: (LocalPlaylist) -> LocalPlaylist): LibraryData {
        val p = d.playlists.firstOrNull { it.id == id } ?: return d
        if (p.locked) return d
        val n = f(p); if (n == p) return d
        return d.copy(playlists = d.playlists.map { if (it.id == id) n.copy(updatedAt = System.currentTimeMillis()) else it }, before = (listOf(p) + d.before.filterNot { it.id == id }).take(10))
    }
    fun editPlaylist(id: String, f: (LocalPlaylist) -> LocalPlaylist) = change { edit(it, id, f) }
    fun lockPlaylist(id: String, on: Boolean) = change { d -> d.copy(playlists = d.playlists.map { if (it.id == id) it.copy(locked = on) else it }) }

    fun canUndoList(id: String) = data.value.let { d -> d.before.any { it.id == id } && d.playlists.any { it.id == id && !it.locked } }
    /** Back to what it was before the last change. Once more: back to the change. */
    fun undoList(id: String) = change { d -> d.before.firstOrNull { it.id == id }?.let { was -> edit(d, id) { was } } ?: d }

    fun addToPlaylist(id: String, songs: List<Song>) = change { d -> edit(d, id) { p -> p.copy(songs = (p.songs + songs).distinctBy { it.id }) } }

    fun removeFromPlaylist(id: String, songId: String) = change { d ->
        val p = d.playlists.firstOrNull { it.id == id }; val i = p?.songs?.indexOfFirst { it.id == songId } ?: -1
        if (p == null || i < 0 || p.locked) d
        else edit(d, id) { it.copy(songs = it.songs.filterNot { s -> s.id == songId }) }.copy(trash = thrown(d, Trashed(System.currentTimeMillis(), p.copy(songs = listOf(p.songs[i])), true, i)))
    }

    // ---------------------------------------------------------------- the bin
    const val BIN_DAYS = 30
    private fun fresh(l: List<Trashed>, now: Long = System.currentTimeMillis()) = l.filter { now - it.at < BIN_DAYS * 24 * 3600_000L }
    private fun thrown(d: LibraryData, t: Trashed) = (listOf(t) + fresh(d.trash)).take(200)
    fun bin(): List<Trashed> = fresh(data.value.trash)
    fun emptyBin() = change { it.copy(trash = emptyList()) }

    /** Puts it back where it was. A song whose playlist is gone too brings that playlist back with it. */
    fun unbin(t: Trashed) = change { d ->
        val there = d.playlists.firstOrNull { it.id == t.list.id }
        val lists = when {
            there == null -> listOf(t.list.copy(updatedAt = System.currentTimeMillis())) + d.playlists
            else -> d.playlists.map { p -> if (p.id != there.id) p else { val back = t.list.songs.filter { s -> p.songs.none { it.id == s.id } }; p.copy(songs = p.songs.toMutableList().apply { addAll(t.place.coerceIn(0, size), back) }, updatedAt = System.currentTimeMillis()) } }
        }
        d.copy(playlists = lists, trash = d.trash - t)
    }

    fun movePlaylistSong(id: String, from: Int, to: Int) = change { d ->
        edit(d, id) { p -> if (from !in p.songs.indices || to !in p.songs.indices) p else p.copy(songs = p.songs.toMutableList().apply { add(to, removeAt(from)) }) }
    }

    /** Removes songs that are in it twice, also as another upload of the same title. Returns how many went. */
    fun dedupePlaylist(id: String): Int {
        val p = playlist(id) ?: return 0
        val once = p.songs.distinctBy { (it.title.lowercase().substringBefore(" (").trim() to it.artists.firstOrNull()?.name?.lowercase()) }
        val gone = p.songs.size - once.size
        if (p.locked) return 0
        if (gone > 0) change { d -> edit(d, id) { it.copy(songs = once) } }
        return gone
    }

    fun renamePlaylist(id: String, name: String) = change { d -> edit(d, id) { it.copy(name = name) } }
    fun deletePlaylist(id: String) = change { d -> val p = d.playlists.firstOrNull { it.id == id }; if (p == null || p.locked) d else d.copy(playlists = d.playlists - p, trash = if (p.songs.isEmpty()) d.trash else thrown(d, Trashed(System.currentTimeMillis(), p))) }

    // ---------------------------------------------------------------- 4.1: one song's own ways, later, queues
    fun tweak(id: String): SongTweak = data.value.tweaks[id] ?: SongTweak()
    fun tweak(id: String, f: (SongTweak) -> SongTweak) = change { d -> val t = f(d.tweaks[id] ?: SongTweak()); d.copy(tweaks = if (t.plain) d.tweaks - id else d.tweaks + (id to t)) }
    /** Null: it was heard to the end. */
    fun leftAt(id: String, pos: Long?) = change { d -> if (pos == null) (if (id in d.places) d.copy(places = d.places - id) else d) else d.copy(places = (d.places - id + (id to pos)).let { m -> if (m.size > 60) m.entries.drop(m.size - 60).associate { it.key to it.value } else m }) }

    fun isLater(id: String) = data.value.later.any { it.id == id }
    fun later(songs: List<Song>) = change { d -> d.copy(later = (d.later + songs).distinctBy { it.id }) }
    fun notLater(id: String) = change { d -> if (d.later.none { it.id == id }) d else d.copy(later = d.later.filterNot { it.id == id }) }

    fun keepQueue(q: QueueShot) = change { d -> d.copy(queues = (listOf(q) + d.queues.filterNot { it.name.equals(q.name, true) }).take(20)) }
    fun keepSession(l: com.mouara.music.geng.JamLog) = change { d -> d.copy(sessions = (listOf(l) + d.sessions).take(30)) }
    fun dropSession(l: com.mouara.music.geng.JamLog) = change { d -> d.copy(sessions = d.sessions - l) }
    fun dropQueue(q: QueueShot) = change { d -> d.copy(queues = d.queues - q) }

    // ---------------------------------------------------------------- 4.2: stars, tags, notes, folders, lists that fill themselves
    fun note(id: String): SongNote? = data.value.notes[id]
    fun note(s: Song, f: (SongNote) -> SongNote) = change { d -> val n = f(d.notes[s.id] ?: SongNote(s)).copy(at = System.currentTimeMillis()); d.copy(notes = if (n.empty) d.notes - s.id else d.notes + (s.id to n)) }
    fun tag(songs: List<Song>, tag: String, on: Boolean = true) = change { d ->
        val t = tag.trim().removePrefix("#").trim().take(30); val now = System.currentTimeMillis(); val m = LinkedHashMap(d.notes)
        if (t.isNotEmpty()) songs.forEach { s -> val n = m[s.id] ?: SongNote(s); val rest = n.tags.filterNot { it.equals(t, true) }; val x = n.copy(tags = if (on) rest + t else rest, at = now); if (x.empty) m.remove(s.id) else m[s.id] = x }
        d.copy(notes = m)
    }
    /** Every tag with its songs, the largest first. */
    fun tags(d: LibraryData = data.value): List<Pair<String, List<Song>>> {
        val m = LinkedHashMap<String, Pair<String, MutableList<Song>>>()
        d.notes.values.sortedByDescending { it.at }.forEach { n -> n.tags.forEach { t -> m.getOrPut(t.lowercase()) { t to ArrayList() }.second += n.song } }
        return m.values.map { it.first to it.second.toList() }.sortedByDescending { it.second.size }
    }
    fun renameTag(old: String, new: String?) = change { d -> val t = new?.trim()?.removePrefix("#")?.trim()?.take(30); d.copy(notes = d.notes.mapValues { (_, n) -> if (n.tags.none { it.equals(old, true) }) n else n.copy(tags = n.tags.mapNotNull { if (it.equals(old, true)) t?.ifEmpty { null } else it }.distinctBy { it.lowercase() }, at = System.currentTimeMillis()) }.filterValues { !it.empty }) }

    fun folder(key: String): String? = data.value.folders[key]
    fun putInFolder(key: String, folder: String?) = change { d -> val f = folder?.trim()?.take(40).orEmpty(); d.copy(folders = if (f.isEmpty()) d.folders - key else d.folders + (key to f)) }
    fun renameFolder(old: String, new: String?) = change { d -> d.copy(folders = if (new.isNullOrBlank()) d.folders.filterValues { it != old } else d.folders.mapValues { if (it.value == old) new.trim().take(40) else it.value }) }
    fun toggleArchive(key: String) = change { d -> d.copy(archived = if (key in d.archived) d.archived - key else listOf(key) + d.archived, pins = d.pins - key) }

    fun keepLine(l: KeptLine) = change { d -> if (d.lines.any { it.key == l.key }) d else d.copy(lines = (listOf(l) + d.lines).take(500)) }
    fun dropLine(l: KeptLine) = change { d -> d.copy(lines = d.lines.filterNot { it.key == l.key }) }

    /** Lists with a rule get their songs anew: [id], or all of them. */
    fun refill(id: String? = null) {
        if (data.value.playlists.none { it.rule != null && (id == null || it.id == id) }) return
        val d = data.value; val new = HashMap<String, List<Song>>()
        d.playlists.forEach { p -> if (p.rule != null && (id == null || p.id == id)) { val l = Rules.songs(p.rule, d); if (l.map { it.id } != p.songs.map { it.id }) new[p.id] = l } }
        if (new.isNotEmpty()) change { x -> x.copy(playlists = x.playlists.map { p -> new[p.id]?.let { p.copy(songs = it) } ?: p }) }
    }
    fun setRule(id: String, r: SmartRule) { change { d -> d.copy(playlists = d.playlists.map { if (it.id == id && !it.locked) it.copy(rule = r, updatedAt = System.currentTimeMillis()) else it }) }; refill(id) }
    fun createSmart(name: String, r: SmartRule): LocalPlaylist { val p = createPlaylist(name); setRule(p.id, r); return p }

    /** When each song was first heard. Phones that come from an older Mouara begin with what their history still knows. */
    fun firsts(d: LibraryData = data.value): Map<String, Long> {
        if (d.first.isNotEmpty() || d.history.isEmpty()) return d.first
        val m = LinkedHashMap<String, Long>(); d.history.asReversed().forEach { m.putIfAbsent(it.song.id, it.at) }
        return m
    }

    // ---------------------------------------------------------------- history & stats
    private val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.US)

    fun logPlay(song: Song, ms: Long) {
        if (ms < 1500) return
        change { d ->
            val st = d.stats
            val artistKey = song.artists.firstOrNull()?.name ?: song.artistText
            val stats = st.copy(
                totalMs = st.totalMs + ms,
                plays = st.plays + if (ms > 30_000) 1 else 0,
                days = (st.days + dayFmt.format(Date())).let { if (it.size > 800) it.sorted().takeLast(800).toSet() else it },
                artistMs = if (artistKey.isBlank()) st.artistMs else (st.artistMs + (artistKey to (st.artistMs[artistKey] ?: 0L) + ms))
                    .let { m -> if (m.size > 400) m.entries.sortedByDescending { it.value }.take(300).associate { it.key to it.value } else m },
                songPlays = if (ms > 30_000) (st.songPlays + (song.id to (st.songPlays[song.id] ?: 0) + 1))
                    .let { m -> if (m.size > 2000) m.entries.sortedByDescending { it.value }.take(1500).associate { it.key to it.value } else m }
                else st.songPlays,
                firstAt = if (st.firstAt == 0L) System.currentTimeMillis() else st.firstAt,
            )
            if (!Prefs.keepHistory.value) d.copy(stats = stats)
            else {
                val now = System.currentTimeMillis(); val f = firsts(d)
                d.copy(history = (listOf(PlayEvent(song, now, ms)) + d.history).take(3000), stats = stats, first = if (song.id in f) f else (f + (song.id to now)).let { m -> if (m.size > 6000) m.entries.drop(m.size - 5000).associate { it.key to it.value } else m })
            }
        }
    }

    fun recentSongs(limit: Int = 50): List<Song> = data.value.history.asSequence().map { it.song }.distinctBy { it.id }.take(limit).toList()
    fun removeHistory(e: PlayEvent) = change { d -> val l = d.history.filterNot { it.at == e.at && it.song.id == e.song.id }; d.copy(history = l, first = if (l.none { it.song.id == e.song.id }) d.first - e.song.id else d.first) }
    fun clearHistory() = change { it.copy(history = emptyList(), first = emptyMap()) }

    // ---------------------------------------------------------------- searches
    fun addSearch(q: String) {
        if (!Prefs.keepSearches.value || q.isBlank()) return
        change { d -> d.copy(searches = (listOf(q.trim()) + d.searches.filterNot { it.equals(q.trim(), true) }).take(30)) }
    }
    fun removeSearch(q: String) = change { d -> d.copy(searches = d.searches - q) }
    fun clearSearches() = change { it.copy(searches = emptyList()) }

    // ---------------------------------------------------------------- misc
    fun setLocal(songs: List<Song>) = change { it.copy(local = songs) }
    fun addLocal(songs: List<Song>) = change { d -> d.copy(local = (d.local + songs).distinctBy { it.id }) }
    fun addIdentified(i: Identified) = change { d -> d.copy(identified = (listOf(i) + d.identified).take(200)) }
    fun removeIdentified(i: Identified) = change { d -> d.copy(identified = d.identified.filterNot { it.at == i.at && it.title == i.title }) }

    // ---------------------------------------------------------------- 3.3: moments, songs to leave out, pins
    fun mark(id: String, at: Long) = change { d -> val l = d.marks[id].orEmpty(); if (l.any { Math.abs(it - at) < 900 }) d else d.copy(marks = d.marks + (id to (l + at).sorted().takeLast(20))) }
    fun unmark(id: String, at: Long) = change { d -> val l = d.marks[id].orEmpty() - at; d.copy(marks = if (l.isEmpty()) d.marks - id else d.marks + (id to l)) }

    fun isBlocked(s: Song): Boolean = data.value.let { d -> (d.blocked.isNotEmpty() && d.blocked.any { it.id == s.id }) || (d.blockedArtists.isNotEmpty() && s.artists.any { a -> d.blockedArtists.any { it.equals(a.name, true) } }) }
    fun block(s: Song) = change { d -> d.copy(blocked = (listOf(s) + d.blocked).distinctBy { it.id }) }
    fun unblock(s: Song) = change { d -> d.copy(blocked = d.blocked.filterNot { it.id == s.id }) }
    fun blockArtist(name: String) = change { d -> d.copy(blockedArtists = (listOf(name) + d.blockedArtists).distinct()) }
    fun unblockArtist(name: String) = change { d -> d.copy(blockedArtists = d.blockedArtists - name) }

    fun togglePin(key: String) = change { d -> d.copy(pins = if (key in d.pins) d.pins - key else listOf(key) + d.pins) }

    fun clearIdentified() = change { it.copy(identified = emptyList()) }
    fun markDownloaded(song: Song, done: Boolean) = change { d ->
        val other = d.elsewhere.filterNot { it.id == song.id }
        if (done) d.copy(downloads = (listOf(song) + d.downloads).distinctBy { it.id }, elsewhere = other)
        else d.copy(downloads = d.downloads.filterNot { it.id == song.id }, elsewhere = other)
    }
    fun isDownloaded(id: String) = data.value.downloads.any { it.id == id }
}
