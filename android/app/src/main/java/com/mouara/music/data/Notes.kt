package com.mouara.music.data

import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.yt.Song
import kotlinx.serialization.Serializable
import java.text.Collator
import kotlin.random.Random

/** What the listener wrote about one song. The song stands with it, so it can be listed even when it is nowhere else in the library. */
@Serializable
data class SongNote(val song: Song, val stars: Int = 0, val tags: List<String> = emptyList(), val text: String = "", val at: Long = 0) {
    val empty: Boolean get() = stars == 0 && tags.isEmpty() && text.isBlank()
    /** The same words about the same song, whatever its cover is today. */
    fun same(o: SongNote?) = o != null && stars == o.stars && tags == o.tags && text == o.text
}

/** A line of lyrics worth keeping, with its moment in the song. */
@Serializable
data class KeptLine(val song: Song, val text: String, val ms: Long, val at: Long = System.currentTimeMillis()) { val key: String get() = "${song.id} $ms $text" }

/** One condition of a list that fills itself. */
@Serializable
data class Want(val what: String, val value: String = "")

/** How a playlist fills itself: what its songs must be, in which order, and how many. */
@Serializable
data class SmartRule(val wants: List<Want> = emptyList(), val any: Boolean = false, val order: String = "recent", val limit: Int = 100)

object Rules {
    private const val DAY = 24 * 3600_000L

    enum class Value { None, Number, Text, Tag }
    class Kind(val key: String, val icon: Int, val name: String, val value: Value, val start: String = "", val say: (String) -> String)

    val kinds: List<Kind> get() = listOf(
        Kind("liked", R.drawable.ic_heart, tr("Lagu disukai", "Liked"), Value.None) { tr("Disukai", "Liked") },
        Kind("notliked", R.drawable.ic_heart_off, tr("Belum disukai", "Not liked yet"), Value.None) { tr("Belum disukai", "Not liked yet") },
        Kind("saved", R.drawable.ic_download, tr("Dalam telefon", "On the phone"), Value.None) { tr("Dalam telefon", "On the phone") },
        Kind("stars", R.drawable.ic_star, tr("Bintang sekurang-kurangnya", "Stars, at least"), Value.Number, "4") { tr("$it bintang ke atas", "$it stars or more") },
        Kind("tag", R.drawable.ic_tag, tr("Ada tag", "Has the tag"), Value.Tag) { "#$it" },
        Kind("artist", R.drawable.ic_mic_vocal, tr("Nama artis ada", "Artist contains"), Value.Text) { tr("Artis: $it", "Artist: $it") },
        Kind("title", R.drawable.ic_type, tr("Tajuk ada", "Title contains"), Value.Text) { tr("Tajuk: $it", "Title: $it") },
        Kind("plays", R.drawable.ic_trending_up, tr("Didengar sekurang-kurangnya", "Played at least"), Value.Number, "5") { tr("Didengar $it kali ke atas", "Played $it times or more") },
        Kind("fewplays", R.drawable.ic_gauge, tr("Didengar paling banyak", "Played at most"), Value.Number, "2") { tr("Didengar $it kali atau kurang", "Played $it times or less") },
        Kind("heard", R.drawable.ic_clock, tr("Didengar dalam (hari)", "Heard in the last (days)"), Value.Number, "30") { tr("Didengar dalam $it hari", "Heard in the last $it days") },
        Kind("unheard", R.drawable.ic_hourglass, tr("Tak didengar selama (hari)", "Not heard for (days)"), Value.Number, "30") { tr("Tak didengar $it hari", "Not heard for $it days") },
        Kind("newlike", R.drawable.ic_calendar, tr("Baru disukai dalam (hari)", "Liked in the last (days)"), Value.Number, "30") { tr("Disukai dalam $it hari", "Liked in the last $it days") },
        Kind("short", R.drawable.ic_timer, tr("Lebih pendek daripada (minit)", "Shorter than (minutes)"), Value.Number, "3") { tr("Bawah $it minit", "Under $it minutes") },
        Kind("long", R.drawable.ic_timer_reset, tr("Lebih panjang daripada (minit)", "Longer than (minutes)"), Value.Number, "5") { tr("Atas $it minit", "Over $it minutes") },
        Kind("from", R.drawable.ic_calendar, tr("Tahun mulai", "Year from"), Value.Number, "2000") { tr("Tahun $it ke atas", "From $it on") },
        Kind("to", R.drawable.ic_calendar, tr("Tahun hingga", "Year until"), Value.Number, "2009") { tr("Tahun $it ke bawah", "Until $it") },
    )
    fun say(w: Want): String = kinds.firstOrNull { it.key == w.what }?.say?.invoke(w.value) ?: w.what
    fun say(r: SmartRule): String = if (r.wants.isEmpty()) tr("Semua lagu dalam pustaka", "Every song in the library") else r.wants.joinToString(if (r.any) tr(" atau ", " or ") else " · ") { say(it) }

