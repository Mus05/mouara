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
    data object Explore : Route
    data object Radio : Route
    data object Library : Route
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
}

enum class Tab(val root: Route) { Home(Route.Home), Explore(Route.Explore), Radio(Route.Radio), Library(Route.Library), Search(Route.Search) }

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
    /** Bumped when the language changes, so the whole UI is rebuilt with the new strings. */
    var languageTick by mutableStateOf(0)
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
}
