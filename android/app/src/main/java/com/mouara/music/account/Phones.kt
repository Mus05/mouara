package com.mouara.music.account

import com.mouara.music.core.Net
import com.mouara.music.core.Pref
import com.mouara.music.core.bool
import com.mouara.music.core.long
import com.mouara.music.core.str
import com.mouara.music.data.LibraryData
import com.mouara.music.data.QueueShot
import com.mouara.music.geng.Cloud
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Where a phone stopped listening. */
data class Stopped(val at: Long, val pos: Long, val title: String, val artist: String)

/** One phone of an account, as the others see it. */
data class Phone(val id: String, val name: String, val at: Long, val app: Int, val stopped: Stopped?)

/**
 * The phones of one account: which there are, what they are called, and where each stopped listening. A phone that is told to
 * leave signs itself out the next time it looks ([visit]); nobody can reach into it from outside.
 */
class Phones(private val store: Store) {
    companion object {
        /** This phone, for as long as Mouara stays on it. */
        private val me = str("acc_device", "")
        val name = str("acc_device_name", "")
        /** The queue goes along to the other phones. */
        val follows = bool("acc_queue", true)
        private val visited = long("acc_visited", 0)
        /** The newest stop of another phone that was already offered here. */
        val offered = long("acc_offered", 0)
        val prefs: List<Pref<*>> get() = listOf(me, name, follows, visited, offered)
        val id: String get() { if (me.value.isBlank()) me.value = "p" + UUID.randomUUID().toString().replace("-", "").take(11); return me.value }
        fun called() = name.value.ifBlank { Saver.phoneName() }.take(40)
        private const val HALF_DAY = 12 * 3600_000L
        /** Characters of a queue on its way. The same number stands in firebase/make_rules.py. */
        const val QUEUE = 40_000

        internal fun pack(q: QueueShot): String? {
            // The songs around the current one first; the rest is what radio finds again anyway.
            for (n in listOf(100, 50, 20, 5)) {
                val from = (q.index - n / 5).coerceAtLeast(0); val cut = q.copy(songs = q.songs.drop(from).take(n), index = q.index - from)
                val o = ByteArrayOutputStream(); GZIPOutputStream(o).use { it.write(Net.json.encodeToString(QueueShot.serializer(), cut).toByteArray()) }
                val t = Base64.getEncoder().encodeToString(o.toByteArray()); if (t.length <= QUEUE) return t
            }
            return null
        }
        internal fun unpack(t: String): QueueShot? = runCatching { Net.json.decodeFromString(QueueShot.serializer(), GZIPInputStream(ByteArrayInputStream(Base64.getDecoder().decode(t))).use { it.readBytes() }.decodeToString()) }.getOrNull()

        private fun JsonElement?.text() = (this as? JsonPrimitive)?.content.orEmpty()
        private fun JsonElement?.number() = (this as? JsonPrimitive)?.content?.toDoubleOrNull()?.toLong() ?: 0L
    }

    private fun at(uid: String) = "devices/$uid/$id"

    /** Says that this phone is here. False: another phone has asked this one to sign out. */
    suspend fun visit(uid: String, now: Long = System.currentTimeMillis()): Boolean {
        val node = store.get(at(uid)) as? JsonObject
        if (node?.get("out").text() == "true") return false
        if (node == null || now - visited.value > HALF_DAY || node["name"].text() != called()) {
            store.put(mapOf("${at(uid)}/name" to JsonPrimitive(called()), "${at(uid)}/at" to Cloud.NOW, "${at(uid)}/app" to JsonPrimitive(com.mouara.music.BuildConfig.VERSION_CODE)))
            visited.value = now
        }
        return true
    }

    /** Last seen first. */
    suspend fun all(uid: String): List<Phone> = (store.get("devices/$uid") as? JsonObject).orEmpty().mapNotNull { (k, v) ->
        val o = v as? JsonObject ?: return@mapNotNull null
        if (o["out"].text() == "true") return@mapNotNull null
        val s = (o["play"] as? JsonObject)?.let { Stopped(it["at"].number(), it["pos"].number(), it["title"].text(), it["artist"].text()) }
        Phone(k, o["name"].text(), o["at"].number(), o["app"].number().toInt(), s)
    }.sortedByDescending { maxOf(it.at, it.stopped?.at ?: 0) }

    suspend fun rename(uid: String, new: String) { name.value = new.trim().take(40); store.put(mapOf("${at(uid)}/name" to JsonPrimitive(called()))) }
    suspend fun sendAway(uid: String, phone: String) = store.put(mapOf("devices/$uid/$phone/out" to JsonPrimitive(true), "devices/$uid/$phone/play" to null, "queues/$uid/$phone" to null))
    /** This phone leaves by itself, or did as it was told. */
    suspend fun leave(uid: String) { visited.value = 0; store.put(mapOf(at(uid) to null, "queues/$uid/$id" to null)) }

    suspend fun tell(uid: String, q: QueueShot) {
        val s = q.songs.getOrNull(q.index) ?: return; if (s.isLocal) return
        val text = pack(q.copy(songs = q.songs.filterNot { it.isLocal }, index = q.songs.take(q.index).count { !it.isLocal })) ?: return
        store.put(mapOf(
            "${at(uid)}/play" to JsonObject(mapOf("at" to Cloud.NOW, "pos" to JsonPrimitive(q.pos), "title" to JsonPrimitive(s.title.take(120)), "artist" to JsonPrimitive(s.artistText.take(120)))),
            "queues/$uid/$id" to JsonPrimitive(text),
        ))
    }
    suspend fun queue(uid: String, phone: String): QueueShot? = store.get("queues/$uid/$phone").text().takeIf { it.isNotEmpty() }?.let(::unpack)

