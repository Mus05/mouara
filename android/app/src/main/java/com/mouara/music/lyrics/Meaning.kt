package com.mouara.music.lyrics

import com.mouara.music.core.Net
import com.mouara.music.yt.arr
import com.mouara.music.yt.get
import com.mouara.music.yt.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import java.net.URLEncoder

/** What a word in a song means: a translation with its dictionary entry, and the definitions of Wiktionary. Only the word itself is sent. */
object Meaning {
    class Sense(val kind: String, val means: List<String>)
    class Entry(val word: String, val language: String, val translation: String?, val senses: List<Sense>, val definitions: List<Sense>) { val empty: Boolean get() = translation == null && senses.isEmpty() && definitions.isEmpty() }

    suspend fun of(word: String, to: String): Entry = coroutineScope {
        val w = URLEncoder.encode(word, "UTF-8").replace("+", "%20")
        val a = async(Dispatchers.IO) { Net.get("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$to&dt=t&dt=bd&q=$w") }
        val b = async(Dispatchers.IO) { Net.get("https://en.wiktionary.org/api/rest_v1/page/definition/${URLEncoder.encode(word.lowercase(), "UTF-8").replace("+", "%20")}", mapOf("User-Agent" to "Mouara")) }
        val t = a.await(); val d = b.await()
        withContext(Dispatchers.Default) { read(word, t, d) }
    }

    internal fun read(word: String, translated: String?, wiki: String?): Entry {
        val j = translated?.let { runCatching { Net.json.parseToJsonElement(it) }.getOrNull() }
        val lang = j[2].str.orEmpty(); val text = j[0].arr.mapNotNull { it[0].str }.joinToString("").trim().takeIf { it.isNotEmpty() && !it.equals(word, true) }
        val senses = j[1].arr.mapNotNull { x -> val m = x[1].arr.mapNotNull { it.str }.take(6); if (m.isEmpty()) null else Sense(x[0].str.orEmpty(), m) }
        val w = wiki?.let { runCatching { Net.json.parseToJsonElement(it).jsonObject }.getOrNull() }
        // The language that was recognised first; Wiktionary has the same letters in many.
        val part = w?.get(lang.substringBefore('-')) ?: w?.get("en") ?: w?.values?.firstOrNull()
        val defs = part.arr.mapNotNull { x -> val m = x["definitions"].arr.mapNotNull { plain(it["definition"].str) }.take(3); if (m.isEmpty()) null else Sense(x["partOfSpeech"].str.orEmpty(), m) }.take(4)
        return Entry(word, lang, text, senses, defs)
    }

    private fun plain(html: String?): String? = html?.replace(Regex("<style.*?</style>", RegexOption.DOT_MATCHES_ALL), "")?.replace(Regex("<[^>]+>"), "")?.replace("&amp;", "&")?.replace("&nbsp;", " ")?.replace("&#39;", "'")?.replace("&quot;", "\"")?.replace("&lt;", "<")?.replace("&gt;", ">")?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }
}
