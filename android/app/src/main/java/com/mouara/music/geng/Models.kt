package com.mouara.music.geng

import com.mouara.music.core.Net
import com.mouara.music.yt.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.security.SecureRandom

/** How somebody shows themselves to a gang. [photo] is a small picture as base64, because the free plan stores no files. */
@Serializable
data class Person(val name: String = "", val photo: String = "", val tone: Int = 0, val bio: String = "")

@Serializable
data class Gang(val name: String = "", val tone: Int = 0, val owner: String = "", val at: Long = 0)

@Serializable
data class Member(val role: String = MEMBER, val at: Long = 0, val code: String = "") {
    val runs: Boolean get() = role == OWNER || role == ADMIN

    companion object { const val OWNER = "owner"; const val ADMIN = "admin"; const val MEMBER = "member" }
}

@Serializable
data class Invite(val gang: String = "", val name: String = "", val tone: Int = 0)

@Serializable
data class Channel(val name: String = "", val at: Long = 0, /** Only those who run the gang may write. */ val only: Boolean = false)

/** Who may come and listen along. */
object Door { const val OPEN = "open"; const val ASK = "ask"; const val SHUT = "shut" }

/** What somebody is doing right now. [pos] was true at [stamp], on the server's clock. */
@Serializable
data class Live(
    val on: Boolean = false,
    val seen: Long = 0,
    val song: Song? = null,
    val pos: Long = 0,
    val stamp: Long = 0,
    val playing: Boolean = false,
    val door: String = Door.OPEN,
    /** Whose session this person listens to, when it is not their own. */
    val with: String = "",
) {
    /** Hearing something at this moment. */
    val listening: Boolean get() = on && playing && song != null
}

/** Somebody of the gang, with all there is to know put together. */
data class Friend(val id: String, val person: Person, val member: Member, val live: Live)

/** A song as others may have it: never with a file of this phone, and without what only this account knows. */
fun Song.shareable(): Song? = if (isLocal) null else copy(localUri = null, setVideoId = null, playsLabel = null)

internal inline fun <reified T> JsonElement?.read(): T? = if (this == null || this is JsonNull) null else runCatching { Net.json.decodeFromJsonElement<T>(this) }.getOrNull()
internal inline fun <reified T> T.tree(): JsonObject = Net.json.encodeToJsonElement(this) as JsonObject
internal fun JsonObject.with(vararg more: Pair<String, JsonElement>): JsonObject = JsonObject(this + more)

/** Children of an object that can be read as [T]; anything else in there is passed over. */
internal inline fun <reified T> JsonElement?.children(): Map<String, T> =
    (this as? JsonObject)?.entries?.mapNotNull { (k, v) -> v.read<T>()?.let { k to it } }?.toMap().orEmpty()

internal object Codes {
    private val random = SecureRandom()
    /** Without the letters and digits that are taken for one another when read aloud. */
    private const val CLEAR = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    private const val LINK = "mouara://geng/"

    private fun pick(from: String, n: Int) = String(CharArray(n) { from[random.nextInt(from.length)] })

    fun invite() = pick(CLEAR, 8)
    fun link(code: String) = LINK + code

    /** The code in a link, a scanned QR or something typed ("abcd-2345"); null when it cannot be one. */
    fun parse(text: String): String? =
        text.trim().substringAfter(LINK).uppercase().filterNot { it == '-' || it == ' ' }.takeIf { c -> c.length == 8 && c.all { it in CLEAR } }
}
