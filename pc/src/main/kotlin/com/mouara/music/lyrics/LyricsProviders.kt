package com.mouara.music.lyrics

import com.mouara.music.core.Net
import com.mouara.music.yt.YouTube
import com.mouara.music.yt.arr
import com.mouara.music.yt.get
import com.mouara.music.yt.long
import com.mouara.music.yt.str
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLEncoder
import java.util.Base64
import kotlin.math.abs

/** What a provider gets to search with. */
data class LyricsQuery(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val durationSec: Int,
) {
    val cleanTitle: String by lazy { cleanTitle(title) }
    val cleanArtist: String by lazy { artist.split(",", " & ", " x ", " X ", " feat", " ft.").first().trim() }
}

private val cleanupPatterns = listOf(
    Regex("""\s*[(\[](?:[^)\]]*?)(official|video|audio|lyrics?|visuali[sz]er|mv|m/v|hd|hq|4k|remaster(?:ed)?|explicit|clean)(?:[^)\]]*?)[)\]]""", RegexOption.IGNORE_CASE),
    Regex("""\s*[(\[]\s*(feat\.?|ft\.?|with)\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE),
    Regex("""\s*【.*?】"""),
    Regex("""\s*\|.*$"""),
    Regex("""\s+-\s+(official|video|audio|lyrics?|visuali[sz]er).*$""", RegexOption.IGNORE_CASE),
)

fun cleanTitle(t: String): String {
    var s = t
    cleanupPatterns.forEach { s = s.replace(it, "") }
    return s.trim().ifBlank { t }
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

interface LyricsProvider {
    val id: String
    val label: String
    fun fetch(q: LyricsQuery): Lyrics?
}

private fun parseAny(text: String?, source: String): Lyrics? {
    if (text.isNullOrBlank()) return null
    val t = text.trim()
    return when {
        t.startsWith("<") -> LyricsParser.parseTtml(t, source)
        t.contains(Regex("""\[\d{1,3}:\d{1,2}""")) -> LyricsParser.parseLrc(t, source)
        else -> LyricsParser.plain(t, source)
    }
}

/** LRCLIB: free, community, line-synced. https://lrclib.net */
object LrcLibProvider : LyricsProvider {
    override val id = "lrclib"
    override val label = "LRCLIB"
    private val ua = mapOf("User-Agent" to "Mouara 1.0 (Android music player)")

    override fun fetch(q: LyricsQuery): Lyrics? {
        val url = buildString {
            append("https://lrclib.net/api/get?track_name=").append(enc(q.cleanTitle))
            append("&artist_name=").append(enc(q.cleanArtist))
            if (!q.album.isNullOrBlank()) append("&album_name=").append(enc(q.album))
            if (q.durationSec > 0) append("&duration=").append(q.durationSec)
        }
        Net.get(url, ua)?.let { body ->
            val j = Net.json.parseToJsonElement(body)
            pick(j)?.let { return it }
        }
        val search = Net.get("https://lrclib.net/api/search?track_name=${enc(q.cleanTitle)}&artist_name=${enc(q.cleanArtist)}", ua)
            ?: Net.get("https://lrclib.net/api/search?q=${enc(q.cleanTitle + " " + q.cleanArtist)}", ua) ?: return null
        val list = Net.json.parseToJsonElement(search).arr
        val best = list.filter { it["syncedLyrics"].str?.isNotBlank() == true }
            .minByOrNull { abs((it["duration"].long ?: 0L) - q.durationSec) }
            ?.takeIf { q.durationSec <= 0 || abs((it["duration"].long ?: 0L) - q.durationSec) <= 6 }
            ?: list.firstOrNull { it["plainLyrics"].str?.isNotBlank() == true }
        return best?.let { pick(it) }
    }

    private fun pick(j: JsonElement): Lyrics? =
        j["syncedLyrics"].str?.takeIf { it.isNotBlank() }?.let { LyricsParser.parseLrc(it, label) }
            ?: j["plainLyrics"].str?.takeIf { it.isNotBlank() }?.let { LyricsParser.plain(it, label) }
}

/** KuGou: huge catalogue, strong for Chinese / Asian songs. */
object KuGouProvider : LyricsProvider {
    override val id = "kugou"
    override val label = "KuGou"

    override fun fetch(q: LyricsQuery): Lyrics? {
        val keyword = "${q.cleanTitle} - ${q.cleanArtist}"
        val url = "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=${enc(keyword)}" +
            if (q.durationSec > 0) "&duration=${q.durationSec * 1000L}" else ""
        val body = Net.get(url) ?: return null
        val candidates = Net.json.parseToJsonElement(body)["candidates"].arr
        val best = candidates.mapNotNull { c ->
            val id = c["id"].str ?: return@mapNotNull null
            val key = c["accesskey"].str ?: return@mapNotNull null
            Triple(id, key, c["duration"].long ?: 0L)
        }.minByOrNull { (_, _, d) -> if (q.durationSec > 0) abs(d / 1000 - q.durationSec) else 0 }
            ?.takeIf { (_, _, d) -> q.durationSec <= 0 || abs(d / 1000 - q.durationSec) <= 8 } ?: return null
        val dl = Net.get("https://lyrics.kugou.com/download?fmt=lrc&charset=utf8&client=pc&ver=1&id=${best.first}&accesskey=${best.second}") ?: return null
        val content = Net.json.parseToJsonElement(dl)["content"].str ?: return null
        val lrc = runCatching { String(Base64.getDecoder().decode(content), Charsets.UTF_8) }.getOrNull() ?: return null
        // KuGou prefixes credits ("作词 : ...") as lines; keep them, they are timed.
        return LyricsParser.parseLrc(lrc, label)
    }
}

/** BetterLyrics: Apple-Music-grade TTML with word timing. */
object BetterLyricsProvider : LyricsProvider {
    override val id = "betterlyrics"
    override val label = "BetterLyrics"

    override fun fetch(q: LyricsQuery): Lyrics? {
        // Unison (by video id) first: it is curated for YouTube Music uploads.
        Net.get("https://unison.boidu.dev/lyrics?v=${enc(q.videoId)}", mapOf("Accept" to "application/json"))?.let { body ->
            val j = runCatching { Net.json.parseToJsonElement(body) }.getOrNull()
            if (j["success"].str == "true") parseAny(j["data"]["lyrics"].str, label)?.let { if (it.synced) return it }
        }
        val url = buildString {
            append("https://lyrics-api.boidu.dev/getLyrics?s=").append(enc(q.cleanTitle)).append("&a=").append(enc(q.cleanArtist))
            if (q.durationSec > 0) append("&d=").append(q.durationSec)
            if (!q.album.isNullOrBlank()) append("&al=").append(enc(q.album))
        }
        val body = Net.get(url, mapOf("Accept" to "application/json")) ?: return null
        val ttml = runCatching { Net.json.parseToJsonElement(body)["ttml"].str }.getOrNull() ?: return null
        return LyricsParser.parseTtml(ttml, label)
    }
}

/** LyricsPlus (KPoe), the backend behind YouLy+. Word-synced JSON from several mirrors. */
object LyricsPlusProvider : LyricsProvider {
    override val id = "lyricsplus"
    override val label = "LyricsPlus"
    private val servers = listOf(
        "https://lyricsplus.prjktla.workers.dev",
        "https://lyricsplus-seven.vercel.app",
        "https://lyrics-plus-backend.vercel.app",
        "https://lyricsplus.binimum.org",
    )

    override fun fetch(q: LyricsQuery): Lyrics? {
        val params = buildString {
            append("title=").append(enc(q.cleanTitle)).append("&artist=").append(enc(q.cleanArtist))
            if (!q.album.isNullOrBlank()) append("&album=").append(enc(q.album))
            if (q.durationSec > 0) append("&duration=").append(q.durationSec)
        }
        for (s in servers) {
            val body = Net.get("$s/v2/lyrics/get?$params", timeoutSec = 8) ?: continue
            val l = runCatching { parseKpoe(Net.json.parseToJsonElement(body)) }.getOrNull()
            if (l != null && l.lines.isNotEmpty()) return l
        }
        return null
    }

    private fun msOf(e: JsonElement?): Long? {
        val p = e as? JsonPrimitive ?: return null
        val c = p.content
        return if (p.isString && c.contains(':')) LyricsParser.clock(c) else c.toDoubleOrNull()?.toLong()
    }

    fun parseKpoe(j: JsonElement): Lyrics? {
        val arr = j["lyrics"].arr.ifEmpty { j["data"]["lyrics"].arr }.ifEmpty { j["data"].arr }
        if (arr.isEmpty()) return null
        val lineMode = j["type"].str.equals("line", true)
        val src = j["metadata"]["source"].str ?: j["metadata"]["provider"].str
        val lines = arr.mapNotNull { e ->
            val start = msOf(e["time"]) ?: return@mapNotNull null
            val dur = msOf(e["duration"]) ?: 0L
            val end = msOf(e["endTime"]) ?: (start + dur)
            val syl = e["syllabus"].arr.ifEmpty { e["words"].arr }
            val words = if (lineMode) emptyList() else syl.mapNotNull { w ->
                val ws = msOf(w["time"]) ?: return@mapNotNull null
                val wd = msOf(w["duration"]) ?: 0L
                val t = w["text"].str ?: return@mapNotNull null
                LyricWord(ws, msOf(w["endTime"]) ?: (ws + wd), t)
            }
            val text = e["text"].str?.takeIf { it.isNotBlank() } ?: words.joinToString("") { it.text }
            if (text.isBlank()) return@mapNotNull null
            val singer = e["element"]["singer"].str
            LyricLine(start, end, text.trim(), words, agent = singer)
        }
        if (lines.isEmpty()) return null
        return Lyrics(lines.sortedBy { it.start }, synced = lines.any { it.start > 0 }, source = label + (src?.let { " · $it" } ?: ""))
    }
}

/** BiniLyrics (binimum): cached Apple Music TTML found by track + artist. */
object BiniLyricsProvider : LyricsProvider {
    override val id = "binilyrics"
    override val label = "BiniLyrics"

    override fun fetch(q: LyricsQuery): Lyrics? {
        val url = buildString {
            append("https://lyrics-api.binimum.org/?track=").append(enc(q.cleanTitle)).append("&artist=").append(enc(q.cleanArtist))
            if (!q.album.isNullOrBlank()) append("&album=").append(enc(q.album))
            if (q.durationSec > 0) append("&duration=").append(q.durationSec)
        }
        val body = Net.get(url, mapOf("Accept" to "application/json")) ?: return null
        val first = Net.json.parseToJsonElement(body)["results"].arr.firstOrNull() ?: return null
        val ttmlUrl = first["lyricsUrl"].str ?: return null
        return LyricsParser.parseTtml(Net.get(ttmlUrl) ?: return null, label)
    }
}

/** Paxsenix: Apple Music lyrics (syllable-synced) looked up through the Apple Music catalogue. */
object PaxsenixProvider : LyricsProvider {
    override val id = "paxsenix"
    override val label = "Paxsenix"
    @Volatile private var token: String? = null
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:95.0) Gecko/20100101 Firefox/95.0"

    private fun appleToken(): String? {
        token?.let { return it }
        val page = Net.get("https://beta.music.apple.com", mapOf("User-Agent" to UA)) ?: return null
        val js = Regex("""/assets/index~[^/"']+\.js""").find(page)?.value
            ?: Regex("""/assets/index-[^/"']+\.js""").find(page)?.value ?: return null
        val code = Net.get("https://beta.music.apple.com$js", mapOf("User-Agent" to UA), timeoutSec = 20) ?: return null
        return Regex("""eyJ[A-Za-z0-9\-_=]+\.[A-Za-z0-9\-_=]+\.[A-Za-z0-9\-_=]+""").find(code)?.value?.also { token = it }
    }

    override fun fetch(q: LyricsQuery): Lyrics? {
        val tk = appleToken() ?: return null
        val term = enc("${q.cleanTitle} ${q.cleanArtist}")
        val headers = mapOf(
            "Authorization" to "Bearer $tk", "Origin" to "https://music.apple.com", "Referer" to "https://music.apple.com/",
            "User-Agent" to UA, "Accept" to "application/json",
        )
        val body = Net.get("https://amp-api.music.apple.com/v1/catalog/us/search?term=$term&types=songs&limit=10&platform=web", headers)
            ?: run { token = null; return null }
        val songs = Net.json.parseToJsonElement(body)["results"]["songs"]["data"].arr
        val best = songs.minByOrNull { s ->
            val d = (s["attributes"]["durationInMillis"].long ?: 0L) / 1000
            if (q.durationSec > 0) abs(d - q.durationSec) else 0L
        } ?: return null
        val dur = (best["attributes"]["durationInMillis"].long ?: 0L) / 1000
        if (q.durationSec > 0 && abs(dur - q.durationSec) > 8) return null
        val id = best["id"].str ?: return null
        val lyr = Net.get("https://lyrics.paxsenix.org/apple-music/lyrics?id=$id", mapOf("User-Agent" to "Mouara")) ?: return null
        val j = runCatching { Net.json.parseToJsonElement(lyr) }.getOrNull() ?: return parseAny(lyr, label)
        j["ttmlContent"].str?.let { LyricsParser.parseTtml(it, label) }?.let { return it }
        j["elrcMultiPerson"].str?.let { LyricsParser.parseLrc(it, label) }?.let { return it }
        j["elrc"].str?.let { LyricsParser.parseLrc(it, label) }?.let { return it }
        j["lrc"].str?.let { LyricsParser.parseLrc(it, label) }?.let { return it }
        return null
    }
}

/** SimpMusic Lyrics: crowd-sourced, keyed by YouTube video id (rich-sync when available). */
object SimpMusicProvider : LyricsProvider {
    override val id = "simpmusic"
    override val label = "SimpMusic"

    override fun fetch(q: LyricsQuery): Lyrics? {
        val body = Net.get(
            "https://api-lyrics.simpmusic.org/v1/${enc(q.videoId)}",
            mapOf("User-Agent" to "SimpMusicLyrics/1.0", "Accept" to "application/json"),
        ) ?: return null
        val root = Net.json.parseToJsonElement(body)
        if (root["type"].str != "success") return null
        val data = root["data"].arr
        val best = data.minByOrNull { abs((it["durationSeconds"].long ?: 0L) - q.durationSec) } ?: return null
        val raw = best["richSyncLyrics"].str?.takeIf { it.isNotBlank() }
            ?: best["syncedLyrics"].str?.takeIf { it.isNotBlank() }
            ?: return best["plainLyric"].str?.let { LyricsParser.plain(it, label) }
        return LyricsParser.parseLrc(raw, label)
    }
}

/** Official YouTube Music lyrics (plain text, licensed). Used as the last resort. */
object YouTubeLyricsProvider : LyricsProvider {
    override val id = "youtube"
    override val label = "YouTube Music"

    override fun fetch(q: LyricsQuery): Lyrics? = kotlinx.coroutines.runBlocking {
        val browseId = runCatching { YouTube.next(q.videoId).lyricsBrowseId }.getOrNull() ?: return@runBlocking null
        val text = runCatching { YouTube.lyricsYouTube(browseId) }.getOrNull() ?: return@runBlocking null
        LyricsParser.plain(text, label)
    }
}

val allLyricsProviders: List<LyricsProvider> = listOf(
    BetterLyricsProvider, LyricsPlusProvider, BiniLyricsProvider, PaxsenixProvider,
    SimpMusicProvider, LrcLibProvider, KuGouProvider, YouTubeLyricsProvider,
)
