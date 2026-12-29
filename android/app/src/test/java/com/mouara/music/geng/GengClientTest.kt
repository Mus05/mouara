package com.mouara.music.geng

import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Several people in one gang, each on a phone of their own. */
class GengClientTest {
    private val server = MemoryServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun stop() = scope.cancel()

    private class Phone(val cloud: MemoryCloud, val app: GengClient)

    private suspend fun phone(name: String): Phone { val c = MemoryCloud(server); return Phone(c, GengClient(c, scope)).also { it.app.signUp(Person(name)) } }
    private suspend fun <T> Flow<T>.until(ok: (T) -> Boolean): T = withTimeout(5000) { first(ok) }
    private fun song(id: String) = Song(id, "Lagu $id", listOf(ArtistRef("Artis")), durationSec = 200)
    private suspend fun GengClient.code(g: String) = invite(g).until { it != null }!!

    @Test fun joinsWithTheCodeAndSeesWhoIsListening() = runBlocking {
        val ali = phone("Ali"); val siti = phone("Siti")
        val g = ali.app.create("  Geng Lepak ", 2, listOf("umum", "lagu"))
        assertEquals("Geng Lepak", ali.app.gangs.until { !it.isNullOrEmpty() }!!.getValue(g).name)
        assertEquals(listOf("umum", "lagu"), ali.app.channels(g).until { it.size == 2 }.values.map { it.name })

        val code = ali.app.code(g)
        assertEquals("Geng Lepak", siti.app.look(code)?.name)
        assertEquals(g, siti.app.join(code))
        siti.app.gangs.until { it?.containsKey(g) == true }
        ali.app.tell(song("a"), 5_000, true, Door.OPEN)

        val seen = siti.app.friends(g).until { l -> l.any { it.live.listening } }
        assertEquals("whoever is listening comes first", listOf("Ali", "Siti"), seen.map { it.person.name })
        assertEquals("a", seen[0].live.song?.id); assertEquals(5_000, seen[0].live.pos)
        assertEquals(listOf(Member.OWNER, Member.MEMBER), seen.map { it.member.role })
    }

    @Test fun aWrongCodeLeadsNowhereAndJoiningTwiceChangesNothing() = runBlocking {
        val ali = phone("Ali")
        val g = ali.app.create("G", 0, emptyList()); ali.app.gangs.until { it?.containsKey(g) == true }
        assertNull(ali.app.join("ZZZZZZZZ"))
        assertEquals(g, ali.app.join(ali.app.code(g)))
        assertEquals("still the owner", Member.OWNER, ali.app.friends(g).until { it.isNotEmpty() }.single().member.role)
    }

    @Test fun whoDropsOffIsShownAsGoneAndComesBackByThemselves() = runBlocking {
        val ali = phone("Ali"); val siti = phone("Siti")
        val g = ali.app.create("G", 0, emptyList()); ali.app.gangs.until { it?.containsKey(g) == true }
        siti.app.join(ali.app.code(g)); siti.app.gangs.until { it?.containsKey(g) == true }
        ali.app.tell(song("a"), 0, true, Door.ASK)
        siti.app.friends(g).until { l -> l.any { it.live.listening } }

        ali.cloud.drop()
        val off = siti.app.friends(g).until { l -> l.first { it.person.name == "Ali" }.live.let { !it.on } }.first { it.person.name == "Ali" }.live
        assertNull("no song is left standing", off.song); assertTrue("since when", off.seen > 0)

        ali.cloud.back()
        val on = siti.app.friends(g).until { l -> l.first { it.person.name == "Ali" }.live.listening }.first { it.person.name == "Ali" }.live
        assertEquals("a", on.song?.id); assertEquals(Door.ASK, on.door)
    }

    @Test fun whoIsTakenOutStaysOut() = runBlocking {
        val ali = phone("Ali"); val siti = phone("Siti")
        val g = ali.app.create("G", 0, emptyList()); ali.app.gangs.until { it?.containsKey(g) == true }
        val old = ali.app.code(g)
        siti.app.join(old); siti.app.gangs.until { it?.containsKey(g) == true }
        ali.app.remove(g, siti.app.me!!)
        assertEquals(emptyMap<String, Gang>(), siti.app.gangs.until { it?.isEmpty() == true })
        assertEquals(listOf("Ali"), ali.app.friends(g).until { it.size == 1 }.map { it.person.name })
        assertNull("the old code is dead", siti.app.join(old))
        assertNotEquals(old, ali.app.code(g))
        assertEquals("marked for the rules", JsonPrimitive(true), server.at(server.root.value, At.banned(g, siti.app.me!!)))
    }

    @Test fun leavingTakesEverythingOfOneselfAlong() = runBlocking {
        val ali = phone("Ali"); val siti = phone("Siti")
        val g = ali.app.create("G", 0, emptyList()); ali.app.gangs.until { it?.containsKey(g) == true }
        siti.app.join(ali.app.code(g)); siti.app.gangs.until { it?.containsKey(g) == true }
        siti.app.tell(song("b"), 0, true, Door.OPEN); val u = siti.app.me!!
        siti.app.leave(g); siti.app.gangs.until { it?.isEmpty() == true }
        siti.cloud.drop() // must not write a "last seen" into a gang that was left
        delay(100)
        listOf(At.member(g, u), At.person(g, u), At.live(g, u), At.mine(u, g)).forEach { assertNull(it, server.at(server.root.value, it)) }
    }

    @Test fun aNewNameReachesEveryGang() = runBlocking {
        val ali = phone("Ali")
        val a = ali.app.create("A", 0, emptyList()); val b = ali.app.create("B", 0, emptyList())
        ali.app.gangs.until { it?.size == 2 }
        ali.app.introduce(Person("Ali Baba", bio = "hai"))
        listOf(a, b).forEach { g -> assertEquals("Ali Baba", ali.app.friends(g).until { it.isNotEmpty() }.single().person.name) }
    }

    @Test fun filesOfThePhoneAreNeverShared() = runBlocking {
        val ali = phone("Ali")
        val g = ali.app.create("G", 0, emptyList()); ali.app.gangs.until { it?.containsKey(g) == true }
        ali.app.tell(song("x").copy(localUri = "content://media/1"), 0, true, Door.OPEN)
        val l = ali.app.friends(g).until { it.isNotEmpty() && it[0].live.on }.single().live
        assertNull(l.song); assertFalse(l.playing)
        assertFalse("content://" in server.root.value.toString())
    }

    @Test fun codes() {
        repeat(300) { val c = Codes.invite(); assertEquals(c, Codes.parse(c)); assertEquals(c, Codes.parse(Codes.link(c))) }
        assertEquals("ABCD2345", Codes.parse(" abcd-2345 "))
        listOf("", "ABCD234", "ABCD23456", "ABCD234O", "https://youtu.be/abcd").forEach { assertNull(it, Codes.parse(it)) }
        assertEquals("lagu-baru", GengClient.channelName("  Lagu Baru! ")); assertEquals("channel", GengClient.channelName("!!!"))
    }
}
