package com.mouara.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.mouara.music.playback.SoundParams
import com.mouara.music.playback.SoundProcessor
import com.mouara.music.playback.Spectrum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** The engine as the player sees it: buffers in, buffers out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SoundProcessorTest {
    private fun pcm(frames: Int, ch: Int, hz: Double = 1000.0, amp: Double = 12000.0): ByteBuffer = ByteBuffer.allocateDirect(frames * ch * 2).order(ByteOrder.nativeOrder()).apply {
        for (i in 0 until frames) { val v = (amp * sin(2 * PI * hz * i / 48000)).toInt().toShort(); repeat(ch) { putShort(v) } }
        flip()
    }

    private fun start(p: SoundProcessor, ch: Int): AudioFormat { val f = p.configure(AudioFormat(48000, ch, C.ENCODING_PCM_16BIT)); p.flush(); return f }

    @Test fun neutralIsExact() {
        val p = SoundProcessor().apply { hiFi = false }
        assertEquals(C.ENCODING_PCM_16BIT, start(p, 2).encoding)
        val a = pcm(1000, 2); val copy = a.duplicate().order(ByteOrder.nativeOrder())
        p.queueInput(a)
        val o = p.output
        assertEquals("all input used", 0, a.remaining()); assertEquals(4000, o.remaining())
        repeat(2000) { assertEquals(copy.short, o.short) }
    }

    @Test fun hiFiAndMono() {
        val p = SoundProcessor()
        val f = start(p, 1)
        assertEquals(C.ENCODING_PCM_FLOAT, f.encoding); assertEquals(2, f.channelCount)
        val a = pcm(500, 1); val copy = a.duplicate().order(ByteOrder.nativeOrder())
        p.queueInput(a)
        val o = p.output
        assertEquals(500 * 8, o.remaining())
        repeat(500) { val v = copy.short / 32768f; assertEquals(v, o.float, 0f); assertEquals(v, o.float, 0f) }
        p.params = SoundParams(true, bass = 1f, space = "concert", spaceAmount = 1f)
        repeat(50) { p.queueInput(pcm(480, 1)); val b = p.output; assertEquals(480 * 8, b.remaining()); while (b.hasRemaining()) { val v = b.float; assertTrue(v in -1f..1f) } }
        p.flush(); p.queueInput(pcm(10, 1)); assertEquals(80, p.output.remaining())
        p.reset()
    }

    /** The visualiser shows the note that is heard, not the one being prepared. */
    @Test fun spectrumFollowsTheEar() {
        val p = SoundProcessor(); start(p, 2)
        Spectrum.watching = 1
        for (block in 0 until 100) { Spectrum.writingUs = block * 10_000L; p.queueInput(pcm(480, 2, if (block < 50) 100.0 else 5000.0)); p.output }
        val v = FloatArray(Spectrum.BARS)
        Spectrum.heard(300_000); assertTrue(Spectrum.read(v, true)); val low = v.indices.maxBy { v[it] }
        Spectrum.heard(900_000); assertTrue(Spectrum.read(v, true)); val high = v.indices.maxBy { v[it] }
        println("bar of 100 Hz: $low, bar of 5 kHz: $high")
        assertTrue(low in 2..7); assertTrue(high in 23..28)
        assertTrue("silence when paused", !Spectrum.read(v, false) && v.all { it == 0f })
        Spectrum.watching = 0
    }
}
