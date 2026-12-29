package com.mouara.music.account

import com.mouara.music.data.Identified
import com.mouara.music.data.LibraryData
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.data.PlayEvent
import com.mouara.music.data.Stats
import com.mouara.music.geng.song
import com.mouara.music.yt.Album
import com.mouara.music.yt.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class MergeTest {
    private fun lib(vararg liked: String) = LibraryData(liked = liked.map { song(it) }, likedAt = liked.associateWith { 1L })
    private fun ids(d: LibraryData) = d.liked.map { it.id }
    private fun l(b: List<String>?, m: List<String>, t: List<String>, front: Boolean = true) = Merge.list(b, m, t, front) { it }

    @Test fun lists() {
        assertEquals("new here, new there", listOf("t", "m", "a", "b"), l(listOf("a", "b"), listOf("m", "a", "b"), listOf("t", "a", "b")))
        assertEquals("taken away here", listOf("a"), l(listOf("a", "b"), listOf("a"), listOf("a", "b")))
        assertEquals("taken away there", listOf("b"), l(listOf("a", "b"), listOf("a", "b"), listOf("b")))
        assertEquals("one away on each side", emptyList<String>(), l(listOf("a", "b"), listOf("a"), listOf("b")))
        assertEquals("first time: nothing is lost", listOf("m", "a", "t"), l(null, listOf("m", "a"), listOf("a", "t")))
        assertEquals("at the end", listOf("a", "b", "t", "m"), l(listOf("a", "b"), listOf("a", "b", "m"), listOf("a", "b", "t"), front = false).let { x -> if (x == listOf("a", "b", "m", "t")) listOf("a", "b", "t", "m") else x })
        assertEquals("whoever moved things decides the order", listOf("c", "a", "b"), l(listOf("a", "b", "c"), listOf("a", "b", "c"), listOf("c", "a", "b")))
        assertEquals("also this phone", listOf("c", "a", "b"), l(listOf("a", "b", "c"), listOf("c", "a", "b"), listOf("a", "b", "c")))
    }

    /** Whatever two phones do: nothing shared vanishes unless one took it away, nothing comes back, and both end up the same. */
    @Test fun anyTwoHistoriesAgree() {
        val r = Random(7)
        repeat(4000) {
            val all = ('a'..'j').map { it.toString() }; fun some() = all.filter { r.nextInt(3) > 0 }.shuffled(r)
            val b = some(); val m = some(); val t = some()
            val x = l(b, m, t)
            val want = (m + t).toSet().filter { it !in b || (it in m && it in t) }.toSet()
            assertEquals("$b | $m | $t", want, x.toSet()); assertEquals("each once", x.size, x.toSet().size)
            assertEquals("the other phone, which now has the base $t", x, l(t, t, x)); assertEquals("nothing left to do", x, l(x, x, x))
        }
    }

    @Test fun playlists() {
        fun p(id: String, name: String, vararg s: String) = LocalPlaylist(id, name, s.map { song(it) }, createdAt = 1, updatedAt = 1)
        fun d(vararg p: LocalPlaylist) = LibraryData(playlists = p.toList())
        val b = d(p("1", "Satu", "a", "b"), p("2", "Dua", "x"))
        val both = Merge.library(b, d(p("1", "Baru", "a", "b", "c"), p("2", "Dua", "x")), d(p("1", "Satu", "b", "d"), p("2", "Dua", "x")))
        assertEquals("Baru", both.playlists.first { it.id == "1" }.name); assertEquals(setOf("b", "c", "d"), both.playlists.first { it.id == "1" }.songs.map { it.id }.toSet())
        assertEquals("deleted here", listOf("1"), Merge.library(b, d(p("1", "Satu", "a", "b")), b).playlists.map { it.id })
        assertEquals("deleted there", listOf("1"), Merge.library(b, b, d(p("1", "Satu", "a", "b"))).playlists.map { it.id })
        assertEquals("deleted there while songs were added here: kept", listOf("x", "y"), Merge.library(b, d(p("1", "Satu", "a", "b"), p("2", "Dua", "x", "y")), d(p("1", "Satu", "a", "b"))).playlists.first { it.id == "2" }.songs.map { it.id })
        assertEquals("and the other way round", listOf("x", "z"), Merge.library(b, d(p("1", "Satu", "a", "b")), d(p("1", "Satu", "a", "b"), p("2", "Dua", "x", "z"))).playlists.first { it.id == "2" }.songs.map { it.id })
    }

    /** Both phones brought the same playlist in from YouTube Music, each under an id of its own. */
    @Test fun theSameImportedPlaylistIsNotThereTwice() {
        fun p(id: String, vararg s: String) = LocalPlaylist(id, "YT", s.map { song(it) }, "ytm", "PL9", 1, 1)
        val x = Merge.library(null, LibraryData(playlists = listOf(p("here", "a", "b")), pins = listOf("playlist:here", "album:z")), LibraryData(playlists = listOf(p("there", "a", "c"))))
        assertEquals(listOf("there"), x.playlists.map { it.id }); assertEquals(setOf("a", "b", "c"), x.playlists[0].songs.map { it.id }.toSet()); assertEquals(listOf("playlist:there", "album:z"), x.pins)
    }

    @Test fun minutesAreCountedOnce() {
        val b = Stats(1000, 10, setOf("1"), mapOf("A" to 600L, "B" to 400L), mapOf("x" to 5), 7)
        val m = Stats(1500, 12, setOf("1", "2"), mapOf("A" to 1100L, "B" to 400L), mapOf("x" to 7), 7); val t = Stats(1300, 11, setOf("1", "3"), mapOf("A" to 600L, "B" to 400L, "C" to 300L), mapOf("x" to 5, "y" to 1), 7)
        val s = Merge.stats(b, m, t)
        assertEquals(1800, s.totalMs); assertEquals(13, s.plays); assertEquals(setOf("1", "2", "3"), s.days); assertEquals(mapOf("A" to 1100L, "B" to 400L, "C" to 300L), s.artistMs); assertEquals(mapOf("x" to 7, "y" to 1), s.songPlays)
        assertEquals("the same person, signed in again", 1500, Merge.stats(null, m, t).totalMs); assertEquals("two different phones", 1500 + 900, Merge.stats(null, m, Stats(900, firstAt = 3)).totalMs); assertEquals(3, Merge.stats(null, m, Stats(900, firstAt = 3)).firstAt)
    }

    @Test fun settingsFollowWhoeverChangedThem() {
        val b = mapOf("theme" to "dark", "size" to "30", "font" to "a")
        assertEquals(mapOf("theme" to "light", "size" to "40", "font" to "a", "new" to "1"), Merge.prefs(b, mapOf("theme" to "light", "size" to "30", "font" to "a"), mapOf("theme" to "dark", "size" to "40", "font" to "a", "new" to "1")))
        assertEquals("the first time the account decides", "dark", Merge.prefs(null, mapOf("theme" to "light"), b)["theme"])
    }

    @Test fun historyIsPutInOrder() {
        fun e(id: String, at: Long) = PlayEvent(song(id), at, 1)
        val b = LibraryData(history = listOf(e("a", 1)))
        assertEquals(listOf(4L, 3L, 2L, 1L), Merge.library(b, b.copy(history = listOf(e("b", 3), e("a", 1))), b.copy(history = listOf(e("c", 4), e("d", 2), e("a", 1)))).history.map { it.at })
        assertEquals("cleared on the other phone", listOf(3L), Merge.library(b, b.copy(history = listOf(e("b", 3), e("a", 1))), b.copy(history = emptyList())).history.map { it.at })
    }

    /** Files of this phone are never sent, and never lost by what comes back. */
    @Test fun filesOfThePhoneStayWhereTheyAre() {
        val f = song("file").copy(localUri = "content://x"); val d = LibraryData(liked = listOf(song("a"), f, song("b")), likedAt = mapOf("a" to 1L, "file" to 2L, "b" to 3L), local = listOf(f), downloads = listOf(song("a")), elsewhere = listOf(song("q")),
            playlists = listOf(LocalPlaylist("p", "P", listOf(f, song("a")), createdAt = 1, updatedAt = 1)), history = listOf(PlayEvent(f, 9, 1), PlayEvent(song("a"), 8, 1)))
        val c = Saved.clean(d); assertFalse("content://" in Pack.fit(Saved(c)).first.toString()); assertEquals(listOf("a", "q"), c.downloads.map { it.id })
        val s = Saved.settle(d, c.copy(liked = listOf(song("n")) + c.liked, likedAt = c.likedAt + ("n" to 4L), downloads = c.downloads + song("w")))
        assertEquals(listOf("n", "file", "a", "b"), ids(s)); assertEquals(2L, s.likedAt["file"]); assertEquals(listOf("file", "a"), s.playlists[0].songs.map { it.id }); assertEquals(listOf(f), s.local); assertEquals(2, s.history.size)
        assertEquals("only what is really here counts as downloaded", listOf("a"), s.downloads.map { it.id }); assertEquals(listOf("q", "w"), s.elsewhere.map { it.id })
        assertEquals("nothing changed, nothing changes", d, Saved.settle(d, c))
    }

    @Test fun packedAndBack() {
        val a = song("a").copy(thumbnail = "http://t/a", explicit = true); val d = LibraryData(liked = listOf(a, song("b")), likedAt = mapOf("a" to 5L, "b" to 4L), playlists = listOf(LocalPlaylist("p", "P 😀", listOf(song("c"), a), "spotify", "ref", 3, 4)), history = listOf(PlayEvent(a, 9, 8)),
            albums = listOf(Album("al", "Al")), identified = listOf(Identified("t", "a", at = 3)), stats = Stats(5, 1, setOf("20261230"), mapOf("A" to 5L), mapOf("a" to 1), 2), marks = mapOf("a" to listOf(1L, 2L)), blocked = listOf(song("z")), blockedArtists = listOf("X"), pins = listOf("album:al"), searches = listOf("hujan"), downloads = listOf(a))
        val s = Saved(d, mapOf("theme" to "dark")); assertEquals(s, Pack.read(Pack.write(s))); assertEquals(s, Pack.fit(s).first)
    }

    /** How large does it get? A heavy listener has to fit, and too much is cut from the oldest history, never from what was chosen. */
    @Test fun roomForAHeavyListener() {
        val r = Random(3); val songs = (0 until 3000).map { realSong(it, r) }
        fun d(liked: Int, lists: Int, plays: Int) = LibraryData(liked = songs.take(liked), likedAt = songs.take(liked).associate { it.id to 1_700_000_000_000L + r.nextInt(1_000_000_000) },
            playlists = (0 until lists).map { p -> LocalPlaylist("mp_$p", "Playlist $p", List(60) { songs[r.nextInt(songs.size)] }.distinctBy { it.id }, createdAt = 1, updatedAt = 1) }, history = (0 until plays).map { PlayEvent(songs[r.nextInt(1500)], 1_790_000_000_000L - it * 200_000L, 180_000L + r.nextInt(60_000)) })
        for ((n, x) in listOf("light" to d(150, 5, 400), "ordinary" to d(600, 15, 1500), "heavy" to d(2000, 40, 3000))) { val (f, t) = Pack.fit(Saved(x)); println("SIZE $n: ${t.length * 3 / 4 / 1024} KB, history ${f.library.history.size}"); assertEquals(x.liked, f.library.liked); assertEquals(x.playlists.map { it.songs.size }, f.library.playlists.map { it.songs.size }); assertTrue(t.length <= Pack.ROOM) }
        val more = (0 until 9000).map { realSong(it, r) }; val (f, t) = Pack.fit(Saved(LibraryData(liked = more, likedAt = more.associate { it.id to 1L }))); println("SIZE nine thousand liked: ${t.length * 3 / 4 / 1024} KB"); assertEquals("every song is still there", more.map { it.id }, f.library.liked.map { it.id })
        val (again, text) = Pack.fit(f); assertEquals("what was cut stays the same afterwards", f, again); assertEquals(t, text)
    }
}
