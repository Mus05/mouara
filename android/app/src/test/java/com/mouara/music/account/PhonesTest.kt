package com.mouara.music.account

import android.os.Looper
import com.mouara.music.App
import com.mouara.music.core.Eco
import com.mouara.music.core.Lock
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.data.QueueShot
import com.mouara.music.data.SongTweak
import com.mouara.music.geng.song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.time.Duration

/** 4.1: the phones of an account, older copies, what is left out of it, and the bin. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhonesTest {
    private val id = MemoryIdentity(); private val store = MemoryStore(); private lateinit var dir: File
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun wait(what: String, ok: () -> Boolean) { repeat(500) { if (ok()) return; idle(10); Thread.sleep(6) }; throw AssertionError("never: $what; ${Saver.state.value}") }
    private fun doing(block: suspend () -> Unit) { val d = CoroutineScope(Dispatchers.Main).async { runCatching { block() } }; wait("done") { d.isCompleted }; d.getCompleted().getOrThrow() }
    private fun at(p: String) = store.server.at(store.server.root.value, p)
    private fun kept() = (at("saves/user1/now/data") as? JsonPrimitive)?.content?.let { Pack.read(it) }
    private fun enter() { doing { Account.signUp("Mus", 0, "m@example.com", "rahsia-betul") }; wait("saved") { Saver.state.value.at > 0 && !Saver.state.value.working } }

    @Before fun start() { dir = Files.createTempDirectory("ph").toFile(); Eco.mode.value = "off"; Library.replaceAll(LibraryData()); Saver.prefs.forEach { it.reset() }; Prefs.theme.value = "system"; Account.use(id, store, dir, App.scope) }
    @After fun stop() { Saver.prefs.forEach { it.reset() }; dir.deleteRecursively() }

    @Test fun phonesKnowEachOther() {
        Library.setLiked(song("a"), true); enter()
        val mine = "devices/user1/${Phones.id}"; assertNotNull(at("$mine/name")); val p = Saver.phones!!
        doing { store.put(mapOf("devices/user1/lain/name" to JsonPrimitive("Tablet"), "devices/user1/lain/at" to JsonPrimitive(5), "devices/user1/lain/app" to JsonPrimitive(28))) }
        doing { assertEquals(setOf("Tablet", Phones.called()), p.all("user1").map { it.name }.toSet()); p.rename("user1", "Telefon Mus"); assertEquals("Telefon Mus", p.all("user1").first { it.id == Phones.id }.name) }
        // Listening on the other one goes on here.
        val q = QueueShot((1..200).map { song("s$it") }, 150, 73_000, "Hujan"); doing { store.put(mapOf("queues/user1/lain" to JsonPrimitive(Phones.pack(q)!!))) }
        doing { val r = p.queue("user1", "lain")!!; assertEquals("s151", r.songs[r.index].id); assertEquals(73_000, r.pos); assertEquals("Hujan", r.name); assertTrue(r.songs.size <= 100) }
        // The other phone sends this one away.
        doing { p.sendAway("user1", Phones.id) }; assertEquals("not at once", Account.State.In, Account.state.value)
        Saver.now(); wait("signed out") { Account.state.value == Account.State.SignedOut }; assertEquals("the songs stay", 1, Library.data.value.liked.size)
        doing { Account.signIn("m@example.com", "rahsia-betul") }; wait("and it may come back") { Saver.state.value.at > 0 && !Saver.state.value.working }; assertEquals(Account.State.In, Account.state.value)
        doing { id.confirm("rahsia-betul"); Account.delete() }; for (x in listOf("devices/user1", "queues/user1", "copies/user1", "copiesAt/user1", "saves/user1/now")) assertNull(x, at(x))
    }

    @Test fun aQueueThatIsMostlyFilesOfThisPhone() = runBlocking {
        val f = song("f").copy(localUri = "content://1"); val p = Phones(store)
        p.tell("u", QueueShot(listOf(f, f.copy(id = "g"), song("a"), song("b")), 3, 9)); val q = p.queue("u", Phones.id)!!
        assertEquals("b", q.songs[q.index].id); assertEquals(2, q.songs.size); val w = store.writes; p.tell("u", QueueShot(listOf(f), 0, 9)); assertEquals("a file plays nowhere else", w, store.writes)
    }

    @Test fun olderCopies() = runBlocking {
        val c = Copies(store); val week = Copies.WEEK; val t0 = System.currentTimeMillis()
        fun lib(n: Int) = LibraryData(liked = (1..n).map { song("l$it") }, likedAt = (1..n).associate { "l$it" to 1L }, playlists = listOf(LocalPlaylist("p", "P", listOf(song("x")))), searches = listOf("rahsia"))
        assertFalse("nothing to keep", c.keep("u", LibraryData(), t0)); assertTrue(c.keep("u", lib(1), t0)); assertFalse("once a week", c.keep("u", lib(2), t0 + 1000))
        repeat(4) { assertTrue(c.keep("u", lib(it + 2), t0, force = true)); Thread.sleep(3) }
        val all = c.all("u"); assertEquals(3, all.size); assertEquals("the oldest make room", listOf(5, 4, 3), all.map { it.songs })
        val d = c.open("u", all.last().slot)!!; assertEquals(3, d.liked.size); assertEquals("searches are nobody's business here", emptyList<String>(), d.searches); assertEquals(week, 7 * 24 * 3600_000L)
    }

    @Test fun bringingBack() {
        fun l(vararg s: String) = LibraryData(liked = s.map { song(it) }, likedAt = s.associateWith { 1L })
        val old = l("a", "b").copy(playlists = listOf(LocalPlaylist("p", "P", listOf(song("1"), song("2"))), LocalPlaylist("q", "Q", listOf(song("3")))))
        val now = l("b", "c").copy(playlists = listOf(LocalPlaylist("p", "Baru", listOf(song("2"), song("9")))), searches = listOf("x"))
        val m = Bring.missing(now, old); assertEquals(listOf("b", "c", "a"), m.liked.map { it.id }); assertEquals("Baru", m.playlists[0].name); assertEquals(listOf("2", "9", "1"), m.playlists[0].songs.map { it.id }); assertEquals("q", m.playlists[1].id); assertEquals(m.liked.size, m.likedAt.size)
        val i = Bring.instead(now, old); assertEquals(listOf("a", "b"), i.liked.map { it.id }); assertEquals("P", i.playlists[0].name); assertEquals("the rest stays", listOf("x"), i.searches)
    }

    @Test fun whatIsLeftOutStaysHereAndLeavesTheAccount() {
        Library.setLiked(song("a"), true); Library.logPlay(song("a"), 60_000); Library.addSearch("raya"); enter()
        assertEquals(1, kept()!!.library.history.size); assertTrue("theme" in kept()!!.prefs)
        Choices.skip.value = "History,Settings"; idle(21_000); wait("gone from the account") { kept()!!.library.history.isEmpty() && "theme" !in kept()!!.prefs }
        assertEquals("not from the phone", 1, Library.data.value.history.size); assertEquals(60_000L, Library.data.value.stats.totalMs); assertEquals(listOf("raya"), kept()!!.library.searches)
        // Another phone of the account writes; what is left out here is not touched by it.
        doing { val o = MemoryShelf(); val d2 = Files.createTempDirectory("o").toFile(); val k = Keeper(store, d2, o, "Lain", 28); k.sync("user1"); assertEquals("History,Settings", o.now.prefs["acc_skip"]); o.like("b"); k.sync("user1"); d2.deleteRecursively() }
        Saver.now(); wait("their like is here") { Library.data.value.liked.size == 2 }; assertEquals(1, Library.data.value.history.size); assertEquals("system", Prefs.theme.value)
        Choices.skip.value = ""; idle(21_000); wait("and in again") { kept()!!.library.history.size == 1 && "theme" in kept()!!.prefs }; assertEquals(60_000L, kept()!!.library.stats.totalMs)
    }

    @Test fun settingsOfOnePhoneOnly() {
        Library.setLiked(song("a"), true); Prefs.theme.value = "dark"; Prefs.lyricsSize.value = 40f; enter()
        Choices.setOwn(Choices.Own.Look, true); Prefs.theme.value = "light"; idle(21_000); Saver.now(); wait("done") { !Saver.state.value.working }
        assertEquals("the account keeps its own", "dark", kept()!!.prefs["theme"])
        doing { val o = MemoryShelf(); val d2 = Files.createTempDirectory("o").toFile(); val k = Keeper(store, d2, o, "Lain", 28); k.sync("user1"); o.now = o.now.copy(prefs = o.now.prefs + ("theme" to "schedule") + ("lyrics_size" to "50.0")); k.sync("user1"); d2.deleteRecursively() }
        Saver.now(); wait("the shared one follows") { Prefs.lyricsSize.value == 50f }; assertEquals("this one does not", "light", Prefs.theme.value)
        val rev = at("saves/user1/now/rev"); repeat(3) { Saver.now(); wait("done") { !Saver.state.value.working } }; assertEquals("and nobody argues about it for ever", rev, at("saves/user1/now/rev")); assertEquals("schedule", kept()!!.prefs["theme"])
        Prefs.lyricsSize.reset()
    }

    @Test fun oneSongsOwnWaysTravel() {
        val d = LibraryData(later = listOf(song("x")), tweaks = mapOf("a" to SongTweak(from = 5000, gain = -20)), places = mapOf("b" to 9L)); assertEquals(d, Pack.read(Pack.write(Saved(d))).library)
        assertFalse("4.0 may read what it knows", "\"v\":2" in raw(Pack.write(Saved(LibraryData(liked = listOf(song("a"))))))); assertTrue("\"v\":2" in raw(Pack.write(Saved(d))))
        assertEquals(mapOf("a" to 1, "c" to 3), Merge.map(mapOf("a" to 1, "b" to 2), mapOf("a" to 1, "c" to 3), mapOf("a" to 1, "b" to 2))); assertEquals(mapOf("a" to 9), Merge.map(mapOf("a" to 1), mapOf("a" to 5), mapOf("a" to 9))); assertEquals(mapOf("a" to 5), Merge.map(mapOf("a" to 1), mapOf("a" to 5), mapOf("a" to 1)))
    }
    private fun raw(t: String) = java.util.zip.GZIPInputStream(java.util.Base64.getDecoder().decode(t).inputStream()).readBytes().decodeToString()

    @Test fun theBin() {
        val p = Library.createPlaylist("Hujan", listOf(song("a"), song("b"), song("c"))); Library.removeFromPlaylist(p.id, "b"); assertEquals(1, Library.bin().size)
        Library.unbin(Library.bin()[0]); assertEquals(listOf("a", "b", "c"), Library.playlist(p.id)!!.songs.map { it.id }); assertEquals(0, Library.bin().size)
        Library.removeFromPlaylist(p.id, "b"); Library.deletePlaylist(p.id); assertNull(Library.playlist(p.id)); assertEquals(2, Library.bin().size)
        Library.unbin(Library.bin()[0]); assertEquals(listOf("a", "c"), Library.playlist(p.id)!!.songs.map { it.id }); Library.unbin(Library.bin()[0]); assertEquals(listOf("a", "b", "c"), Library.playlist(p.id)!!.songs.map { it.id })
        Library.deletePlaylist(p.id); Library.adopt { d -> d.copy(trash = d.trash.map { it.copy(at = it.at - 31L * 24 * 3600_000) }) }; assertEquals("a month is enough", 0, Library.bin().size)
    }

    @Test fun reminderAfterThreeDays() {
        val day = 24 * 3600_000L; val now = System.currentTimeMillis(); Library.setLiked(song("a"), true); enter(); assertFalse(Saver.overdue(now + 9 * day))
        store.online = false; Library.setLiked(song("b"), true); idle(21_000); wait("offline") { Saver.state.value.problem != null }
        assertFalse(Saver.overdue(now + 2 * day)); assertTrue(Saver.overdue(now + 4 * day)); assertFalse("once a day", Saver.overdue(now + 4 * day + 3600_000)); assertTrue(Saver.overdue(now + 5 * day + 7200_000))
    }

    @Test fun theLock() {
        Lock.startAgain(); Lock.on.value = true; val a = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get(); val k = shadowOf(a.getSystemService(android.app.KeyguardManager::class.java))
        k.setIsDeviceSecure(false); Lock.back(a); assertFalse("nothing to unlock with", Lock.locked)
        k.setIsDeviceSecure(true); Lock.startAgain(); Lock.back(a); assertTrue("at the start", Lock.locked); Lock.open(); Lock.away(); idle(5000); Lock.back(a); assertFalse("a moment away", Lock.locked)
        Lock.away(); idle(61_000); Lock.back(a); assertTrue(Lock.locked); Lock.prefs.forEach { it.reset() }; Lock.startAgain()
    }
}
