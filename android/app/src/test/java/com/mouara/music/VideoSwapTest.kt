package com.mouara.music

import android.os.Looper
import com.mouara.music.lyrics.LyricLine
import com.mouara.music.lyrics.Lyrics
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.Quality
import com.mouara.music.playback.VideoMode
import com.mouara.music.playback.clipId
import com.mouara.music.playback.soundId
import com.mouara.music.playback.toMediaItem
import com.mouara.music.playback.toSong
import com.mouara.music.core.Prefs
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import com.mouara.music.yt.StreamQuality
import com.mouara.music.yt.TimeSegment
import com.mouara.music.yt.VideoMatch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/** Switching between a song and its video inside the real player service. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VideoSwapTest {
    private lateinit var svc: ServiceController<PlaybackService>
    private fun song(i: Int) = Song("song$i", "Lagu $i", listOf(ArtistRef("Artis")), durationSec = 200)
    private val p get() = svc.get().player
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Before fun start() {
        Prefs.autoRadio.value = false; Prefs.lyricsOn.value = false
        svc = Robolectric.buildService(PlaybackService::class.java).create()
        p.setMediaItems((0..4).map { song(it).toMediaItem() }, 2, 40_000); idle()
    }

    @After fun stop() { svc.destroy(); idle() }

    private fun check(shuffle: Boolean) {
        p.shuffleModeEnabled = shuffle; idle()
        assertEquals("song2", NowPlaying.song.value?.id)
        fun order() = generateSequence(p.currentTimeline.getFirstWindowIndex(shuffle)) { w -> p.currentTimeline.getNextWindowIndex(w, 0, shuffle).takeIf { it >= 0 } }.toList()
        val before = order()
        val words = Lyrics(listOf(LyricLine(0, 5000, "la")), true, "test")
        NowPlaying.lyrics.value = words
        val m = VideoMatch("clip2", listOf(TimeSegment(0, 15_000, 200_000)), true)
        svc.get().swapClip(song(2), m, null); idle()
        assertEquals(5, p.mediaItemCount); assertEquals(2, p.currentMediaItemIndex)
        assertEquals("clip2", p.currentMediaItem?.clipId); assertEquals("clip2", p.currentMediaItem?.soundId)
        assertEquals("still the same song", "song2", p.currentMediaItem?.mediaId); assertEquals("Lagu 2", p.currentMediaItem?.toSong()?.title)
        assertEquals("same moment of the music", 55_000, p.currentPosition)
        assertEquals("what plays next stays the same", before, order())
        assertEquals("song2", NowPlaying.song.value?.id); assertEquals("lyrics kept", words, NowPlaying.lyrics.value)
        svc.get().swapClip(song(2), null, m); idle()
        assertNull(p.currentMediaItem?.clipId); assertEquals(40_000, p.currentPosition); assertEquals(2, p.currentMediaItemIndex); assertEquals(5, p.mediaItemCount)
        assertEquals(words, NowPlaying.lyrics.value)
    }

    @Test fun thereAndBack() = check(false)
    @Test fun thereAndBackShuffled() = repeat(6) { check(true) }

    @Test fun oneSongNeverMixesTwoFiles() {
        Quality.keepOnly(emptySet())
        Prefs.quality.value = "best"; Prefs.qualityMobile.value = "best"
        assertEquals("s:x:Best", Quality.cacheKey("x"))
        Prefs.quality.value = "saver"; Prefs.qualityMobile.value = "saver"
        assertEquals("the song that is playing keeps its file", "s:x:Best", Quality.cacheKey("x"))
        assertEquals(StreamQuality.DataSaver, Quality.forSong("y"))
        Quality.keepOnly(emptySet())
        assertEquals("s:x:DataSaver", Quality.cacheKey("x"))
        Prefs.quality.reset(); Prefs.qualityMobile.reset()
    }

    @Test fun reloadKeepsThePlace() {
        svc.get().reloadStream(); idle()
        assertEquals(2, p.currentMediaItemIndex); assertEquals(40_000, p.currentPosition)
        VideoMode.set(false); idle(); assertEquals(VideoMode.State.Off, VideoMode.state.value)
    }
}
