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
import com.mouara.music.core.Phone
import com.mouara.music.playback.AudioCache
import com.mouara.music.playback.AudioEngine
import com.mouara.music.playback.ByteSource
import com.mouara.music.playback.FileSource
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.Repeat
import com.mouara.music.playback.Tempo
import com.mouara.music.ui.nav.DeepLinks
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import org.junit.Before
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt


/** The rules behind 3.3, without a window. */
class Fx33Test {
    private val dir = File(System.getProperty("java.io.tmpdir"), "mouara-pc-33-" + System.nanoTime()).apply { mkdirs() }

    @Before fun start() {
        System.setProperty("mouara.mute", "true"); System.setProperty("mouara.data", dir.path); System.setProperty("mouara.cache", File(dir, "cache").path)
        Prefs.init(File(dir, "settings-" + System.nanoTime() + ".json")); Library.init(dir)
    }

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
        assertFalse("a private session stays on this PC", json.contains("private_session")); Fx.privateSession.value = false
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
        assertEquals(1, marked("Penjaga Hati", "hati").spanStyles.size); assertEquals(0, marked("Penjaga Hati", "x").spanStyles.size)
        assertNull(fourCovers(l)); assertEquals(4, fourCovers(l + s("4") + s("5"))!!.size)
        // Carrying row 1 over row 3: 2 and 3 go up; carrying 3 over 1: 1 and 2 go down.
        assertEquals(listOf(0, 0, -1, -1, 0), (0..4).map { makeRoom(it, 1, 3) }); assertEquals(listOf(0, 1, 1, 0, 0), (0..4).map { makeRoom(it, 3, 1) })
    }

    @Test fun radioRules() {
        val v = PlayerConn.varied(listOf(s("1", artist = "A"), s("2", artist = "A"), s("3", artist = "B"), s("4", artist = "A"), s("5", artist = "C")), s("0", artist = "A"))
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
        val pages = setOf("general", "playback", "appearance", "effects", "performance", "lyrics", "desktop", "data", "about", "licenses", "account", "blocked", "desk")
        SettingsIndex.all().forEach { assertTrue("${it.name} leads to ${it.page}", it.page in pages) }
        assertTrue(SettingsIndex.find("vinyl").isNotEmpty()); assertTrue(SettingsIndex.find("x").isEmpty())
    }

    @Test fun singingPauses() {
        val l = com.mouara.music.lyrics.Lyrics(listOf(com.mouara.music.lyrics.LyricLine(1000, 4000, "a"), com.mouara.music.lyrics.LyricLine(20_000, 23_000, "b"), com.mouara.music.lyrics.LyricLine(24_000, 0, "c")), true, "t")
        assertEquals(20_000L, l.pauseAfter(0)); assertEquals(0L, l.pauseAfter(1)); assertEquals(0L, l.pauseAfter(2))
    }

    // ------------------------------------------------------------------ only on the PC

    private fun tone(hz: Double, frames: Int, from: Int = 0) = FloatArray(frames * 2) { i -> (0.5 * sin(2 * PI * hz * (from + i / 2) / 48_000)).toFloat() }

    /** Runs a tone through in packets of 20 ms, like the engine does. */
    private fun through(t: Tempo, hz: Double, secs: Double, change: (Int) -> Unit = {}): FloatArray {
        val out = ArrayList<Float>(); var at = 0; val n = (secs * 50).toInt()
        for (k in 0 until n) { change(k); val a = tone(hz, 960, at); at += 960; val got = t.process(a, 960); val src = if (got < 0) a else t.out; for (i in 0 until (if (got < 0) 960 else got) * 2) out += src[i] }
        return out.toFloatArray()
    }
    private fun hz(a: FloatArray): Double { val m = a.size / 2; var n = 0; var first = -1; var last = 0; for (i in m / 4 until m * 3 / 4) if (a[i * 2 - 2] < 0 && a[i * 2] >= 0) { if (first < 0) first = i; last = i; n++ }; return (n - 1) * 48_000.0 / (last - first) }
    private fun roughest(a: FloatArray) = (1 until a.size / 2).maxOf { abs(a[it * 2] - a[it * 2 - 2]) }

    @Test fun tempoKeepsThePitch() {
        for (v in listOf(0.5f, 0.75f, 0.9f, 1.25f, 1.5f, 2f)) {
            val t = Tempo(48_000).apply { speed = v }; val a = through(t, 440.0, 6.0)
            assertEquals("length at $v", 6.0 / v, a.size / 2 / 48_000.0, 0.25); assertEquals("pitch at $v", 440.0, hz(a), 3.0)
            assertTrue("no clicks at $v: ${roughest(a)}", roughest(a) < 0.045f) // 0.029 is the tone itself
            assertTrue("what is held back is known: ${t.pendingMs}", t.pendingMs in 1..400)
        }
    }

    @Test fun pitchKeepsTheLength() {
        for (v in listOf(0.7f, 0.94f, 1.06f, 1.5f)) {
            val a = through(Tempo(48_000).apply { pitch = v }, 300.0, 6.0)
            assertEquals("length at $v", 6.0, a.size / 2 / 48_000.0, 0.3); assertEquals("pitch at $v", 300.0 * v, hz(a), 4.0); assertTrue("no clicks at $v: ${roughest(a)}", roughest(a) < 0.05f)
        }
    }

    @Test fun normalSpeedChangesNothing() {
        val t = Tempo(48_000); val a = tone(440.0, 960); assertEquals(-1, t.process(a, 960)); assertFalse(t.active)
        // On and off again in the middle of a song: nothing lost, no click, and then untouched again.
        val b = through(t, 440.0, 6.0) { k -> t.speed = if (k in 100..199) 1.5f else 1f }
        assertEquals(2.0 + 2.0 / 1.5 + 2.0, b.size / 2 / 48_000.0, 0.05); assertTrue("${roughest(b)}", roughest(b) < 0.05f); assertFalse(t.active); assertEquals(0L, t.pendingMs)
    }

    private fun fill(n: Int, at: Int = 0) { PlayerConn.queue.value = (1..n).map { s("$it") }; PlayerConn.index.value = at; PlayerConn.shuffle.value = false; PlayerConn.repeat.value = Repeat.OFF }
    private fun ids() = PlayerConn.queue.value.map { it.id }

    @Test fun queueWithUndo() {
        Prefs.persistQueue.value = false
        fill(5, 1); PlayerConn.removeAt(3); assertEquals(listOf("1", "2", "3", "5"), ids()); PlayerConn.insert(3, listOf(s("4"))); assertEquals(listOf("1", "2", "3", "4", "5"), ids()); assertEquals(1, PlayerConn.index.value)
        PlayerConn.removeAt(0); assertEquals("2", PlayerConn.current?.id); PlayerConn.insert(0, listOf(s("1"))); assertEquals("still the same song", "2", PlayerConn.current?.id)
        PlayerConn.clearUpcoming(); assertEquals(listOf("1", "2"), ids()); PlayerConn.insert(2, listOf(s("3"), s("4"))); assertEquals(listOf("1", "2", "3", "4"), ids())
        fill(30, 4); PlayerConn.mixUpcoming(); assertEquals((1..5).map { "$it" }, ids().take(5)); assertEquals((1..30).map { "$it" }.toSet(), ids().toSet()); assertFalse(ids() == (1..30).map { "$it" })
        PlayerConn.queue.value = listOf("1", "2", "1", "3", "3", "2", "4").map { s(it) }; PlayerConn.index.value = 1
        assertEquals(2, PlayerConn.dedupeUpcoming()); assertEquals("what was played stays", listOf("1", "2", "1", "3", "4"), ids()); assertEquals(0, PlayerConn.dedupeUpcoming())
        fill(3, 1); assertEquals("3", PlayerConn.upNext()?.id); PlayerConn.index.value = 2; assertNull(PlayerConn.upNext()); PlayerConn.repeat.value = Repeat.ALL; assertEquals("1", PlayerConn.upNext()?.id); PlayerConn.repeat.value = Repeat.ONE; assertNull(PlayerConn.upNext())
        fill(9, 0); PlayerConn.toggleShuffle(); val next = PlayerConn.upNext()?.id; assertEquals("asking twice changes nothing", next, PlayerConn.upNext()?.id); PlayerConn.toggleShuffle(); fill(0)
    }

    @Test fun jumpsAddUp() {
        Prefs.persistQueue.value = false
        fill(2); NowPlaying.duration.value = 200_000; NowPlaying.position.value = 50_000
        PlayerConn.seekBy(10_000); PlayerConn.seekBy(10_000); assertEquals(70_000L, NowPlaying.position.value); PlayerConn.seekBy(-90_000); assertEquals(0L, NowPlaying.position.value)
        PlayerConn.seekBy(500_000); assertTrue("never past the end", NowPlaying.position.value in 199_000..199_500); fill(0)
    }

    @Test fun links() {
        fun page(t: String) = (DeepLinks.read(t) as? DeepLinks.Goal.Page)?.route
        assertEquals(DeepLinks.Goal.Play("dQw4w9WgXcQ", null), DeepLinks.read("https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=x"))
        assertEquals(DeepLinks.Goal.Play("dQw4w9WgXcQ", "PL1"), DeepLinks.read("tengok https://www.youtube.com/watch?list=PL1&v=dQw4w9WgXcQ"))
        assertEquals(DeepLinks.Goal.Play("dQw4w9WgXcQ", null), DeepLinks.read("https://youtu.be/dQw4w9WgXcQ?t=5")); assertEquals(DeepLinks.Goal.Play("abc", null), DeepLinks.read("https://m.youtube.com/shorts/abc"))
        assertEquals(Route.PlaylistPage("PL9"), page("https://music.youtube.com/playlist?list=PL9")); assertEquals(Route.AlbumPage("MPREb_1"), page("https://music.youtube.com/browse/MPREb_1")); assertEquals(Route.ArtistPage("UC1"), page("https://music.youtube.com/channel/UC1"))
        for (t in listOf("https://evil.example/watch?v=a", "https://youtube.com.evil.example/watch?v=a", "file:///C:/a", "watch?v=a", "https://youtube.com/", "https://youtu.be/")) assertEquals(t, DeepLinks.Goal.Unknown, DeepLinks.read(t))
    }

    @Test fun downloadsAreKeptApart() {
        Library.replaceAll(LibraryData()); AudioCache.clear()
        // An id may have the sign in it that ends the name: such a download used to be thrown away with the cache.
        val a = AudioCache.file("ab_cd_ef", 251).apply { writeBytes(ByteArray(3000)) }; val b = AudioCache.file("other", 251).apply { writeBytes(ByteArray(500)) }
        Library.markDownloaded(s("ab_cd_ef"), true); assertEquals(3000L, AudioCache.downloadBytes()); assertEquals(500L, AudioCache.playbackBytes())
        Prefs.cacheMb.value = 0; AudioCache.trim(); assertTrue(a.exists()); assertFalse(b.exists()); Prefs.cacheMb.reset()
        b.writeBytes(ByteArray(500)); AudioCache.clearPlayback(); assertTrue(a.exists()); assertFalse(b.exists()); AudioCache.remove("ab_cd_ef"); assertFalse(a.exists()); Library.replaceAll(LibraryData())
    }

    @Test fun backupsAreTidied() = kotlinx.coroutines.runBlocking {
        val mine = File(Backup.dir, "nota.json").apply { writeText("{}") }
        repeat(12) { File(Backup.dir, "Mouara-backup-2026010$it.json").apply { writeText("{}"); setLastModified(1_000_000L * (it + 1)) } }
        val f = Backup.backupNow(); assertTrue(f.exists()); assertTrue("somebody else's file stays", mine.exists()); assertEquals(10, Backup.locals().count { it.name.startsWith("Mouara-backup-") }); assertTrue(Backup.dir.path.startsWith(dir.path) || Backup.dir.path.contains("mouara-pc"))
        val last = Prefs.lastBackup.value; Backup.weekly(); assertEquals("not twice in a week", last, Prefs.lastBackup.value)
    }

    @Test fun calmWhenTheBatteryIsLow() {
        assertTrue(Phone.calm(10, false, true, false)); assertFalse("charging", Phone.calm(10, true, true, false)); assertFalse("switched off", Phone.calm(10, false, false, false)); assertFalse("no battery", Phone.calm(-1, false, true, false)); assertTrue("Windows says so", Phone.calm(-1, true, false, true))
        Phone.read(); println("battery ${Phone.battery.value} charging ${Phone.charging.value} animations ${com.mouara.music.core.Pace.system}"); assertTrue(Phone.battery.value in -1..100)
    }

    @Test fun everyPageHasItsOwnName() { assertFalse(Nav.pageKey(Tab.Library, 2, Route.LocalPlaylistPage("x")) == Nav.pageKey(Tab.Library, 2, Route.Rearrange("x"))) }
}