    val orders: List<Pair<String, String>> get() = listOf(
        "recent" to tr("Baru didengar dahulu", "Last heard first"), "plays" to tr("Paling kerap dahulu", "Most played first"), "stars" to tr("Bintang tertinggi dahulu", "Most stars first"), "liked" to tr("Baru disukai dahulu", "Last liked first"),
        "title" to tr("Tajuk A-Z", "Title A-Z"), "artist" to tr("Artis A-Z", "Artist A-Z"), "random" to tr("Rawak, baharu setiap hari", "Random, new every day"),
    )

    /** Every song the library knows, once. Lists that fill themselves do not feed each other. */
    fun pool(d: LibraryData): Collection<Song> {
        val m = LinkedHashMap<String, Song>()
        fun put(l: List<Song>) = l.forEach { s -> val o = m[s.id]; if (o == null || (o.year == null && s.year != null)) m[s.id] = s }
        put(d.liked); put(d.downloads); put(d.local); put(d.later); d.playlists.forEach { if (it.rule == null) put(it.songs) }; d.history.forEach { put(listOf(it.song)) }; d.notes.values.forEach { put(listOf(it.song)) }
        return m.values
    }

    fun songs(r: SmartRule, d: LibraryData, now: Long = System.currentTimeMillis()): List<Song> {
        val last = HashMap<String, Long>(); d.history.forEach { e -> if (e.at > (last[e.song.id] ?: 0L)) last[e.song.id] = e.at }
        val here = d.downloads.mapTo(HashSet()) { it.id }; val blocked = d.blocked.mapTo(HashSet()) { it.id }; val no = d.blockedArtists.mapTo(HashSet()) { it.lowercase() }
        fun plays(s: Song) = d.stats.songPlays[s.id] ?: 0
        fun ok(w: Want, s: Song): Boolean {
            val n = w.value.toIntOrNull()
            return when (w.what) {
                "liked" -> s.id in d.likedAt; "notliked" -> s.id !in d.likedAt; "saved" -> s.isLocal || s.id in here
                "stars" -> (d.notes[s.id]?.stars ?: 0) >= (n ?: 1)
                "tag" -> d.notes[s.id]?.tags?.any { it.equals(w.value, true) } == true
                "artist" -> w.value.isNotBlank() && s.artistText.contains(w.value.trim(), true); "title" -> w.value.isNotBlank() && s.title.contains(w.value.trim(), true)
                "plays" -> plays(s) >= (n ?: 1); "fewplays" -> plays(s) <= (n ?: 0)
                "heard" -> now - (last[s.id] ?: 0L) <= (n ?: 30) * DAY; "unheard" -> now - (last[s.id] ?: 0L) > (n ?: 30) * DAY
                "newlike" -> now - (d.likedAt[s.id] ?: 0L) <= (n ?: 30) * DAY
                "short" -> s.durationSec != null && s.durationSec < (n ?: 3) * 60; "long" -> s.durationSec != null && s.durationSec > (n ?: 5) * 60
                "from" -> yearOf(s)?.let { it >= (n ?: 0) } == true; "to" -> yearOf(s)?.let { it <= (n ?: 9999) } == true
                // Written by a newer Mouara: what is not understood does not shut anything out.
                else -> !r.any
            }
        }
        val hits = pool(d).filter { s -> s.id !in blocked && s.artists.none { it.name.lowercase() in no } && (r.wants.isEmpty() || if (r.any) r.wants.any { ok(it, s) } else r.wants.all { ok(it, s) }) }
        val by = Collator.getInstance().apply { strength = Collator.PRIMARY }
        val set = when (r.order) {
            "plays" -> hits.sortedByDescending { plays(it) }; "stars" -> hits.sortedByDescending { d.notes[it.id]?.stars ?: 0 }; "liked" -> hits.sortedByDescending { d.likedAt[it.id] ?: 0L }
            "title" -> hits.sortedWith { a, b -> by.compare(a.title, b.title) }; "artist" -> hits.sortedWith { a, b -> by.compare(a.artistText, b.artistText) }
            // In an order of its own first, so that one more song does not shuffle all the others anew.
            "random" -> hits.sortedBy { Random(it.id.hashCode() * 31L + now / DAY).nextInt() }
            else -> hits.sortedByDescending { last[it.id] ?: 0L }
        }
        return if (r.limit > 0) set.take(r.limit) else set
    }

    private val four = Regex("(19|20)\\d\\d")
    fun yearOf(s: Song): Int? = s.year?.let { four.find(it)?.value?.toIntOrNull() }
}
