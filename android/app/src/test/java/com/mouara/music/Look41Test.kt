package com.mouara.music

import com.mouara.music.core.Lock
import com.mouara.music.core.Stops
import com.mouara.music.data.Library
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.data.QueueShot
import com.mouara.music.playback.Alarm
import com.mouara.music.playback.Alarms
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.Ways
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.shell.LockScreen
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import org.junit.After
import org.junit.Test

/** The pages of 4.1, drawn as they would be on the phone → shots/look. */
class Look41Test : LookTest() {
    @After fun clean() { while (Overlay.dismissTop()) Unit; (Ways.shared + Ways.privateToPhone + Alarms.prefs + Lock.prefs + Stops.prefs).forEach { it.reset() }; NowPlaying.again.value = 0; NowPlaying.sampling.value = false; NowPlaying.before.value = null }
    private fun page(r: Route, name: String, more: () -> Unit = {}) { ui { while (Nav.depth > 1) Nav.pop(); Nav.push(r) }; more(); snap("41-$name") }
    private fun sheet(name: String, f: () -> Unit) { ui(f); snap("41-$name"); ui { while (Overlay.dismissTop()) Unit }; go(3) }

    @Test fun pages() {
        com.mouara.music.core.Prefs.theme.value = "dark"; play()
        val now = System.currentTimeMillis()
        Library.adopt { d -> d.copy(playlists = listOf(LocalPlaylist("p1", "Malam Minggu", songs.take(6))), marks = mapOf("d0" to listOf(41_000L, 83_000L, 122_000L), "d3" to listOf(9_000L)), later = songs.take(5), queues = listOf(QueueShot(songs, 4, 61_000, "Memandu pulang", now - 3 * 3600_000), QueueShot(songs.take(5), 1, 9_000, "Kerja", now - 90 * 3600_000L))) }
        Library.createPlaylist("Lama", songs.take(4)).let { Library.deletePlaylist(it.id) }; Library.removeFromPlaylist("p1", "d2")
        Alarms.put(rule.activity, Alarm(1, 6, 45, setOf(1, 2, 3, 4, 5), source = "list:p1")); Alarms.put(rule.activity, Alarm(2, 9, 0, on = false)); Stops.add(Stops.Stop(now - 5 * 3600_000, Stops.Why.Phone)); Stops.add(Stops.Stop(now - 3600_000, Stops.Why.Memory))
        rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Library) }; page(Route.Bin, "bin"); page(Route.Alarms, "alarms"); page(Route.Moments, "moments"); page(Route.Queues, "queues"); page(Route.LibraryList("later"), "later"); page(Route.SettingsPage("background"), "background")
        ui { while (Nav.depth > 1) Nav.pop() }
        ui { PlayerConn.queue.value = songs.take(9); Nav.playerOpen = true }; NowPlaying.again.value = 2; NowPlaying.sampling.value = true; snap("41-player-chips")
        sheet("song-ways") { com.mouara.music.ui.player.songWaysSheet(songs[0]) }
        ui { Ways.queueLock.value = true; Nav.queueOpen = true }; snap("41-queue-locked"); ui { Ways.queueLock.value = false; Nav.queueOpen = false; com.mouara.music.ui.player.PlayerLock.on = true }; snap("41-touch-lock"); ui { com.mouara.music.ui.player.PlayerLock.on = false; Nav.playerOpen = false }
    }

    @Test fun alone() {
        com.mouara.music.core.Prefs.theme.value = "light"; play(); val which = androidx.compose.runtime.mutableStateOf(0)
        rule.setContent { MouaraTheme { if (which.value == 0) com.mouara.music.ui.alarm.AlarmFace({}, {}, {}) else LockScreen { } } }
        snap("41-alarm"); ui { which.value = 1 }; snap("41-lock")
    }
}
