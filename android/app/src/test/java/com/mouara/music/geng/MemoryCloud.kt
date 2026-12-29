package com.mouara.music.geng

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The database everybody shares, in memory. Each phone in a test gets its own [MemoryCloud] onto it. */
class MemoryServer {
    val root = MutableStateFlow(JsonObject(emptyMap()))
    private var people = 0
    private var keys = 0L
    /** How many times something was written: the free plan has limits, so tests watch this too. */
    @Volatile var writes = 0; private set

    fun time() = System.currentTimeMillis()

    @Synchronized fun somebody() = "u${++people}"

    @Synchronized fun key() = "k%012d".format(++keys)

    @Synchronized fun write(values: Map<String, JsonElement?>) {
        writes++
        var r: JsonElement = root.value
        val t = time()
        values.forEach { (p, v) -> r = set(r, p.split('/'), v?.let { stamp(it, t).toPlain().toJson() }) ?: JsonObject(emptyMap()) }
        root.value = r as JsonObject
    }

    @Synchronized fun change(path: String, block: (JsonElement?) -> JsonElement?): Boolean {
        val next = block(at(root.value, path)) ?: return false
        write(mapOf(path to next)); return true
    }

    fun at(r: JsonElement, path: String): JsonElement? = path.split('/').fold(r as JsonElement?) { e, k -> (e as? JsonObject)?.get(k) }

    private fun stamp(v: JsonElement, t: Long): JsonElement = when {
        v == Cloud.NOW -> JsonPrimitive(t)
        v is JsonObject -> JsonObject(v.mapValues { stamp(it.value, t) }.filterValues { it !is JsonNull && !(it is JsonObject && it.isEmpty()) })
        else -> v
    }

    /** Like the real one: what is empty is not there. */
    private fun set(e: JsonElement?, path: List<String>, v: JsonElement?): JsonElement? {
        if (path.isEmpty()) return v.takeUnless { it is JsonNull || (it is JsonObject && it.isEmpty()) }
        val o = (e as? JsonObject).orEmpty().toMutableMap()
        val n = set(o[path[0]], path.drop(1), v)
        if (n == null) o.remove(path[0]) else o[path[0]] = n
        return if (o.isEmpty()) null else JsonObject(o)
    }
}

/** [lag]: how long everything takes on its way to and from the server. */
class MemoryCloud(private val server: MemoryServer, private val lag: Long = 0) : Cloud {
    override val uid = MutableStateFlow<String?>(null)
    override val online = MutableStateFlow(true)
    override val skew = MutableStateFlow(0L)
    private val will = LinkedHashMap<String, JsonElement?>()

    /** Somebody new signs in on this phone. */
    fun enter(who: String = server.somebody()): String { uid.value = who; return who }
    override fun line(open: Boolean) { if (open) back() else if (online.value) drop() }

    override fun watch(path: String): Flow<JsonElement?> = server.root.map { online.first { on -> on }; delay(lag); server.at(server.root.value, path) }.distinctUntilChanged()
    override fun tail(path: String, count: Int): Flow<List<Entry>> = watch(path).map { e -> list(e).takeLast(count) }.distinctUntilChanged()
    override suspend fun before(path: String, key: String, count: Int) = list(get(path)).filter { it.key < key }.takeLast(count)
    override suspend fun get(path: String): JsonElement? { online.first { it }; return server.at(server.root.value, path) }
    override suspend fun put(values: Map<String, JsonElement?>) { online.first { it }; delay(lag); server.write(values); delay(lag) }
    override suspend fun change(path: String, block: (JsonElement?) -> JsonElement?): Boolean { online.first { it }; delay(lag); return server.change(path, block).also { delay(lag) } }
    override fun newKey() = server.key()
    override fun whenGone(values: Map<String, JsonElement?>) { will.putAll(values) }
    override fun forgetWhenGone(paths: Collection<String>) { will.keys.removeAll(paths.toSet()) }

    private fun list(e: JsonElement?) = (e as? JsonObject)?.entries?.sortedBy { it.key }?.map { Entry(it.key, it.value) }.orEmpty()

    /** The phone loses its line; the server notices and does what it was asked to do then. */
    fun drop() { online.value = false; server.write(will.toMap()); will.clear() }
    fun back() { online.value = true }
}
