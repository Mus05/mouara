package com.mouara.music

import com.mouara.music.playback.HttpChunkSource
import com.mouara.music.yt.ResolvedStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket

/**
 * YouTube sometimes hands out a stream, serves its first megabyte and refuses the rest (seen with "Maximum" quality on a
 * signed-in account): about 58 seconds of music, then nothing. Mouara 2.2.1 waited, tried the same thing twice and skipped.
 */
class CutStreamTest {
    private val size = 3_000_000L
    private var server: ServerSocket? = null
    @After fun stop() { server?.close() }

    /** Serves ranges that start before [until]; everything after is refused. */
    private fun serve(until: Long): String {
        val s = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1")); server = s
        kotlin.concurrent.thread(isDaemon = true) { while (!s.isClosed) runCatching {
            val c = s.accept()
            kotlin.concurrent.thread(isDaemon = true) { runCatching { c.use {
                val r = c.getInputStream().bufferedReader(); var range = 0L..0L
                while (true) { val l = r.readLine() ?: break; if (l.isEmpty()) break; if (l.startsWith("Range:", true)) l.substringAfter("bytes=").split('-').let { range = it[0].trim().toLong()..it[1].trim().toLong() } }
                val o = c.getOutputStream()
                if (range.first >= until) o.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                else { val n = (range.last - range.first + 1).toInt(); o.write("HTTP/1.1 206 Partial Content\r\nContent-Range: bytes ${range.first}-${range.last}/$size\r\nContent-Length: $n\r\nConnection: close\r\n\r\n".toByteArray()); o.write(ByteArray(n)) }
                o.flush()
            } } }
        } }
        return "http://127.0.0.1:${s.localPort}/"
    }

    private fun stream(url: String, itag: Int = 774) = ResolvedStream("x", url, emptyMap(), size, "audio/webm", "opus", 256_000, 48000, itag, null, Long.MAX_VALUE, 1_048_576, "TEST")

    @Test fun aRefusedRestIsNoticedAtOnce() {
        val u = serve(1_048_576); val t = System.currentTimeMillis(); var asked = 0
        val src = HttpChunkSource(stream(u), null) { asked++; stream(u) }
        val buf = ByteArray(1000)
        assertEquals("the first megabyte plays", 1000, src.read(0, buf, 0, 1000))
        val e = runCatching { src.read(1_048_576, buf, 0, 1000) }.exceptionOrNull()
        val took = System.currentTimeMillis() - t
        println("CUT noticed after $took ms, asked for a new address $asked times, $e"); src.close()
        assertTrue("fails", e != null); assertTrue("without a long wait: $took ms", took < 1500)
    }

    @Test fun theEndIsTriedFirst() = kotlinx.coroutines.runBlocking {
        val st = com.mouara.music.yt.Streams
        assertTrue("stops early", st.isCut(serve(1_048_576), emptyMap(), size)); server?.close()
        val whole = serve(size); assertEquals("a whole one", false, st.isCut(whole, emptyMap(), size)); server?.close()
        assertEquals("a lost connection is not a refusal", false, st.isCut(whole, emptyMap(), size))
    }

    @Test fun anotherFileIsNeverSplicedIn() {
        val u = serve(1_048_576)
        val src = HttpChunkSource(stream(u), null) { stream(u, itag = 251) }
        val e = runCatching { src.read(1_048_576, ByteArray(10), 0, 10) }.exceptionOrNull(); src.close()
        assertTrue("$e", e is com.mouara.music.playback.RefusedException)
    }

    /** With the real YouTube: after refusals, other streams are used and each one is served to its last byte. */
    @Test fun liveFallbacks() = kotlinx.coroutines.runBlocking {
        val id = "9t00D7BGTps"
        for (step in 0..2) {
            val s = com.mouara.music.yt.Streams.resolve(id, com.mouara.music.yt.StreamQuality.Max)
            val end = !com.mouara.music.yt.Streams.isCut(s.url, s.headers, s.contentLength!!)
            println("CUT step $step: ${s.client} itag ${s.itag} ${s.mimeType} end served: $end"); assertTrue(end); assertTrue("webm" in s.mimeType.orEmpty())
            com.mouara.music.yt.Streams.refused(id)
        }
    }
}
