package com.mouara.music

import com.mouara.music.playback.AudioEngine
import com.mouara.music.playback.HttpChunkSource
import com.mouara.music.yt.Streams
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plays a real song through the PC's speakers for a few seconds, then seeks. */
class AudioLiveTest {
    @Test
    fun playsAndSeeks() {
        val id = "dQw4w9WgXcQ"
        val s = runBlocking { Streams.resolve(id) }
        println("stream: itag=${s.itag} ${s.badge} len=${s.contentLength} chunk=${s.chunkSize} client=${s.client} mime=${s.mimeType}")
        val engine = AudioEngine()
        val events = ArrayList<String>()
        engine.listener = object : AudioEngine.Listener {
            override fun onReady(token: Int, durationMs: Long) { events += "ready $durationMs"; println("ready duration=$durationMs") }
            override fun onBuffering(token: Int, buffering: Boolean) { println("buffering=$buffering") }
            override fun onEnded(token: Int) { events += "ended" }
            override fun onError(token: Int, error: Throwable) { events += "error $error"; error.printStackTrace() }
        }
        engine.volume = 0.25f
        val t0 = System.currentTimeMillis()
        engine.start(1, 0, play = true, flush = true) { HttpChunkSource(s, null) { null } }
        var peak = 0f
        repeat(40) { Thread.sleep(100); peak = maxOf(peak, engine.level) }
        val p1 = engine.positionMs
        println("after 4 s: position=$p1 level-peak=$peak buffered=${engine.buffered} (started in ${System.currentTimeMillis() - t0} ms)")
        engine.seek(120_000)
        repeat(25) { Thread.sleep(100) }
        val p2 = engine.positionMs
        println("after seek to 120 s + 2.5 s: position=$p2")
        engine.setPlaying(false)
        Thread.sleep(600)
        val p3 = engine.positionMs
        Thread.sleep(600)
        println("paused: ${engine.positionMs} (was $p3)")
        assertTrue("paused position must not move", engine.positionMs == p3)
        engine.release()
        assertTrue("no errors: $events", events.none { it.startsWith("error") })
        assertTrue("position advanced: $p1", p1 in 2500..4200)
        assertTrue("seek landed: $p2", p2 in 121_000..123_000)
        assertTrue("audio is not silent: $peak", peak > 0.005f)
    }
}
