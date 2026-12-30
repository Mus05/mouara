package com.mouara.music

import com.mouara.music.account.Merge
import com.mouara.music.account.Pack
import com.mouara.music.account.Saved
import com.mouara.music.data.KeptLine
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.data.PlayEvent
import com.mouara.music.data.Releases
import com.mouara.music.data.Rules
import com.mouara.music.data.SmartRule
import com.mouara.music.data.SongNote
import com.mouara.music.data.SongTweak
import com.mouara.music.data.Stats
import com.mouara.music.data.Want
import com.mouara.music.playback.Keep
import com.mouara.music.share.Codes
import com.mouara.music.share.Gathering
import com.mouara.music.share.ListImport
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.ArtistPage
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Shelf
import com.mouara.music.yt.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64
import java.util.zip.GZIPInputStream

/** Features 296-320: what the library knows and does. */
class Library42Test {
    private fun s(id: String, title: String = "Lagu $id", artist: String = "Artis", sec: Int = 200, year: String? = null) = Song(id, title, listOf(ArtistRef(artist)), durationSec = sec, year = year)
    private val day = 24 * 3600_000L; private val now = System.currentTimeMillis()
    private fun v(x: Saved) = Regex("\"v\":(\\d)").find(GZIPInputStream(Base64.getDecoder().decode(Pack.write(x)).inputStream()).readBytes().decodeToString())?.groupValues?.get(1)?.toInt() ?: 1

    @Before fun empty() = Library.replaceAll(LibraryData())

    @Test fun rules() {
        val a = s("a", artist = "Siti", year = "1997"); val b = s("b", "Malam", "M. Nasir", 420, "2005"); val c = s("c", artist = "Siti", sec = 150); val x = s("x")
        val d = LibraryData(liked = listOf(a, b), likedAt = mapOf("a" to now - day, "b" to now - 90 * day), history = listOf(PlayEvent(c, now - day, 1), PlayEvent(a, now - 60 * day, 1)), stats = Stats(songPlays = mapOf("a" to 9, "c" to 1)),
            notes = mapOf("b" to SongNote(b, 5, listOf("Hujan")), "c" to SongNote(c, 3)), blocked = listOf(x), later = listOf(x))
        fun ids(vararg w: Want, any: Boolean = false, order: String = "title", limit: Int = 0) = Rules.songs(SmartRule(w.toList(), any, order, limit), d, now).map { it.id }.toSet()
        assertEquals(setOf("a", "b"), ids(Want("liked"))); assertEquals(setOf("c"), ids(Want("notliked"))); assertEquals("a blocked song never comes in", setOf("a", "b", "c"), ids())
        assertEquals(setOf("b", "c"), ids(Want("stars", "3"))); assertEquals(setOf("b"), ids(Want("tag", "hujan"))); assertEquals(setOf("a", "c"), ids(Want("artist", "siti")))
        assertEquals(setOf("a"), ids(Want("plays", "5"))); assertEquals(setOf("b", "c"), ids(Want("fewplays", "1"))); assertEquals(setOf("c"), ids(Want("heard", "7"))); assertEquals("never heard counts too", setOf("a", "b"), ids(Want("unheard", "30")))
        assertEquals(setOf("a"), ids(Want("newlike", "30"))); assertEquals(setOf("c"), ids(Want("short", "3"))); assertEquals(setOf("b"), ids(Want("long", "5")))
        assertEquals(setOf("a"), ids(Want("to", "1999"))); assertEquals(setOf("b"), ids(Want("from", "2000"))); assertEquals(setOf("a"), ids(Want("artist", "siti"), Want("liked"))); assertEquals(setOf("a", "b", "c"), ids(Want("artist", "siti"), Want("liked"), any = true))
        assertEquals("a rule of a later version shuts nothing out", setOf("a", "b"), ids(Want("liked"), Want("mood", "9")))
        assertEquals(listOf("b", "c", "a"), Rules.songs(SmartRule(order = "stars"), d, now).map { it.id }); assertEquals(1, ids(limit = 1).size)
        assertEquals("the same all day", Rules.songs(SmartRule(order = "random"), d, now).map { it.id }, Rules.songs(SmartRule(order = "random"), d, now).map { it.id })
    }

