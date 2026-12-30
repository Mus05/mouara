package com.mouara.music.lyrics

/** Changing lyrics by hand without losing the times that are already right. */
object LyricsEdit {
    /** The words anew, line by line. Lines that stay keep their times, changed ones take those of the line they replace, and new ones are put in between. */
    fun retext(old: Lyrics?, text: String, source: String, durationMs: Long = 0): Lyrics? {
        val new = text.lines().map { it.trim() }.filter { it.isNotEmpty() }; if (new.isEmpty()) return null
        if (old == null || !old.synced) return Lyrics(new.map { LyricLine(0, 0, it) }, false, source)
        val was = old.lines.filter { !it.background }; val n = was.size; val m = new.size
        fun key(s: String) = LyricsRepo.plain(s).ifEmpty { s }
        val a = was.map { key(it.text) }; val b = new.map(::key)
        // Longest common run of lines.
        val best = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) best[i][j] = if (a[i] == b[j]) best[i + 1][j + 1] + 1 else maxOf(best[i + 1][j], best[i][j + 1])
        val out = arrayOfNulls<LyricLine>(m); var i = 0; var j = 0; var i0 = 0; var j0 = 0
        val end = maxOf(durationMs, (was.lastOrNull()?.end ?: 0) + 1000)
        fun gap(i1: Int, j1: Int) {
            if (i1 - i0 == j1 - j0) for (k in 0 until j1 - j0) out[j0 + k] = was[i0 + k].copy(text = new[j0 + k], words = emptyList(), translation = null, romanized = null)
            else {
                val from = if (j0 > 0) out[j0 - 1]!!.start else 0L; val to = if (i1 < n) was[i1].start else end
                for (k in j0 until j1) { val t = from + (to - from) * (k - j0 + 1) / (j1 - j0 + 1); out[k] = LyricLine(t, t, new[k]) }
            }
        }
        while (i < n && j < m) when {
            a[i] == b[j] -> { gap(i, j); out[j] = if (was[i].text == new[j]) was[i] else was[i].copy(text = new[j], words = emptyList()); i++; j++; i0 = i; j0 = j }
            best[i + 1][j] >= best[i][j + 1] -> i++
            else -> j++
        }
        gap(n, m)
        return Lyrics(ends(out.map { it!! }, end), true, source)
    }

    /** [starts]: when each line begins; lines that were not reached are spread over what is left of the song. */
    fun timed(lines: List<String>, starts: List<Long>, source: String, durationMs: Long): Lyrics? {
        if (lines.isEmpty() || starts.isEmpty()) return null
        val s = starts.take(lines.size).toMutableList(); for (k in 1 until s.size) if (s[k] <= s[k - 1]) s[k] = s[k - 1] + 50
        val last = s.last(); val left = lines.size - s.size; val end = maxOf(durationMs, last + (left + 1) * 1000L)
        for (k in 1..left) s += last + (end - last) * k / (left + 1)
        return Lyrics(ends(lines.mapIndexed { k, t -> LyricLine(s[k], s[k], t) }, end), true, source)
    }

    private fun ends(l: List<LyricLine>, end: Long) = l.mapIndexed { k, x -> if (x.end > x.start) x else x.copy(end = (l.getOrNull(k + 1)?.start ?: minOf(end, x.start + 6000)).coerceAtLeast(x.start + 1)) }

    fun read(text: String, source: String): Lyrics? {
        val t = text.removePrefix("\uFEFF").trim()
        return when { t.isEmpty() -> null; t.startsWith("<") -> LyricsParser.parseTtml(t, source); Regex("\\[\\d{1,3}:\\d{1,2}").containsMatchIn(t) -> LyricsParser.parseLrc(t, source); else -> LyricsParser.plain(t, source) }
    }

    fun toLrc(l: Lyrics): String = l.lines.joinToString("\n") { if (l.synced) "[%02d:%02d.%02d]%s".format(java.util.Locale.US, it.start / 60_000, it.start / 1000 % 60, it.start / 10 % 100, it.text) else it.text }
}
