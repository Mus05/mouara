package com.mouara.music.geng

import com.mouara.music.data.LibraryData
import com.mouara.music.data.PlayEvent
import com.mouara.music.data.Stats
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListsTest {
    private val server = MemoryServer()
    private val all = ArrayList<Listener>()
    @After fun stop() = all.forEach { it.off() }
    private fun covered(id: String) = song(id).copy(thumbnail = "https://i/$id.jpg")

    @Test fun friendsSeeWhatIsSharedAndNothingElse() = runBlocking {
        val a = Listener("Ali", server).also { all += it; it.app.signUp(Person("Ali")) }; val b = Listener("Siti", server).also { all += it; it.app.signUp(Person("Siti")) }
        val g = a.app.create("G", 0, emptyList()); a.app.gangs.until { it?.containsKey(g) == true }
        b.app.join(a.app.invite(g).until { it != null }!!); b.app.gangs.until { it?.containsKey(g) == true }
        val mine = Lists(a.app); val hers = Lists(b.app); val u = a.app.me!!
        val raya = "Raya" to (1..5).map { covered("r$it") } + covered("file").copy(localUri = "content://1"); val gym = "Gym" to listOf(covered("g"))
        mine.share(mapOf("p1" to raya, "p2" to gym))
        val seen = hers.of(g, u).until { it.size == 2 }
        assertEquals(5, seen.getValue("p1").count); assertEquals(4, seen.getValue("p1").covers.size)
        val songs = hers.songs(g, u, "p1"); assertEquals(5, songs.size); assertEquals("artists survive the way", "Artis", songs[0].artistText)

        val n = server.writes; mine.share(mapOf("p1" to raya, "p2" to gym)); assertEquals("nothing new, nothing written", n, server.writes)
        mine.share(mapOf("p1" to raya)); hers.of(g, u).until { it.keys == setOf("p1") }; assertTrue(hers.songs(g, u, "p2").isEmpty())
        Lists(a.app).share(emptyMap()); hers.of(g, u).until { it.isEmpty() }; assertNull(server.at(server.root.value, "listSongs/$g/$u"))

        val id = hers.newGangList(g, "Roadtrip"); assertEquals(2, hers.addToGangList(g, id, listOf(song("x"), song("y")))); assertEquals("once only", 1, mine.addToGangList(g, id, listOf(song("y"), song("z"))))
        val l = mine.gangSongs(g, id).until { it?.size == 3 }!!; assertEquals(listOf("x", "y", "z"), l.map { it.song.id }); assertEquals(listOf(b.app.me, b.app.me, u), l.map { it.slot.by })
        mine.removeFromGangList(g, id, l[1].key); assertEquals(listOf("x", "z"), hers.gangSongs(g, id).until { it?.size == 2 }!!.map { it.song.id })
    }

    private fun taste(vararg a: Pair<String, Long>) = Taste(a.map { Taste.Liking(it.first, it.second) })

    @Test fun matching() {
        val a = taste("Yuna" to 900, "Hujan" to 500, "Bunkface" to 300)
        assertEquals(100, Match.percent(a, a)); assertEquals(0, Match.percent(a, taste("X" to 9, "Y" to 9, "Z" to 9)))
        assertNull("too little to say", Match.percent(a, taste("Yuna" to 1)))
        val b = taste("yuna " to 800, "Hujan" to 10, "Metallica" to 900); val p = Match.percent(a, b)!!
        assertEquals("the same from both sides", p, Match.percent(b, a)); assertTrue("$p", p in 40..80)
        assertEquals(listOf("Yuna", "Hujan"), Match.common(a, b))
    }

    @Test fun blendAndChart() {
        val a = Taste(songs = listOf("1", "2", "both").map { song(it) }); val b = Taste(songs = listOf("both", "7", "8", "9").map { song(it) })
        assertEquals(listOf("both", "1", "7", "2", "8", "9"), Match.blend(a, b).map { it.id })
        val now = 10_000_000_000L; fun w(at: Long, vararg s: Pair<String, Int>) = Taste(week = s.map { Taste.Played(song(it.first), it.second) }, at = at)
        val c = Match.chart(mapOf("u" to w(now, "x" to 9, "y" to 1), "v" to w(now, "y" to 1), "old" to w(1, "z" to 99)), now)
        assertEquals(listOf("y", "x"), c.map { it.first.id }); assertEquals(mapOf("u" to 1, "v" to 1), c[0].second)
    }

    @Test fun tasteComesFromTheLibraryWithoutItsHistory() {
        val now = 10_000_000_000L; val day = 24 * 3600_000L
        val d = LibraryData(
            liked = listOf(song("l")), likedAt = mapOf("l" to 1L), stats = Stats(artistMs = mapOf("A" to 500_000L, "B" to 100L)),
            history = listOf(PlayEvent(song("n"), now - day, 60_000), PlayEvent(song("n"), now - day, 60_000), PlayEvent(song("o"), now - 9 * day, 60_000), PlayEvent(song("f").copy(localUri = "file://"), now, 60_000)),
        )
        val t = Match.taste(d, now)
        assertEquals(listOf("A"), t.artists.map { it.name }); assertEquals(listOf("n" to 2), t.week.map { it.song.id to it.n }); assertEquals(120_000, t.weekMs)
        assertEquals("a liked song weighs more", listOf("l", "n", "o"), t.songs.map { it.id })
    }

    /** What really comes back from Firebase: lists as lists, gaps and numbers its own way. */
    @Test fun theDatabaseGivesListsBack() {
        val s = song("a").copy(artists = listOf(com.mouara.music.yt.ArtistRef("X"), com.mouara.music.yt.ArtistRef("Y", "id")))
        val back = s.tree().toPlain().toJson(); assertEquals(s, back.read<com.mouara.music.yt.Song>())
        assertTrue(mapOf("0" to "a", "1" to "b").toJson() is JsonArray); assertTrue(mapOf("0" to "a", "2" to "b").toJson() is JsonObject); assertTrue(emptyMap<String, Any>().toJson() is JsonObject)
        assertEquals(1.0f, mapOf("ratio" to 1L).toJson().read<Msg>()!!.ratio, 0f)
    }
}
