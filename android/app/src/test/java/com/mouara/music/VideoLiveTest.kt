package com.mouara.music

import com.mouara.music.core.Net
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.StreamQuality
import com.mouara.music.yt.Streams
import com.mouara.music.yt.Videos
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Test

/** Real songs, real servers: is there a video, does it play, and is it fast enough. */
class VideoLiveTest {
    @Test fun songsHaveVideos() = runBlocking {
        YouTube.setLocale("MY", "en")
        Streams.log = { t, m -> if (!m.startsWith("DEBUG")) println("[$t] ${m.take(300)}") }
        var found = 0
        for (q in listOf("Dan Sheila On 7", "Despacito Luis Fonsi", "Blinding Lights The Weeknd", "Penjaga Hati Nadhif Basalamah", "Shape of You Ed Sheeran")) {
            val s = YouTube.search(q, SearchFilter.Songs).items.filterIsInstance<Song>().firstOrNull() ?: continue
            val t = System.currentTimeMillis()
            val m = Videos.find(s)
            println("VIDEO in ${System.currentTimeMillis() - t}ms ${s.title} — ${s.artistText} (${s.durationSec}s): ${m?.videoId} official=${m?.official} segments=${m?.segments?.take(3)}")
            if (m == null) continue
            found++
            val t0 = System.currentTimeMillis()
            val st = Streams.resolveVideo(m.videoId)
            val sound = Streams.resolve(m.videoId, StreamQuality.Best)
            println("  picture=${st.mimeType} ${st.codecs} itag=${st.itag}, sound=${sound.badge}, in ${System.currentTimeMillis() - t0}ms")
            // From the start, and from deep inside: both must answer for the player to seek.
            for (r in listOf("bytes=0-524287", "bytes=2000000-2524287")) {
                val t1 = System.currentTimeMillis()
                val req = Request.Builder().url(st.url).apply { st.headers.forEach { (k, v) -> header(k, v) } }.header("Range", r).header("Accept-Encoding", "identity").build()
                Net.okHttp.newCall(req).execute().use { a ->
                    println("    RANGE $r -> HTTP ${a.code} ${a.body.bytes().size} bytes in ${System.currentTimeMillis() - t1}ms")
                    assertTrue(a.code == 206)
                }
            }
        }
        assertTrue("no video found for any song", found >= 4)
    }
}