    /** Everything of this account that is kept here, for when the account goes. */
    fun gone(uid: String): Map<String, JsonElement?> = mapOf("devices/$uid" to null, "queues/$uid" to null)
}

/** An older state of the library, as it lies in the account. */
data class Copy(val slot: String, val at: Long, val phone: String, val songs: Int, val lists: Int)

/**
 * Three older copies of what is liked and collected, about a week apart, for the day a playlist is gone and nobody knows since when.
 * Without history and statistics: those would take most of the room, and they are never lost by a slip of the finger.
 */
class Copies(private val store: Store) {
    companion object {
        private val SLOTS = listOf("a", "b", "c")
        private val last = long("acc_copy_at", 0)
        val prefs: List<Pref<*>> get() = listOf(last)
        const val WEEK = 7 * 24 * 3600_000L
        /** Characters. The same number stands in firebase/make_rules.py. */
        const val ROOM = 200_000

        internal fun lean(d: LibraryData) = LibraryData(liked = d.liked, likedAt = d.likedAt, playlists = d.playlists, albums = d.albums, artists = d.artists, savedPlaylists = d.savedPlaylists, pins = d.pins, later = d.later, notes = d.notes, folders = d.folders, archived = d.archived, lines = d.lines)
        private fun JsonElement?.number() = (this as? JsonPrimitive)?.content?.toDoubleOrNull()?.toLong() ?: 0L
    }

    suspend fun all(uid: String): List<Copy> = (store.get("copiesAt/$uid") as? JsonObject).orEmpty().mapNotNull { (k, v) ->
        val o = v as? JsonObject ?: return@mapNotNull null
        Copy(k, o["at"].number(), (o["phone"] as? JsonPrimitive)?.content.orEmpty(), o["songs"].number().toInt(), o["lists"].number().toInt())
    }.sortedByDescending { it.at }

    /** Once a week, over the oldest one. */
    suspend fun keep(uid: String, lib: LibraryData, now: Long = System.currentTimeMillis(), force: Boolean = false): Boolean {
        if (!force && now - last.value < WEEK) return false
        if (lib.liked.isEmpty() && lib.playlists.isEmpty()) return false
        val have = all(uid)
        // Another phone of the account may have done it already.
        if (!force && have.firstOrNull()?.let { now - it.at < WEEK } == true) { last.value = have.first().at; return false }
        val text = try { Pack.fit(Saved(lean(lib)), ROOM).second } catch (_: Pack.TooLarge) { return false }
        val slot = SLOTS.firstOrNull { s -> have.none { it.slot == s } } ?: have.last().slot
        store.put(mapOf("copies/$uid/$slot" to JsonPrimitive(text), "copiesAt/$uid/$slot" to JsonObject(mapOf(
            "at" to Cloud.NOW, "phone" to JsonPrimitive(Phones.called()), "songs" to JsonPrimitive(lib.liked.size), "lists" to JsonPrimitive(lib.playlists.size)))))
        last.value = now
        return true
    }

    suspend fun open(uid: String, slot: String): LibraryData? = (store.get("copies/$uid/$slot") as? JsonPrimitive)?.content?.let { t -> try { Pack.read(t).library } catch (e: CancellationException) { throw e } catch (_: Exception) { null } }

    fun gone(uid: String): Map<String, JsonElement?> = SLOTS.associate { "copies/$uid/$it" to null } + SLOTS.associate { "copiesAt/$uid/$it" to null }
}

/** What an old copy brings back. */
object Bring {
    /** Only what is missing now; nothing that was added since goes away. */
    fun missing(now: LibraryData, old: LibraryData): LibraryData {
        val likes = old.liked.filter { it.id !in now.likedAt }
        val mine = now.playlists.associateBy { it.id }
        val lists = now.playlists.map { p -> val o = old.playlists.firstOrNull { it.id == p.id }; val more = o?.songs.orEmpty().filter { s -> p.songs.none { it.id == s.id } }; if (more.isEmpty()) p else p.copy(songs = p.songs + more, updatedAt = System.currentTimeMillis()) } + old.playlists.filter { it.id !in mine }
        fun <T> plus(a: List<T>, b: List<T>, k: (T) -> String): List<T> { val h = a.mapTo(HashSet(), k); return a + b.filter { k(it) !in h } }
        return now.copy(liked = now.liked + likes, likedAt = now.likedAt + likes.associate { it.id to (old.likedAt[it.id] ?: 0L) }, playlists = lists, albums = plus(now.albums, old.albums) { it.browseId },
            artists = plus(now.artists, old.artists) { it.id }, savedPlaylists = plus(now.savedPlaylists, old.savedPlaylists) { it.id }, later = plus(now.later, old.later) { it.id },
            notes = old.notes + now.notes, folders = old.folders.filterKeys { k -> lists.any { "playlist:${it.id}" == k } || now.savedPlaylists.any { it.key == k } || old.savedPlaylists.any { it.key == k } } + now.folders, lines = plus(now.lines, old.lines) { it.key })
    }

    /** Exactly as it was then. History and everything else that is not in a copy stays. */
    fun instead(now: LibraryData, old: LibraryData): LibraryData = now.copy(liked = old.liked + now.liked.filter { it.isLocal }, likedAt = old.likedAt + now.likedAt.filterKeys { k -> now.liked.any { it.isLocal && it.id == k } },
        playlists = old.playlists, albums = old.albums, artists = old.artists, savedPlaylists = old.savedPlaylists, pins = old.pins, later = old.later,
        // A copy from before 4.2 has none of these; that is no reason to lose what was written since.
        notes = old.notes + now.notes, folders = old.folders.ifEmpty { now.folders }, archived = old.archived, lines = (now.lines + old.lines).distinctBy { it.key })
}
