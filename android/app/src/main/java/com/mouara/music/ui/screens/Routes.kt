package com.mouara.music.ui.screens

import androidx.compose.runtime.Composable
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.settings.SettingsPage
import com.mouara.music.ui.settings.SettingsScreen

/** Maps every navigation route to its screen. Called by the shell for whatever sits on top of the current tab. */
@Composable
fun RouteContent(route: Route) {
    when (route) {
        Route.Home -> HomeScreen()
        Route.Explore -> ExploreScreen()
        Route.Radio -> RadioScreen()
        Route.Library -> LibraryScreen()
        Route.Search -> SearchScreen()
        is Route.AlbumPage -> AlbumScreen(route)
        is Route.ArtistPage -> ArtistScreen(route)
        is Route.PlaylistPage -> PlaylistScreen(route)
        is Route.LocalPlaylistPage -> LocalPlaylistScreen(route)
        is Route.Browse -> BrowseScreen(route)
        is Route.LibraryList -> LibraryListScreen(route.kind)
        Route.Settings -> SettingsScreen()
        is Route.SettingsPage -> SettingsPage(route.page)
        Route.Stats -> StatsScreen()
        Route.Identify -> IdentifyScreen()
        Route.Login -> LoginScreen()
        Route.Equalizer -> EqualizerScreen()
        Route.SyncPc -> SyncPcScreen()
        Route.SpotifyLogin -> SpotifyLoginScreen()
        Route.Spotify -> SpotifyScreen()
        Route.Nfc -> NfcScreen()
        is Route.Rearrange -> RearrangeScreen(route)
        Route.Remote -> RemoteScreen()
        is Route.RemoteControl -> RemoteControlScreen(route.link)
    }
}
