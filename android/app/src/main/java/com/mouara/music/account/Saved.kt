package com.mouara.music.account

import com.mouara.music.core.Net
import com.mouara.music.data.Identified
import com.mouara.music.data.LibraryData
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.data.PlayEvent
import com.mouara.music.data.Stats
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.Playlist
import com.mouara.music.yt.Song
import kotlinx.serialization.Serializable
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * What an account keeps: the library and the settings. [library] never holds files of this phone (see [clean]), and what is
 * downloaded here or on another phone stands together in [LibraryData.downloads].
 */
data class Saved(val library: LibraryData = LibraryData(), val prefs: Map<String, String> = emptyMap()) {
    /** Nothing in it that anybody would miss. */
    val bare: Boolean get() = library.run { liked.isEmpty() && playlists.isEmpty() && albums.isEmpty() && artists.isEmpty() && savedPlaylists.isEmpty() && history.size < 5 }

    companion object {
        /** The library as an account may have it: songs that are files on this phone mean nothing elsewhere. */
        fun clean(d: LibraryData): LibraryData {
            val gone = d.liked.filter { it.isLocal }.mapTo(HashSet()) { it.id }
            return d.copy(
                liked = d.liked.filterNot { it.isLocal }, likedAt = if (gone.isEmpty()) d.likedAt else d.likedAt - gone, local = emptyList(), trash = emptyList(), queues = emptyList(), sessions = emptyList(), later = d.later.filterNot { it.isLocal },
                // What a rule finds every phone finds for itself.
                before = emptyList(), first = emptyMap(), notes = if (d.notes.values.any { it.song.isLocal }) d.notes.filterValues { !it.song.isLocal } else d.notes, lines = d.lines.filterNot { it.song.isLocal },
                playlists = d.playlists.map { p -> if (p.rule != null) p.copy(songs = emptyList()) else if (p.songs.any { it.isLocal }) p.copy(songs = p.songs.filterNot { it.isLocal }) else p },
                history = d.history.filterNot { it.song.isLocal }, blocked = d.blocked.filterNot { it.isLocal },
                downloads = (d.downloads + d.elsewhere).filterNot { it.isLocal }.distinctBy { it.id }, elsewhere = emptyList(),
            )
        }

        /** The other way: [new] comes from the account, [old] is what this phone has, whose own files stay where they were. */
        fun settle(old: LibraryData, new: LibraryData): LibraryData {
            fun put(own: List<Song>, into: List<Song>): List<Song> {
                if (own.none { it.isLocal }) return into
                val out = into.toMutableList(); own.forEachIndexed { i, s -> if (s.isLocal) out.add(i.coerceAtMost(out.size), s) }
                return out
            }
            val mine = old.playlists.associateBy { it.id }; val here = old.downloads.mapTo(HashSet()) { it.id }
            val localLikes = old.liked.filter { it.isLocal }.mapTo(HashSet()) { it.id }
            return new.copy(
                liked = put(old.liked, new.liked), likedAt = new.likedAt + old.likedAt.filterKeys { it in localLikes }, local = old.local,
                playlists = new.playlists.map { p -> val o = mine[p.id]; if (p.rule != null) p.copy(songs = if (o?.rule == p.rule) o.songs else com.mouara.music.data.Rules.songs(p.rule, new)) else if (o != null) p.copy(songs = put(o.songs, p.songs)) else p },
                before = old.before, first = old.first, notes = new.notes + old.notes.filterValues { it.song.isLocal }, lines = new.lines + old.lines.filter { it.song.isLocal },
                history = if (old.history.none { it.song.isLocal }) new.history else (new.history + old.history.filter { it.song.isLocal }).sortedByDescending { it.at }.take(HISTORY),
                blocked = new.blocked + old.blocked.filter { it.isLocal },
                // Whether a file is here only this phone knows.
                trash = old.trash, queues = old.queues, sessions = old.sessions, later = new.later + old.later.filter { it.isLocal },
                downloads = old.downloads, elsewhere = new.downloads.filterNot { it.id in here },
            )
        }

        const val HISTORY = 3000
    }
}

