package com.mouara.music.geng

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Who may do what in a session, and what happens when people come and go. */
class JamRulesTest {
    private val party = Party(lag = 10)
    @After fun stop() = party.off()

    private fun ids(p: Listener) = p.jam.queue.value.map { it.song.id }

    @Test fun guestsWithoutControlOnlySilenceThemselves() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b")), free = false)
        val siti = party.guest("Siti"); siti.jam.free.until { !it }; eventually("playing") { siti.deck.on }
        siti.here { siti.jam.pause(); siti.jam.seek(90_000); siti.jam.jump(siti.jam.queue.value[1].key) }
        delay(300)
        assertFalse(siti.deck.on); assertTrue("Ali hears on", ali.deck.on); assertTrue(ali.place() < 10_000); assertEquals("a", ali.jam.current?.song?.id)
        assertTrue(siti.jam.held.value)
        siti.here { siti.jam.play() }
        eventually("back in step", 3000) { siti.deck.on && abs(siti.place() - ali.place()) < 60 }
        siti.here { siti.jam.playNow(listOf(song("x")), 0) }
        eventually("a wish goes to the queue") { "x" in ids(ali) }; assertEquals("a", ali.jam.current?.song?.id)
    }

    @Test fun moreThanHalfMustWantToSkip() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b")), free = false)
        val siti = party.guest("Siti"); val abu = party.guest("Abu"); listOf(siti, abu).forEach { p -> p.jam.free.until { !it } }
        siti.here { siti.jam.next() }
        ali.jam.votes.until { it.size == 1 }; delay(200)
        assertEquals("one of three is not enough", "a", ali.jam.current?.song?.id)
        abu.here { abu.jam.next() }
        ali.jam.now.first { ali.jam.current?.song?.id == "b" }
        eventually("votes are for one song only") { ali.jam.votes.value.isEmpty() }
    }

    /** A vote can be heard of before the news that its song has begun. */
    @Test fun anEarlyVoteIsNotLost() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b"), song("c")), free = false)
        val siti = party.guest("Siti"); party.guest("Abu"); val b = ali.jam.queue.until { it.size == 3 }[1].key
        party.server.write(mapOf("${At.jam(party.g, ali.app.me!!)}/votes/$b/${siti.app.me}" to kotlinx.serialization.json.JsonPrimitive(true))); delay(200)
        assertTrue("not for the song before", ali.jam.votes.value.isEmpty()); ali.here { ali.jam.next() }
        ali.jam.votes.until { it == setOf(siti.app.me) }; Unit
    }

    @Test fun theQueueBelongsToEverybody() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b"), song("c"), song("d")), free = false)
        val siti = party.guest("Siti"); siti.jam.free.until { !it }; siti.jam.queue.until { it.size == 4 }
        siti.here { siti.jam.add(listOf(song("last"))) }; ali.jam.queue.until { it.size == 5 }
        siti.here { siti.jam.add(listOf(song("n1"), song("n2")), next = true) }; ali.jam.queue.until { it.size == 7 }
        assertEquals(listOf("a", "n1", "n2", "b", "c", "d", "last"), ids(ali))
        assertEquals("who added it is known", siti.app.me, ali.jam.queue.value[1].slot.by)

        siti.jam.queue.until { it.size == 7 }
        siti.here { siti.jam.remove(siti.jam.queue.value[3].key); siti.jam.remove(siti.jam.queue.value[2].key) }
        ali.jam.queue.until { it.size == 6 }; delay(100)
        assertEquals("only her own", listOf("a", "n1", "b", "c", "d", "last"), ids(ali))

        ali.here { ali.jam.move(ali.jam.queue.value[5].key, 1) }
        siti.jam.queue.until { q -> q.getOrNull(1)?.song?.id == "last" }
        assertEquals(listOf("a", "last", "n1", "b", "c", "d"), ids(siti))
        ali.here { ali.jam.move(ali.jam.queue.value[1].key, 5) }
        siti.jam.queue.until { q -> q.lastOrNull()?.song?.id == "last" }
        assertEquals("the song goes on through all of it", 0, ali.deck.jumps); assertEquals(1, ali.deck.loads)
    }

    @Test fun filesOfThePhoneStayOutOfTheQueue() = runBlocking {
        val ali = party.host(listOf(song("a"), song("file").copy(localUri = "content://1"), song("b")))
        assertEquals(listOf("a", "b"), ids(ali).ifEmpty { ali.jam.queue.until { it.isNotEmpty() }.map { it.song.id } })
        assertEquals(0, ali.here { ali.jam.add(listOf(song("f").copy(localUri = "file://x"))) })
        assertFalse("content://" in party.server.root.value.toString())
    }

    @Test fun whenTheHostEndsItTheMusicGoesOnForTheGuest() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b")))
        val siti = party.guest("Siti"); eventually("playing") { siti.deck.on }
        ali.here { ali.jam.leave() }
        siti.jam.over.until { it }
        assertTrue(siti.deck.on); assertEquals(2, siti.deck.list.size)
        assertNull("nothing is left behind", party.server.at(party.server.root.value, At.jam(party.g, ali.app.me!!)))
    }

    @Test fun aLostLineDoesNotEndIt() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b"), song("c")))
        val siti = party.guest("Siti"); eventually("playing") { siti.deck.on }
        ali.cloud.drop()
        siti.jam.people.until { it == listOf(siti.app.me) }
        siti.here { siti.jam.next() }
        eventually("a guest can go on alone") { siti.jam.current?.song?.id == "b" }
        ali.cloud.back()
        siti.jam.people.until { it.size == 2 }
        eventually("Ali catches up") { ali.jam.current?.song?.id == "b" && ali.deck.on && abs(ali.place() - siti.place()) < 90 }
    }

    @Test fun onlyOnePhoneFindsMoreSongs() = runBlocking {
        val more = (1..20).map { song("m$it") }
        val ali = party.host(listOf(song("a"), song("b")), more = more)
        val siti = party.guest("Siti", more = more)
        ali.jam.queue.until { it.size > 2 }; delay(500)
        assertEquals("twelve at a time, once", 14, ali.jam.queue.value.size)
        assertEquals(1, ali.asked); assertEquals(0, siti.asked)
        assertEquals(ids(ali), ids(ali).distinct())
    }

    @Test fun cheersArriveOnce() = runBlocking {
        val ali = party.host(listOf(song("a"))); val siti = party.guest("Siti")
        val got = async { ali.jam.cheers.first() }
        delay(150); siti.here { siti.jam.cheer("🔥") }
        assertEquals("🔥" to siti.app.me, got.await().let { it.what to it.by })
    }

    /** The free plan: a song that simply plays must cost nothing. */
    @Test fun nothingIsWrittenWhileASongPlays() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b"), song("c"), song("d"))); party.guest("Siti"); delay(600)
        val n = party.server.writes; delay(2500)
        assertEquals(n, party.server.writes); assertTrue(ali.deck.on)
    }
}
