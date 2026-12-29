package com.mouara.music.geng

import com.mouara.music.yt.Playlist
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatTest {
    private val server = MemoryServer()
    private val all = ArrayList<Listener>()
    @After fun stop() = all.forEach { it.off() }
    private lateinit var g: String

    private suspend fun two(): Pair<Listener, Listener> {
        val a = Listener("Ali", server).also { all += it; it.app.signUp(Person("Ali")) }; val b = Listener("Siti", server).also { all += it; it.app.signUp(Person("Siti")) }
        g = a.app.create("G", 0, listOf("umum")); a.app.gangs.until { it?.containsKey(g) == true }
        b.app.join(a.app.invite(g).until { it != null }!!); b.app.gangs.until { it?.containsKey(g) == true }
        return a to b
    }
    private suspend fun Listener.room() = Room(app, Place(g, app.channels(g).until { it.isNotEmpty() }.keys.first()))

    @Test fun talking() = runBlocking {
        val (ali, siti) = two(); val a = ali.room(); val s = siti.room()
        val k = a.say("  hai semua "); a.say("jom")
        val got = s.messages(50).until { it.size == 2 }
        assertEquals(listOf("hai semua", "jom"), got.map { it.msg.text }); assertTrue(got[0].msg.at > 0)
        s.say("wei", re = k); s.react(k, "🔥", true); a.react(k, "🔥", true); s.react(k, "😂", true)
        val r = a.messages(50).until { it.size == 3 && it[0].reacts["🔥"]?.size == 2 && "😂" in it[0].reacts }
        assertEquals(k, r[2].msg.re)
        s.react(k, "😂", false); a.messages(50).until { "😂" !in it[0].reacts }
        a.edit(k, "hai!"); assertTrue(s.messages(50).until { it[0].msg.text == "hai!" }[0].msg.edited)
        a.delete(a.messages(50).first()[0]); assertEquals(listOf("jom", "wei"), s.messages(50).until { it.size == 2 }.map { it.msg.text })
        assertEquals("only the last ones are fetched", listOf("wei"), s.messages(1).until { it.size == 1 }.map { it.msg.text })
    }

    @Test fun dotsForWhatIsNew() = runBlocking {
        val (ali, siti) = two(); val a = ali.room(); val c = a.place.channel
        a.say("satu")
        val n = Inbox(siti.app).channels(g).until { it.unread.isNotEmpty() }
        assertEquals(setOf(c), n.unread); assertEquals("satu", n.last.getValue(c).text)
        assertTrue("not for oneself", Inbox(ali.app).channels(g).until { it.last.isNotEmpty() }.unread.isEmpty())
        siti.room().read(); Inbox(siti.app).channels(g).until { it.unread.isEmpty() }; Unit
    }

    @Test fun betweenTwo() = runBlocking {
        val (ali, siti) = two(); val x = ali.app.me!!; val y = siti.app.me!!
        assertEquals(Place.between(g, x, y), Place.between(g, y, x))
        Room(ali.app, Place.between(g, x, y)).say("rahsia")
        val n = Inbox(siti.app).direct().until { it.unread.isNotEmpty() }
        assertEquals(setOf(x), n.unread); assertEquals("rahsia", n.last.getValue(x).text)
        val s = Room(siti.app, Place.between(g, y, x)); assertEquals("rahsia", s.messages(9).until { it.isNotEmpty() }[0].msg.text)
        s.read(); Inbox(siti.app).direct().until { it.unread.isEmpty() }
        assertNull("nothing of it in the gang", server.at(server.root.value, "chat/$g"))
    }

    @Test fun songsAndPicturesInAMessage() = runBlocking {
        val (ali, siti) = two(); val a = ali.room(); val s = siti.room()
        a.say("", card = Card(song("x"))); a.say("ni", card = Card(Playlist("mp_1", "Raya", local = true), listOf(song("y"), song("z"))))
        val got = s.messages(9).until { it.size == 2 }
        assertEquals(song("x"), got[0].msg.card?.item); assertEquals(listOf("y", "z"), got[1].msg.card?.songs?.map { it.id })
        val k = a.sayMedia(Room.VOICE, "AAAA", ms = 1500, wave = "0593")
        val m = s.messages(9).until { it.size == 3 }[2]
        assertEquals("the sound is not in the list", false, "AAAA" in m.toString()); assertEquals("AAAA", s.media(k)); assertEquals(1500, m.msg.ms)
        a.delete(m); assertNull(s.media(k)); assertNull(server.at(server.root.value, "myMedia/${ali.app.me}"))
    }

    @Test fun oldMediaIsClearedAway() = runBlocking {
        val (ali, siti) = two(); val a = ali.room()
        val old = a.sayMedia(Room.PIC, "OLD"); val new = a.sayMedia(Room.PIC, "NEW")
        server.write(mapOf("myMedia/${ali.app.me}/$old/at" to JsonPrimitive(System.currentTimeMillis() - Room.KEEP_MEDIA - 1000)))
        Inbox(ali.app).tidy()
        val s = siti.room(); assertNull(s.media(old)); assertEquals("NEW", s.media(new)); assertNotNull(s.one(old))
    }

    @Test fun typingIsNotWrittenOnEveryLetter() = runBlocking {
        val (ali, siti) = two(); val a = ali.room(); val s = siti.room()
        // Both have said that they are here; from now on only typing writes.
        eventually("both shown as here") { listOf(ali, siti).all { server.at(server.root.value, At.live(g, it.app.me!!)) != null } }; delay(150); val n = server.writes
        repeat(20) { a.typing() }
        assertEquals(1, server.writes - n); assertEquals(setOf(ali.app.me), s.typers.until { it.isNotEmpty() }.keys)
        a.say("siap"); s.typers.until { it.isEmpty() }; Unit
    }

    @Test fun mentions() {
        val p = mapOf("1" to "Siti", "2" to "Siti Aminah", "3" to "Ali", "4" to "")
        assertEquals(setOf("2"), mentioned("hai @siti aminah!", p)); assertEquals(setOf("1", "3"), mentioned("@Siti @Ali", p))
        assertEquals(emptySet<String>(), mentioned("@Alia ali siti@", p))
    }

    @Test fun oddThingsDoNotBreakTheList() = runBlocking {
        val (ali, siti) = two(); val a = ali.room(); a.say("ok"); a.react(a.messages(1).until { it.isNotEmpty() }[0].key, "a/b", true)
        server.write(mapOf("${a.place.chat}/zzz" to JsonPrimitive("rubbish"), "${a.place.chat}/zzzz" to JsonObject(mapOf("by" to JsonPrimitive("u1"), "card" to JsonObject(mapOf("item" to JsonObject(mapOf("type" to JsonPrimitive("from-the-future")))))))))
        val l = siti.room().messages(9).until { it.isNotEmpty() }
        assertEquals("ok", l[0].msg.text); assertFalse(l.any { it.key == "zzz" }); assertTrue(l[0].reacts.isEmpty())
    }
}
