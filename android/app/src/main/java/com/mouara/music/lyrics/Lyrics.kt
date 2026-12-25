package com.mouara.music.lyrics

import kotlinx.serialization.Serializable

@Serializable
data class LyricWord(val start: Long, val end: Long, val text: String)

@Serializable
data class LyricLine(
    val start: Long,
    val end: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    /** Background vocals ("ooh") shown smaller under the main line. */
    val background: Boolean = false,
    /** Duet side: null/"v1" left, "v2" right. */
    val agent: String? = null,
    val translation: String? = null,
    val romanized: String? = null,
)

@Serializable
data class Lyrics(
    val lines: List<LyricLine>,
    val synced: Boolean,
    val source: String,
) {
    val wordSynced: Boolean get() = lines.any { it.words.size > 1 }

    /** Index of the line playing at [pos] ms (last line whose start has passed), -1 before the first line. */
    fun indexAt(pos: Long): Int {
        if (!synced || lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (lines[mid].start <= pos) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        // Skip background lines when picking the "current" line.
        while (ans > 0 && lines[ans].background) ans--
        return ans
    }

    fun plainText(): String = lines.joinToString("\n") { it.text }
}

/** Parsers for every lyric format the providers return: LRC, enhanced LRC, TTML and KPoe JSON. */
object LyricsParser {
    private val timeTag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val wordTag = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")
    private val packedWord = Regex("""<([^:|<>]*):([0-9.]+):([0-9.]+)>""")
    private val offsetTag = Regex("""\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    private val agentPrefix = Regex("""^(v\d+):\s*""")
    private val bgTag = Regex("""^\[bg:\s*(.*)]$""")

    private fun ms(min: String, sec: String, frac: String?): Long {
        val f = when (frac?.length) {
            null, 0 -> 0L
            1 -> frac.toLong() * 100
            2 -> frac.toLong() * 10
            else -> frac.take(3).toLong()
        }
        return min.toLong() * 60_000 + sec.toLong() * 1000 + f
    }

    fun parseLrc(text: String, source: String): Lyrics? {
        val offset = offsetTag.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val raw = mutableListOf<LyricLine>()
        var lastMainStart = 0L
        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            bgTag.matchEntire(line)?.let { m ->
                val inner = m.groupValues[1]
                val words = parseWords(inner, lastMainStart)
                val plain = stripWordTags(inner).trim()
                if (plain.isNotEmpty()) raw += LyricLine(words.firstOrNull()?.start ?: lastMainStart, words.lastOrNull()?.end ?: lastMainStart, plain, words, background = true)
                return@let
            } ?: run {
                val stamps = timeTag.findAll(line).toList()
                if (stamps.isEmpty()) return@run
                var body = line.substring(stamps.last().range.last + 1)
                val agent = agentPrefix.find(body)?.groupValues?.get(1)
                if (agent != null) body = body.replaceFirst(agentPrefix, "")
                stamps.forEach { st ->
                    val start = ms(st.groupValues[1], st.groupValues[2], st.groupValues[3].ifEmpty { null }) - offset
                    val words = parseWords(body, start)
                    val plain = stripWordTags(body).trim()
                    raw += LyricLine(start.coerceAtLeast(0), -1, plain, words, agent = agent)
                    lastMainStart = start
                }
            }
        }
        if (raw.isEmpty()) return null
        val sorted = raw.sortedBy { it.start }
        val lines = sorted.mapIndexed { i, l ->
            val nextStart = sorted.drop(i + 1).firstOrNull { !it.background }?.start
            val end = when {
                l.end > l.start -> l.end
                l.words.isNotEmpty() -> l.words.last().end
                nextStart != null -> nextStart
                else -> l.start + 5000
            }
            l.copy(end = end)
        }.filterNot { it.text.isBlank() && it.words.isEmpty() && !it.background }
        if (lines.isEmpty()) return null
        return Lyrics(lines, synced = true, source = source)
    }

    private fun stripWordTags(s: String) = s.replace(wordTag, "").replace(packedWord) { it.groupValues[1] }

    /** Enhanced-LRC `<mm:ss.xx>word` and Paxsenix packed `<word:start:end>` word timings. */
    private fun parseWords(body: String, lineStart: Long): List<LyricWord> {
        val packed = packedWord.findAll(body).toList()
        if (packed.isNotEmpty()) {
            return packed.mapNotNull { m ->
                val s = (m.groupValues[2].toDoubleOrNull() ?: return@mapNotNull null)
                val e = (m.groupValues[3].toDoubleOrNull() ?: return@mapNotNull null)
                val scale = if (s < 10_000 && m.groupValues[2].contains('.')) 1000.0 else 1.0
                LyricWord((s * scale).toLong(), (e * scale).toLong(), m.groupValues[1])
            }
        }
        val tags = wordTag.findAll(body).toList()
        if (tags.size < 2) return emptyList()
        val words = mutableListOf<LyricWord>()
        for (i in tags.indices) {
            val t = tags[i]
            val start = ms(t.groupValues[1], t.groupValues[2], t.groupValues[3].ifEmpty { null })
            val textEnd = if (i + 1 < tags.size) tags[i + 1].range.first else body.length
            val w = body.substring(t.range.last + 1, textEnd)
            val end = if (i + 1 < tags.size) ms(tags[i + 1].groupValues[1], tags[i + 1].groupValues[2], tags[i + 1].groupValues[3].ifEmpty { null }) else start + 600
            if (w.isNotEmpty()) words += LyricWord(start, end, w)
        }
        return words
    }

    fun plain(text: String, source: String): Lyrics? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !(it.startsWith("[") && it.endsWith("]")) }
        if (lines.isEmpty()) return null
        return Lyrics(lines.map { LyricLine(0, 0, it) }, synced = false, source = source)
    }

    // ------------------------------------------------------------------ TTML (Apple Music style)

    private val pRegex = Regex("""<p\b([^>]*)>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val divRegex = Regex("""<div\b([^>]*)>(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val spanRegex = Regex("""<span\b([^>]*)>((?:(?!<span\b).)*?)</span>""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val bgOpen = Regex("""<span\b[^>]*ttm:role="x-bg"[^>]*>""")
    private val spanTagRegex = Regex("""<span\b[^>]*>|</span>""")

    /** Finds each background-vocal span with proper nesting: (whole range, inner markup). */
    private fun bgBlocks(inner: String): List<Pair<IntRange, String>> {
        val out = mutableListOf<Pair<IntRange, String>>()
        var from = 0
        while (true) {
            val open = bgOpen.find(inner, from) ?: break
            var depth = 1
            val pos = open.range.last + 1
            var closeStart = -1
            var closeEnd = -1
            for (t in spanTagRegex.findAll(inner, pos)) {
                if (t.value.startsWith("</")) depth-- else depth++
                if (depth == 0) { closeStart = t.range.first; closeEnd = t.range.last; break }
            }
            if (closeStart < 0) break
            out += (open.range.first..closeEnd) to inner.substring(pos, closeStart)
            from = closeEnd + 1
        }
        return out
    }
    private val attrRegex = Regex("""([\w:]+)\s*=\s*"([^"]*)"""")
    private val tagRegex = Regex("""<[^>]+>""")

    private fun attrs(s: String) = attrRegex.findAll(s).associate { it.groupValues[1] to it.groupValues[2] }

    private fun xmlText(s: String) = s.replace(tagRegex, "")
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'")

    fun clock(t: String?): Long? {
        if (t.isNullOrBlank()) return null
        val s = t.trim()
        return when {
            s.endsWith("ms") -> s.dropLast(2).toDoubleOrNull()?.toLong()
            s.endsWith("s") -> s.dropLast(1).toDoubleOrNull()?.let { (it * 1000).toLong() }
            s.endsWith("m") -> s.dropLast(1).toDoubleOrNull()?.let { (it * 60_000).toLong() }
            s.contains(':') -> {
                val parts = s.split(':')
                var total = 0.0
                for (p in parts) total = total * 60 + (p.toDoubleOrNull() ?: return null)
                (total * 1000).toLong()
            }
            else -> s.toDoubleOrNull()?.let { (it * 1000).toLong() }
        }
    }

    fun parseTtml(ttml: String, source: String): Lyrics? {
        val body = ttml.substringAfter("<body", ttml)
        val timing = Regex("""itunes:timing="(\w+)"""").find(ttml)?.groupValues?.get(1)
        val lines = mutableListOf<LyricLine>()
        val divs = divRegex.findAll(body).toList().ifEmpty { listOf(null) }
        for (div in divs) {
            val content = div?.groupValues?.get(2) ?: body
            for (p in pRegex.findAll(content)) {
                val pa = attrs(p.groupValues[1])
                val start = clock(pa["begin"]) ?: continue
                val end = clock(pa["end"]) ?: start
                val agent = pa["ttm:agent"]
                var inner = p.groupValues[2]
                // Background vocals live in a nested span with ttm:role="x-bg".
                val blocks = bgBlocks(inner)
                blocks.forEach { (_, bgInner) ->
                    val words = spanWords(bgInner)
                    val text = if (words.isNotEmpty()) joinWords(bgInner, words) else xmlText(bgInner).trim()
                    if (text.isNotBlank()) lines += LyricLine(
                        words.firstOrNull()?.start ?: start, words.lastOrNull()?.end ?: end,
                        text.trim().removePrefix("(").removeSuffix(")"), words, background = true, agent = agent,
                    )
                }
                blocks.asReversed().forEach { (range, _) -> inner = inner.removeRange(range) }
                val words = if (timing == "Line") emptyList() else spanWords(inner)
                val text = if (words.isNotEmpty()) joinWords(inner, words) else xmlText(inner).trim()
                if (text.isBlank()) continue
                lines += LyricLine(start, end, text.trim(), words, agent = agent)
            }
        }
        if (lines.isEmpty()) return null
        val synced = timing != "None" && lines.any { it.start > 0 }
        return Lyrics(lines.sortedBy { it.start }, synced = synced, source = source)
    }

    private fun spanWords(inner: String): List<LyricWord> = spanRegex.findAll(inner).mapNotNull { m ->
        val a = attrs(m.groupValues[1])
        val s = clock(a["begin"]) ?: return@mapNotNull null
        val e = clock(a["end"]) ?: s
        val t = xmlText(m.groupValues[2])
        if (t.isEmpty()) null else LyricWord(s, e, t)
    }.toList()

    /** Keeps the spaces that sit between spans (TTML puts them outside the span tags). */
    private fun joinWords(inner: String, words: List<LyricWord>): String {
        val sb = StringBuilder()
        var cursor = 0
        val result = mutableListOf<LyricWord>()
        for (m in spanRegex.findAll(inner)) {
            val gap = inner.substring(cursor, m.range.first)
            if (gap.contains(' ') || gap.contains('\n')) sb.append(' ')
            sb.append(xmlText(m.groupValues[2]))
            cursor = m.range.last + 1
        }
        return sb.toString().ifBlank { words.joinToString(" ") { it.text } }
    }

    /** Re-splits a TTML line's word list so each word keeps its trailing space for rendering. */
    fun wordsWithSpaces(line: LyricLine): List<LyricWord> {
        if (line.words.isEmpty()) return emptyList()
        val out = mutableListOf<LyricWord>()
        var idx = 0
        for (w in line.words) {
            val found = line.text.indexOf(w.text, idx)
            if (found >= 0) {
                val after = found + w.text.length
                val spaced = if (after < line.text.length && line.text[after] == ' ') w.text + " " else w.text
                out += w.copy(text = spaced)
                idx = after
            } else out += w
        }
        return out
    }
}
