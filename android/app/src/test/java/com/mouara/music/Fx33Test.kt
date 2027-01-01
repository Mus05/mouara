package com.mouara.music

import com.mouara.music.backup.Backup
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.PlayEvent
import com.mouara.music.data.Stats
import com.mouara.music.playback.EarRest
import com.mouara.music.playback.Loop
import com.mouara.music.playback.PlaybackService
import com.mouara.music.ui.components.fourCovers
import com.mouara.music.ui.components.keysOf
import com.mouara.music.ui.components.marked
import com.mouara.music.ui.player.makeRoom
import com.mouara.music.ui.player.pauseAfter
import com.mouara.music.ui.screens.ListLook
import com.mouara.music.ui.screens.Listening
import com.mouara.music.ui.screens.Smart
import com.mouara.music.ui.settings.SettingsIndex
import com.mouara.music.ui.theme.darkAt
import com.mouara.music.yt.AlbumRef
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The rules behind 3.3, without a screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class Fx33Test {
    private fun s(id: String, title: String = "Lagu $id", artist: String = "Artis", sec: Int = 200, album: String? = null) = Song(id, title, listOf(ArtistRef(artist)), album?.let { AlbumRef(it) }, sec, "https://x/$id")
    private val day = 24 * 3600_000L

    @Test fun levels() {
        Fx.apply("original"); assertTrue(Fx.switches.none { it.pref.value }); assertEquals("plain", Fx.scrubStyle.value); assertEquals(22, Fx.bgDim.value)
        Fx.apply("max"); assertTrue(Fx.switches.all { it.pref.value })
        Fx.apply("premium"); Fx.switches.forEach { assertEquals(it.title, it.premium, it.pref.value) }
        assertEquals("every switch has its own name in memory", Fx.shared.size, Fx.shared.map { it.key }.distinct().size)
        assertEquals("nothing shared with older settings", Prefs.exportable.size, Prefs.exportable.map { it.key }.distinct().size)
    }

    @Test fun settingsTravelInBackups() {
        Fx.apply("max"); Fx.jumpSecs.value = 30; Fx.privateSession.value = true; Library.replaceAll(LibraryData()); Library.block(s("no")); Library.mark("a", 5000); Library.togglePin("album:x")
        val json = Backup.toJson()
        Fx.apply("original"); Fx.jumpSecs.reset(); Library.replaceAll(LibraryData())
        Backup.restore(json).getOrThrow()
        assertEquals("max", Fx.level.value); assertTrue(Fx.particles.value); assertEquals(30, Fx.jumpSecs.value)
        assertTrue(Library.isBlocked(s("no"))); assertEquals(listOf(5000L), Library.data.value.marks["a"]); assertEquals(listOf("album:x"), Library.data.value.pins)
        assertFalse("a private session stays on this phone", json.contains("private_session")); Fx.privateSession.value = false
        // A backup of 3.2 knows none of this.
        Backup.restore("""{"app":"Mouara","prefs":{"theme":"dark"},"library":{"liked":[]}}""").getOrThrow(); assertTrue(Library.data.value.marks.isEmpty())
    }

    @Test fun repeatingAPart() {
        Loop.clear(); assertNull(Loop.jump(10_000)); Loop.mark(20_000); assertNull("only A", Loop.jump(50_000)); Loop.mark(40_000)
        assertNull(Loop.jump(30_000)); assertEquals(20_000L, Loop.jump(40_100)); assertEquals("dragged out in front", 20_000L, Loop.jump(3_000)); Loop.mark(1); assertNull(Loop.a.value)
        Loop.mark(40_000); Loop.mark(20_000); assertEquals("marked backwards", 20_000L to 40_000L, Loop.a.value to Loop.b.value); Loop.clear()
    }

    @Test fun lists() {
        val l = listOf(s("1", "Zaman", "Budi", 100), s("2", "ábadi", "Zul", 300), s("3", "Cinta", "Ani", 200))
        val look = ListLook(); assertEquals(l, look.of(l))
        look.sort = "title"; assertEquals(listOf("2", "3", "1"), look.of(l).map { it.id }); look.sort = "artist"; assertEquals(listOf("3", "1", "2"), look.of(l).map { it.id })
        look.sort = "length"; assertEquals(listOf("1", "3", "2"), look.of(l).map { it.id }); look.query = "zul"; assertEquals(listOf("2"), look.of(l).map { it.id })
        val twice = keysOf(listOf(l[0], l[1], l[0])); assertEquals(3, twice.distinct().size); assertEquals("a song keeps its key when another goes", twice[1], keysOf(listOf(l[1], l[0]))[0])
        assertEquals("what matches stands out", listOf(8 to 12), marked("Penjaga Hati", "hati").spanStyles.filter { it.item.fontWeight != null }.map { it.start to it.end }); assertEquals(0, marked("Penjaga Hati", "x").spanStyles.size)
        assertNull(fourCovers(l)); assertEquals(4, fourCovers(l + s("4") + s("5"))!!.size)
        // Carrying row 1 over row 3: 2 and 3 go up; carrying 3 over 1: 1 and 2 go down.
        assertEquals(listOf(0, 0, -1, -1, 0), (0..4).map { makeRoom(it, 1, 3) }); assertEquals(listOf(0, 1, 1, 0, 0), (0..4).map { makeRoom(it, 3, 1) })
    }

    @Test fun radioRules() {
        val v = PlaybackService.varied(listOf(s("1", artist = "A"), s("2", artist = "A"), s("3", artist = "B"), s("4", artist = "A"), s("5", artist = "C")), s("0", artist = "A"))
        assertEquals(5, v.map { it.id }.distinct().size); assertEquals("B", v[0].artistText); assertTrue(v.zipWithNext().count { (a, b) -> a.artistText == b.artistText } <= 1)
        Library.replaceAll(LibraryData()); assertFalse(Library.isBlocked(s("1", artist = "A"))); Library.blockArtist("a"); assertTrue(Library.isBlocked(s("9", artist = "A"))); Library.unblockArtist("a"); assertFalse(Library.isBlocked(s("9", artist = "A")))
        val p = Library.createPlaylist("P", listOf(s("1", "Rindu"), s("2", "Rindu (Official Video)"), s("3", "Lain"))); assertEquals(1, Library.dedupePlaylist(p.id)); assertEquals(listOf("1", "3"), Library.playlist(p.id)!!.songs.map { it.id })
    }

    @Test fun clocks() {
        assertTrue(darkAt(23, 19, 7)); assertTrue(darkAt(3, 19, 7)); assertFalse(darkAt(7, 19, 7)); assertFalse(darkAt(12, 19, 7)); assertTrue(darkAt(12, 10, 14)); assertFalse(darkAt(5, 5, 5))
        var t = 1_000_000L; var rang = 0
        repeat(130) { t += 60_000; if (EarRest.count(t, 1)) rang++ }; assertEquals("once an hour", 2, rang)
        repeat(40) { t += 60_000; EarRest.count(t, 1) }; t += 11 * 60_000; rang = 0; repeat(50) { t += 60_000; if (EarRest.count(t, 1)) rang++ }; assertEquals("a break starts it anew", 0, rang)
    }

    @Test fun statistics() {
        val now = Listening.startOfDay(1_798_160_400_000L) + 15 * 3600_000L
        val ev = listOf(PlayEvent(s("1", artist = "A", album = "X"), now - 3600_000, 120_000), PlayEvent(s("2", artist = "B", album = "Y"), now - 2 * day, 240_000), PlayEvent(s("1", artist = "A", album = "X"), now - 20 * day, 600_000))
        val d = LibraryData(history = ev, stats = Stats(totalMs = 9_000_000, days = setOf("a", "b", "c"), artistMs = mapOf("A" to 5L, "B" to 9L), songPlays = mapOf("1" to 3, "2" to 1)))
        val w = Listening(d, 7, now); assertEquals(360_000L, w.ms); assertEquals(2, w.days); assertEquals("B", w.artists[0].first); assertEquals(listOf(0L, 0L, 0L, 0L, 4L, 0L, 2L), w.week.map { it.second }); assertEquals(2L, w.hours[14]); assertEquals(4L, w.hours[15])
        assertEquals("A", Listening(d, 30, now).artists[0].first); val all = Listening(d, 0, now); assertEquals(3_000_000L, all.perDay); assertEquals("1", all.top[0].first.id); assertEquals("X", all.albums[0].first)
        assertEquals(listOf("1", "2"), Smart.songs("smart-top", d, now).map { it.id })
        val lost = LibraryData(history = List(3) { PlayEvent(s("old"), now - (40 + it) * day, 60_000) } + PlayEvent(s("new"), now, 60_000)); assertEquals(listOf("old"), Smart.songs("smart-lost", lost, now).map { it.id })
    }

    @Test fun everySettingCanBeFound() {
        val pages = setOf("general", "playback", "appearance", "effects", "performance", "lyrics", "widgets", "island", "drive", "data", "about", "licenses", "account", "blocked", "desk", "battery", "mouara", "background")
        SettingsIndex.all().forEach { assertTrue("${it.name} leads to ${it.page}", it.page in pages) }
        assertTrue(SettingsIndex.find("vinyl").isNotEmpty()); assertTrue(SettingsIndex.find("x").isEmpty())
    }

    @Test fun singingPauses() {
        val l = com.mouara.music.lyrics.Lyrics(listOf(com.mouara.music.lyrics.LyricLine(1000, 4000, "a"), com.mouara.music.lyrics.LyricLine(20_000, 23_000, "b"), com.mouara.music.lyrics.LyricLine(24_000, 0, "c")), true, "t")
        assertEquals(20_000L, l.pauseAfter(0)); assertEquals(0L, l.pauseAfter(1)); assertEquals(0L, l.pauseAfter(2))
    }
}