/**
 * [Saved] as text for the database: every song once, everything else by its number, zipped. The free plan holds 1 GB for all
 * together, so one account gets [ROOM]; what does not fit is left out from the oldest history on.
 */
object Pack {
    const val FORMAT = 3
    /** Characters of base64, about 500 kB zipped. The same number stands in firebase/make_rules.py. */
    const val ROOM = 700_000

    @Serializable
    private data class Sheet(
        val v: Int = 1,
        val songs: List<Song> = emptyList(),
        val liked: List<Int> = emptyList(), val likedAt: List<Long> = emptyList(),
        val lists: List<Listing> = emptyList(),
        val plays: List<List<Long>> = emptyList(),
        val downloads: List<Int> = emptyList(), val blocked: List<Int> = emptyList(),
        val albums: List<Album> = emptyList(), val artists: List<Artist> = emptyList(), val saved: List<Playlist> = emptyList(),
        val searches: List<String> = emptyList(), val identified: List<Identified> = emptyList(),
        val stats: Stats = Stats(), val marks: Map<String, List<Long>> = emptyMap(),
        val blockedArtists: List<String> = emptyList(), val pins: List<String> = emptyList(),
        val prefs: Map<String, String> = emptyMap(),
        // format 2
        val tweaks: Map<String, com.mouara.music.data.SongTweak> = emptyMap(), val places: Map<String, Long> = emptyMap(), val later: List<Int> = emptyList(),
        // format 3
        val notes: List<NoteRow> = emptyList(), val lines: List<LineRow> = emptyList(), val folders: Map<String, String> = emptyMap(), val archived: List<String> = emptyList(),
    )
    @Serializable
    private data class NoteRow(val s: Int, val stars: Int = 0, val tags: List<String> = emptyList(), val text: String = "", val at: Long = 0)
    @Serializable
    private data class LineRow(val s: Int, val text: String, val ms: Long, val at: Long)

    @Serializable
    private data class Listing(val id: String, val name: String, val songs: List<Int>, val source: String = "mouara", val ref: String = "", val made: Long = 0, val at: Long = 0,
        val about: String = "", val locked: Boolean = false, val rule: com.mouara.music.data.SmartRule? = null, val grow: List<String> = emptyList()) { val plain: Boolean get() = about.isEmpty() && !locked && rule == null && grow.isEmpty() }

    /** Written by a newer Mouara: reading it with this one would lose what this one does not know. */
    class Newer : Exception()
    class TooLarge : Exception()

    fun write(s: Saved): String {
        val songs = LinkedHashMap<String, Pair<Int, Song>>()
        fun n(x: Song): Int { val old = songs[x.id]; if (old != null) { if (old.second.thumbnail == null && x.thumbnail != null) songs[x.id] = old.first to x; return old.first }; songs[x.id] = songs.size to x; return songs.size - 1 }
        val d = s.library
        val lists = d.playlists.map { p -> Listing(p.id, p.name, p.songs.map(::n), p.source, p.sourceRef, p.createdAt, p.updatedAt, p.about, p.locked, p.rule, p.grow) }
        // Older versions know nothing of these and would drop them for everybody. They only have to be kept out once there are any.
        val three = d.notes.isNotEmpty() || d.lines.isNotEmpty() || d.folders.isNotEmpty() || d.archived.isNotEmpty() || lists.any { !it.plain } || d.tweaks.values.any { it.words != 0 || it.source.isNotEmpty() }
        val sheet = Sheet(
            v = if (three) 3 else if (d.tweaks.isEmpty() && d.places.isEmpty() && d.later.isEmpty()) 1 else 2,
            notes = d.notes.values.map { NoteRow(n(it.song), it.stars, it.tags, it.text, it.at) }, lines = d.lines.map { LineRow(n(it.song), it.text, it.ms, it.at) }, folders = d.folders, archived = d.archived, tweaks = d.tweaks, places = d.places, later = d.later.map(::n),
            liked = d.liked.map(::n), likedAt = d.liked.map { d.likedAt[it.id] ?: 0L },
            lists = lists,
            plays = d.history.map { listOf(n(it.song).toLong(), it.at, it.ms) },
            downloads = d.downloads.map(::n), blocked = d.blocked.map(::n),
            albums = d.albums, artists = d.artists, saved = d.savedPlaylists, searches = d.searches, identified = d.identified, stats = d.stats, marks = d.marks,
            blockedArtists = d.blockedArtists, pins = d.pins, prefs = s.prefs,
        ).copy(songs = songs.values.map { it.second })
        val o = ByteArrayOutputStream(); GZIPOutputStream(o).use { it.write(Net.json.encodeToString(Sheet.serializer(), sheet).toByteArray()) }
        return Base64.getEncoder().encodeToString(o.toByteArray())
    }

