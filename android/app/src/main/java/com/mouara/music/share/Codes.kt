package com.mouara.music.share

import com.mouara.music.yt.Song
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/** What one Mouara shows another as a QR code: a playlist (in several codes when it is long), a sound preset, a look. No internet and no account in between. */
object Codes {
    private const val HEAD = "mouara://"
    /** Ids in one code: more would make its squares too small for an ordinary camera. */
    const val PER_CODE = 50

    sealed interface Code
    data class ListPart(val name: String, val key: String, val part: Int, val of: Int, val ids: List<String>) : Code
    data class Sound(val json: String) : Code
    data class Look(val json: String) : Code

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun pack(s: String): String { val o = ByteArrayOutputStream(); DeflaterOutputStream(o).use { it.write(s.toByteArray()) }; return Base64.getUrlEncoder().withoutPadding().encodeToString(o.toByteArray()) }
    /** Whatever was scanned may be anything: never more than a preset needs. */
    private fun unpack(s: String): String = InflaterInputStream(ByteArrayInputStream(Base64.getUrlDecoder().decode(s))).use { i -> val b = ByteArray(64 * 1024); var n = 0; while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) break; n += r }; require(n < b.size); String(b, 0, n) }

    private val id = Regex("[A-Za-z0-9_-]{11}")

    fun list(name: String, songs: List<Song>): List<String> {
        val ids = songs.map { it.id }.filter { id.matches(it) }.distinct(); if (ids.isEmpty()) return emptyList()
        val parts = ids.chunked(PER_CODE); val key = Integer.toHexString(ids.hashCode() and 0xffff)
        return parts.mapIndexed { i, l -> "${HEAD}list?n=${enc(name.take(60))}&k=$key&p=${i + 1}&of=${parts.size}&v=${l.joinToString("")}" }
    }
    fun sound(json: String) = "${HEAD}sound?d=${pack(json)}"
    fun look(json: String) = "${HEAD}look?d=${pack(json)}"

    fun read(text: String): Code? = runCatching {
        val t = text.trim(); if (!t.startsWith(HEAD)) return null
        val kind = t.removePrefix(HEAD).substringBefore('?')
        val q = t.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        when (kind) {
            "list" -> {
                val v = q.getValue("v").chunked(11).filter { id.matches(it) }; val of = q["of"]?.toIntOrNull() ?: 1; val part = q["p"]?.toIntOrNull() ?: 1
                if (v.isEmpty() || of !in 1..60 || part !in 1..of) null else ListPart(URLDecoder.decode(q["n"].orEmpty(), "UTF-8").take(60).ifBlank { "Playlist" }, q["k"].orEmpty(), part, of, v)
            }
            "sound" -> Sound(unpack(q.getValue("d"))); "look" -> Look(unpack(q.getValue("d")))
            else -> null
        }
    }.getOrNull()
}

/** The codes of one long playlist, scanned one after another in any order. */
class Gathering {
    private val parts = sortedMapOf<Int, List<String>>()
    var name = ""; private set
    var of = 0; private set
    private var key = ""
    val have: Int get() = parts.size
    val full: Boolean get() = of > 0 && parts.size == of
    val ids: List<String> get() = parts.values.flatten()
    fun missing(): List<Int> = (1..of).filter { it !in parts }

    /** False: this code belongs to another playlist. */
    fun add(c: Codes.ListPart): Boolean {
        if (of != 0 && (c.key != key || c.of != of)) return false
        name = c.name; key = c.key; of = c.of; parts[c.part] = c.ids
        return true
    }
}