    @Test fun aLockedPlaylistStaysAsItIs() {
        val p = Library.createPlaylist("P", listOf(s("a"), s("b"), s("c")))
        fun ids() = Library.playlist(p.id)!!.songs.map { it.id }
        Library.lockPlaylist(p.id, true)
        Library.addToPlaylist(p.id, listOf(s("d"))); Library.removeFromPlaylist(p.id, "a"); Library.movePlaylistSong(p.id, 0, 2); Library.renamePlaylist(p.id, "Q"); Library.deletePlaylist(p.id); assertEquals(0, Library.dedupePlaylist(p.id))
        assertEquals(listOf("a", "b", "c"), ids()); assertEquals("P", Library.playlist(p.id)!!.name); assertTrue("nothing went to the bin either", Library.bin().isEmpty())
        Library.lockPlaylist(p.id, false); Library.removeFromPlaylist(p.id, "a"); assertEquals(listOf("b", "c"), ids())
        assertTrue(Library.canUndoList(p.id)); Library.undoList(p.id); assertEquals(listOf("a", "b", "c"), ids()); Library.undoList(p.id); assertEquals("undone twice is done again", listOf("b", "c"), ids())
        Library.lockPlaylist(p.id, true); assertFalse(Library.canUndoList(p.id))
        Library.upsertImported("Baru", listOf(s("z")), "ytm", "PL"); val y = Library.data.value.playlists.first { it.sourceRef == "PL" }; Library.lockPlaylist(y.id, true); Library.upsertImported("Lain", emptyList(), "ytm", "PL")
        assertEquals("syncing leaves it alone too", listOf("z"), Library.playlist(y.id)!!.songs.map { it.id })
    }

    @Test fun likedSongsOfChosenArtistsJoin() {
        val p = Library.createPlaylist("Siti"); Library.editPlaylist(p.id) { it.copy(grow = listOf("siti")) }
        Library.setLiked(s("a", artist = "Siti"), true); Library.setLiked(s("b", artist = "Lain"), true); Library.mergeLiked(listOf(s("c", artist = "Siti"), s("a", artist = "Siti")))
        assertEquals(listOf("a", "c"), Library.playlist(p.id)!!.songs.map { it.id }); Library.setLiked(s("a"), false); assertEquals("it is not taken out again", 2, Library.playlist(p.id)!!.songs.size)
    }

    @Test fun listsThatFillThemselves() {
        Library.setLiked(s("a"), true); val p = Library.createSmart("Suka", SmartRule(listOf(Want("liked")), order = "liked")); assertEquals(listOf("a"), Library.playlist(p.id)!!.songs.map { it.id })
        Library.setLiked(s("b"), true); Library.refill(p.id); assertEquals(2, Library.playlist(p.id)!!.songs.size); val same = Library.data.value; Library.refill(); assertTrue("nothing new, nothing written", same === Library.data.value)
    }

    @Test fun tags() {
        Library.tag(listOf(s("a"), s("b")), " #Hujan "); Library.tag(listOf(s("a")), "hujan"); Library.tag(listOf(s("a")), "Gim"); Library.note(s("c")) { it.copy(stars = 4, text = "raya") }
        assertEquals(listOf("hujan" to 2, "gim" to 1), Library.tags().map { it.first.lowercase() to it.second.size }); assertEquals(2, Library.note("a")!!.tags.size)
        Library.renameTag("hujan", "Ribut"); assertEquals(listOf("Ribut"), Library.note("b")!!.tags); Library.renameTag("RIBUT", null); assertNull("without a word left the note is gone", Library.note("b")); Library.note(s("c")) { it.copy(stars = 0) }; assertEquals("raya", Library.note("c")!!.text)
    }

