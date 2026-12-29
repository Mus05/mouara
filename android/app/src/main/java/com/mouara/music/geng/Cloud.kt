package com.mouara.music.geng

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One child of a list in the database: its key and what it holds. */
data class Entry(val key: String, val value: JsonElement)

class CloudError(val kind: Kind, cause: Throwable? = null) : Exception(kind.name, cause) {
    /**
     * [Denied]: the database's rules said no. [Offline]: it could not be asked. [Setup]: this build has no project. [Full]: a day's
     * share is used up. The rest is about signing in: [Taken] address, [Weak] password, [Stale]: has to be confirmed once more.
     */
    enum class Kind { Denied, Offline, Setup, Full, WrongLogin, Taken, Weak, BadMail, TooOften, Stale, NoGoogle, Other }
}

/**
 * The live database everybody in a gang shares, as a tree of JSON. The app talks to this and never to Firebase itself,
 * so that tests can put several people into one database in memory.
 *
 * Paths are written "a/b/c". Writing null removes.
 */
interface Cloud {
    /** Who is signed in, or null. */
    val uid: StateFlow<String?>
    /** Whether the line to the database is open now. */
    val online: StateFlow<Boolean>
    /** How far the server's clock is ahead of this phone's, in ms. Songs are kept in step with the server's clock. */
    val skew: StateFlow<Long>

    /** Opens or closes the line to the database. What was being watched goes on by itself when it is open again. */
    fun line(open: Boolean)

    /** The value at [path], now and after every change. Ends with a [CloudError] when reading is not (or no longer) allowed. */
    fun watch(path: String): Flow<JsonElement?>

    /** The last [count] children by key, oldest first, now and after every change. */
    fun tail(path: String, count: Int): Flow<List<Entry>>

    /** Up to [count] children right before [key], oldest first. */
    suspend fun before(path: String, key: String, count: Int): List<Entry>

    suspend fun get(path: String): JsonElement?

    /** Writes all of these or none. Returns once the server has agreed; what is written shows in [watch] at once. */
    suspend fun put(values: Map<String, JsonElement?>)

    /** Changes one value based on what it is now, also when others change it at the same moment. False when [block] gave up (null). */
    suspend fun change(path: String, block: (JsonElement?) -> JsonElement?): Boolean

    /** A new key for a list. Keys made later sort later. */
    fun newKey(): String

    /** What the server writes by itself when this phone drops off. Replaces what was asked for the same paths before. */
    fun whenGone(values: Map<String, JsonElement?>)
    fun forgetWhenGone(paths: Collection<String>)

    companion object {
        /** Stands for the server's own time in a value being written. */
        val NOW: JsonElement = JsonObject(mapOf(".sv" to JsonPrimitive("timestamp")))
    }
}

/** The server's time now. */
fun Cloud.now(): Long = System.currentTimeMillis() + skew.value

internal fun Any?.toJson(): JsonElement = when (this) {
    null -> JsonNull
    is JsonElement -> this
    is Boolean -> JsonPrimitive(this)
    is Number -> JsonPrimitive(this)
    is String -> JsonPrimitive(this)
    // The database knows no lists: it keeps them as objects with keys 0, 1, 2 and hands such objects back as lists.
    // Keys made by the app are never plain numbers, so what looks like a list was one.
    is Map<*, *> -> if (isNotEmpty() && keys.map { it.toString() }.toSet() == indices(size)) JsonArray((0 until size).map { get(it.toString()).toJson() }) else JsonObject(entries.associate { (k, v) -> k.toString() to v.toJson() })
    is List<*> -> JsonArray(map { it.toJson() })
    else -> JsonPrimitive(toString())
}

internal fun JsonElement?.toPlain(): Any? = when (this) {
    null, JsonNull -> null
    is JsonObject -> entries.associate { (k, v) -> k to v.toPlain() }.filterValues { it != null }
    is JsonPrimitive -> when {
        isString -> content
        content == "true" -> true
        content == "false" -> false
        else -> content.toLongOrNull() ?: content.toDoubleOrNull() ?: content
    }
    is JsonArray -> map { it.toPlain() }
}

private fun indices(n: Int) = (0 until n).mapTo(HashSet()) { it.toString() }
