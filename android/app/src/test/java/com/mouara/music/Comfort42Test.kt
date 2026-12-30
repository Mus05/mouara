package com.mouara.music

import com.mouara.music.core.Changes
import com.mouara.music.core.Commands
import com.mouara.music.core.Opt
import com.mouara.music.core.Prefs
import com.mouara.music.core.Profile
import com.mouara.music.core.Profiles
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.data.PlayEvent
import com.mouara.music.drive.AutoDrive
import com.mouara.music.drive.Drive
import com.mouara.music.drive.DrivePrefs
import com.mouara.music.drive.Speaker
import com.mouara.music.ui.desk.Focus
import com.mouara.music.ui.library.Kids
import com.mouara.music.ui.library.scannedLook
import com.mouara.music.ui.screens.Listening
import com.mouara.music.ui.screens.Reading
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Calendar

/** Features 377-400. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Comfort42Test {
    private val all get() = Opt.shared + Opt.privateToPhone + Profiles.prefs + DrivePrefs.shared + DrivePrefs.privateToPhone + listOf(Prefs.theme, Prefs.language, Prefs.crossTest())
    private fun Prefs.crossTest() = fadeSecs
    @Before fun begin() { all.forEach { it.reset() }; Library.replaceAll(LibraryData()); Changes.list.value = emptyList() }
    @After fun end() { all.forEach { it.reset() }; Speaker.heard = null; Drive.stop(); Focus.reset(); com.mouara.music.core.Lang.load() }
    private fun s(i: Int, a: String = "A$i") = Song("s$i", "L$i", listOf(ArtistRef(a)))
    private fun t(y: Int, m: Int, d: Int, h: Int = 12) = Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, 0) }.timeInMillis

    // ---------------------------------------------------------------- driving
    @Test fun saidInTheCar() {
        val l = ArrayList<String>(); Speaker.heard = { l += it }; Prefs.language.value = "ms"; com.mouara.music.core.Lang.load(); Speaker.song(s(1)); assertTrue("off", l.isEmpty()); DrivePrefs.speakSongs.value = "drive"; Speaker.song(s(1)); assertTrue(l.isEmpty()); Drive.start(); Speaker.song(s(1)); Speaker.song(s(1)); assertEquals("once", listOf("L1, oleh A1"), l)
        l.clear(); Speaker.messages(listOf("umum" to "hai https://x.y/z")); assertTrue("not asked for", l.isEmpty()); DrivePrefs.readChat.value = true; Speaker.messages(listOf("umum" to "hai https://x.y/z")); assertEquals(listOf("Mesej di umum. hai pautan"), l); Drive.stop(); l.clear(); Speaker.messages(listOf("umum" to "x")); assertTrue("never outside driving mode", l.isEmpty())
    }
    @Test fun theCarConnects() {
        val app = RuntimeEnvironment.getApplication(); DrivePrefs.autoOn.value = "AA:BB,CC"; AutoDrive.connected(app, "ZZ"); val n = shadowOf(app.getSystemService(android.app.NotificationManager::class.java)); assertEquals(0, n.size())
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false); AutoDrive.connected(app, "AA:BB"); assertEquals("offered", 1, n.size()); org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true); AutoDrive.connected(app, "CC"); assertTrue(shadowOf(app).nextStartedActivity.getBooleanExtra("open_drive", false))
    }
    @Test fun places() { DrivePrefs.favourite("Kampung", "Jalan 1,\nKuala Pilah"); DrivePrefs.favourite("Gim", "Bangi"); DrivePrefs.favourite("kampung", "Seremban"); assertEquals(listOf("Gim" to "Bangi", "kampung" to "Seremban"), DrivePrefs.favourites()); DrivePrefs.favourite("Gim", null); assertEquals(1, DrivePrefs.favourites().size) }

    @Test fun focus() {
        assertEquals(25 * 60_000L, Focus.remaining(0)); Focus.toggle(1000); assertEquals(24 * 60_000L, Focus.remaining(61_000)); Focus.toggle(61_000); assertEquals("standing still", 24 * 60_000L, Focus.remaining(9_999_999)); Focus.toggle(100_000); assertEquals(24 * 60_000L, Focus.remaining(100_000))
        Focus.turn(5_000_000); assertTrue(Focus.resting); assertEquals(1, Focus.rounds); assertEquals(5 * 60_000L, Focus.remaining(5_000_000)); Focus.turn(6_000_000); assertFalse(Focus.resting); Focus.nextPlan(); assertEquals(50 * 60_000L, Focus.remaining(0))
    }

    // ---------------------------------------------------------------- statistics
    @Test fun numbers() {
        val now = t(2026, 12, 30); val d = LibraryData(history = listOf(PlayEvent(s(1), t(2026, 12, 28, 9), 600_000), PlayEvent(s(2, "A1"), t(2026, 12, 20, 22), 300_000), PlayEvent(s(3), t(2026, 11, 5), 120_000), PlayEvent(s(3), t(2025, 11, 5), 120_000)), playlists = listOf(LocalPlaylist("p", "P", listOf(s(1), s(3))), LocalPlaylist("q", "Q", listOf(s(9)))), first = mapOf("s1" to t(2026, 12, 28), "s2" to t(2026, 12, 20), "s3" to t(2025, 11, 5)))
        val m = Reading.week(d.history); assertEquals("28 December 2026 is a Monday", 10L, m[0][9]); assertEquals(5L, m[6][22])
        val (months, n) = Reading.newSongs(d, now); assertEquals(12, months.size); assertEquals(2L, n.last()); assertEquals("older than a year is not counted", 2L, n.sum()); assertEquals(listOf(2L, 15L), Reading.artist(d, "a1", now).second.takeLast(2).let { listOf(if (it[0] == 0L) 2L else 0L, it[1]) })
        val (a, b) = Reading.compare(d, 7, now); assertEquals(1, a.songs); assertEquals(1, b.songs); assertEquals(600_000L, a.ms); assertEquals("A1", b.top); assertEquals(1, a.new); assertEquals(listOf("P"), Reading.playlists(d, d.history).map { it.first.name })
        val r = Listening(d, 0, now, t(2026, 12, 1, 0)..t(2026, 12, 25)); assertEquals(300_000L, r.ms); assertEquals(1, r.songs); assertEquals(600_000L + 300_000 + 240_000, Listening(d.copy(stats = com.mouara.music.data.Stats(totalMs = 1_140_000)), 0, now).ms)
        val csv = Reading.csv(listOf(PlayEvent(Song("x", "=SUM(A1) \"q\"", listOf(ArtistRef("B, C"))), t(2026, 12, 1), 61_000))); assertTrue(csv, csv.contains("2026-12-01,12:00:00,\"'=SUM(A1) \"\"q\"\"\",\"B, C\",\"\",61,\"x\""))
    }

    // ---------------------------------------------------------------- profiles, changes
    @Test fun profiles() {
        Prefs.theme.value = "light"; Profiles.save(Profile("Rumah", values = Profiles.take())); Prefs.theme.value = "dark"; Prefs.fadeSecs.value = 5; Profiles.save(Profile("Malam", "night", Profiles.take(), 22, 6)); Prefs.theme.value = "system"; Prefs.fadeSecs.value = 0
        Profiles.use("Malam"); assertEquals("dark", Prefs.theme.value); assertEquals(5, Prefs.fadeSecs.value); Prefs.fadeSecs.value = 8; Profiles.use("Rumah"); assertEquals("light", Prefs.theme.value); assertEquals(0, Prefs.fadeSecs.value); Profiles.use("Malam"); assertEquals("a change stays with its profile", 8, Prefs.fadeSecs.value)
        Profiles.leave(); assertEquals("as before the first one", "system", Prefs.theme.value); assertEquals("", Profiles.active.value); Prefs.language.value = "ms"; Profiles.use("Rumah"); assertEquals("the language is never touched", "ms", Prefs.language.value); Profiles.leave()
        assertEquals("Malam", Profiles.wanted(23, null)); assertEquals("Malam", Profiles.wanted(5, null)); assertEquals("", Profiles.wanted(6, null)); Profiles.save(Profiles.all.first { it.name == "Rumah" }.copy(devices = listOf("8:Kereta"))); assertEquals("the device counts more", "Rumah", Profiles.wanted(23, "8:Kereta"))
        Profiles.check("speaker", 12); assertEquals("", Profiles.active.value); Profiles.check("speaker", 23); assertEquals("Malam", Profiles.active.value); Profiles.leave(); Profiles.check("speaker", 23); assertEquals("left by hand: it is not forced back", "", Profiles.active.value); Profiles.check("8:Kereta", 23); assertEquals("Rumah", Profiles.active.value); Profiles.check("speaker", 12); assertEquals("", Profiles.active.value); assertEquals("system", Prefs.theme.value)
    }

    @Test fun lastChanges() {
        Changes.start(); Changes.names[Prefs.fadeSecs.key] = "Peralihan"; fun look(at: Long) = Changes.look(Prefs.fadeSecs.key, at)
        Changes.list.value = emptyList(); Prefs.fadeSecs.value = 3; look(1000); Prefs.fadeSecs.value = 6; look(2000); val c = Changes.list.value.single { it.key == Prefs.fadeSecs.key }; assertEquals("a slider on its way is one change", "0" to "6", c.old to c.new); Changes.undo(c); assertEquals(0, Prefs.fadeSecs.value); assertTrue(Changes.list.value.none { it.key == Prefs.fadeSecs.key })
        Opt.tasker.value = true; Changes.look(Opt.tasker.key); assertTrue("settings of this phone only are not listed", Changes.list.value.isEmpty())
    }

    @Test fun codesOfALookAreChecked() { scannedLook("nonsense"); scannedLook("{\"theme\":\"dark\",\"yt_cookie\":\"stolen\"}"); assertEquals("nothing happens before it is confirmed", "system", Prefs.theme.value); assertTrue(Prefs.ytCookie.value.isEmpty()); while (com.mouara.music.ui.components.Overlay.dismissTop()) Unit; com.mouara.music.ui.components.Overlay.entries.clear() }

    @Test fun children() { Library.replaceAll(LibraryData(playlists = listOf(LocalPlaylist("a", "A", listOf(s(1))), LocalPlaylist("b", "B", listOf(s(2)))))); Opt.flip(Opt.kidsLists, "b", true); assertEquals(listOf("B"), Kids.lists().map { it.name }); Kids.start(); assertTrue(Kids.on) }

    // ---------------------------------------------------------------- speech
    @Test fun understood() {
        fun r(t: String) = Commands.read(t)?.let { listOf(it.what, it.text, "${it.number}").filter { x -> x.isNotEmpty() && x != "0" }.joinToString(":") }
        mapOf("Jeda" to "pause", "seterusnya" to "next", "Next song" to "next", "Main" to "play", "suka lagu ini" to "like", "Tidur 30 minit" to "sleep:30", "sleep timer" to "sleep:30", "Mod memandu" to "drive", "main playlist malam minggu" to "list:malam minggu", "Main lagu Bukan Cinta Biasa" to "song:bukan cinta biasa", "play Hello" to "song:hello", "cari M. Nasir" to "search:m nasir", "rawak lagu disukai" to "shuffle", "Lagu apa ini?" to "what", "kuatkan" to "louder").forEach { (a, b) -> assertEquals(a, b, r(a)) }
        assertNull("only something to look for", r("siti nurhaliza")); assertNull(r("")); assertEquals("a title with a command in it", "song:sleep on the floor", r("play sleep on the floor"))
    }
}
