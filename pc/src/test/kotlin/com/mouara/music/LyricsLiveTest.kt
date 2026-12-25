package com.mouara.music

import com.mouara.music.lyrics.LyricsQuery
import com.mouara.music.lyrics.allLyricsProviders
import org.junit.Test

class LyricsLiveTest {
    @Test fun providers() {
        val qs = listOf(
            LyricsQuery("4NRXx6U8ABQ", "Blinding Lights", "The Weeknd", "After Hours", 200),
            LyricsQuery("o7fgFaXKVa0", "Duvet", "bôa", "Twilight", 204),
        )
        for (q in qs) for (p in allLyricsProviders) {
            val t0 = System.currentTimeMillis()
            val l = runCatching { p.fetch(q) }.onFailure { println("  ${p.id} ERROR ${it::class.simpleName}: ${it.message}") }.getOrNull()
            val dt = System.currentTimeMillis() - t0
            if (l == null) println("LYR ${q.title} | ${p.id}: none (${dt}ms)")
            else {
                val mid = l.lines.getOrNull(l.lines.size / 3)
                println("LYR ${q.title} | ${p.id}: ${l.lines.size} lines synced=${l.synced} words=${l.wordSynced} src=${l.source} (${dt}ms) e.g. [${mid?.start}-${mid?.end}] ${mid?.text?.take(50)} w=${mid?.words?.take(3)?.map { it.text + "@" + it.start }}")
            }
        }
    }
}
