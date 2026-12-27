package com.mouara.music

import com.mouara.music.data.LibraryData
import com.mouara.music.data.Mixes
import com.mouara.music.data.PlayEvent
import com.mouara.music.playback.MotionReader
import com.mouara.music.playback.MotionReader.Act
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PremiumTest {
    private val hour = 3600_000L; private val day = 24 * hour
    private val now = 1_798_160_400_000L

    private fun song(artist: Int, n: Int) = Song("a$artist-$n", "Lagu $n", listOf(ArtistRef("Artis $artist")), thumbnail = "https://x/$artist-$n")

    @Test fun mixesComeFromTheHistory() {
        assertTrue("nothing for a new listener", Mixes.build(LibraryData(), now).isEmpty())
        val ev = ArrayList<PlayEvent>()
        for (d in 0..20) for (a in 0..8) ev += PlayEvent(song(a, d % 5), now - d * day - 300_000, (200_000 - a * 15_000).toLong())
        for (n in 0..5) for (k in 0..3) ev += PlayEvent(song(20, n), now - (100 + k) * day, 180_000)
        val d = LibraryData(history = ev.sortedByDescending { it.at }, liked = listOf(song(1, 9)), likedAt = mapOf("a1-9" to 1L))
        val m = Mixes.build(d, now)
        println(m.joinToString("\n") { "${it.title} | ${it.sub} | ${it.own.size} own, ${it.seeds.size} seeds" })
        assertEquals(listOf("hour", "daily0", "daily1", "daily2", "lost", "new"), m.map { it.key })
        assertTrue("three artists in turn", m[1].own.map { it.artistText }.toSet() == setOf("Artis 0", "Artis 3", "Artis 6"))
        assertTrue("forgotten songs only", m[4].own.all { it.artistText == "Artis 20" })
        assertEquals("the same all day", m[1].own.map { it.id }, Mixes.build(d, now + hour)[1].own.map { it.id })
        assertTrue("another order tomorrow", m[1].own.map { it.id } != Mixes.build(d, now + day)[1].own.map { it.id })
    }

    /** With real servers: Discovery must not contain anything already known. */
    @Test fun discoveryIsNew() = runBlocking {
        val known = Song("DjMu_4O_EYk", "penjaga hati", listOf(ArtistRef("Nadhif Basalamah")))
        val ev = (0..7).map { PlayEvent(if (it == 0) known else song(it, 1), now - it * hour, 100_000) }
        val d = LibraryData(history = ev, liked = listOf(known), likedAt = mapOf(known.id to 1L))
        val mix = com.mouara.music.data.Mix("new", "", "", 0, 0, 0, emptyList(), listOf(known), onlyNew = true)
        val s = Mixes.songs(mix, d)
        println("discovery: ${s.size} songs, first ${s.take(4).map { it.title + " - " + it.artistText }}")
        assertTrue(s.size >= 10); assertTrue(s.none { it.id == known.id }); assertEquals(s.size, s.distinctBy { it.id }.size)
    }

    private fun MotionReader.hold(x: Float, y: Float, z: Float, from: Long, ms: Long): List<Act> = (0..ms step 20).map { feed(x, y, z, from + it) }.filter { it != Act.None }

    @Test fun faceDownAndUp() {
        val r = MotionReader()
        assertTrue("in the hand", r.hold(0f, 6f, 7f, 0, 2000).isEmpty())
        assertEquals(listOf(Act.FaceDown), r.hold(0.3f, 0.2f, -9.7f, 3000, 3000))
        assertEquals(listOf(Act.PickedUp), r.hold(0f, 5f, 8f, 7000, 1000))
        assertTrue("a quick turn is not laying down", MotionReader().hold(0f, 0f, -9.8f, 0, 400).isEmpty())
    }

    @Test fun shaking() {
        val r = MotionReader(); val out = ArrayList<Act>()
        for (t in 0..1200 step 20) { val s = if ((t / 100) % 2 == 0) 24f else -24f; out += r.feed(s, 2f, 9f, t.toLong()) }
        assertEquals("one skip for one shake", 1, out.count { it == Act.Shaken })
        val bump = MotionReader(); val b = ArrayList<Act>()
        for (t in 0..4000 step 20) b += bump.feed(1f, 3f + (if (t % 1000 < 60) 26f else 0f), 9.4f, t.toLong()) // speed bumps
        assertTrue("a bumpy road does not skip", b.none { it == Act.Shaken })
    }
}
