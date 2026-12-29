package com.mouara.music.geng

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Do several phones really hear the same thing at the same time? In real time, with slow lines and slow players. */
class JamSyncTest {
    private var party = Party(lag = 80)
    @After fun stop() = party.off()

    private suspend fun gap(a: Listener, b: Listener): Long { val x = a.place(); val t = System.nanoTime(); val y = b.place(); return y - x - (System.nanoTime() - t) / 1_000_000 }
    private suspend fun close(a: Listener, b: Listener) = a.deck.key == b.deck.key && a.deck.on && b.deck.on && a.deck.ready && b.deck.ready && abs(gap(a, b)) < 70
    /** Not just passing each other by: still so a moment later. */
    private suspend fun together(a: Listener, b: Listener) = eventually("${b.name} in step with ${a.name}", 7000) { close(a, b) && run { delay(400); close(a, b) } }

    @Test fun aFriendHearsTheSamePlaceOfTheSong() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b")), pos = 42_000)
        val siti = party.guest("Siti", loading = 700)
        together(ali, siti)
        assertTrue("well into the song", siti.place() > 42_000)
        delay(2500)
        val off = (1..12).map { delay(100); abs(gap(ali, siti)) }; println("apart after a while: $off ms")
        assertTrue("and stays there: $off ms", off.sorted()[off.size / 2] < 45)
        assertTrue("without jumping about: ${siti.deck.jumps}", siti.deck.jumps <= 2); assertEquals(1, siti.deck.loads)
    }

    @Test fun theNextSongStartsOnceForEverybody() = runBlocking {
        val ali = party.host(listOf(song("a", 4), song("b"), song("c")))
        val siti = party.guest("Siti"); val abu = party.guest("Abu", loading = 200)
        val b = ali.jam.queue.until { it.size == 3 }[1].key
        listOf(ali, siti, abu).forEach { p -> eventually("${p.name} at b") { p.deck.key == b } }
        delay(700)
        listOf(ali, siti, abu).forEach { assertEquals("${it.name} did not skip a song", b, it.deck.key) }
        together(ali, siti); together(ali, abu)
        assertEquals("nobody had to load it anew", listOf(1, 1), listOf(siti, abu).map { it.deck.loads })
    }

    @Test fun pressingNextTogetherSkipsOneSongOnly() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b"), song("c"), song("d")))
        val siti = party.guest("Siti"); together(ali, siti)
        listOf(ali, siti).map { p -> async { p.here { p.jam.next() } } }.awaitAll()
        val b = ali.jam.queue.value[1].key
        eventually("at b") { ali.deck.key == b && siti.deck.key == b }
        delay(600)
        assertEquals(b, ali.deck.key); assertEquals(b, siti.deck.key)
    }

    @Test fun pauseAndJumpReachTheOthers() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b")))
        val siti = party.guest("Siti"); together(ali, siti)
        siti.here { siti.jam.pause() }
        eventually("silent") { !ali.deck.on && !siti.deck.on }
        eventually("at the same spot") { abs(ali.place() - siti.place()) < 260 }
        ali.here { ali.jam.play() }; together(ali, siti)
        ali.here { ali.jam.seek(120_000) }
        eventually("both jumped") { ali.place() > 119_000 && siti.place() > 119_000 }
        together(ali, siti)
    }
}
