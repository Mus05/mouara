package com.mouara.music.account

import com.mouara.music.data.LibraryData
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.data.SongNote
import com.mouara.music.data.Stats
import com.mouara.music.yt.Song

/**
 * Brings together what this phone has ([Saved] "mine") and what the account has ("theirs"), knowing what both had when they
 * last agreed ("base"). Only with that third one can something taken away on one phone be told from something new on the
 * other. Without a base (the first time on a phone) nothing is taken away, and where only one can win it is the account.
 */
object Merge {
    fun merge(base: Saved?, mine: Saved, theirs: Saved): Saved = Saved(library(base?.library, mine.library, theirs.library), prefs(base?.prefs, mine.prefs, theirs.prefs))

    internal fun prefs(base: Map<String, String>?, mine: Map<String, String>, theirs: Map<String, String>): Map<String, String> =
        (theirs.keys + mine.keys).associateWith { k -> val m = mine[k]; val t = theirs[k]; if (t == null) m!! else if (m == null || base == null || m == base[k]) t else m }

    /**
     * Things with a key, each at most once. The order is that of whoever changed it; what only the other one has is put in
     * front ([front]) or at the end. [pick] decides between two versions of the same thing (mine, theirs).
     */
    internal fun <T> list(base: List<T>?, mine: List<T>, theirs: List<T>, front: Boolean = true, pick: (T, T) -> T = { _, t -> t }, key: (T) -> String): List<T> {
        if (base == mine || mine == theirs) return theirs
        if (base == theirs) return mine
        val m = mine.associateBy(key); val t = theirs.associateBy(key); val b = base?.mapTo(LinkedHashSet(), key)
        // In the base, and no longer with one of them: taken away there.
        fun stays(k: String) = b == null || k !in b || (k in m && k in t)
        val mineLeads = b != null && theirs.map(key).filter { it in b } == b.filter { it in t }
        val lead = if (mineLeads) mine else theirs; val rest = if (mineLeads) theirs else mine; val have = lead.mapTo(HashSet(), key)
        fun one(x: T): T { val k = key(x); val a = m[k]; val c = t[k]; return if (a != null && c != null) pick(a, c) else x }
        val new = rest.filter { key(it) !in have && stays(key(it)) }.map(::one); val old = lead.filter { stays(key(it)) }.map(::one)
        return (if (front) new + old else old + new).distinctBy(key)
    }

    /** Two copies of one song: the one that still has its cover. */
    private fun richer(a: Song, b: Song) = if (b.thumbnail == null && a.thumbnail != null) a else b
    private fun songs(b: List<Song>?, m: List<Song>, t: List<Song>, front: Boolean) = list(b, m, t, front, ::richer) { it.id }

    /** Playlists brought in from YouTube Music or Spotify got a different id on every phone, but come from the same place. */
    internal fun sameAs(p: LocalPlaylist) = if (p.source != "mouara" && p.sourceRef.isNotBlank()) "${p.source}:${p.sourceRef}" else p.id

    internal fun library(b: LibraryData?, m: LibraryData, t: LibraryData): LibraryData {
        val liked = songs(b?.liked, m.liked, t.liked, true)
        val was = b?.playlists?.associateBy(::sameAs); val theirs = t.playlists.associateBy(::sameAs); val mine = m.playlists.associateBy(::sameAs)
        val lists = list(b?.playlists, m.playlists, t.playlists, true, { x, y -> playlist(was?.get(sameAs(x)), x, y) }, ::sameAs).toMutableList()
        // Taken away by one, but changed by the other in the meantime: better one playlist too many than an evening's work lost.
        was?.forEach { (k, old) -> val left = mine[k] ?: theirs[k]; if ((k in mine) != (k in theirs) && left != null && left != old && lists.none { sameAs(it) == k }) lists.add(0, left) }
        val renamed = mine.values.mapNotNull { x -> theirs[sameAs(x)]?.takeIf { it.id != x.id }?.let { "playlist:${x.id}" to "playlist:${it.id}" } }.toMap()
        return LibraryData(
            liked = liked, likedAt = liked.associate { it.id to (t.likedAt[it.id] ?: m.likedAt[it.id] ?: 0L) },
            albums = list(b?.albums, m.albums, t.albums) { it.browseId }, artists = list(b?.artists, m.artists, t.artists) { it.id },
            savedPlaylists = list(b?.savedPlaylists, m.savedPlaylists, t.savedPlaylists) { it.id }, playlists = lists,
            history = list(b?.history, m.history, t.history) { "${it.at} ${it.song.id}" }.sortedByDescending { it.at }.take(Saved.HISTORY),
            searches = list(b?.searches, m.searches, t.searches) { it.lowercase() }.take(30),
            identified = list(b?.identified, m.identified, t.identified) { "${it.at} ${it.title}" }.sortedByDescending { it.at }.take(200),
            downloads = songs(b?.downloads, m.downloads, t.downloads, true), stats = stats(b?.stats, m.stats, t.stats),
            marks = (m.marks.keys + t.marks.keys).associateWith { k -> list(b?.marks?.get(k), m.marks[k].orEmpty(), t.marks[k].orEmpty()) { it.toString() }.sorted().takeLast(20) }.filterValues { it.isNotEmpty() },
            blocked = songs(b?.blocked, m.blocked, t.blocked, true), blockedArtists = list(b?.blockedArtists, m.blockedArtists, t.blockedArtists) { it.lowercase() },
            pins = list(b?.pins, m.pins.map { renamed[it] ?: it }, t.pins) { it },
            tweaks = map(b?.tweaks, m.tweaks, t.tweaks), places = map(b?.places, m.places, t.places), later = songs(b?.later, m.later, t.later, false),
            notes = notes(b?.notes, m.notes, t.notes), folders = map(b?.folders, m.folders.mapKeys { renamed[it.key] ?: it.key }, t.folders),
            archived = list(b?.archived, m.archived.map { renamed[it] ?: it }, t.archived) { it }, lines = list(b?.lines, m.lines, t.lines) { it.key }.sortedByDescending { it.at },
        )
    }

