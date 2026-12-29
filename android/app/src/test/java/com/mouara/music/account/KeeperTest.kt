package com.mouara.music.account

import com.mouara.music.geng.CloudError
import com.mouara.music.geng.song
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Phones of one person, and their account. */
class KeeperTest {
    private val store = MemoryStore()
    private val dirs = ArrayList<File>()
    @After fun tidy() { dirs.forEach { it.deleteRecursively() } }

    private inner class Phone(val name: String, val line: MemoryStore = MemoryStore(store.server)) {
        val dir: File = Files.createTempDirectory("keep").toFile().also { dirs += it }
        val shelf = MemoryShelf()
        var keeper = Keeper(line, dir, shelf, name, 25)
        /** The app was closed and opened again. */
        fun restart() { keeper = Keeper(line, dir, shelf, name, 25) }
        suspend fun sync(choice: Keeper.Choice? = null) = keeper.sync("u", choice = choice)
    }
    private suspend fun rounds(vararg p: Phone) { repeat(2) { p.forEach { it.sync() } } }
    private fun rev() = store.server.at(store.server.root.value, "saves/u/now/rev").toString()

    @Test fun aNewPhoneGetsEverything() = runBlocking {
        val a = Phone("Lama"); a.shelf.like("x", "y"); a.shelf.list("p", "Hujan", "x", "z"); a.shelf.listen("x", 100); a.shelf.now = a.shelf.now.copy(prefs = mapOf("theme" to "dark")); a.sync()
        val b = Phone("Baru"); b.shelf.now = b.shelf.now.copy(prefs = mapOf("theme" to "system")); assertTrue(b.sync() is Keeper.Outcome.Done)
        assertEquals(a.shelf.now, b.shelf.now); assertEquals("dark", b.shelf.now.prefs["theme"]); assertEquals("nothing had to be written back", "1", rev())
    }

    @Test fun changesGoBothWaysAndStop() = runBlocking {
        val a = Phone("A"); val b = Phone("B"); a.shelf.like("x", "y"); a.sync(); b.sync()
        a.shelf.like("a1"); b.shelf.like("b1"); b.shelf.unlike("y"); a.shelf.listen("a1", 50); b.shelf.listen("b1", 60); rounds(a, b)
        assertEquals(a.shelf.now, b.shelf.now); assertEquals(setOf("a1", "b1", "x"), a.shelf.liked.toSet()); assertEquals(120_000L, a.shelf.now.library.stats.totalMs)
        val w = a.line.writes + b.line.writes; repeat(3) { rounds(a, b) }; assertEquals("quiet when nothing happens", w, a.line.writes + b.line.writes)
        val r = a.line.reads; a.keeper.sync("u", look = false); assertEquals("and the account is not even asked", r, a.line.reads)
    }

    @Test fun twoAtTheSameMomentLoseNothing() = runBlocking {
        val a = Phone("A"); val b = Phone("B"); a.shelf.like("x"); a.sync(); b.sync()
        a.shelf.like("a1"); b.shelf.like("b1"); a.line.before = { b.sync() }; a.sync(); b.sync()
        assertEquals(setOf("a1", "b1", "x"), a.shelf.liked.toSet()); assertEquals(a.shelf.now, b.shelf.now)
        val many = (1..5).map { Phone("P$it") }; many.map { p -> async { p.sync(); p.shelf.like("own-${p.name}"); p.sync() } }.awaitAll(); rounds(*many.toTypedArray())
        assertEquals(5, many[0].shelf.liked.count { it.startsWith("own-") }); many.forEach { assertEquals(many[0].shelf.liked.toSet(), it.shelf.liked.toSet()) }
    }

    /** The account took it, but the phone never heard. Counting it again would double the minutes. */
    @Test fun aLostAnswerIsNotCountedTwice() = runBlocking {
        val a = Phone("A"); a.shelf.listen("x", 1); a.sync(); a.shelf.listen("x", 2); a.line.loseAnswer = true
        try { a.sync(); fail() } catch (e: CloudError) { assertEquals(CloudError.Kind.Offline, e.kind) }
        a.shelf.listen("x", 3); a.restart(); a.sync(); assertEquals(180_000L, a.shelf.now.library.stats.totalMs); assertEquals(3, a.shelf.now.library.history.size)
        val b = Phone("B"); b.sync(); assertEquals(180_000L, b.shelf.now.library.stats.totalMs)
    }

