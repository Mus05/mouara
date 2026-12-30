package com.mouara.music.geng

import com.mouara.music.core.Net
import com.mouara.music.core.Pref
import com.mouara.music.core.bool
import com.mouara.music.core.int
import com.mouara.music.core.str
import com.mouara.music.yt.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.Calendar
import java.util.TimeZone

/** A few words that are gone after a day. */
@Serializable data class Status(val text: String = "", val at: Long = 0, val song: Song? = null) { fun fresh(now: Long) = text.isNotEmpty() && now - at < Circle.DAY }

/** A session somebody has in mind. [yes]: who will be there. */
@Serializable data class Plan(val by: String = "", val at: Long = 0, val title: String = "", val time: Long = 0, val yes: Map<String, Boolean> = emptyMap())

@Serializable data class Daily(val by: String = "", val at: Long = 0, val song: Song? = null, val note: String = "")

/** A face somebody left at a moment of a song. */
@Serializable data class Moment(val by: String = "", val at: Long = 0, val what: String = "", val pos: Long = 0)

/** Told to those who run the gang. */
@Serializable data class Report(val by: String = "", val at: Long = 0, val of: String = "", val channel: String = "", val key: String = "", val text: String = "")

/** What a gang has besides its talk: who is up to what, what is planned, the song of the day. */
class Circle(private val client: GengClient) {
    private val cloud = client.cloud
    private val me get() = client.me ?: throw CloudError(CloudError.Kind.Setup)

    fun status(g: String): Flow<Map<String, Status>> = cloud.watch("status/$g").orNull().map { it.children<Status>().filterValues { s -> s.fresh(cloud.now()) } }
    /** In every gang; empty takes it back. */
    suspend fun tellStatus(text: String, song: Song? = null) { val t = text.trim().take(80); val s = if (t.isEmpty()) null else Status(t, song = song?.shareable()).tree().with("at" to Cloud.NOW); cloud.put(client.gangs.value.orEmpty().keys.associate { "status/$it/$me" to s }) }

    // ---- plans
    fun plans(g: String): Flow<Map<String, Plan>> = cloud.watch("plans/$g").orNull().map { l -> l.children<Plan>().filterValues { cloud.now() - it.time < 3 * HOUR }.entries.sortedBy { it.value.time }.associate { it.key to it.value } }
    suspend fun plan(g: String, title: String, time: Long): String { val k = cloud.newKey(); cloud.put(mapOf("plans/$g/$k" to Plan(me, title = title.trim().take(80), time = time, yes = mapOf(me to true)).tree().with("at" to Cloud.NOW))); return k }
    suspend fun coming(g: String, k: String, yes: Boolean) = cloud.put(mapOf("plans/$g/$k/yes/$me" to if (yes) JsonPrimitive(true) else null))
    suspend fun callOff(g: String, k: String) = cloud.put(mapOf("plans/$g/$k" to null))

    // ---- the song of the day
    fun daily(g: String): Flow<Map<String, Daily>> = cloud.watch("daily/$g").orNull().map { it.children<Daily>() }
    /** Keeps the last month. */
    suspend fun choose(g: String, song: Song, note: String) {
        val s = song.shareable() ?: return; val today = day(cloud.now())
        if (cloud.get("daily/$g/$today") != null) return
        cloud.put(mapOf("daily/$g/$today" to Daily(me, song = s, note = note.trim().take(120)).tree().with("at" to Cloud.NOW)))
        val old = (cloud.get("daily/$g") as? JsonObject)?.filter { (k, v) -> k < day(cloud.now() - 31 * DAY) && ((v as? JsonObject)?.get("by") as? JsonPrimitive)?.content == me }?.keys.orEmpty()
        if (old.isNotEmpty()) cloud.put(old.associate { "daily/$g/$it" to null })
    }

    // ---- faces at moments of a song
    fun moments(g: String, song: String): Flow<Map<String, Moment>> = cloud.watch("moments/$g/${safe(song)}").orNull().map { it.children<Moment>() }
    suspend fun leave(g: String, song: String, what: String, pos: Long) {
        val at = "moments/$g/${safe(song)}"
        // A handful from each person for each song; the oldest makes room.
        val mine = cloud.get(at).children<Moment>().filterValues { it.by == me }.entries.sortedBy { it.value.at }
        cloud.put(mapOf("$at/${cloud.newKey()}" to Moment(me, what = what.take(16), pos = pos).tree().with("at" to Cloud.NOW)) + mine.dropLast(MOMENTS - 1).associate { "$at/${it.key}" to null })
    }

    // ---- reports
    fun reports(g: String): Flow<Map<String, Report>> = cloud.watch("reports/$g").orNull().map { it.children<Report>() }
    suspend fun report(g: String, channel: String, s: Said) = cloud.put(mapOf("reports/$g/${cloud.newKey()}" to Report(me, of = s.msg.by, channel = channel, key = s.key, text = s.msg.text.take(300)).tree().with("at" to Cloud.NOW)))
    suspend fun settle(g: String, k: String) = cloud.put(mapOf("reports/$g/$k" to null))

