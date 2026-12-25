package com.mouara.music.yt

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Tiny null-safe navigation helpers for InnerTube's deeply nested JSON. */
internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)

internal operator fun JsonElement?.get(index: Int): JsonElement? = (this as? JsonArray)?.getOrNull(index)

internal fun JsonElement?.at(vararg path: Any): JsonElement? {
    var cur: JsonElement? = this
    for (p in path) {
        cur = when (p) {
            is String -> cur[p]
            is Int -> cur[p]
            else -> null
        } ?: return null
    }
    return cur
}

internal val JsonElement?.arr: List<JsonElement> get() = (this as? JsonArray) ?: emptyList()

internal val JsonElement?.obj: JsonObject? get() = this as? JsonObject

internal val JsonElement?.str: String?
    get() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content
        ?: (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

internal val JsonElement?.long: Long? get() = (this as? JsonPrimitive)?.content?.toLongOrNull()

/** `{ runs: [{text}] }` or `{ simpleText }` → plain text. */
internal val JsonElement?.text: String?
    get() {
        if (this == null) return null
        this["simpleText"].str?.let { return it }
        val runs = this["runs"].arr
        if (runs.isEmpty()) return null
        return runs.joinToString("") { it["text"].str.orEmpty() }
    }

internal val JsonElement?.runs: List<JsonElement> get() = this["runs"].arr

/** Picks the biggest thumbnail url from `{ thumbnails: [...] }` style containers. */
internal fun JsonElement?.bestThumb(): String? {
    if (this == null) return null
    val list = this["thumbnails"].arr.ifEmpty {
        this.at("musicThumbnailRenderer", "thumbnail", "thumbnails").arr
    }.ifEmpty {
        this.at("thumbnail", "thumbnails").arr
    }.ifEmpty {
        this.at("croppedSquareThumbnailRenderer", "thumbnail", "thumbnails").arr
    }
    val best = list.maxByOrNull { (it["width"].long ?: 0L) * (it["height"].long ?: 0L) } ?: list.lastOrNull()
    return best["url"].str?.let(::fixUrl)
}

internal fun fixUrl(url: String): String = if (url.startsWith("//")) "https:$url" else url

/** Depth-first search for every object stored under [key]. Handy for layout drift. */
internal fun JsonElement?.findAll(key: String, out: MutableList<JsonElement> = mutableListOf(), limit: Int = 500): List<JsonElement> {
    if (this == null || out.size >= limit) return out
    when (this) {
        is JsonObject -> for ((k, v) in this) {
            if (k == key) out += v
            v.findAll(key, out, limit)
        }
        is JsonArray -> for (v in this) v.findAll(key, out, limit)
        else -> Unit
    }
    return out
}

internal fun JsonElement?.findFirst(key: String): JsonElement? = findAll(key, limit = 1).firstOrNull()