    fun read(text: String): Saved {
        val raw = GZIPInputStream(ByteArrayInputStream(Base64.getDecoder().decode(text))).use { it.readBytes() }.decodeToString()
        val x = Net.json.decodeFromString(Sheet.serializer(), raw)
        if (x.v > FORMAT) throw Newer()
        fun at(i: Int) = x.songs.getOrNull(i)
        val liked = x.liked.mapIndexedNotNull { i, n -> at(n)?.let { it to (x.likedAt.getOrNull(i) ?: 0L) } }
        return Saved(
            LibraryData(
                liked = liked.map { it.first }, likedAt = liked.associate { it.first.id to it.second },
                playlists = x.lists.map { l -> LocalPlaylist(l.id, l.name, l.songs.mapNotNull(::at), l.source, l.ref, l.made, l.at, l.about, l.locked, l.rule, l.grow) },
                notes = x.notes.mapNotNull { r -> at(r.s)?.let { it.id to com.mouara.music.data.SongNote(it, r.stars, r.tags, r.text, r.at) } }.toMap(), lines = x.lines.mapNotNull { r -> at(r.s)?.let { com.mouara.music.data.KeptLine(it, r.text, r.ms, r.at) } },
                folders = x.folders, archived = x.archived,
                history = x.plays.mapNotNull { p -> if (p.size < 3) null else at(p[0].toInt())?.let { PlayEvent(it, p[1], p[2]) } },
                downloads = x.downloads.mapNotNull(::at), blocked = x.blocked.mapNotNull(::at),
                albums = x.albums, artists = x.artists, savedPlaylists = x.saved, searches = x.searches, identified = x.identified, stats = x.stats, marks = x.marks,
                blockedArtists = x.blockedArtists, pins = x.pins, tweaks = x.tweaks, places = x.places, later = x.later.mapNotNull(::at),
            ),
            x.prefs,
        )
    }

    /** As much of [s] as there is room for, exactly as it will come back from the account, with its text. */
    fun fit(s: Saved, room: Int = ROOM): Pair<Saved, String> {
        val steps = sequence {
            yield(s)
            for (n in listOf(2000, 1200, 600, 200, 0)) if (s.library.history.size > n) yield(s.copy(library = s.library.copy(history = s.library.history.take(n))))
            // Thousands of liked songs: their covers can be found again, the songs themselves could not.
            val d = s.library.copy(history = emptyList(), identified = emptyList())
            fun bare(l: List<Song>) = l.map { it.copy(thumbnail = null) }
            yield(s.copy(library = d.copy(liked = bare(d.liked), playlists = d.playlists.map { it.copy(songs = bare(it.songs)) }, downloads = bare(d.downloads))))
        }
        for (x in steps) { val t = write(x); if (t.length <= room) return read(t) to t }
        throw TooLarge()
    }
}
