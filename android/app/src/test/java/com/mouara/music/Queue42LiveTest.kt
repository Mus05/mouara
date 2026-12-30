package com.mouara.music

import com.mouara.music.core.Net
import com.mouara.music.yt.YouTube
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Asks YouTube Music itself: songs by their ids only. */
class Queue42LiveTest {
    @Test fun songsById() = runBlocking {
        YouTube.setLocale("MY", "en")
        val some = YouTube.search("Siti Nurhaliza", SearchFilter.Songs).items.filterIsInstance<Song>().take(5)
        val ids = some.map { it.id } + "zzzzzzzzzzz"
        val raw = YouTube.tube.getQueue(YouTubeClient.WEB_REMIX, ids.dropLast(1), null).bodyAsText()
        println("RAW " + raw.length + " " + Regex("unplayable\\w*").findAll(raw).map { it.value }.toList() + " " + raw.takeLast(700))
        val (l, gone) = YouTube.lookUp(ids)
        l.forEach { println("${it.id} ${it.title} / ${it.artistText} / ${it.album?.title} / ${it.durationSec} ${it.year} ${it.thumbnail}") }; println("gone $gone")
        assertEquals(some.map { it.id }, l.map { it.id }); assertEquals(setOf("zzzzzzzzzzz"), gone); assertTrue(l.all { it.artists.isNotEmpty() && it.durationSec != null })
    }
}
