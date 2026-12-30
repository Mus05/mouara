package com.mouara.music

import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.RadioMaker
import com.mouara.music.data.RadioMaker.Kind
import com.mouara.music.data.RadioMaker.Order
import com.mouara.music.data.Stats
import com.mouara.music.ui.screens.homeOrder
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Playlist
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Features 349-362. */
class Discover42Test {
    private fun s(id: String, artist: String = "A${id.hashCode() % 7}", sec: Int = 200, year: Int = 2015, title: String = "T$id") = Song(id, title, listOf(ArtistRef(artist)), durationSec = sec, year = "$year")
    private val old = (0 until 60).map { s("k$it", year = 1990 + it % 30) }; private val new = (0 until 120).map { s("n$it", year = 1990 + it % 30) }
    private val lib = LibraryData(liked = old.take(30), likedAt = old.take(30).associate { it.id to 1L }, stats = Stats(songPlays = old.associate { it.id to 3 }))
    private fun make(o: Order, have: Set<String> = emptySet(), d: LibraryData = lib) = RadioMaker.pick(o, d, listOf(new.take(60) + old.take(10), new.drop(60)), old.filter { RadioMaker.inDecade(it, o.decade) }, have, Random(1))

    @Test fun familiarOrNew() {
        fun share(k: Int) = make(Order(known = k)).let { l -> assertEquals(40, l.size); assertEquals("each once", 40, l.map { it.id }.toSet().size); l.count { it.id.startsWith("k") } * 100 / l.size }
        assertEquals(0, share(0)); assertTrue(share(50) in 45..55); assertEquals(100, share(100)); assertTrue(share(20) in 15..25)
        assertTrue("without what is liked", make(Order(known = 60, noLiked = true)).none { it.id in lib.likedAt }); assertTrue("nothing twice when it goes on", make(Order(known = 50), new.take(50).map { it.id }.toSet()).none { it.id in new.take(50).map { n -> n.id } })
        val l = make(Order(seeds = listOf(new[5]), known = 40)); assertEquals("begins with what was chosen", new[5].id, l[0].id); assertTrue(make(Order(known = 40), d = lib.copy(blocked = new)).none { it.id.startsWith("n") })
    }

    @Test fun aSetLength() { for (m in listOf(15, 30, 60)) { val t = RadioMaker.seconds(make(Order(minutes = m))) / 60.0; assertTrue("$m: $t", t in m - 2.0..m + 2.0) }; assertTrue(make(Order(minutes = 15, decade = 1970)).isEmpty()) }
    @Test fun oneDecade() { val l = make(Order(decade = 1990)); assertTrue(l.size > 20 && l.all { it.year!!.toInt() in 1990..1999 }) }

    @Test fun otherVersions() {
        val a = s("a", "Siti Nurhaliza", title = "Bukan Cinta Biasa"); fun k(t: String, who: String = "Siti Nurhaliza") = RadioMaker.kindOf(a, s("b", who, title = t))
        assertEquals(Kind.Live, k("Bukan Cinta Biasa (Live)")); assertEquals(Kind.Acoustic, k("Bukan Cinta Biasa - Akustik")); assertEquals(Kind.Karaoke, k("Bukan Cinta Biasa (Karaoke Version)", "X")); assertEquals(Kind.Remix, k("Bukan Cinta Biasa (DJ Remix)")); assertEquals(Kind.Cover, k("Bukan Cinta Biasa", "Orang Lain")); assertEquals(Kind.Cover, k("Siti Nurhaliza - Bukan Cinta Biasa (Cover by Ali)", "Ali"))
        assertNull("the same one", k("Bukan Cinta Biasa")); assertNull("another song", k("Cinta Biasa Live")); assertNull(RadioMaker.kindOf(s("l", title = "Live"), s("m", title = "Live Forever")).takeIf { it == Kind.Live })
    }

    @Test fun theOrderOfHome() {
        assertEquals(listOf("greet", "keep", "pins", "quick", "mixes", "vibes", "chips", "shelves"), homeOrder("")); val x = homeOrder("shelves,keep,nonsense,keep"); assertEquals(8, x.size); assertTrue(x.indexOf("shelves") < x.indexOf("keep"))
    }

    /** YouTube Music itself. */
    @Test fun live() = runBlocking {
        YouTube.setLocale("MY", "en")
        val kr = YouTube.chartsOf("KR"); val my = YouTube.chartsOf("MY"); println("LIVE charts ${kr.shelves.map { it.title to it.items.take(2).map { i -> i.title } }}"); assertTrue(kr.shelves.flatMap { it.items }.filterIsInstance<Playlist>().any { "Korea" in it.title }); assertTrue(my.shelves.flatMap { it.items }.filterIsInstance<Playlist>().any { "Malaysia" in it.title })
        val song = YouTube.search("Bukan Cinta Biasa Siti Nurhaliza", SearchFilter.Songs).items.filterIsInstance<Song>().first(); val c = YouTube.credits("u-OvKrArOKU"); println("LIVE credits $c"); assertTrue(c.size >= 3); assertTrue("older songs often have none", YouTube.credits(song.id).size < 20)
        val v = RadioMaker.versions(song); println("LIVE versions ${v.mapValues { (_, l) -> l.map { it.title + " / " + it.artistText } }}"); assertTrue(v.isNotEmpty())
        val mix = RadioMaker.build(Order(seeds = listOf(song), known = 0, minutes = 30, decade = 2000), LibraryData()); println("LIVE 2000s ${RadioMaker.seconds(mix) / 60} min ${mix.map { it.title + " " + it.year }}"); assertTrue(mix.size > 3)
        val a = song.artists.first(); val u = RadioMaker.unheard(LibraryData(liked = listOf(song), likedAt = mapOf(song.id to 1L), stats = Stats(artistMs = mapOf(a.name to 9L)))); println("LIVE unheard ${u.map { it.first to it.second.size }}"); assertTrue(u.single().second.size > 3 && u.single().second.none { it.id == song.id }); assertNotNull(Library)
    }
}
