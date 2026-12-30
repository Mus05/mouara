package com.mouara.music.geng

import com.mouara.music.yt.Song
import com.mouara.music.yt.YtItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Where something is said: a channel of a gang, or between two people. */
data class Place(val gang: String, val channel: String = "", val a: String = "", val b: String = "") {
    val private_: Boolean get() = channel.isEmpty()
    private val pair get() = "${a}_$b"

    internal val chat get() = if (private_) "dms/$pair" else "chat/$gang/$channel"
    internal val reacts get() = if (private_) "dmReacts/$pair" else "reacts/$gang/$channel"
    internal val media get() = if (private_) "dmMedia/$pair" else "media/$gang/$channel"
    internal val typing get() = if (private_) "dmTyping/$pair" else "typing/$gang/$channel"
    /** Under which "read up to here" is kept. */
    internal val mark get() = if (private_) "dm_$pair" else "${gang}_$channel"

    fun other(me: String) = if (a == me) b else a

    companion object {
        /** The same place whichever of the two opens it. */
        fun between(gang: String, x: String, y: String) = Place(gang, a = minOf(x, y), b = maxOf(x, y))
    }
}

/** Something from the app inside a message, to play or open. [songs] come along when it is a playlist only this phone has. */
@Serializable
data class Card(val item: YtItem, val songs: List<Song> = emptyList())

@Serializable
data class Msg(
    val by: String = "",
    val at: Long = 0,
    val text: String = "",
    /** Key of the message this one answers. */
    val re: String = "",
    val card: Card? = null,
    /** "pic" or "voice"; what it holds is kept apart, so that a list of messages stays light. */
    val media: String = "",
    /** Width : height of a picture. */
    val ratio: Float = 1f,
    /** Length of a voice note. */
    val ms: Long = 0,
    /** How loud it is along the way, 0-9 each. */
    val wave: String = "",
    val edited: Boolean = false,
    val to: Map<String, Boolean> = emptyMap(),
    // 4.1. Each comes with a [text] that says the same to a phone that does not know it.
    /** Choices to vote on; the votes are reactions "v0", "v1"… */
    val poll: List<String> = emptyList(),
    /** Number of one of Mouara's stickers, from 1 on. */
    val sticker: Int = 0,
    /** With a song: the moment it is about, in ms. */
    val pos: Long = 0,
    /** A line sung at that moment. */
    val line: String = "",
)

data class Said(val key: String, val msg: Msg, val reacts: Map<String, Set<String>> = emptyMap())

/** How many pictures and voice notes somebody sent on [day] (when it began), the last one being [key]. */
@Serializable
private data class Share(val day: Long = 0, val used: Int = 0, val key: String = "")

/** The newest thing said somewhere, for lists and dots. */
@Serializable
data class Last(val at: Long = 0, val by: String = "", val text: String = "", val gang: String = "")

/** What is said in one place. */
class Room(private val client: GengClient, val place: Place) {
    private val cloud = client.cloud
    private val me get() = client.me ?: throw CloudError(CloudError.Kind.Setup)

    /** The last [count] messages with their reactions, oldest first. */
    fun messages(count: Int): Flow<List<Said>> = combine(
        cloud.tail(place.chat, count).catch { emit(emptyList()) }, cloud.tail(place.reacts, count).catch { emit(emptyList()) },
    ) { said, reacts ->
        val r = reacts.associate { it.key to it.value }
        said.mapNotNull { e -> e.value.read<Msg>()?.takeIf { it.by.isNotEmpty() }?.let { Said(e.key, it, reactions(r[e.key])) } }
    }.distinctUntilChanged()

    private fun reactions(e: JsonElement?): Map<String, Set<String>> = (e as? JsonObject)?.mapValues { (it.value as? JsonObject)?.keys.orEmpty() }?.filterValues { it.isNotEmpty() }.orEmpty()

    suspend fun one(key: String): Msg? = cloud.get("${place.chat}/$key").read<Msg>()

    suspend fun say(text: String, re: String = "", card: Card? = null, to: Set<String> = emptySet(), pos: Long = 0, line: String = ""): String {
        val t = text.trim().take(LONGEST)
        require(t.isNotEmpty() || card != null)
        return send(Msg(me, text = t, re = re, card = card, to = to.associateWith { true }, pos = pos, line = line.take(200)), null)
    }

