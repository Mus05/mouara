package com.mouara.music.data

import com.mouara.music.core.Opt
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.yt.Playlist
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.math.roundToInt
import kotlin.random.Random

/** A radio put together by the listener: from several songs, as familiar as they like, of one decade, or just long enough for the way home. */
object RadioMaker {
    /** [known]: percent of songs that were heard or liked before. [minutes]: 0 goes on for ever. [decade]: 1990, or 0. */
    data class Order(val seeds: List<Song> = emptyList(), val known: Int = 40, val noLiked: Boolean = false, val minutes: Int = 0, val decade: Int = 0) {
        val name: String get() = when {
            seeds.size == 1 -> "Radio · ${seeds[0].title}"
            seeds.isNotEmpty() -> tr("Radio ${seeds.size} pilihan", "Radio from ${seeds.size} picks")
            decade > 0 -> tr("Campuran ${decade}an", "${decade}s mix")
            else -> tr("Campuran kau", "Your mix")
        } + if (minutes > 0) " · $minutes " + tr("minit", "min") else ""
    }

    private const val DAY = 24 * 3600_000L
    fun inDecade(s: Song, d: Int) = d == 0 || Rules.yearOf(s)?.let { it / 10 * 10 == d } == true

    suspend fun build(o: Order, d: LibraryData, have: Set<String> = emptySet(), now: Long = System.currentTimeMillis()): List<Song> = coroutineScope {
        val pool = Rules.pool(d).filter { !it.isLocal && inDecade(it, o.decade) }; val r = Random(now)
        val from = o.seeds.ifEmpty { favourites(d, pool, r) }.shuffled(r).take(5)
        val near = from.map { s -> async { runCatching { YouTube.radio(s.id).songs }.getOrDefault(emptyList()) } }.awaitAll().toMutableList()
        // A decade with little of it in the library: what others put together of it.
        if (o.decade > 0 && near.sumOf { l -> l.count { inDecade(it, o.decade) } } < 25) near += runCatching {
            YouTube.search("${if (o.decade < 2000) "${o.decade % 100}s" else "${o.decade}s"} hits", SearchFilter.Playlists).items.filterIsInstance<Playlist>().take(2).flatMap { YouTube.playlist(it.id).songs }.shuffled(r)
        }.getOrDefault(emptyList())
        // Without internet there is still what one has.
        pick(o, d, near, pool, have, r)
    }

    private fun favourites(d: LibraryData, pool: List<Song>, r: Random): List<Song> { val n = d.stats.songPlays; return pool.filter { it.id in d.likedAt || (n[it.id] ?: 0) > 1 }.ifEmpty { pool }.sortedByDescending { (n[it.id] ?: 0) + r.nextInt(6) }.take(12) }

    /** Puts known and new songs together in the wanted measure. [near]: what YouTube plays around each seed, in its order. */
    internal fun pick(o: Order, d: LibraryData, near: List<List<Song>>, pool: List<Song>, have: Set<String>, r: Random): List<Song> {
        val heard = d.stats.songPlays.keys + d.likedAt.keys + d.history.map { it.song.id }; val blocked = d.blocked.mapTo(HashSet()) { it.id }; val no = d.blockedArtists.mapTo(HashSet()) { it.lowercase() }
        fun ok(s: Song) = s.id !in have && s.id !in blocked && s.artists.none { it.name.lowercase() in no } && inDecade(s, o.decade) && !(o.noLiked && s.id in d.likedAt) && !(Prefs.hideExplicit.value && s.explicit) && !(Prefs.hideVideos.value && s.isVideo)
        // One from each seed in turn, so no single one takes over.
        val all = LinkedHashMap<String, Song>(); for (i in 0 until (near.maxOfOrNull { it.size } ?: 0)) near.forEach { l -> l.getOrNull(i)?.let { if (ok(it)) all.putIfAbsent(it.id, it) } }
        val fresh = ArrayDeque(all.values.filter { it.id !in heard }); val known = LinkedHashMap<String, Song>(); all.values.filter { it.id in heard }.forEach { known[it.id] = it }
        // The library itself: first the artists around here, then anything of one's own.
        val who = (o.seeds + all.values).mapNotNullTo(HashSet()) { it.artists.firstOrNull()?.name?.lowercase() }
        val own = pool.filter { ok(it) && it.id in heard }.shuffled(r); (own.filter { it.artists.firstOrNull()?.name?.lowercase() in who } + if (o.seeds.isEmpty()) own else emptyList()).forEach { known.putIfAbsent(it.id, it) }
        val old = ArrayDeque(known.values)
        val out = ArrayList<Song>(); val most = if (o.minutes > 0) 200 else 40; val goal = o.minutes * 60; var sec = 0; var debt = 0.0
        o.seeds.filter { it.id !in have && !(o.noLiked && it.id in d.likedAt) && inDecade(it, o.decade) }.take(if (o.minutes > 0) 3 else 5).forEach { s -> old.removeAll { it.id == s.id }; fresh.removeAll { it.id == s.id }; if (have.isEmpty()) { out += s; sec += s.durationSec ?: 210 } }
        var last = out.lastOrNull()?.artists?.firstOrNull()?.name
        fun next(l: ArrayDeque<Song>): Song? { if (l.isEmpty()) return null; val i = l.take(6).indexOfFirst { it.artists.firstOrNull()?.name != last }.coerceAtLeast(0); return l.removeAt(i) }
        while (out.size < most && (goal == 0 || sec < goal - 60)) {
            debt += o.known / 100.0
            val s = (if (debt >= 0.999) { debt -= 1; next(old) ?: next(fresh) } else next(fresh) ?: if (o.known > 0) next(old) else null) ?: break
            // The last one should not run far over the time.
            val len = s.durationSec ?: 210; if (goal > 0 && sec + len > goal + 90 && out.isNotEmpty()) { if (out.size > 150 || (old.isEmpty() && fresh.isEmpty())) break; continue }
            out += s; sec += len; last = s.artists.firstOrNull()?.name
        }
        return out
    }

