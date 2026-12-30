package com.mouara.music

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.common.Player
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.PlayEvent
import com.mouara.music.data.QueueShot
import com.mouara.music.playback.Alarm
import com.mouara.music.playback.AlarmReceiver
import com.mouara.music.playback.Alarms
import com.mouara.music.playback.Devices
import com.mouara.music.playback.LiftReader
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.Ringer
import com.mouara.music.playback.Ways
import com.mouara.music.playback.toMediaItem
import com.mouara.music.yt.AlbumRef
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.Calendar
import kotlin.random.Random

/** Features 271-295 in the real player service. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Player41Test {
    private lateinit var svc: ServiceController<PlaybackService>
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private fun song(i: Int, sec: Int = 200) = Song("song$i", "Lagu $i", listOf(ArtistRef("Artis")), durationSec = sec)
    private val p get() = svc.get().player
    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun at(day: Int, h: Int, m: Int) = Calendar.getInstance().apply { clear(); set(2027, Calendar.JANUARY, day, h, m) }.timeInMillis // 4 January 2027 is a Monday

    @Before fun start() {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true); com.mouara.music.yt.Streams.stub = { kotlinx.coroutines.awaitCancellation() }
        Prefs.autoRadio.value = false; Prefs.lyricsOn.value = false; (Ways.shared + Ways.privateToPhone + Alarms.prefs).forEach { it.reset() }; Library.replaceAll(LibraryData()); NowPlaying.before.value = null
        svc = Robolectric.buildService(PlaybackService::class.java).create()
        p.setMediaItems((0..4).map { song(it).toMediaItem() }, 1, 40_000); idle(); PlayerConn.line = p
    }
    @After fun stop() { com.mouara.music.yt.Streams.stub = null; PlayerConn.line = null; Ringer.now.value = null; svc.destroy(); idle(); (Ways.shared + Ways.privateToPhone + Alarms.prefs).forEach { it.reset() } }

    @Test fun oneSongsOwnWays() {
        Library.tweak("song2") { it.copy(from = 12_000, speed = 1.25f, gain = -40) }; p.seekTo(2, 0); idle(50)
        assertEquals(12_000L, p.currentPosition); assertEquals(1.25f, p.playbackParameters.speed, 0.001f); assertEquals(0.6f, p.volume, 0.01f)
        p.seekTo(3, 0); idle(50); assertEquals(0L, p.currentPosition); assertEquals(1f, p.playbackParameters.speed, 0.001f); assertEquals(1f, p.volume, 0.01f)
        p.seekTo(2, 90_000); idle(50); assertEquals("a place chosen by hand counts", 90_000L, p.currentPosition)
        Library.tweak("song2") { com.mouara.music.data.SongTweak() }; idle(50); assertTrue(Library.data.value.tweaks.isEmpty()); assertEquals("changed while it plays", 1f, p.playbackParameters.speed, 0.001f)
    }

    @Test fun longSongsGoOn() {
        val long = song(9, 3600); p.setMediaItems(listOf(long.toMediaItem(), song(1).toMediaItem()), 0, 0); idle(); p.seekTo(1_500_000); p.seekTo(1, 0); idle()
        assertTrue("off to begin with", Library.data.value.places.isEmpty())
        Ways.resumeLong.value = true; p.seekTo(0, 1_500_000); idle(); p.seekTo(1, 0); idle(); assertEquals(1_500_000L, Library.data.value.places["song9"])
        p.seekTo(0, 0); idle(); assertEquals(1_500_000L, p.currentPosition)
        assertNull(Ways.placeOf(30_000, 3_600_000)); assertNull(Ways.placeOf(3_590_000, 3_600_000)); assertNull("short songs begin anew", Ways.placeOf(90_000, 200_000))
    }

    @Test fun aFewTimes() {
        p.repeatMode = Player.REPEAT_MODE_ALL; svc.get().playTimes(3); assertEquals(Player.REPEAT_MODE_ONE, p.repeatMode); assertEquals(2, NowPlaying.again.value)
        p.seekTo(3, 0); idle(); assertEquals("another song: over", 0, NowPlaying.again.value); assertEquals(Player.REPEAT_MODE_ALL, p.repeatMode); p.repeatMode = Player.REPEAT_MODE_OFF
    }

    @Test fun aLockedQueueStays() {
        Ways.queueLock.value = true; PlayerConn.play(listOf(song(7), song(8)), 1); idle(); assertEquals(6, p.mediaItemCount); assertEquals("song8", p.currentMediaItem?.mediaId); assertEquals(2, p.currentMediaItemIndex)
        Ways.queueLock.value = false; PlayerConn.play(listOf(song(7), song(8)), 0); idle(); assertEquals(2, p.mediaItemCount)
        val b = NowPlaying.before.value!!; assertEquals(6, b.songs.size); assertEquals("song8", b.songs[b.index].id); svc.get().playShot(b); idle(); assertEquals(6, p.mediaItemCount); assertEquals(2, p.currentMediaItemIndex)
    }

    @Test fun keptQueues() {
        val s = svc.get().shot()!!; assertEquals(5, s.songs.size); assertEquals(1, s.index); assertEquals(40_000L, s.pos)
        Library.keepQueue(s.copy(name = "Kerja")); Library.keepQueue(s.copy(name = "kerja", index = 3)); assertEquals("one of each name", 1, Library.data.value.queues.size); assertEquals(3, Library.data.value.queues[0].index)
        svc.get().playShot(QueueShot((0..400).map { song(it) }, 350, 5000)); idle(); val far = svc.get().shot()!!; assertTrue(far.songs.size <= 300); assertEquals("song350", far.songs[far.index].id)
    }

    @Test fun shuffling() {
        fun s(i: Int, album: String) = Song("s$i", "L$i", album = AlbumRef(album, album))
        val now = 1_800_000_000_000L; val hour = 3600_000L
        val l = listOf(s(0, "A"), s(1, "B"), s(2, "A"), s(3, "B"), s(4, "C"), s(5, "A"))
        repeat(20) { n -> val o = Ways.order("album", l, 2, emptyList(), now, Random(n)).toList(); assertEquals(l.indices.toSet(), o.toSet()); assertEquals("the album that has begun first", listOf(2, 5, 0), o.take(3)); assertEquals("B stays together and in order", 1, o.indexOf(3) - o.indexOf(1)) }
        val h = listOf(PlayEvent(l[1], now - hour, 60_000), PlayEvent(l[3], now - 2 * hour, 60_000), PlayEvent(l[4], now - 100 * hour, 60_000), PlayEvent(l[5], now - hour, 3000))
        repeat(20) { n -> val o = Ways.order("fresh", l, 0, h, now, Random(n)).toList(); assertEquals(6, o.toSet().size); assertEquals(0, o[0]); assertEquals("what was just heard comes last, the older of them before", listOf(3, 1), o.takeLast(2)) }
        Ways.shuffleKind.value = "album"; p.setMediaItems(l.map { it.toMediaItem() }, 2, 0); p.shuffleModeEnabled = true; idle(); assertEquals(5, p.nextMediaItemIndex); p.seekToNextMediaItem(); idle(); assertEquals(0, p.nextMediaItemIndex)
        // Another list while shuffle is on.
        p.setMediaItems((10..14).map { i -> s(i, if (i % 2 == 0) "X" else "Y").toMediaItem() }, 0, 0); idle(); assertEquals(2, p.nextMediaItemIndex); p.shuffleModeEnabled = false
    }

    @Test fun headphones() {
        val s = svc.get()
        fun tap(code: Int) { s.onHeadKey(KeyEvent(KeyEvent.ACTION_DOWN, code)); s.onHeadKey(KeyEvent(KeyEvent.ACTION_UP, code)) }
        Ways.headNext.value = "forward"; Ways.headPrev.value = "again"; tap(KeyEvent.KEYCODE_MEDIA_NEXT); assertEquals(50_000L, p.currentPosition); tap(KeyEvent.KEYCODE_MEDIA_PREVIOUS); assertEquals(0L, p.currentPosition); assertEquals(1, p.currentMediaItemIndex)
        Ways.headNext.value = "next"; repeat(2) { tap(KeyEvent.KEYCODE_HEADSETHOOK) }; assertEquals("waits for a third", 1, p.currentMediaItemIndex); idle(500); assertEquals(2, p.currentMediaItemIndex)
        Ways.headPrev.value = "like"; repeat(3) { tap(KeyEvent.KEYCODE_HEADSETHOOK) }; idle(500); assertTrue(Library.isLiked("song2")); assertFalse("the volume keys are not ours", s.onHeadKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)))
    }

    @Test fun volumeOfEachDevice() {
        val spk = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER to "Phone"; val bt = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to "Kereta, = Aku"
        assertEquals("speaker", Devices.key(listOf(spk))); assertEquals("8:Kereta  Aku", Devices.key(listOf(spk, bt))); assertNull(Devices.key(emptyList()))
        Ways.keepVolume("speaker", 5); Ways.keepVolume("8:Kereta  Aku", 11); Ways.keepVolume("speaker", 6); assertEquals(6, Ways.volumeOf("speaker")); assertEquals(11, Ways.volumeOf("8:Kereta  Aku")); assertEquals(2, Ways.volumes.value.split(',').size)
    }

    @Test fun nights() {
        assertNull(Ways.night(at(5, 21, 59), 22, 5)); val n = Ways.night(at(5, 22, 0), 22, 5); assertNotNull(n); assertEquals("the same night after midnight", n, Ways.night(at(6, 4, 59), 22, 5)); assertNull(Ways.night(at(6, 5, 0), 22, 5)); assertEquals("New Year", Ways.night(at(0, 23, 0), 22, 5), Ways.night(at(1, 1, 0), 22, 5))
        val r = LiftReader(); repeat(40) { assertFalse(r.feed(0.1f, 0.2f, 9.8f)) }; assertTrue(r.feed(3f, 4f, 8f))
    }

    @Test fun whenAnAlarmRings() {
        val a = Alarm(1, 7, 30); assertEquals(at(4, 7, 30), Alarms.next(a, at(4, 6, 0))); assertEquals(at(5, 7, 30), Alarms.next(a, at(4, 7, 30)))
        val week = a.copy(days = setOf(1, 2, 3, 4, 5)); assertEquals("Friday evening: Monday", at(11, 7, 30), Alarms.next(week, at(8, 20, 0))); assertEquals("only Sundays, on a Sunday, later", at(17, 7, 30), Alarms.next(a.copy(days = setOf(7)), at(10, 8, 0)))
        val am = shadowOf(app.getSystemService(AlarmManager::class.java)); Alarms.put(app, Alarm(1, 7, 30)); Alarms.put(app, Alarm(2, 6, 0, on = false)); assertEquals(1, am.scheduledAlarms.size); assertEquals(Alarms.upcoming()!!.first, am.scheduledAlarms[0].triggerAtMs)
        Alarms.snooze(app, Alarms.all.first { it.id == 1 }); assertEquals(1, am.scheduledAlarms.size); assertTrue(Alarms.upcoming()!!.first - System.currentTimeMillis() in 1..Alarms.SNOOZE * 60_000L)
        Alarms.rang(app, 1); assertFalse("a single one is done", Alarms.all.first { it.id == 1 }.on); assertNull(Alarms.upcoming()); assertEquals(0, am.scheduledAlarms.size)
    }

    @Test fun itIsHeardWhateverHappens() {
        val d = LibraryData(liked = listOf(song(1), song(2)), downloads = listOf(song(2)), local = listOf(song(3).copy(localUri = "content://3"))); val here = { s: Song -> s.isLocal || s.id == "song2" }
        assertEquals(setOf("song1", "song2"), Alarms.songs(Alarm(1, 7, 0), d, true, here, emptyList()).map { it.id }.toSet()); assertEquals("without internet", listOf("song2"), Alarms.songs(Alarm(1, 7, 0), d, false, here, emptyList()).map { it.id })
        assertEquals("a playlist that is gone", 2, Alarms.songs(Alarm(1, 7, 0, source = "list:x"), d, false, here, emptyList()).size); assertTrue(Alarms.songs(Alarm(1, 7, 0), LibraryData(), true, here, emptyList()).isEmpty())
    }

    @Test fun ringingAndStopping() {
        val cm = app.getSystemService(android.net.ConnectivityManager::class.java); val nc = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance(); shadowOf(nc).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET); shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, nc)
        Library.setLiked(song(1), true); Alarms.put(app, Alarm(5, 7, 0)); val i = Intent(app, PlaybackService::class.java).setAction(PlaybackService.ACTION_ALARM).putExtra("id", 5); svc.get().onStartCommand(i, 0, 1); idle(100)
        assertEquals(5, Ringer.now.value?.id)
        assertEquals("song1", p.currentMediaItem?.mediaId)
        assertTrue(p.playWhenReady)
        assertTrue("begins softly", p.volume < 0.1f); val n = shadowOf(app.getSystemService(NotificationManager::class.java)); assertNotNull(n.getNotification(Ringer.NOTE).fullScreenIntent)
        AlarmReceiver().onReceive(app, Intent(AlarmReceiver.LATER)); idle(); assertNull(Ringer.now.value); assertFalse(p.playWhenReady); assertEquals("as loud as before", 1f, p.volume, 0.01f); assertNull(n.getNotification(Ringer.NOTE)); assertNotNull(Alarms.upcoming())
        svc.get().onStartCommand(i, 0, 2); idle(100); Ringer.stop(true); assertTrue("up, and the music goes on", p.playWhenReady); assertEquals(androidx.media3.common.C.USAGE_MEDIA, p.audioAttributes.usage)
    }

    @Test fun listenLater() { Library.later(listOf(song(1), song(1), song(2))); assertEquals(2, Library.data.value.later.size); p.seekTo(3, 0); idle(); assertTrue("only skipped", Library.isLater("song1")); Library.notLater("song1"); assertFalse(Library.isLater("song1")) }
}