    suspend fun ask(question: String, choices: List<String>): String {
        val c = choices.map { it.trim().take(60) }.filter { it.isNotEmpty() }.distinct().take(MOST_CHOICES)
        require(question.isNotBlank() && c.size >= 2)
        return send(Msg(me, text = "📊 " + question.trim().take(200), poll = c), null)
    }
    /** One vote each: the one before is taken back. The same again takes it back too. */
    suspend fun vote(s: Said, i: Int) { val at = "${place.reacts}/${s.key}"; cloud.put(s.msg.poll.indices.associate { n -> "$at/v$n/$me" to if (n == i && me !in s.reacts["v$n"].orEmpty()) JsonPrimitive(true) else null }) }

    suspend fun stick(n: Int, face: String, re: String = ""): String = send(Msg(me, text = face, sticker = n, re = re), null)

    /** A picture (JPEG or WebP) or a voice note, already made small. */
    suspend fun sayMedia(kind: String, base64: String, text: String = "", re: String = "", ratio: Float = 1f, ms: Long = 0, wave: String = ""): String {
        require(base64.length <= HEAVIEST) { "too large" }
        return send(Msg(me, text = text.trim().take(LONGEST), re = re, media = kind, ratio = ratio, ms = ms, wave = wave), base64)
    }

    private suspend fun send(m: Msg, data: String?): String {
        val key = cloud.newKey(); val u = me
        val short = m.text.take(80).ifEmpty { when { m.card != null -> "♪ ${m.card.item.title}".take(80); m.media == VOICE -> "🎤"; else -> "🖼" } }
        val last = Last(by = u, text = short, gang = place.gang).tree().with("at" to Cloud.NOW)
        // Room is short (1 GB for all): the rules count what one person sends in a day, and this is their counter.
        val share = if (data == null) null else {
            val day = cloud.now().let { it - it % DAY }; val old = cloud.get("quota/$u").read<Share>()
            val used = if (old?.day == day) old.used else 0
            if (used >= A_DAY) throw CloudError(CloudError.Kind.Full)
            Share(day, used + 1, key)
        }
        cloud.put(buildMap {
            put("${place.chat}/$key", m.tree().with("at" to Cloud.NOW))
            if (data != null) {
                put("quota/$u", share!!.tree())
                put("${place.media}/$key", JsonObject(mapOf("by" to JsonPrimitive(u), "data" to JsonPrimitive(data))))
                // So that whoever sent it can clear it away when it is old: the free plan has room for 1 GB in all.
                put("myMedia/$u/$key", JsonObject(mapOf("path" to JsonPrimitive("${place.media}/$key"), "at" to Cloud.NOW)))
            }
            if (place.private_) { val o = place.other(u); put("dmLast/$u/$o", last); put("dmLast/$o/$u", last) } else put("last/${place.gang}/${place.channel}", last)
            put("${place.typing}/$u", null)
            put("seen/$u/${place.mark}", Cloud.NOW)
        })
        return key
    }

    /** The picture or sound of a message; null when it has been cleared away. */
    suspend fun media(key: String): String? = (cloud.get("${place.media}/$key/data") as? JsonPrimitive)?.content

    suspend fun edit(key: String, text: String) = cloud.put(mapOf("${place.chat}/$key/text" to JsonPrimitive(text.trim().take(LONGEST)), "${place.chat}/$key/edited" to JsonPrimitive(true)))

    suspend fun delete(s: Said) = cloud.put(buildMap {
        put("${place.chat}/${s.key}", null)
        if (s.msg.media.isNotEmpty()) { put("${place.media}/${s.key}", null); if (s.msg.by == me) put("myMedia/$me/${s.key}", null) }
    })

    suspend fun react(key: String, emoji: String, on: Boolean) {
        if (emoji.isBlank() || emoji.any { it in ".#$[]/" || it.code < 32 }) return // not allowed as a key
        cloud.put(mapOf("${place.reacts}/$key/$emoji/$me" to if (on) JsonPrimitive(true) else null))
    }

    // ---------------------------------------------------------------- pins (channels only)

    val pins: Flow<Map<String, Msg>> get() = cloud.watch("pins/${place.gang}/${place.channel}").orNull().map { it.children<Msg>() }
    suspend fun pin(s: Said, on: Boolean) { if (!place.private_) cloud.put(mapOf("pins/${place.gang}/${place.channel}/${s.key}" to if (on) s.msg.copy(to = emptyMap()).tree() else null)) }

    // ---------------------------------------------------------------- typing and reading

    private var typed = 0L
    /** Called on every letter; written every few seconds at most. */
    suspend fun typing() {
        val now = cloud.now(); if (now - typed < 3000) return
        typed = now
        val at = "${place.typing}/$me"
        cloud.whenGone(mapOf(at to null)); cloud.put(mapOf(at to Cloud.NOW))
    }

