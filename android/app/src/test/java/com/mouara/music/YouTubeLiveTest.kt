package com.mouara.music

import com.mouara.music.core.Net
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.Playlist
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.StreamQuality
import com.mouara.music.yt.Streams
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Test

/** Live smoke test against YouTube Music. Run with: gradlew testDebugUnitTest --tests '*YouTubeLiveTest*' */
class YouTubeLiveTest {
    init {
        Streams.log = { t, m -> if (!m.startsWith("DEBUG")) println("[$t] $m") }
        YouTube.setLocale("MY", "en")
    }

    @Test fun home() = runBlocking {
        val page = YouTube.home()
        println("HOME shelves=${page.shelves.size} chips=${page.chips.map { it.title }}")
        page.shelves.forEach { s -> println("  [${s.style}] ${s.title} (${s.items.size}) first=${s.items.firstOrNull()?.let { it::class.simpleName + ":" + it.title }}") }
        assertTrue(page.shelves.isNotEmpty())
    }

    @Test fun exploreAndMoods() = runBlocking {
        val e = YouTube.explore()
        e.shelves.forEach { s -> println("  EXPLORE [${s.style}] ${s.title} (${s.items.size})") }
        val m = YouTube.moodsAndGenres()
        m.shelves.forEach { s -> println("  MOODS [${s.style}] ${s.title} (${s.items.size}) ${s.items.take(3).map { it.title }}") }
        assertTrue(e.shelves.isNotEmpty())
    }

    @Test fun searchAndPages() = runBlocking {
        val r = YouTube.search("Duvet boa")
        println("TOP=${r.top}")
        r.shelves.forEach { s -> println("  SEARCH ${s.title}: ${s.items.take(3).map { it::class.simpleName + ":" + it.title }}") }
        val songs = YouTube.search("Duvet boa", SearchFilter.Songs).items.filterIsInstance<Song>()
        println("SONGS: " + songs.take(3).map { "${it.title} / ${it.artistText} / ${it.album?.title} / ${it.durationSec}s / ${it.thumbnail}" })
        assertTrue(songs.isNotEmpty())
        val album = YouTube.search("Twilight boa", SearchFilter.Albums).items.filterIsInstance<Album>().first()
        val ap = YouTube.album(album.browseId)
        println("ALBUM ${ap.album.title} by ${ap.album.artistText} year=${ap.album.year} pl=${ap.album.playlistId} tracks=${ap.songs.size} first=${ap.songs.firstOrNull()?.title}")
        assertTrue(ap.songs.isNotEmpty())
        val artist = YouTube.search("boa band", SearchFilter.Artists).items.filterIsInstance<Artist>().first()
        val arp = YouTube.artist(artist.id)
        println("ARTIST ${arp.artist.title} subs=${arp.subscribers} shelves=${arp.shelves.map { it.title + "(" + it.items.size + ")" }}")
        assertTrue(arp.shelves.isNotEmpty())
        val pl = YouTube.search("chill hits", SearchFilter.Playlists).items.filterIsInstance<Playlist>().first()
        val pp = YouTube.playlist(pl.id)
        println("PLAYLIST ${pp.playlist.title} songs=${pp.songs.size} cont=${pp.continuation != null}")
        val next = YouTube.radio(songs.first().id)
        println("RADIO ${next.songs.size} lyrics=${next.lyricsBrowseId} related=${next.relatedBrowseId} first=${next.songs.take(3).map { it.title + " - " + it.artistText }}")
        assertTrue(next.songs.isNotEmpty())
        next.lyricsBrowseId?.let { println("YT LYRICS: " + YouTube.lyricsYouTube(it)?.take(120)) }
        val sug = YouTube.suggestions("dua lip")
        println("SUGGEST ${sug.queries.take(5)} items=${sug.items.take(2).map { it.title }}")
    }

    @Test fun stream() = runBlocking {
        val songs = YouTube.search("Duvet boa", SearchFilter.Songs).items.filterIsInstance<Song>()
        for (s in songs.take(2) + listOf(Song(id = "kJQP7kiw5Fk", title = "Despacito"))) {
            val t0 = System.currentTimeMillis()
            val st = Streams.resolve(s.id, StreamQuality.Best)
            println("STREAM ${s.title}: client=${st.client} itag=${st.itag} ${st.badge} len=${st.contentLength} chunk=${st.chunkSize} mime=${st.mimeType} in ${System.currentTimeMillis() - t0}ms")
            val req = Request.Builder().url(st.url).apply { st.headers.forEach { (k, v) -> header(k, v) } }
                .header("Range", "bytes=0-65535").header("Accept-Encoding", "identity").build()
            Net.okHttp.newCall(req).execute().use { r ->
                println("  RANGE 0-65535 -> HTTP ${r.code} bytes=${r.body.bytes().size} cr=${r.header("Content-Range")}")
                assertTrue(r.code == 206 || r.code == 200)
            }
            val mid = (st.contentLength ?: 2_000_000L) / 2
            val req2 = Request.Builder().url(st.url).apply { st.headers.forEach { (k, v) -> header(k, v) } }
                .header("Range", "bytes=$mid-${mid + 1_048_575}").header("Accept-Encoding", "identity").build()
            Net.okHttp.newCall(req2).execute().use { r -> println("  RANGE mid 1MiB -> HTTP ${r.code} bytes=${r.body.bytes().size}") }
        }
    }
}
