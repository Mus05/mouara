package com.mouara.music

import android.os.Looper
import androidx.media3.common.Player
import com.mouara.music.core.CrashLog
import com.mouara.music.core.Prefs
import com.mouara.music.playback.MediaCache
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.YtDataSource
import com.mouara.music.playback.toMediaItem
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import com.mouara.music.yt.StreamQuality
import com.mouara.music.yt.Streams
import kotlinx.coroutines.runBlocking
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
 * YouTube sometimes hands out a stream, serves its first megabyte and refuses the rest ("Maximum" quality on a signed-in
 * account): 58 seconds of music, then the song was skipped. The real service must go on with the same song.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CutStreamTest {
    private lateinit var svc: ServiceController<PlaybackService>
    private val p get() = svc.get().player
    private val song = Song("9t00D7BGTps", "Evakuasi", listOf(ArtistRef("Hindia")), durationSec = 208)
    private val next = Song("DWir_XczIE8", "Despacito", listOf(ArtistRef("Luis Fonsi")), durationSec = 229)

    @Before fun start() { Prefs.autoRadio.value = false; Prefs.lyricsOn.value = false; Prefs.quality.value = "max"; svc = Robolectric.buildService(PlaybackService::class.java).create() }
    @After fun stop() { YtDataSource.cutsForTest = 0; YtDataSource.cutFrom = 1_048_576L; Prefs.quality.reset(); svc.destroy(); shadowOf(Looper.getMainLooper()).idle() }

    private fun until(ms: Long, done: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); if (done()) return true; Thread.sleep(10) }
        return false
    }

    /** This PC has no decoders, so the player only loads the start of a file: that is where the refusal has to be here. */
    private fun cut(times: Int) {
        // Nothing kept from another test: a cached start would leave the refusal to the next song, loaded ahead.
        MediaCache.clearPlayback(); CrashLog.clear()
        YtDataSource.cutsForTest = times; YtDataSource.cutFrom = 0
        p.setMediaItems(listOf(song.toMediaItem(), next.toMediaItem())); p.seekTo(0, 120_000); p.prepare()
        val ok = until(30_000) { YtDataSource.cutsForTest == 0 && p.playerError == null && p.playbackState != Player.STATE_IDLE && !p.currentTracks.isEmpty }
        println("CUT x$times: buffered to ${p.bufferedPosition / 1000} s of ${p.duration / 1000}, item ${p.currentMediaItemIndex}, at ${p.currentPosition / 1000} s, left ${YtDataSource.cutsForTest}, error ${p.playerError}, '${NowPlaying.error.value}'")
        assertTrue("goes on loading", ok); assertNull(p.playerError)
        assertEquals("the same song, not the next one", 0, p.currentMediaItemIndex); assertTrue("the same place", p.currentPosition in 119_000..125_000)
        assertTrue("written down", "HTTP 403" in CrashLog.read())
    }

    @Test fun once() = cut(1)
    @Test fun threeTimes() = cut(3)

    /** After the first megabyte: said at once, and in the way that keeps the player from splicing in another file by itself. */
    @Test fun theRestIsRefused() {
        val ds = MediaCache.playerFactory().createDataSource()
        ds.open(androidx.media3.datasource.DataSpec.Builder().setUri("mouara://yt/${song.id}").build())
        YtDataSource.cutsForTest = 1
        val buf = ByteArray(65_536); var got = 0L
        val e = runCatching { while (true) { val n = ds.read(buf, 0, buf.size); if (n < 0) break; got += n } }.exceptionOrNull(); runCatching { ds.close() }
        println("CUT read $got bytes, then $e")
        assertTrue("a megabyte, give or take what was cached: $got", got in 1_048_576L..1_100_000L); assertTrue("$e", e is com.mouara.music.playback.RefusedException)
        val policy = androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy()
        val load = androidx.media3.exoplayer.source.LoadEventInfo(1, androidx.media3.datasource.DataSpec(android.net.Uri.EMPTY), 0)
        val wait = policy.getRetryDelayMsFor(androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo(load, androidx.media3.exoplayer.source.MediaLoadData(androidx.media3.common.C.DATA_TYPE_MEDIA), e as java.io.IOException, 1))
        assertEquals("the loader must not retry it", androidx.media3.common.C.TIME_UNSET, wait)
    }

    @Test fun downloadsGetAWholeFile() {
        YtDataSource.cutsForTest = 1
        assertTrue(MediaCache.download(song)); assertEquals(0, YtDataSource.cutsForTest); assertTrue(MediaCache.isDownloaded(song.id)); MediaCache.removeDownload(song.id)
    }

    @Test fun everyFallbackIsServedToTheEnd() = runBlocking {
        for (step in 0..2) {
            val s = Streams.resolve(song.id, StreamQuality.Max)
            assertTrue("step $step ${s.client}", !Streams.isCut(s.url, s.headers, s.contentLength!!)); Streams.refused(song.id)
        }
    }
}
