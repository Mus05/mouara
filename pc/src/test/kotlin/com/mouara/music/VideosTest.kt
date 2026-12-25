package com.mouara.music

import com.mouara.music.core.Net
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import com.mouara.music.yt.TimeSegment
import com.mouara.music.yt.VideoMatch
import com.mouara.music.yt.Videos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideosTest {
    private fun s(id: String, title: String, artist: String, sec: Int) = Song(id, title, listOf(ArtistRef(artist)), durationSec = sec)
    private fun pick(song: Song, vararg v: Song) = Videos.best(song, v.toList())?.id

    /** Real search answers of 25 Dec 2026. */
    @Test fun picksTheArtistsOwnVideo() {
        assertEquals("kJQP7kiw5Fk", pick(s("a", "Despacito", "Luis Fonsi", 229),
            s("vlmERXDWXug", "Luis Fonsi - Despacito (Lyrics) ft. Daddy Yankee", "Book Of Rhymes", 231),
            s("kJQP7kiw5Fk", "Despacito", "Luis Fonsi", 282), s("djMWv_o3iHk", "Luis Fonsi - Performs Despacito (GMA LIVE)", "Alan Kahn", 223),
            s("vkiqBWI2bso", "Despacito – Luis Fonsi & Daddy Yankee | Latin x Afro House Remix 2026", "Solara Vybe", 277),
            s("DWir_XczIE8", "Luis Fonsi, Despacito ft,Daddy Yankee (Official Video)", "DJ DY", 282)))
        assertEquals("dGcGbF4ex5o", pick(s("b", "Dan...", "Sheila On 7", 289),
            s("F9kB63EJbms", "Sheila On 7 - Dan: Versi Rock Paling Gila yang Wajib Kamu Dengar!", "PopLens", 297),
            s("dGcGbF4ex5o", "Dan...", "Sheila On 7", 284), s("p8a866CPwww", "Sheila On 7 - Dan Karaoke", "YP7 Music", 324),
            s("JJf8fvyFBuM", "DAN - Luthfi Aulia feat. Brisia Jodie | SHEILA ON 7 (Cover)", "Luthfi Aulia", 446), s("qFZI6kPtOh0", "Kita", "Sheila On 7", 277)))
    }

    @Test fun ratherNoneThanWrong() {
        assertNull(pick(s("a", "Blinding Lights", "The Weeknd", 202), s("x", "The Weeknd - Blinding Lights (Türkçe Çeviri)", "No Identity", 190), s("y", "Blinding Lights", "Teddy Swims", 216)))
        assertNull(pick(s("a", "Hukum Rimba", "Marjinal", 238), s("x", "Marjinal - Hukum Rimba (R&B Gamelan)", "visiora", 272)))
        assertEquals("the picture, not the still", "mv", pick(s("a", "Blinding Lights", "The Weeknd", 202), s("st", "Blinding Lights (Official Audio)", "The Weeknd", 202), s("mv", "Blinding Lights (Official Video)", "The Weeknd", 263)))
        assertEquals("a lyric video is better than nothing", "ly", pick(s("a", "Hampa", "Ari Lasso", 299), s("ly", "Hampa - Ari Lasso [ Lirik Lagu ]", "paundra", 293), s("z", "Hampa", "Tereza", 217)))
        assertNull(pick(s("a", "Bunga", "Siti", 200), s("x", "Bunga", "Orang Lain", 201), s("y", "Bunga Siti Karaoke", "YP7", 200), s("z", "Lain", "Siti", 200)))
        assertEquals("live", pick(s("a", "Kita (Live)", "Band", 200), s("live", "Band - Kita (Live)", "Band", 205)))
    }

    @Test fun timelines() {
        val m = VideoMatch("v", listOf(TimeSegment(0, 20_000, 60_000), TimeSegment(60_000, 95_000, 100_000)), true)
        assertEquals(20_000, m.toVideo(0)); assertEquals(50_000, m.toVideo(30_000)); assertEquals(105_000, m.toVideo(70_000))
        assertEquals("the intro belongs to no lyric", 0, m.toSong(5_000)); assertEquals(30_000, m.toSong(50_000))
        assertEquals("a break in the story holds the line", 60_000, m.toSong(88_000)); assertEquals(70_000, m.toSong(105_000))
        assertEquals(1234, VideoMatch("v", emptyList(), false).toSong(1234))
    }

    @Test fun readsYouTubesPairing() {
        val j = Net.json.parseToJsonElement("""{"contents":{"singleColumnMusicWatchNextResultsRenderer":{"tabbedRenderer":{"watchNextTabbedResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"musicQueueRenderer":{"content":{"playlistPanelRenderer":{"contents":[
            {"playlistPanelVideoWrapperRenderer":{"primaryRenderer":{"playlistPanelVideoRenderer":{"videoId":"song"}},"counterpart":[{"counterpartRenderer":{"playlistPanelVideoRenderer":{"videoId":"clip"}},
            "segmentMap":{"segment":[{"primaryVideoStartTimeMilliseconds":"0","counterpartVideoStartTimeMilliseconds":"12000","durationMilliseconds":"200000"}]}}]}}]}}}}}}]}}}}}""")
        val m = Videos.parsePair(j, "song")
        assertEquals("clip", m?.videoId); assertTrue(m!!.official); assertEquals(13_000, m.toVideo(1_000)); assertNull(Videos.parsePair(j, "other"))
    }
}
