package com.mouara.music.geng

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** 221-245, with several phones in one session. */
class JamExtrasTest {
    private val party = Party(lag = 10)
    @After fun stop() = party.off()
    private fun ids(p: Listener) = p.jam.queue.value.map { it.song.id }
    private fun wait(p: Listener) = p.jam.queue.value.drop(p.jam.queue.value.indexOfFirst { it.key == p.jam.now.value?.entry } + 1).map { it.song.id }

    @Test fun sums() {
        assertEquals("one each in every round", 2, fairPlace(listOf("a", "b", "a", "a"), "c")); assertEquals(3, fairPlace(listOf("a", "b", "a", "a"), "b")); assertEquals(0, fairPlace(emptyList(), "c"))
        assertEquals(listOf("c", "a", "b"), byHearts(listOf("a", "b", "c"), mapOf("c" to 2))); assertEquals("b", after(listOf("a", "b"), "a")); assertEquals("a", after(listOf("a", "b"), "b")); assertEquals("a", after(listOf("a", "b"), "gone")); assertEquals("", after(emptyList(), "a"))
        assertEquals("the first one right gets more", mapOf("s" to 15, "a" to 10), points(mapOf("a" to 2002L, "s" to 1002L, "m" to 501L), 2)); assertEquals(emptyMap<String, Int>(), points(mapOf("a" to 11L), 3))
        assertEquals(setOf("1", "2"), mentioned("@semua jom", mapOf("1" to "Ali", "2" to "Siti"), true)); assertEquals("only for those who run it", emptySet<String>(), mentioned("@semua jom", mapOf("1" to "Ali"), false))
    }

    @Test fun aFairQueueAndLimits() = runBlocking {
        val ali = party.host(listOf(song("now"), song("a1"), song("a2"), song("a3"))); val siti = party.guest("Siti"); siti.jam.queue.until { it.size == 4 }
        ali.jam.extra.change { it.copy(fair = true, each = 2, fresh = true) }; siti.jam.extra.set.until { it.fair && it.each == 2 }
        siti.here { siti.jam.add(listOf(song("s1"))) }; ali.jam.queue.until { it.size == 5 }; assertEquals("after everybody's first", listOf("a1", "s1", "a2", "a3"), wait(ali))
        siti.jam.queue.until { it.size == 5 }; siti.here { siti.jam.add(listOf(song("s2"))) }; ali.jam.queue.until { it.size == 6 }; assertEquals(listOf("a1", "s1", "a2", "s2", "a3"), wait(ali)); siti.jam.queue.until { it.size == 6 }
        assertEquals("two are waiting already", 0, siti.here { siti.jam.add(listOf(song("s3"))) }); ali.here { ali.jam.next() }; ali.jam.now.first { ali.jam.current?.song?.id == "a1" }; siti.jam.now.first { siti.jam.current?.song?.id == "a1" }
        assertEquals("played before", 0, ali.here { ali.jam.add(listOf(song("now"))) }); assertEquals("and one with a note", 1, ali.here { ali.jam.add(listOf(song("n")), note = "lagu kita") }); siti.jam.queue.until { q -> q.any { it.slot.note == "lagu kita" } }; Unit
    }

    @Test fun heartsMoveASongUp() = runBlocking {
        val ali = party.host(listOf(song("now"), song("a"), song("b"), song("c"))); val siti = party.guest("Siti"); val abu = party.guest("Abu"); siti.jam.queue.until { it.size == 4 }; val k = siti.jam.queue.value.associate { it.song.id to it.key }
        siti.here { siti.jam.extra.heart(k.getValue("c")) }; eventually("c first") { wait(ali) == listOf("c", "a", "b") }; siti.here { siti.jam.extra.heart(k.getValue("b")) }; abu.here { abu.jam.extra.heart(k.getValue("b")) }; eventually("more hearts") { wait(abu) == listOf("b", "c", "a") }
        assertEquals("the one that plays is left alone", "now", ali.jam.current?.song?.id)
    }

    @Test fun turnsGoRound() = runBlocking {
        val ali = party.host((0..6).map { song("s$it") }, free = true); val siti = party.guest("Siti"); val a = ali.app.me!!; val s = siti.app.me!!
        ali.jam.extra.change { it.copy(turn = 2, sing = true) }; siti.jam.extra.turn.until { it.dj == a && it.singer == a }; siti.jam.extra.set.until { it.turn == 2 }; assertFalse("it is not Siti's turn", siti.jam.mayControl)
        ali.here { ali.jam.next() }; siti.jam.extra.turn.until { it.dj == a && it.left == 1 && it.singer == s }; ali.here { ali.jam.next() }; siti.jam.extra.turn.until { it.dj == s && it.singer == a }; assertTrue(siti.jam.mayControl)
        siti.here { siti.jam.next() }; ali.jam.now.first { ali.jam.current?.song?.id == "s3" }; ali.jam.extra.turn.until { it.dj == s && it.left == 1 }; ali.jam.extra.giveTurn(a); siti.jam.extra.turn.until { it.dj == a }; Unit
    }

