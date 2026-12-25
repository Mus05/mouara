package com.mouara.music

import android.media.AudioFormat
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.Clock
import androidx.media3.exoplayer.audio.AudioSink
import com.mouara.music.playback.SoundParams
import com.mouara.music.playback.SoundProcessor
import com.mouara.music.playback.SoundRenderersFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioTrack
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import kotlin.math.PI
import kotlin.math.sin

/** The player's real output stage with Mouara's engine inside, down to what is written to the phone's AudioTrack. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SinkTest {
    private class Factory(p: SoundProcessor) : SoundRenderersFactory(RuntimeEnvironment.getApplication(), p) {
        fun sink(): AudioSink = buildAudioSink(RuntimeEnvironment.getApplication(), false, false)
    }

    private fun play(p: SoundProcessor, rate: Int, speed: Float = 1f): Pair<Int, Long> {
        var encoding = 0; var bytes = 0L
        val l = ShadowAudioTrack.OnAudioDataWrittenListener { _, data, f -> encoding = f.encoding; bytes += data.size }
        ShadowAudioTrack.addAudioDataListener(l)
        val s = Factory(p).sink()
        s.setClock(Clock.DEFAULT)
        s.playbackParameters = PlaybackParameters(speed)
        s.configure(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(C.ENCODING_PCM_16BIT).setChannelCount(2).setSampleRate(rate).build(), 0, null)
        s.play()
        var at = 0L
        repeat(60) { n ->
            val b = ByteBuffer.allocateDirect(960 * 4).order(ByteOrder.nativeOrder())
            for (i in 0 until 960) { val v = (9000 * sin(2 * PI * 440 * (n * 960 + i) / rate)).toInt().toShort(); b.putShort(v); b.putShort(v) }
            b.flip()
            var tries = 0
            while (!s.handleBuffer(b, at, 1) && tries++ < 200) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5))
            assertTrue("the sink stopped taking sound", tries < 200)
            at += 960 * 1_000_000L / rate
        }
        s.playToEndOfStream(); s.flush(); s.reset(); s.release()
        ShadowAudioTrack.removeAudioDataListener(l)
        return encoding to bytes
    }

    @Test fun hiFiReachesThePhone() {
        val p = SoundProcessor().apply { params = SoundParams(true, bass = 0.5f, space = "dome", spaceAmount = 0.7f) }
        val (enc, bytes) = play(p, 48000)
        println("32-bit: encoding $enc, $bytes bytes")
        assertEquals(AudioFormat.ENCODING_PCM_FLOAT, enc); assertTrue(bytes > 60 * 960 * 8 * 0.8)
    }

    @Test fun sixteenBitToo() {
        val (enc, bytes) = play(SoundProcessor().apply { hiFi = false }, 44100)
        println("16-bit: encoding $enc, $bytes bytes")
        assertEquals(AudioFormat.ENCODING_PCM_16BIT, enc); assertTrue(bytes > 60 * 960 * 4 * 0.8)
    }

    @Test fun tempoStillWorks() {
        val (_, one) = play(SoundProcessor(), 48000); val (_, fast) = play(SoundProcessor(), 48000, 1.5f)
        println("normal $one bytes, 1.5x $fast bytes")
        assertTrue(fast < one * 0.8 && fast > one * 0.5)
    }
}
