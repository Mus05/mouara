package com.mouara.music

import android.os.Looper
import androidx.media3.common.C
import com.mouara.music.core.Prefs
import com.mouara.music.playback.HdLink
import com.mouara.music.playback.HdPage
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.VideoMode
import com.mouara.music.playback.toMediaItem
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import com.mouara.music.yt.VideoMatch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import kotlin.math.abs

/** The real player, playing a WAV file, with a stand-in for YouTube's page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HdLinkTest {
    private class Page : HdPage {
        val log = ArrayList<String>()
        override fun load(id: String, sec: Double) { log += "load $id" }
        override fun play() { log += "play" }
        override fun pause() { log += "pause" }
        override fun seek(sec: Double) { log += "seek %.1f".format(sec) }
        override fun sound(on: Boolean) { log += "sound $on" }
        override fun rate(r: Float) { log += "rate $r" }
        override fun close() { log += "close" }
        fun took(s: String) = log.any { it.startsWith(s) }.also { log.clear() }
    }

    private lateinit var svc: ServiceController<PlaybackService>
    private var page = Page()
    private val p get() = svc.get().player

    private fun run(ms: Long) { var t = 0L; while (t < ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); Thread.sleep(2); t += 20 } }
    private fun sec() = p.currentPosition / 1000.0

    private fun wav(seconds: Int): File {
        val n = 8000 * seconds * 2
        val b = ByteBuffer.allocate(44 + n).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16).put("data".toByteArray()).putInt(n)
        return File(RuntimeEnvironment.getApplication().cacheDir, "t.wav").apply { writeBytes(b.array()) }
    }

    @Before fun start() {
        Prefs.autoRadio.value = false; Prefs.lyricsOn.value = false; Prefs.videoQuality.value = "hd"
        HdLink.forget(); page = Page(); HdLink.open = { id, _ -> page.also { it.log += "open $id" } }
        svc = Robolectric.buildService(PlaybackService::class.java).create()
        val s = Song("local", "Fail", listOf(ArtistRef("Aku")), durationSec = 600, localUri = "file://" + wav(600).path)
        // Without a sound track to follow, the player keeps time by the (test) clock.
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
        p.setMediaItem(s.toMediaItem()); p.prepare(); p.play()
        var n = 0
        while (!p.isPlaying && n++ < 1500) { run(20); Thread.sleep(4) }
        assertTrue("the player does not play: ${p.playbackState} ${p.playerError}", p.isPlaying)
        VideoMode.match.value = VideoMatch("vid", emptyList(), true)
    }

    @After fun stop() { HdLink.end(null, close = true); VideoMode.match.value = null; Prefs.videoQuality.reset(); svc.destroy(); shadowOf(Looper.getMainLooper()).idle() }

    private fun sharp() {
        HdLink.begin(svc.get(), "vid"); HdLink.onReady(); HdLink.onState(1); HdLink.onQuality(1080)
        var n = 0
        while (HdLink.stage.value != HdLink.Stage.On && n++ < 60) { HdLink.onTime(sec()); run(100) }
        assertEquals(HdLink.Stage.On, HdLink.stage.value)
    }

    @Test fun takesOverOnlyWhenInStep() {
        HdLink.begin(svc.get(), "vid")
        assertTrue(page.took("open vid")); assertEquals(1f, p.volume)
        run(800)
        HdLink.onReady(); HdLink.onTime(sec() + 2) // not moving yet
        assertEquals(HdLink.Stage.Warming, HdLink.stage.value); assertFalse(HdLink.shown.value)
        HdLink.onState(1); HdLink.onTime(sec() + 2)
        assertTrue("pulls the page to the music", page.took("seek")); assertEquals("the song is still heard", 1f, p.volume)
        run(900); HdLink.onTime(sec() + 0.05)
        assertEquals(HdLink.Stage.On, HdLink.stage.value); assertTrue(HdLink.shown.value)
        assertEquals("one sound only", 0f, p.volume); assertTrue(page.took("sound true")); assertTrue("the queue goes on", p.isPlaying)
    }

    @Test fun mouarasButtonsMoveTheVideo() {
        sharp(); page.log.clear()
        p.pause(); run(40); assertTrue(page.took("pause"))
        p.play(); run(40); assertTrue(page.took("play"))
        p.seekTo(120_000); run(40); assertTrue(page.log.toString(), page.took("seek 120"))
    }

    @Test fun touchingTheVideoMovesTheButtons() {
        sharp(); run(1200)
        HdLink.onState(2); run(40); assertFalse(p.playWhenReady)
        run(1200); HdLink.onState(1); run(40); assertTrue(p.playWhenReady)
    }

    @Test fun staysInStep() {
        sharp(); run(3500); page.log.clear()
        val far = sec() + 5
        HdLink.onTime(far); run(60)
        assertTrue("silent player follows: ${sec()} vs $far", abs(sec() - far) < 1.0)
        assertFalse("without pushing the page around", page.took("seek"))
    }

    @Test fun leavingGivesTheSoundBack() {
        sharp()
        val at = sec() + 0.6
        HdLink.onTime(at); HdLink.end(svc.get()); run(60)
        assertEquals(1f, p.volume); assertTrue(p.isPlaying); assertTrue(abs(sec() - at) < 1.0)
        assertTrue(page.log.containsAll(listOf("sound false", "pause")))
    }

    @Test fun refusedVideoStaysSmall() {
        HdLink.begin(svc.get(), "vid"); HdLink.onReady(); HdLink.onError(150)
        assertEquals(HdLink.Stage.Off, HdLink.stage.value); assertEquals(1f, p.volume); assertTrue(p.isPlaying); assertTrue(page.took("close") )
        HdLink.begin(svc.get(), "vid"); assertFalse("not asked again", page.took("open"))
        assertTrue(NowPlaying.error.value!!.contains("360p")); NowPlaying.error.value = null
    }

    @Test fun smallPictureByChoice() { Prefs.videoQuality.value = "sd"; HdLink.begin(svc.get(), "vid"); assertEquals(HdLink.Stage.Off, HdLink.stage.value); assertTrue(page.log.isEmpty()) }

    @Test fun songsMelt() {
        Prefs.fadeSecs.value = 6
        p.seekTo(300_000); run(1500); assertEquals(1f, p.volume, 0.001f)
        p.seekTo(597_000); run(600)
        assertTrue("near the end: ${p.volume} at ${sec()}", p.volume < 0.85f)
        Prefs.fadeSecs.reset()
    }
}
