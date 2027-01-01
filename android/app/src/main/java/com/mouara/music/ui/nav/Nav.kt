package com.mouara.music.ui.nav

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.Playlist

sealed interface Route {
    data object Home : Route
    data object Shelves : Route
    data object Explore : Route
    data object Radio : Route
    data object Library : Route
    data object Geng : Route
    data object GengMe : Route
    data class GengChat(val place: com.mouara.music.geng.Place, val title: String) : Route
    data class GengFriend(val gang: String, val id: String) : Route
    /** A playlist of a friend, or of the whole gang when [user] is empty. */
    data class GengList(val gang: String, val user: String, val id: String, val name: String) : Route
    data class GengChart(val gang: String) : Route
    data object Account : Route
    data object SignIn : Route
    data object Privacy : Route
    data object Phones : Route
    data object Bin : Route
    data object Alarms : Route
    data object Moments : Route
    data object Queues : Route
    data object Sessions : Route
    data object Search : Route
    data class AlbumPage(val id: String, val seed: Album? = null) : Route
    data class ArtistPage(val id: String, val seed: Artist? = null) : Route
    data class PlaylistPage(val id: String, val seed: Playlist? = null) : Route
    data class LocalPlaylistPage(val id: String) : Route
    data class Browse(val title: String, val browseId: String, val params: String? = null) : Route
    data class LibraryList(val kind: String) : Route
    data object Settings : Route
    data class SettingsPage(val page: String) : Route
    data object Identify : Route
    data object Login : Route
    data object Equalizer : Route
    data object SyncPc : Route
    data object Stats : Route
    data object SpotifyLogin : Route
    data object Spotify : Route
    data object Nfc : Route
    // 4.2
    /** Playlists in one folder; without a name, the archive. */
    data class Folder(val name: String?) : Route
    data object Tags : Route
    data class Tag(val name: String) : Route
    data class SmartList(val id: String?) : Route
    data class Compare(val a: String, val b: String) : Route
    data class FixList(val id: String) : Route
    data object ImportList : Route
    data object Releases : Route
    data class LyricsEdit(val song: com.mouara.music.yt.Song) : Route
    data class LyricsSync(val song: com.mouara.music.yt.Song) : Route
    data object KeptLines : Route
    data object Profiles : Route
    data object Changed : Route
    data object Voice : Route
    data object Checkup : Route
    data object Guide : Route
    data object StatsCompare : Route
    data object StatsPlaylists : Route
    data class ArtistGraph(val name: String) : Route
    data class RadioMaker(val seeds: List<com.mouara.music.yt.Song> = emptyList()) : Route
    data object Unheard : Route
    data object Charts : Route
    data class SongPage(val song: com.mouara.music.yt.Song) : Route
    data object HomeOrder : Route
    data object EqPoints : Route
    data object Hearing : Route
    data object Ambience : Route
    data object FindByLyrics : Route
    /** Puts the songs of one of Mouara's own playlists in another order. */
    data class Rearrange(val id: String) : Route
    /** Pair devices: let this phone be controlled, or scan another device to control it. */
    data object Remote : Route
    /** The remote control for another device, reached at [link] (http://ip:port/?k=key). */
    data class RemoteControl(val link: String) : Route
}

enum class Tab(val root: Route) { Home(Route.Home), Explore(Route.Explore), Geng(Route.Geng), Radio(Route.Radio), Library(Route.Library), Search(Route.Search) }

/** Per-tab back stacks, like Apple Music: each tab remembers where you were. */
object Nav {
    var tab by mutableStateOf(Tab.Home)
        private set
    private val stacks: Map<Tab, SnapshotStateList<Route>> = Tab.entries.associateWith { mutableStateListOf(it.root) }
    var playerOpen by mutableStateOf(false)
    var lyricsOpen by mutableStateOf(false)
    var queueOpen by mutableStateOf(false)
    /** Bumped when the current tab is tapped again: screens scroll to top. */
    var reselect by mutableStateOf(0)
        private set
    /** Direction of the last navigation, for the slide animation. */
    var forward by mutableStateOf(true)
        private set

    val stack: List<Route> get() = stacks.getValue(tab)
    val current: Route get() = stack.last()
    val depth: Int get() = stack.size

    fun select(t: Tab) {
        if (t == tab) {
            val s = stacks.getValue(t)
            if (s.size > 1) { forward = false; while (s.size > 1) s.removeAt(s.lastIndex) } else reselect++
        } else {
            forward = true
            tab = t
        }
    }

    fun push(r: Route) {
        val s = stacks.getValue(tab)
        if (s.lastOrNull() == r) return
        forward = true
        s.add(r)
        playerOpen = false
    }

    /** Puts a page in the place of the one on top, without going deeper. */
    fun swap(r: Route) { val s = stacks.getValue(tab); if (s.last() == r) return; forward = true; if (s.size == 1) s.add(r) else s[s.lastIndex] = r }

    fun pop(): Boolean {
        if (queueOpen) { queueOpen = false; return true }
        if (lyricsOpen) { lyricsOpen = false; return true }
        if (playerOpen) { playerOpen = false; return true }
        val s = stacks.getValue(tab)
        if (s.size > 1) { forward = false; s.removeAt(s.lastIndex); return true }
        if (tab != Tab.Home) { forward = false; tab = Tab.Home; return true }
        return false
    }

    fun startAt(t: Tab) { tab = t }

    /** Name under which a page's scroll position and other state are kept. */
    fun pageKey(t: Tab, depth: Int, r: Route) = "${t.name}/$depth/${r.javaClass.simpleName}-${r.hashCode()}" // two kinds of page can have the same hash (both made of one id)
    /** Every page that can still be returned to, in all tabs. */
    fun openPages(): Set<String> = stacks.flatMap { (t, s) -> s.mapIndexed { i, r -> pageKey(t, i + 1, r) } }.toSet()
}