    @Test fun aPartySoundsOnOnePhone() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b"))); val siti = party.guest("Siti"); eventually("both sound") { siti.deck.on && ali.deck.on }
        ali.jam.extra.change { it.copy(party = true) }; eventually("Siti's is silent") { !siti.deck.on }; delay(300); assertTrue(ali.deck.on); assertFalse(siti.deck.on)
        siti.here { siti.jam.play() }; eventually("her button pauses the music") { !ali.deck.on }; siti.here { siti.jam.play() }; eventually("and plays it") { ali.deck.on }; siti.here { siti.jam.next() }; ali.jam.now.first { ali.jam.current?.song?.id == "b" }; assertFalse(siti.deck.on)
        ali.jam.extra.change { it.copy(party = false) }; eventually("back in step", 4000) { siti.deck.on && abs(siti.place() - ali.place()) < 80 }
    }

    @Test fun aSpeakerThatIsLate() = runBlocking {
        val ali = party.host(listOf(song("a"))); val siti = party.guest("Siti"); eventually("in step", 4000) { siti.deck.on && abs(siti.place() - ali.place()) < 60 }
        siti.here { siti.jam.lag = 300 }; eventually("plays that much ahead", 5000) { abs(siti.place() - ali.place() - 300) < 60 }
    }

    @Test fun aRoomThatWaitsAndCounts() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b"))); ali.jam.extra.change { it.copy(name = "Malam", wait = true) }; ali.here { ali.jam.pause() }; val siti = party.guest("Siti"); siti.jam.extra.set.until { it.wait }; assertFalse(siti.deck.on)
        ali.here { ali.jam.extra.countDown() }; val at = siti.jam.extra.count.until { it > 0 }; assertTrue(at - siti.jam.extra.serverNow in 1000..JamExtras.COUNT); eventually("begins from the start", 6000) { siti.deck.on && ali.deck.on && siti.place() < 2500 }; assertFalse(siti.jam.extra.set.value.wait); siti.jam.extra.count.until { it == 0L }; Unit
    }

    @Test fun theNextSongIsVotedFor() = runBlocking {
        val more = (0..60).map { song("m$it") }; val ali = party.host(listOf(song("a"), song("b", 16), song("c")), more = more); val siti = party.guest("Siti", more = more); ali.jam.extra.change { it.copy(pick = true) }; siti.jam.extra.set.until { it.pick }; ali.here { ali.jam.next() }
        val p = siti.jam.extra.pick.until { it?.options?.size == 3 }!!; siti.here { siti.jam.extra.choose(1) }; ali.jam.extra.picks.until { it.size == 1 }
        eventually("it is put right after this one", 9000) { ids(ali).let { it.getOrNull(it.indexOf("b") + 1) } == p.options[1].id }; siti.jam.extra.pick.until { it == null }; Unit
    }

    @Test fun theQuiz() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b"))); val siti = party.guest("Siti"); val pool = (0..7).map { song("q$it").copy(title = "Tajuk $it") }
        assertFalse("too few songs", ali.jam.extra.startQuiz(pool.take(3))); assertFalse("only the host", siti.jam.extra.startQuiz(pool)); assertTrue(ali.jam.extra.startQuiz(pool, rounds = 2, seconds = 6, r = kotlin.random.Random(4)))
        val q = siti.jam.extra.quiz.until { it?.n == 1 }!!; assertEquals(4, q.options.size); assertEquals("nobody is told yet", -1, q.right); siti.jam.now.first { siti.jam.current?.song?.title == JamExtras.HIDDEN }; val s = siti.jam.current!!.song; assertNull(s.thumbnail)
        val right = q.options.indexOfFirst { o -> o.startsWith(pool.first { it.id == s.id }.title + " ") }; siti.here { siti.jam.extra.answer(right) }; siti.jam.extra.answers.until { it.size == 1 }; siti.here { siti.jam.extra.answer((right + 1) % 4) }; ali.here { ali.jam.extra.answer((right + 1) % 4) }
        val r = siti.jam.extra.quiz.until { it!!.right >= 0 }!!; assertEquals(right, r.right); assertEquals(mapOf(siti.app.me!! to 15), r.score); assertTrue("the history knows what it was", ali.jam.extra.heard.values.any { it.song.title.startsWith("Tajuk") }); ali.here { ali.jam.extra.endQuiz() }; siti.jam.extra.quiz.until { it == null }; Unit
    }

    @Test fun talkAndHistory() = runBlocking {
        val ali = party.host(listOf(song("a"), song("b"))); val siti = party.guest("Siti"); siti.here { siti.jam.extra.say("  best ni  "); siti.jam.extra.say("   ") }; assertEquals("best ni", ali.jam.extra.talk.until { it.isNotEmpty() }.single().text)
        ali.here { ali.jam.next() }; ali.jam.now.first { ali.jam.current?.song?.id == "b" }; eventually("both songs") { siti.jam.extra.heard.values.map { it.song.id } == listOf("a", "b") }; assertEquals(2, siti.jam.extra.met.size)
        assertEquals(listOf("1", "x", "2"), Jams.blend(listOf(listOf(song("1"), song("2")), listOf(song("x"), song("1"))), 9).map { it.id })
        // An older session of the same host leaves nothing behind.
        ali.jam.extra.change { it.copy(name = "Lama") }; ali.jam.extra.set.until { it.name == "Lama" }; ali.here { ali.jam.leave() }; assertNull(party.server.at(party.server.root.value, At.jam(party.g, ali.app.me!!)))
    }

    @Test fun daysAndTurns() {
        assertEquals("20270101", Circle.day(1_798_732_800_000L))
        fun f(id: String, at: Long) = Friend(id, Person(id), Member(at = at), Live())
        val l = listOf(f("b", 2), f("a", 1), f("c", 3)); val t = 1_798_732_800_000L
        assertEquals(setOf("a", "b", "c"), (0..2).map { Circle.turn(l, t + it * Circle.DAY) }.toSet()); assertEquals("the same all day", Circle.turn(l, t), Circle.turn(l, t + Circle.DAY - 1)); assertNull(Circle.turn(emptyList(), t)); assertEquals("videoid", Circle.safe("vid.eo/id"))
    }
}