    @Test fun firstTimeHeard() {
        Library.adopt { it.copy(history = listOf(PlayEvent(s("a"), 50, 9), PlayEvent(s("b"), 30, 9), PlayEvent(s("a"), 10, 9))) }
        assertEquals("from the history of before", mapOf("a" to 10L, "b" to 30L), Library.firsts()); Library.logPlay(s("n"), 40_000); Library.logPlay(s("a"), 40_000); val f = Library.firsts(); assertEquals(10L, f["a"]); assertNotNull(f["n"])
        Library.clearHistory(); assertTrue(Library.firsts().isEmpty())
    }

    // ---------------------------------------------------------------- account

    private val full = LibraryData(
        liked = listOf(s("a")), likedAt = mapOf("a" to 1L), playlists = listOf(LocalPlaylist("p", "P", listOf(s("a")), createdAt = 1, updatedAt = 1, about = "Tentang", locked = true, grow = listOf("Siti")), LocalPlaylist("r", "R", emptyList(), createdAt = 1, updatedAt = 1, rule = SmartRule(listOf(Want("stars", "4")), true, "plays", 25))),
        notes = mapOf("n" to SongNote(s("n"), 4, listOf("Hujan"), "nota", 7)), folders = mapOf("playlist:p" to "Kerja"), archived = listOf("playlist:r"), lines = listOf(KeptLine(s("a"), "baris", 1000, 5)), tweaks = mapOf("a" to SongTweak(words = 200, source = "lrclib")))

    @Test fun everythingComesBackFromTheAccount() { val r = Pack.read(Pack.write(Saved(full))).library; assertEquals(full, r) }

    @Test fun olderPhonesAreOnlyKeptOutOnceThereIsSomethingNew() {
        assertEquals(1, v(Saved(LibraryData(liked = listOf(s("a")), playlists = listOf(LocalPlaylist("p", "P"))))))
        assertEquals(2, v(Saved(LibraryData(later = listOf(s("a")))))); assertEquals(2, v(Saved(LibraryData(tweaks = mapOf("a" to SongTweak(gain = -10))))))
        listOf(full.copy(playlists = emptyList(), folders = emptyMap(), archived = emptyList(), lines = emptyList(), tweaks = emptyMap()), LibraryData(folders = mapOf("k" to "F")), LibraryData(archived = listOf("k")), LibraryData(lines = full.lines), LibraryData(tweaks = full.tweaks),
            LibraryData(playlists = listOf(full.playlists[0].copy(locked = false, grow = emptyList()))), LibraryData(playlists = listOf(full.playlists[1]))).forEach { assertEquals(3, v(Saved(it))) }
    }

    @Test fun twoPhones() {
        fun n(st: Int, vararg t: String, at: Long = 1, cover: String? = null) = SongNote(s("a").copy(thumbnail = cover), st, t.toList(), "", at)
        val b = mapOf("a" to n(3, "x"))
        assertEquals("only the cover differs: theirs changed it", 5, Merge.notes(b, mapOf("a" to n(3, "x", cover = "c")), mapOf("a" to n(5, "x"))).getValue("a").stars)
        assertEquals("changed here", 1, Merge.notes(b, mapOf("a" to n(1, "x")), b).getValue("a").stars); assertTrue("taken away here", Merge.notes(b, emptyMap(), b).isEmpty()); assertTrue("taken away there", Merge.notes(b, b, emptyMap()).isEmpty())
        assertEquals("both: the later one", 2, Merge.notes(b, mapOf("a" to n(2, at = 9)), mapOf("a" to n(4, at = 5))).getValue("a").stars); assertEquals("the first time nothing is lost", setOf("a", "b"), Merge.notes(null, b, mapOf("b" to n(1))).keys)
        val base = full.copy(); val m = full.copy(playlists = full.playlists.map { it.copy(about = "Baru") }, folders = mapOf("playlist:p" to "Rumah")); val t = full.copy(playlists = full.playlists.map { if (it.id == "p") it.copy(locked = false, grow = listOf("Siti", "Nasir")) else it }, archived = emptyList())
        val r = Merge.library(base, m, t); val p = r.playlists.first { it.id == "p" }
        assertEquals("Baru", p.about); assertFalse(p.locked); assertEquals(listOf("Siti", "Nasir"), p.grow); assertEquals("Rumah", r.folders["playlist:p"]); assertTrue(r.archived.isEmpty()); assertNotNull(r.playlists.first { it.id == "r" }.rule)
    }