    /** One value for each key: what was changed counts, taken away too; where both changed it, the account's. */
    internal fun <T> map(b: Map<String, T>?, m: Map<String, T>, t: Map<String, T>): Map<String, T> {
        if (b == m || m == t) return t
        if (b == t) return m
        val out = LinkedHashMap<String, T>()
        for (k in t.keys + m.keys) { val x = m[k]; val y = t[k]; val v = if (b == null) y ?: x else if (x == b[k]) y else if (y == b[k]) x else y ?: x; if (v != null) out[k] = v }
        return out
    }

    /** Stars, tags and notes: whoever changed them, and where both did, the later one. The song in them does not count: it comes back from the account with another cover. */
    internal fun notes(b: Map<String, SongNote>?, m: Map<String, SongNote>, t: Map<String, SongNote>): Map<String, SongNote> {
        fun same(x: SongNote?, y: SongNote?) = if (x == null) y == null else x.same(y)
        val out = LinkedHashMap<String, SongNote>()
        for (k in t.keys + m.keys) {
            val x = m[k]; val y = t[k]
            val v = if (same(x, y)) y else if (b == null) listOfNotNull(x, y).maxByOrNull { it.at } else if (same(x, b[k])) y else if (same(y, b[k])) x else listOfNotNull(x, y).maxByOrNull { it.at }
            if (v != null) out[k] = v
        }
        return out
    }

    private fun playlist(b: LocalPlaylist?, m: LocalPlaylist, t: LocalPlaylist): LocalPlaylist = when {
        b == null -> t.copy(songs = songs(null, m.songs, t.songs, false), updatedAt = maxOf(m.updatedAt, t.updatedAt))
        m.copy(id = b.id) == b -> t
        t.copy(id = b.id) == b -> m.copy(id = t.id)
        else -> t.copy(name = if (m.name != b.name) m.name else t.name, songs = songs(b.songs, m.songs, t.songs, false), about = if (m.about != b.about) m.about else t.about, locked = if (m.locked != b.locked) m.locked else t.locked,
            rule = if (m.rule != b.rule) m.rule else t.rule, grow = list(b.grow, m.grow, t.grow, false) { it.lowercase() }, updatedAt = maxOf(m.updatedAt, t.updatedAt))
    }

    /** Minutes are added up: what each phone heard since they last agreed counts once. */
    internal fun stats(b: Stats?, m: Stats, t: Stats): Stats {
        if (b == m || m == t) return t
        // Without a base, two copies that began at the same moment are one and the same listener: adding would count everything twice.
        val same = b == null && m.firstAt != 0L && m.firstAt == t.firstAt
        fun sum(b: Long, m: Long, t: Long) = if (same) maxOf(m, t) else (t + m - b).coerceAtLeast(0)
        fun long(b: Map<String, Long>?, m: Map<String, Long>, t: Map<String, Long>) = (m.keys + t.keys).associateWith { k -> sum(b?.get(k) ?: 0, m[k] ?: 0, t[k] ?: 0) }.filterValues { it > 0 }
        return Stats(
            totalMs = sum(b?.totalMs ?: 0, m.totalMs, t.totalMs), plays = sum((b?.plays ?: 0).toLong(), m.plays.toLong(), t.plays.toLong()).toInt(),
            days = m.days + t.days, artistMs = long(b?.artistMs, m.artistMs, t.artistMs),
            songPlays = long(b?.songPlays?.mapValues { it.value.toLong() }, m.songPlays.mapValues { it.value.toLong() }, t.songPlays.mapValues { it.value.toLong() }).mapValues { it.value.toInt() },
            firstAt = listOf(m.firstAt, t.firstAt).filter { it > 0 }.minOrNull() ?: 0,
        )
    }
}
