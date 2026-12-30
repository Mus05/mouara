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
        Route.Geng -> com.mouara.music.ui.geng.GengScreen()
        Route.GengMe -> com.mouara.music.ui.geng.GengMeScreen()
        is Route.GengChat -> com.mouara.music.ui.geng.GengChatScreen(route.place, route.title)
        is Route.GengFriend -> com.mouara.music.ui.geng.GengFriendScreen(route.gang, route.id)
        is Route.GengList -> com.mouara.music.ui.geng.GengListScreen(route)
        is Route.GengChart -> com.mouara.music.ui.geng.GengChartScreen(route.gang)
        Route.Account -> com.mouara.music.ui.account.AccountScreen()
        Route.SignIn -> com.mouara.music.ui.account.SignInScreen()
        Route.Privacy -> com.mouara.music.ui.account.PrivacyScreen()
        Route.Phones -> com.mouara.music.ui.account.PhonesScreen()
        Route.Bin -> com.mouara.music.ui.account.BinScreen()
        Route.Alarms -> com.mouara.music.ui.alarm.AlarmsScreen()
        Route.Moments -> com.mouara.music.ui.player.MomentsScreen()
        Route.Queues -> com.mouara.music.ui.player.QueuesScreen()
        Route.Sessions -> com.mouara.music.ui.geng.SessionsScreen()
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
