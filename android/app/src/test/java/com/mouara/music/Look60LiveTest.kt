package com.mouara.music

import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.PlayEvent
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.screens.PageCache
import com.mouara.music.ui.shell.Chrome
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** The same screens with real covers from YouTube Music, to judge the look by. Needs the internet. */
abstract class Look60Live : LookTest() {
    protected lateinit var list: List<Song>
    protected fun begin() {
        YouTube.setLocale("MY", "ms")
        list = runBlocking { listOf("Hindia Evaluasi", "Sheila On 7 Dan", "Coldplay Viva La Vida", "Siti Nurhaliza Bukan Cinta Biasa", "Bunga Citra Lestari Cinta Sejati").flatMap { q -> runCatching { val r = YouTube.search(q, SearchFilter.Songs); (r.items + r.shelves.flatMap { it.items }).filterIsInstance<Song>().take(4) }.getOrDefault(emptyList()) } }.distinctBy { it.id }
        PageCache.put("home:null", runBlocking { YouTube.home() })
        val albums = runBlocking { listOf("Hindia Menari dengan Bayangan", "Coldplay Parachutes", "Siti Nurhaliza", "Bruno Mars").flatMap { q -> runCatching { YouTube.search(q, SearchFilter.Albums).items.filterIsInstance<com.mouara.music.yt.Album>().take(3) }.getOrDefault(emptyList()) } }
        val now = System.currentTimeMillis(); Library.replaceAll(LibraryData(albums = albums, history = list.mapIndexed { i, s -> PlayEvent(s, now - i * 3600_000L * 24, 190_000) }, liked = list.drop(8).take(7), likedAt = list.drop(8).take(7).associate { it.id to 1L }))
        play(); PlayerConn.queue.value = list; PlayerConn.index.value = 0; NowPlaying.song.value = list[0]; NowPlaying.accent.value = 0xFFC79A63.toInt(); NowPlaying.queueName.value = "Lagu waktu begini"
        rule.setContent { MouaraTheme { MainShell() } }; ui { Nav.playerOpen = false; Chrome.collapsed = false; Nav.select(Tab.Home) }
    }
    /** Waits for the covers of the net. */
    protected fun net(name: String, n: Int = 3) { repeat(n) { go(7); save(name) }; snap(name) }
}

class Look60LiveTest : Look60Live() {
    @Test fun real() {
        begin(); net("60-real-home"); ui { Nav.playerOpen = true }; net("60-real-player", 1)
        listOf(8, 12).forEach { i -> list.getOrNull(i)?.let { s -> ui { PlayerConn.index.value = i; NowPlaying.song.value = s }; net("60-real-player-$i", 2); ui { Nav.playerOpen = false }; net("60-real-home-$i", 1); ui { Nav.playerOpen = true } } }
        ui { Nav.playerOpen = false; Nav.select(Tab.Library) }; net("60-real-library"); ui { Library.data.value.albums.firstOrNull()?.let { Nav.push(com.mouara.music.ui.nav.Route.AlbumPage(it.browseId, it)) } }; net("60-real-album"); ui { Nav.pop(); Nav.select(Tab.Search) }; net("60-real-search")
    }
}

@org.robolectric.annotation.Config(sdk = [30], qualifiers = "w891dp-h411dp-land-xhdpi")
class Look60LiveDeskTest : Look60Live() {
    @Test fun real() {
        begin(); net("60-real-desk-home"); ui { Nav.playerOpen = true }; net("60-real-desk-player", 1); ui { Nav.playerOpen = false; Nav.select(Tab.Library) }; net("60-real-desk-library")
        ui { Library.data.value.albums.firstOrNull()?.let { Nav.push(com.mouara.music.ui.nav.Route.AlbumPage(it.browseId, it)) } }; net("60-real-desk-album"); ui { Nav.pop(); Nav.push(com.mouara.music.ui.nav.Route.ArtistPage(list[8].artists.first().id ?: "", com.mouara.music.yt.Artist(list[8].artists.first().id ?: "", list[8].artistText, list[8].thumbnail))) }; net("60-real-desk-artist")
        ui { Nav.pop(); Nav.select(Tab.Search) }; net("60-real-desk-search")
    }
}