    fun seconds(l: List<Song>) = l.sumOf { it.durationSec ?: 210 }

    /** Songs of the artists one hears most that were never played here. By artist, the most heard first. */
    suspend fun unheard(d: LibraryData, artists: Int = 8): List<Pair<String, List<Song>>> = coroutineScope {
        val ids = HashMap<String, String>(); (d.history.asSequence().map { it.song } + d.liked).forEach { s -> s.artists.firstOrNull()?.let { a -> a.id?.let { ids.putIfAbsent(a.name, it) } } }; d.artists.forEach { ids.putIfAbsent(it.title, it.id) }
        val heard = d.stats.songPlays.keys + d.likedAt.keys + Library.firsts(d).keys + d.history.map { it.song.id }; val names = heardNames(d)
        d.stats.artistMs.entries.sortedByDescending { it.value }.map { it.key }.filter { it in ids }.ifEmpty { d.artists.map { it.title } }.take(artists).map { n -> async {
            val songs = runCatching {
                val p = YouTube.artist(ids.getValue(n)); val top = p.shelves.firstOrNull { x -> x.items.firstOrNull() is Song }
                val more = top?.moreBrowseId?.takeIf { it.startsWith("VL") }?.let { id -> runCatching { YouTube.playlist(id.removePrefix("VL")).songs }.getOrNull() }
                more ?: top?.items?.filterIsInstance<Song>().orEmpty()
            }.getOrDefault(emptyList())
            n to songs.filter { it.id !in heard && (it.title.lowercase() to n) !in names }.distinctBy { it.title.lowercase() }.take(20)
        } }.awaitAll().filter { it.second.isNotEmpty() }
    }
    /** The same song has another id as a video or on another album. */
    private fun heardNames(d: LibraryData) = (d.history.asSequence().map { it.song } + d.liked).mapNotNullTo(HashSet()) { s -> s.artists.firstOrNull()?.name?.let { s.title.lowercase() to it } }

    // ---------------------------------------------------------------- other recordings of one song
    enum class Kind { Live, Acoustic, Cover, Remix, Karaoke }
    fun label(k: Kind) = when (k) { Kind.Live -> tr("Langsung", "Live"); Kind.Acoustic -> tr("Akustik", "Acoustic"); Kind.Cover -> tr("Nyanyian orang lain", "Covers"); Kind.Remix -> "Remix"; Kind.Karaoke -> "Karaoke" }
    private val signs = mapOf(Kind.Karaoke to Regex("karaoke|minus one|instrumental", RegexOption.IGNORE_CASE), Kind.Acoustic to Regex("acoustic|akustik|unplugged|piano version", RegexOption.IGNORE_CASE), Kind.Live to Regex("\\blive\\b|konsert|concert|langsung", RegexOption.IGNORE_CASE), Kind.Remix to Regex("remix|\\bmix\\b|sped up|slowed|nightcore", RegexOption.IGNORE_CASE), Kind.Cover to Regex("cover|tribute", RegexOption.IGNORE_CASE))

    private fun plain(s: String) = s.lowercase().replace(Regex("[(\\[].*?[)\\]]"), " ").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    /** What kind of recording [x] is of [s]; null when it is another song or the very same one. */
    internal fun kindOf(s: Song, x: Song): Kind? {
        val t = plain(s.title); if (x.id == s.id || t.isEmpty() || !(" " + x.title.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ") + " ").contains(" $t ")) return null
        signs.forEach { (k, r) -> if (r.containsMatchIn(x.title) && !r.containsMatchIn(s.title)) return k }
        val who = s.artists.map { plain(it.name) }.toSet()
        return if (x.artists.isNotEmpty() && x.artists.none { a -> plain(a.name).let { n -> who.any { it == n || it in n || n in it } } } && !x.title.contains(s.artists.firstOrNull()?.name.orEmpty().ifEmpty { "\u0000" }, true) && plain(x.title) == t) Kind.Cover else null
    }
    suspend fun versions(s: Song): Map<Kind, List<Song>> = coroutineScope {
        val a = s.artists.firstOrNull()?.name.orEmpty(); val t = s.title.replace(Regex("\\s*[(\\[].*?[)\\]]"), "").ifBlank { s.title }
        val asks = listOf("$t $a live" to SearchFilter.Songs, "$t $a live" to SearchFilter.Videos, "$t $a acoustic" to SearchFilter.Songs, "$t cover" to SearchFilter.Songs, "$t $a cover" to SearchFilter.Videos, "$t $a remix" to SearchFilter.Songs, "$t karaoke" to SearchFilter.Songs)
        val hits = asks.map { (q, f) -> async { runCatching { YouTube.search(q, f).items.filterIsInstance<Song>() }.getOrDefault(emptyList()) } }.awaitAll().flatten().distinctBy { it.id }
        hits.mapNotNull { x -> kindOf(s, x)?.let { it to x } }.groupBy({ it.first }, { it.second }).toSortedMap().mapValues { it.value.take(12) }
    }
}