    // ---- who has read
    private fun reads(p: Place) = if (p.private_) "dmReads/${p.a}_${p.b}" else "reads/${p.gang}/${p.channel}"
    fun readers(p: Place): Flow<Map<String, Long>> = cloud.watch(reads(p)).orNull().map { it.children<Long>() }
    suspend fun haveRead(p: Place) = cloud.put(mapOf("${reads(p)}/$me" to Cloud.NOW))

    suspend fun announce(g: String, channel: String, only: Boolean) = cloud.put(mapOf("${At.channel(g, channel)}/only" to if (only) JsonPrimitive(true) else null))

    companion object {
        const val HOUR = 3600_000L; const val DAY = 24 * HOUR
        const val MOMENTS = 6
        /** Song ids may hold characters a key may not. */
        fun safe(id: String) = id.filterNot { it in ".#$[]/" }.take(60).ifEmpty { "x" }
        /** The same day for the whole gang, wherever they are: counted in Malaysia's time. */
        fun day(t: Long): String = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kuala_Lumpur")).run { timeInMillis = t; "%04d%02d%02d".format(java.util.Locale.US, get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH)) }
        /** Whose turn it is to choose on [t]: one after the other, in the order they came in. */
        fun turn(people: List<Friend>, t: Long): String? { val l = people.sortedWith(compareBy({ it.member.at }, { it.id })); return if (l.isEmpty()) null else l[Math.floorMod((t + 8 * HOUR) / DAY, l.size.toLong()).toInt()].id }
    }
}

/** What this phone does with the talk: whom it does not want to hear, what was half written, how it looks. */
object ChatPrefs {
    val muted = str("chat_muted", "")                 // marks of places
    val blocked = str("chat_blocked", "")             // people
    val quietOn = bool("chat_quiet", false)
    val quietFrom = int("chat_quiet_from", 22)
    val quietTo = int("chat_quiet_to", 7)
    val textSize = int("chat_text", 100)              // %
    val showsReads = bool("chat_reads", true)
    private val drafts = str("chat_drafts", "")
    private val skies = str("chat_skies", "")         // "mark=3"
    private val faces = str("chat_faces", "")         // "🔥=12"
    val shared: List<Pref<*>> get() = listOf(quietOn, quietFrom, quietTo, textSize, showsReads)
    val privateToPhone: List<Pref<*>> get() = listOf(muted, blocked, drafts, skies, faces)

    fun has(p: Pref<String>, k: String) = k in p.value.split('\n')
    fun flip(p: Pref<String>, k: String): Boolean { val l = p.value.split('\n').filter { it.isNotBlank() }; val on = k !in l; p.value = (if (on) l + k else l - k).joinToString("\n"); return on }

    fun quietNow(h: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): Boolean = quietOn.value && quietFrom.value.let { a -> val b = quietTo.value; if (a == b) true else if (a < b) h in a until b else h >= a || h < b }

    private val map = MapSerializer(String.serializer(), String.serializer())
    fun draft(mark: String): String = runCatching { Net.json.decodeFromString(map, drafts.value)[mark] }.getOrNull().orEmpty()
    fun draft(mark: String, text: String) { val m = runCatching { Net.json.decodeFromString(map, drafts.value) }.getOrDefault(emptyMap()); if (m[mark].orEmpty() != text) drafts.value = Net.json.encodeToString(map, (if (text.isBlank()) m - mark else m - mark + (mark to text)).entries.toList().takeLast(30).associate { it.key to it.value }) }

    fun sky(mark: String): Int = skies.value.split('\n').firstOrNull { it.substringBeforeLast('=') == mark }?.substringAfterLast('=')?.toIntOrNull() ?: 0
    fun sky(mark: String, i: Int) { skies.value = (skies.value.split('\n').filter { it.isNotBlank() && it.substringBeforeLast('=') != mark } + if (i > 0) listOf("$mark=$i") else emptyList()).joinToString("\n") }
    val skiesFlow get() = skies

    /** The six at hand: those used most, then the usual ones. */
    fun favourites(usual: List<String>): List<String> = (faces.value.split('\n').mapNotNull { l -> l.substringAfterLast('=', "").toIntOrNull()?.let { l.substringBeforeLast('=') to it } }.sortedByDescending { it.second }.map { it.first } + usual).distinct().take(6)
    fun used(face: String) {
        val m = LinkedHashMap<String, Int>(); faces.value.split('\n').forEach { l -> l.substringAfterLast('=', "").toIntOrNull()?.let { m[l.substringBeforeLast('=')] = it } }
        m[face] = (m[face] ?: 0) + 1; faces.value = m.entries.sortedByDescending { it.value }.take(40).joinToString("\n") { "${it.key}=${it.value}" }
    }
}

/** A session this phone was in: who was there and what was played. Kept in the library, on this phone. */
@Serializable data class JamLog(val at: Long, val ended: Long, val name: String, val people: List<String>, val songs: List<Song>)

internal val logs = ListSerializer(JamLog.serializer())