    @Test fun offlineForDaysAndRestarted() = runBlocking {
        val a = Phone("A"); val b = Phone("B"); a.shelf.like("x", "y"); a.shelf.list("p", "P", "x"); a.sync(); b.sync(); b.line.online = false
        a.shelf.unlike("x"); a.shelf.edit { d -> d.copy(playlists = d.playlists.map { it.copy(songs = it.songs + song("new")) }) }; a.sync()
        b.shelf.like("b1"); try { b.sync(); fail() } catch (_: CloudError) {}; b.restart(); b.line.online = true; b.sync(); a.sync()
        assertEquals("what A took away stays away", setOf("b1", "y"), b.shelf.liked.toSet()); assertEquals(listOf("x", "new"), b.shelf.now.library.playlists[0].songs.map { it.id }); assertEquals(a.shelf.now, b.shelf.now)
    }

    @Test fun theUserDecidesWhenBothHaveMusic() = runBlocking {
        val a = Phone("Samsung"); a.shelf.like("a1", "a2"); a.shelf.list("p", "P"); a.sync()
        fun other() = Phone("Lain").also { it.shelf.like("b1") }
        val both = other(); val ask = both.sync() as Keeper.Outcome.Ask; assertEquals("Samsung", ask.head.phone); assertEquals(2, ask.head.songs); assertEquals(1, ask.head.lists); assertEquals("untouched until then", listOf("b1"), both.shelf.liked)
        assertTrue("and asked again after a restart", both.also { it.restart() }.sync() is Keeper.Outcome.Ask)
        val acc = other(); acc.sync(Keeper.Choice.Account); assertEquals(listOf("a1", "a2"), acc.shelf.liked); assertEquals("kept a copy first", 1, acc.shelf.backups)
        both.sync(Keeper.Choice.Both); assertEquals(setOf("a1", "a2", "b1"), both.shelf.liked.toSet()); a.sync(); assertEquals(setOf("a1", "a2", "b1"), a.shelf.liked.toSet())
        val mine = other().also { it.shelf.unlike("b1"); it.shelf.like("only") }; mine.sync(Keeper.Choice.Phone); assertEquals(listOf("only"), mine.shelf.liked); a.sync(); assertEquals("the others follow", listOf("only"), a.shelf.liked); assertTrue(a.shelf.now.library.playlists.isEmpty())
    }

    @Test fun anotherAccountOnTheSamePhoneIsAnotherStory() = runBlocking {
        val a = Phone("A"); a.shelf.like("x"); a.sync(); a.keeper.sync("w"); assertEquals("each account its own number", "1", store.server.at(store.server.root.value, "saves/w/now/rev").toString())
        a.shelf.unlike("x"); a.shelf.like("y"); a.keeper.sync("w"); val b = Phone("B"); b.sync(); assertEquals("the first one is as it was", listOf("x"), b.shelf.liked)
    }

    @Test fun emptiedElsewhereItIsFilledAgain() = runBlocking {
        val a = Phone("A"); a.shelf.like("x"); a.sync(); a.shelf.like("y"); a.sync(); store.server.write(mapOf("saves/u/now" to null)); a.sync()
        assertEquals(listOf("y", "x"), a.shelf.liked); assertEquals("1", rev())
    }

    @Test fun aNewerFormatIsLeftAlone() = runBlocking {
        val a = Phone("A"); a.shelf.like("x"); a.sync()
        val o = java.io.ByteArrayOutputStream(); java.util.zip.GZIPOutputStream(o).use { it.write("""{"v":${Pack.FORMAT + 1},"wonders":[1]}""".toByteArray()) }
        val node = com.mouara.music.core.Net.json.parseToJsonElement("""{"rev":2,"at":1,"data":"${java.util.Base64.getEncoder().encodeToString(o.toByteArray())}"}"""); store.server.write(mapOf("saves/u/now" to node))
        try { a.sync(); fail() } catch (_: Pack.Newer) {}; assertEquals("2", rev()); assertEquals(listOf("x"), a.shelf.liked)
    }
}
