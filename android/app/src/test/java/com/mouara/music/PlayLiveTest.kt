package com.mouara.music

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import com.mouara.music.core.Prefs
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.VideoMode
import com.mouara.music.playback.clipId
import com.mouara.music.playback.toMediaItem
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

/**
 * The real player service loads real files from YouTube (this PC has no decoders, so it stops at "these are the
 * tracks"): the song alone, and the song with its video.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayLiveTest {
    private lateinit var svc: ServiceController<PlaybackService>
    private val p get() = svc.get().player

    @Before fun start() { Prefs.autoRadio.value = false; Prefs.lyricsOn.value = false; svc = Robolectric.buildService(PlaybackService::class.java).create() }
    @After fun stop() { VideoMode.wanted.value = false; svc.destroy(); shadowOf(Looper.getMainLooper()).idle() }

    private fun load(song: Song, clip: String?): List<String> {
        p.stop(); p.clearMediaItems(); shadowOf(Looper.getMainLooper()).idle()
        VideoMode.wanted.value = clip != null
        p.setMediaItem(song.toMediaItem(clip)); p.prepare()
        val end = System.currentTimeMillis() + 25_000
        while (p.currentTracks.groups.isEmpty() && p.playerError == null && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); Thread.sleep(20) }
        assertNull(p.playerError?.cause?.toString(), p.playerError)
        return p.currentTracks.groups.map { g -> val f = g.getTrackFormat(0); (if (g.type == C.TRACK_TYPE_VIDEO) "video ${f.width}x${f.height} " else "audio ${f.channelCount}ch ${f.sampleRate} ") + f.sampleMimeType }
    }

    @Test fun songAndVideo() {
        val s = Song("DWir_XczIE8", "Despacito", listOf(ArtistRef("Luis Fonsi")), durationSec = 229)
        val plain = load(s, null)
        println("song: $plain, ${p.duration / 1000} s, badge '${NowPlaying.badge.value}'")
        assertEquals(1, plain.size); assertTrue(plain[0].startsWith("audio 2ch"))
        val both = load(s, "kJQP7kiw5Fk")
        println("with video: $both, ${p.duration / 1000} s, clip=${p.currentMediaItem?.clipId}, id=${p.currentMediaItem?.mediaId}")
        assertTrue(both.any { it.startsWith("audio 2ch") && "opus" in it }); assertTrue(both.any { it.startsWith("video 640x360") })
        assertEquals("only the picture of the video file", 2, both.size)
        assertEquals("DWir_XczIE8", p.currentMediaItem?.mediaId)
        assertTrue(p.playbackState != Player.STATE_IDLE && p.duration in 270_000..290_000)
    }
}