    suspend fun stoppedTyping() { if (typed != 0L) { typed = 0; cloud.put(mapOf("${place.typing}/$me" to null)) } }

    /** Who is writing, with when they last touched a key. Older than [TYPING] ms means they have stopped. */
    val typers: Flow<Map<String, Long>> get() = cloud.watch(place.typing).orNull().map { it.children<Long>() - me }

    suspend fun read() = cloud.put(mapOf("seen/$me/${place.mark}" to Cloud.NOW))
    /** Up to where it was read before. 0: never here. */
    suspend fun seen(): Long = (cloud.get("seen/$me/${place.mark}") as? JsonPrimitive)?.content?.toLongOrNull() ?: 0

    /** Everything that is kept here, newest first, a few hundred at a time: for searching and collecting. */
    suspend fun back(most: Int = 1500, each: suspend (List<Said>) -> Unit) {
        var before = "\uf8ff"; var n = 0
        while (n < most) {
            val l = cloud.before(place.chat, before, 200); if (l.isEmpty()) return
            each(l.asReversed().mapNotNull { e -> e.value.read<Msg>()?.takeIf { it.by.isNotEmpty() }?.let { Said(e.key, it) } }); n += l.size; before = l.first().key
            if (l.size < 200) return
        }
    }

    companion object {
        const val PIC = "pic"; const val VOICE = "voice"
        /** Pictures and voice notes a day. The same number stands in firebase/make_rules.py. */
        const val A_DAY = 40
        private const val DAY = 24 * 3600_000L
        const val LONGEST = 2000
        const val MOST_CHOICES = 8
        /** Base64 of about 450 kB. */
        const val HEAVIEST = 600_000
        const val TYPING = 5000L
        const val KEEP_MEDIA = 30L * 24 * 3600_000
    }
}

/** What is new, everywhere. */
class Inbox(private val client: GengClient) {
    private val cloud = client.cloud

    private fun seen(): Flow<Map<String, Long>> = cloud.watch("seen/${client.me}").orNull().map { it.children<Long>() }

    data class News(val last: Map<String, Last>, val unread: Set<String>)

    /** The channels of a gang by key: the newest message of each, and which have not been read. */
    fun channels(g: String): Flow<News> = combine(cloud.watch("last/$g").orNull(), seen()) { l, seen ->
        val last = l.children<Last>()
        News(last, last.filter { (c, x) -> fresh(x, seen[Place(g, c).mark]) }.keys)
    }.distinctUntilChanged()

    /** Talks between two, by the other person. */
    fun direct(): Flow<News> = combine(cloud.watch("dmLast/${client.me}").orNull(), seen()) { l, seen ->
        val me = client.me.orEmpty(); val last = l.children<Last>()
        News(last.entries.sortedByDescending { it.value.at }.associate { it.key to it.value }, last.filter { (o, x) -> fresh(x, seen[Place.between(x.gang, me, o).mark]) }.keys)
    }.distinctUntilChanged()

    private fun fresh(l: Last, seen: Long?) = l.by != client.me && l.at > (seen ?: 0)

    /** Removes this person's own pictures and voice notes after 30 days, or [all] of them. The messages stay. */
    suspend fun tidy(all: Boolean = false) {
        val u = client.me ?: return
        val old = (cloud.get("myMedia/$u") as? JsonObject).orEmpty().filterValues { ((it as? JsonObject)?.get("at") as? JsonPrimitive)?.content?.toLongOrNull()?.let { t -> all || cloud.now() - t > Room.KEEP_MEDIA } == true }
        if (old.isEmpty()) return
        cloud.put(old.keys.associate { "myMedia/$u/$it" to null } + old.values.mapNotNull { ((it as JsonObject)["path"] as? JsonPrimitive)?.content }.associateWith { null })
    }
}

/** "@Siti hai" → who is meant. The longest name wins, so "@Siti Aminah" is not read as "@Siti". */
internal fun mentioned(text: String, people: Map<String, String>, everybody: Boolean = false): Set<String> {
    var rest = text; val out = LinkedHashSet<String>()
    if (Regex("@(semua|all)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).containsMatchIn(text) && everybody) return people.keys
    people.entries.filter { it.value.isNotBlank() }.sortedByDescending { it.value.length }.forEach { (id, name) ->
        val r = Regex("@" + Regex.escape(name) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
        if (r.containsMatchIn(rest)) { out += id; rest = r.replace(rest, " ") }
    }
    return out
}