    @Test fun whatIsOnlyOfThisPhoneStaysOnIt() {
        val local = Song("local:1", "Fail", localUri = "file://x"); val here = full.copy(before = listOf(LocalPlaylist("p", "Dulu")), first = mapOf("a" to 3L), notes = full.notes + ("local:1" to SongNote(local, 2)), playlists = full.playlists.map { if (it.rule != null) it.copy(songs = listOf(s("a"))) else it })
        val c = Saved.clean(here); assertTrue(c.before.isEmpty() && c.first.isEmpty() && "local:1" !in c.notes && c.playlists.first { it.rule != null }.songs.isEmpty())
        val back = Saved.settle(here, Pack.read(Pack.write(Saved(c))).library); assertEquals(here.before, back.before); assertEquals(here.first, back.first); assertEquals(here.notes, back.notes); assertEquals("the songs of a rule stay too", listOf("a"), back.playlists.first { it.rule != null }.songs.map { it.id })
        val fresh = Saved.settle(LibraryData(), c); assertEquals("a new phone fills it by itself", listOf("n"), fresh.playlists.first { it.rule != null }.songs.map { it.id })
    }

    // ---------------------------------------------------------------- codes and files

    @Test fun codes() {
        val songs = (0 until 120).map { s("abcdefg%04d".format(it)) }; val c = Codes.list("Malam & Hujan = 100%", songs); assertEquals(3, c.size); assertTrue(c.all { it.length < 720 })
        val g = Gathering(); listOf(2, 0, 0, 1).forEach { assertTrue(g.add(Codes.read(c[it]) as Codes.ListPart)) }; assertTrue(g.full); assertEquals(songs.map { it.id }, g.ids); assertEquals("Malam & Hujan = 100%", g.name)
        val other = Gathering(); other.add(Codes.read(c[0]) as Codes.ListPart); assertFalse(other.add(Codes.read(Codes.list("Lain", songs.reversed())[1]) as Codes.ListPart)); assertEquals(listOf(2, 3), other.missing())
        val json = "{\"a\":\"é \u266B\"}"; assertEquals(json, (Codes.read(Codes.sound(json)) as Codes.Sound).json); assertEquals(json, (Codes.read(Codes.look(json)) as Codes.Look).json)
        listOf("", "https://x.y", "mouara://list?v=", "mouara://sound?d=%%%", "mouara://list?p=9&of=2&v=abcdefg0001", "mouara://what?d=1").forEach { assertNull(it, Codes.read(it)) }
        val bomb = Codes.sound("x".repeat(3_000_000)); assertNull("something that unpacks without end", Codes.read(bomb))
    }

