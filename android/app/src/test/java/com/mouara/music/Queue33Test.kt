package com.mouara.music

import android.os.Looper
import androidx.media3.common.Player
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.playback.Loop
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.toMediaItem
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.time.Duration

/** The queue, the timers and the soft pause of 3.3 in the real player service. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Queue33Test {
    private lateinit var svc: ServiceController<PlaybackService>
    private fun song(i: Int) = Song("song$i", "Lagu $i", listOf(ArtistRef("Artis")), durationSec = 200)
    private val p get() = svc.get().player
    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun ids(): List<String> { PlayerConn.sync(p); return (0 until p.mediaItemCount).map { p.getMediaItemAt(it).mediaId.removePrefix("song") } }

    @Before fun start() {
        Prefs.autoRadio.value = false; Prefs.lyricsOn.value = false
        svc = Robolectric.buildService(PlaybackService::class.java).create()
        p.setMediaItems((0..4).map { song(it).toMediaItem() }, 1, 40_000); idle(); PlayerConn.line = p
    }
    @After fun stop() { PlayerConn.line = null; svc.destroy(); idle() }

    @Test fun removeAndTakeBack() {
        val was = PlayerConn.queue.value[3]
        PlayerConn.removeAt(3); assertEquals("0124", ids().joinToString("")); PlayerConn.insert(3, listOf(was)); assertEquals("01234", ids().joinToString(""))
        val rest = PlayerConn.queue.value.drop(2); PlayerConn.clearUpcoming(); assertEquals("01", ids().joinToString("")); PlayerConn.insert(2, rest); assertEquals("01234", ids().joinToString(""))
        PlayerConn.move(2, 4); assertEquals("01342", ids().joinToString("")); assertEquals("the same list on screen", ids(), PlayerConn.queue.value.map { it.id.removePrefix("song") })
    }

    @Test fun mixAndRepeats() {
        PlayerConn.mixUpcoming(); val m = ids(); assertEquals(listOf("0", "1"), m.take(2)); assertEquals(setOf("2", "3", "4"), m.drop(2).toSet()); assertEquals("still playing the same", 1, p.currentMediaItemIndex)
        PlayerConn.enqueue(listOf(song(1), song(2), song(9))); ids(); assertEquals(2, PlayerConn.dedupeUpcoming()); assertEquals(6, ids().distinct().size); assertEquals(6, p.mediaItemCount)
        assertEquals(p.getMediaItemAt(2).mediaId, PlayerConn.upNext()?.id)
    }

    @Test fun jumpsAddUp() {
        PlayerConn.seekBy(10_000); PlayerConn.seekBy(10_000); assertEquals(60_000L, p.currentPosition); PlayerConn.seekBy(-90_000); assertEquals(0L, p.currentPosition)
    }

    @Test fun previous() {
        PlayerConn.prev(); assertEquals(1, p.currentMediaItemIndex); assertEquals(0L, p.currentPosition)
        p.seekTo(1, 40_000); Fx.prevRestart.value = false; PlayerConn.prev(); assertEquals(0, p.currentMediaItemIndex); PlayerConn.prev(); assertEquals(0, p.currentMediaItemIndex)
    }

    @Test fun softPauseSinksThenPausesAndTheVolumeComesBack() {
        p.playWhenReady = true; NowPlaying.playing.value = true
        val s = svc.get(); s.sinkAndPause(); assertFalse("the button answers at once", NowPlaying.playing.value); assertTrue(s.sinking); assertTrue("still sounding", p.playWhenReady)
        idle(90); assertTrue("on its way down", p.volume < 0.6f); idle(600); assertFalse(p.playWhenReady); assertEquals(1f, p.volume, 0.001f); assertFalse(s.sinking)
        s.rise(); p.playWhenReady = true; assertTrue("starts quietly", p.volume < 0.3f); idle(900); assertEquals(1f, p.volume, 0.001f)
        s.sinkAndPause(); idle(50); s.rise(); idle(1500); assertTrue("changed the mind: it plays on", p.playWhenReady); assertEquals(1f, p.volume, 0.001f)
    }

    @Test fun stopsAfterSongs() {
        svc.get().sleepAfterSongs(2); assertEquals(2, NowPlaying.sleepSongs.value)
        svc.get().setSleepTimer(20); assertEquals("one timer at a time", 0, NowPlaying.sleepSongs.value); assertTrue(NowPlaying.sleepAt.value > 0); svc.get().setSleepTimer(0)
    }

    @Test fun anotherSongForgetsTheLoop() { Loop.mark(1000); Loop.mark(9000); p.seekTo(3, 0); idle(); assertEquals(null, Loop.a.value); assertEquals(Player.REPEAT_MODE_OFF, p.repeatMode) }
}
