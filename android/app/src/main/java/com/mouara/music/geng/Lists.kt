package com.mouara.music.geng

import com.mouara.music.data.LibraryData
import com.mouara.music.yt.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A playlist somebody lets the gang see. Its songs are kept apart and fetched when it is opened. */
@Serializable
data class SharedList(val name: String = "", val count: Int = 0, val covers: List<String> = emptyList(), val at: Long = 0)

/** A playlist that belongs to the whole gang. */
@Serializable
data class GangList(val name: String = "", val by: String = "", val at: Long = 0)

/** What somebody listens to most, for comparing and mixing. Names and weights only, no history. */
@Serializable
data class Taste(val artists: List<Liking> = emptyList(), val songs: List<Song> = emptyList(), val week: List<Played> = emptyList(), val weekMs: Long = 0, val at: Long = 0) {
    @Serializable data class Liking(val name: String, val w: Long)
    @Serializable data class Played(val song: Song, val n: Int)
}

class Lists(private val client: GengClient) {
    private val cloud = client.cloud

    // ---------------------------------------------------------------- what friends share

    fun of(g: String, u: String): Flow<Map<String, SharedList>> = cloud.watch("lists/$g/$u").orNull().map { it.children<SharedList>().entries.sortedByDescending { e -> e.value.at }.associate { e -> e.key to e.value } }
    suspend fun songs(g: String, u: String, id: String): List<Song> = cloud.get("listSongs/$g/$u/$id").songs()
    fun follow(g: String, u: String, id: String): Flow<List<Song>?> = cloud.watch("listSongs/$g/$u/$id").orNull().map { it?.songs() }

    private fun JsonElement?.songs(): List<Song> = this.read<List<Song>>().orEmpty()

    /** What was written last, by gang and playlist, so that only changes are written again. */
    private val sent = HashMap<String, Map<String, Int>>()

    /** Lets every gang see these playlists, and no others. */
    suspend fun share(lists: Map<String, Pair<String, List<Song>>>) {
        val u = client.me ?: return
        val clean = lists.mapValues { (_, l) -> l.first to l.second.mapNotNull { it.shareable() }.take(MOST) }.filterValues { it.second.isNotEmpty() }
        val now = clean.mapValues { it.value.hashCode() }
        client.gangs.value.orEmpty().keys.forEach { g ->
            // After a new start this phone does not know what is there: compare with what the gang has.
            val old = sent["$u/$g"] ?: (cloud.get("lists/$g/$u") as? JsonObject)?.keys.orEmpty().associateWith { 0 }
            if (old == now) { sent["$u/$g"] = now; return@forEach }
            (old.keys - now.keys).takeIf { it.isNotEmpty() }?.let { gone -> cloud.put(gone.flatMap { listOf("lists/$g/$u/$it", "listSongs/$g/$u/$it") }.associateWith { null }) }
            clean.filterKeys { old[it] != now[it] }.forEach { (id, l) ->
                cloud.put(mapOf(
                    "lists/$g/$u/$id" to SharedList(l.first.take(80), l.second.size, l.second.mapNotNull { it.thumbnail }.distinct().take(4)).tree().with("at" to Cloud.NOW),
                    "listSongs/$g/$u/$id" to com.mouara.music.core.Net.json.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(Song.serializer()), l.second),
                ))
            }
            sent["$u/$g"] = now
        }
    }

    // ---------------------------------------------------------------- playlists of the gang

    fun gang(g: String): Flow<Map<String, GangList>> = cloud.watch("together/$g").orNull().map { it.children<GangList>().entries.sortedByDescending { e -> e.value.at }.associate { e -> e.key to e.value } }
    fun gangSongs(g: String, id: String): Flow<List<Queued>?> = cloud.watch("togetherSongs/$g/$id").orNull().map { e -> e.children<Slot>().map { Queued(it.key, it.value) }.sortedWith(compareBy({ it.slot.rank }, { it.key })) }

    suspend fun newGangList(g: String, name: String): String {
        val id = cloud.newKey()
        cloud.put(mapOf("together/$g/$id" to GangList(name.trim().take(60), client.me.orEmpty()).tree().with("at" to Cloud.NOW)))
        return id
    }

    /** Returns how many were new. */
    suspend fun addToGangList(g: String, id: String, songs: List<Song>): Int {
        val have = cloud.get("togetherSongs/$g/$id").children<Slot>().values
        val new = songs.mapNotNull { it.shareable() }.distinctBy { it.id }.filter { s -> have.none { it.song.id == s.id } }.take(MOST)
        val from = have.maxOfOrNull { it.rank } ?: 0.0
        if (new.isNotEmpty()) cloud.put(new.mapIndexed { i, s -> "togetherSongs/$g/$id/${cloud.newKey()}" to Slot(s, client.me.orEmpty(), from + 1000.0 * (i + 1)).tree() }.toMap())
        return new.size
    }

    suspend fun removeFromGangList(g: String, id: String, key: String) = cloud.put(mapOf("togetherSongs/$g/$id/$key" to null))
    suspend fun renameGangList(g: String, id: String, name: String) = cloud.put(mapOf("together/$g/$id/name" to JsonPrimitive(name.trim().take(60))))
    suspend fun deleteGangList(g: String, id: String) = cloud.put(mapOf("together/$g/$id" to null, "togetherSongs/$g/$id" to null))

    // ---------------------------------------------------------------- taste

    fun tastes(g: String): Flow<Map<String, Taste>> = cloud.watch("taste/$g").orNull().map { it.children<Taste>() }.distinctUntilChanged()

    private var tasteSent = 0
    suspend fun tellTaste(t: Taste) {
        val u = client.me ?: return; val g = client.gangs.value.orEmpty().keys
        val h = (t.copy(at = 0).hashCode() * 31 + g.hashCode()) * 31 + u.hashCode()
        if (h == tasteSent || g.isEmpty()) return
        cloud.put(g.associate { "taste/$it/$u" to t.tree().with("at" to Cloud.NOW) })
        tasteSent = h
    }

    companion object { const val MOST = 400 }
}