    @Test fun files() {
        fun p(t: String) = ListImport.parse(t)
        val m = p("#EXTM3U\r\n#EXTINF:215,Siti Nurhaliza - Bukan Cinta Biasa\r\nhttps://music.youtube.com/watch?v=abcdefg0001\r\n#EXTINF:-1,Hujan\r\nC:\\Muzik\\x.mp3\r\nmusic/02 - Kekasih_Gelapku.mp3\r\n")
        assertEquals(listOf("abcdefg0001", null, null), m.map { it.id }); assertEquals("Bukan Cinta Biasa", m[0].title); assertEquals("Siti Nurhaliza", m[0].artist); assertEquals(215, m[0].sec); assertEquals("Hujan", m[1].title); assertEquals("Kekasih Gelapku", m[2].title)
        val e = p("\uFEFF\"Track URI\",\"Track Name\",\"Album Name\",\"Artist Name(s)\",\"Track Duration (ms)\"\n\"spotify:1\",\"Cinta, \"\"Lagi\"\"\",\"A\",\"Siti; Nasir\",\"215000\"\n"); assertEquals(listOf("Cinta, \"Lagi\""), e.map { it.title }); assertEquals("Siti,  Nasir", e[0].artist); assertEquals(215, e[0].sec)
        assertEquals(listOf("abcdefg0001"), p("Video ID,Playlist Video Creation Timestamp\nabcdefg0001,2024-01-01\n").map { it.id }); assertEquals("semicolons", "Nasir", p("Title;Artist\nMentera;Nasir\n").single().artist)
        val t = p("Lagu raya\n1. Bukan Cinta Biasa — Siti (3:45)\n02) M. Nasir - Mentera Semerah Padi\n• Dendang Perantau\nhttps://youtu.be/abcdefg0002?si=1\nhttps://example.com/a\n\n1999\n")
        assertEquals(listOf("Lagu raya", "Bukan Cinta Biasa", "Mentera Semerah Padi", "Dendang Perantau", "", "1999"), t.map { it.title }); assertEquals("M. Nasir", t[2].artist); assertEquals("abcdefg0002", t[4].id)
        assertEquals("a title with a comma is no table", 2, p("Rindu, Dendam\nHello, Goodbye").size); assertTrue(p("   ").isEmpty()); assertEquals(ListImport.MOST, p((1..1500).joinToString("\n") { "Lagu nombor $it" }).size)
        val songs = listOf(s("abcdefg0001", "Satu", "A"), s("abcdefg0002", "Dua - Live", "B")); assertEquals("what Mouara writes it can read", songs.map { it.id }, p(ListImport.toM3u("X", songs)).map { it.id })
    }

    @Test fun theRightSong() {
        val hits = listOf(s("1", "Mentera Semerah Padi (Karaoke)", "Karaoke King", 300), s("2", "Mentera Semerah Padi", "M. Nasir", 290), s("3", "Padi", "Lain"))
        fun best(t: String, a: String, sec: Int = 0, e: Boolean = false) = ListImport.best(ListImport.Row(title = t, artist = a, sec = sec, either = e), hits)?.id
        assertEquals("2", best("Mentera Semerah Padi", "M. Nasir")); assertEquals("written the other way round", "2", best("M. Nasir", "Mentera Semerah Padi", e = true)); assertEquals("2", best("Mentera Semerah Padi", "", 291)); assertNull(best("Hujan Batu", "Kumpulan X"))
    }

    // ---------------------------------------------------------------- releases, downloads

    @Test fun newReleases() {
        val a = Artist("A", "Siti"); val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        fun page(vararg x: Pair<String, Int?>) = a to ArtistPage(a, null, null, null, shelves = listOf(Shelf("Albums", x.map { Album(it.first, it.first, year = it.second?.toString()) })))
        val (one, n1) = Releases.add(Releases.Shelf(), listOf(page("old" to 2001, "this" to year)), now); assertTrue("the first look is no news", n1.isEmpty()); assertEquals(listOf("this"), one.list.map { it.album.browseId })
        val (two, n2) = Releases.add(one, listOf(page("new" to year, "older" to 1999, "old" to 2001, "none" to null)), now + 1); assertEquals(listOf("new"), n2.map { it.album.browseId }); assertEquals("new", two.list.first().album.browseId); assertEquals("Siti", two.list.first().album.artistText)
        assertTrue("told once", Releases.add(two, listOf(page("new" to year)), now + 2).second.isEmpty())
    }

    @Test fun room() {
        fun p(id: String, mb: Long, last: Long) = Keep.Piece(id, mb, last)
        assertEquals(listOf("b", "c"), Keep.victims(listOf(p("a", 5, 9), p("b", 5, 1), p("c", 5, 2), p("d", 5, 5)), 11)); assertTrue(Keep.victims(listOf(p("a", 5, 9)), 5).isEmpty())
        val d = LibraryData(liked = listOf(s("a"), Song("l", "L", localUri = "x")), playlists = listOf(LocalPlaylist("p", "P", listOf(s("b"), s("a"))), LocalPlaylist("q", "Q", listOf(s("c")))))
        assertEquals(listOf("b", "a"), Keep.wanted(d, "p,liked").map { it.id }); assertTrue(Keep.wanted(d, "").isEmpty())
    }
}