/** Two people's music, put side by side. Pure sums, so they can be checked. */
object Match {
    private const val WEEK = 7L * 24 * 3600_000

    fun taste(d: LibraryData, now: Long): Taste {
        val recent = d.history.filter { now - it.at < WEEK && !it.song.isLocal }
        val loved = d.history.asSequence().map { it.song }.filterNot { it.isLocal }.groupingBy { it.id }.eachCount()
        val byId = (d.liked + d.history.map { it.song }).filterNot { it.isLocal }.associateBy { it.id }
        return Taste(
            artists = d.stats.artistMs.entries.filter { it.key.isNotBlank() && it.value > 60_000 }.sortedByDescending { it.value }.take(40).map { Taste.Liking(it.key.take(80), it.value / 1000) },
            songs = byId.values.sortedByDescending { (loved[it.id] ?: 0) + if (d.likedAt.containsKey(it.id)) 3 else 0 }.take(40).mapNotNull { it.shareable() },
            week = recent.filter { it.ms > 30_000 }.groupBy { it.song.id }.values.sortedByDescending { it.size }.take(20).mapNotNull { l -> l[0].song.shareable()?.let { Taste.Played(it, l.size) } },
            weekMs = recent.sumOf { it.ms },
        )
    }

    /** 0-100. Null while one of the two has not listened to enough to say anything. */
    fun percent(a: Taste, b: Taste): Int? {
        if (a.artists.size < 3 || b.artists.size < 3) return null
        val x = weights(a); val y = weights(b)
        val dot = x.entries.sumOf { (k, v) -> v * (y[k] ?: 0.0) }
        val cos = dot / (sqrt(x.values.sumOf { it * it }) * sqrt(y.values.sumOf { it * it }))
        val share = (x.keys intersect y.keys).size.toDouble() / min(x.size, y.size)
        return ((cos * 0.6 + share * 0.4) * 100).roundToInt().coerceIn(0, 100)
    }

    /** The root takes the edge off somebody who plays one artist all day. */
    private fun weights(t: Taste) = t.artists.groupBy { it.name.lowercase().trim() }.mapValues { (_, l) -> sqrt(l.sumOf { it.w }.toDouble()) }

    fun common(a: Taste, b: Taste): List<String> { val y = weights(b); return weights(a).entries.filter { it.key in y }.sortedByDescending { it.value * y.getValue(it.key) }.map { e -> a.artists.first { it.name.lowercase().trim() == e.key }.name } }

    /** Songs of both, in turn; what both like comes first. */
    fun blend(a: Taste, b: Taste, most: Int = 50): List<Song> {
        val both = a.songs.filter { s -> b.songs.any { it.id == s.id } }
        val x = a.songs - both.toSet(); val y = b.songs.filter { s -> both.none { it.id == s.id } }
        return (both + (0 until maxOf(x.size, y.size)).flatMap { listOfNotNull(x.getOrNull(it), y.getOrNull(it)) }).distinctBy { it.id }.take(most)
    }

    /** The gang's week: how often each song was played, by all together. */
    fun chart(all: Map<String, Taste>, now: Long): List<Pair<Song, Map<String, Int>>> {
        val fresh = all.filterValues { now - it.at < WEEK }
        return fresh.flatMap { (u, t) -> t.week.map { Triple(it.song, u, it.n) } }.groupBy { it.first.id }.values
            .map { l -> l[0].first to l.associate { it.second to it.third } }
            // Songs that several people play count for more than one played over and over by one.
            .sortedWith(compareByDescending<Pair<Song, Map<String, Int>>> { it.second.size }.thenByDescending { it.second.values.sum() }.thenBy { it.first.title }).take(20)
    }
}
