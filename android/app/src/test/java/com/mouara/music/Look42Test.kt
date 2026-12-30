package com.mouara.music

import com.mouara.music.core.Opt
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.data.Release
import com.mouara.music.data.Releases
import com.mouara.music.data.SmartRule
import com.mouara.music.data.SongNote
import com.mouara.music.data.Want
import com.mouara.music.share.Codes
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.library.codeSheet
import com.mouara.music.ui.library.importSheet
import com.mouara.music.ui.library.playlistMoreSheet
import com.mouara.music.ui.library.songNoteSheet
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.ArtistRef
import androidx.compose.ui.test.performScrollToIndex
import org.junit.After
import org.junit.Test

/** The pages of 4.2, drawn as they would be on the phone → shots/look. */
abstract class Look42 : LookTest() {
    @After fun clean() { while (Overlay.dismissTop()) Unit; (Opt.shared + Opt.privateToPhone).forEach { it.reset() } }
    protected fun page(r: Route, name: String, more: () -> Unit = {}) { ui { while (Nav.depth > 1) Nav.pop(); Nav.push(r) }; more(); snap("42-$name") }
    protected fun scroll(to: Int) { rule.onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction())[0].performScrollToIndex(to); go(2) }
    protected fun sheet(name: String, f: () -> Unit) { ui(f); snap("42-$name"); ui { while (Overlay.dismissTop()) Unit }; go(3) }
}

class LookLibrary42Test : Look42() {
    @Test fun library() {
        Prefs.theme.value = "dark"; play()
        val al = (0..5).map { Album("al$it", songs[it].title, listOf(songs[it].artists[0]), "${2018 + it}", songs[it + 2].thumbnail) }
        Library.adopt { d -> d.copy(
            playlists = listOf(LocalPlaylist("p1", "Malam Minggu", songs.take(9), about = "Untuk memandu pulang lewat malam. Perlahan dahulu, laju kemudian."), LocalPlaylist("p2", "Gim", songs.drop(5)), LocalPlaylist("p3", "Kerja", songs.take(4)), LocalPlaylist("p4", "Lama", songs.take(3)), LocalPlaylist("p5", "Empat bintang", songs.take(5), rule = SmartRule(listOf(Want("stars", "4"), Want("tag", "Hujan"))))),
            folders = mapOf("playlist:p2" to "Pagi", "playlist:p3" to "Pagi"), archived = listOf("playlist:p4"), albums = al, artists = listOf(Artist("A", "Nadia Rahman")),
            notes = mapOf("d0" to SongNote(songs[0], 5, listOf("Hujan", "Memandu"), "Lagu masa balik kampung 2019.", 3), "d1" to SongNote(songs[1], 4, listOf("Hujan"), "", 2), "d2" to SongNote(songs[2], 0, listOf("Gim"), "", 1))) }
        Library.removeFromPlaylist("p1", "d2")
        Releases.state.value = Releases.Shelf(list = listOf(Release(al[0], "A", "Nadia", 2, true), Release(al[1], "A", "Nadia", 1), Release(al[2], "A", "Nadia", 1)))
        rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Library) }; snap("42-library"); page(Route.LibraryList("playlists"), "playlists"); page(Route.Folder("Pagi"), "folder"); page(Route.LocalPlaylistPage("p1"), "playlist"); page(Route.LocalPlaylistPage("p5"), "smart"); page(Route.SmartList("p5"), "smart-edit")
        page(Route.Tags, "tags"); page(Route.Tag("Hujan"), "tag"); page(Route.Compare("p1", "p2"), "compare"); page(Route.Releases, "releases"); page(Route.SettingsPage("data"), "data")
        Opt.albumGroups.value = true; page(Route.LibraryList("albums"), "albums-by-artist")
        sheet("note") { songNoteSheet(songs[0]) }; sheet("more") { playlistMoreSheet("p1") }; sheet("code") { codeSheet("Malam Minggu", Codes.list("Malam Minggu", (0..119).map { songs[0].copy(id = "abcdefg%04d".format(it)) })) }; sheet("import") { importSheet() }
        sheet("song-menu") { com.mouara.music.ui.components.Actions.songMenu(songs[0], playlistId = "p1") }; sheet("write") { Overlay.write("Nota", "Apa yang kau nak ingat?", "") {} }
    }
}

class LookLyrics42Test : Look42() {
    @Test fun lyrics() {
        Prefs.theme.value = "dark"; play()
        val words = listOf("Langit malam di lebuh raya", "Lampu berlari di cermin sisi", "Kau masih ada di hujung jalan", "Menunggu lagu yang belum siap", "Biar jauh, biar perlahan", "Aku tahu jalan pulang")
        val l = com.mouara.music.lyrics.Lyrics(words.mapIndexed { i, t -> com.mouara.music.lyrics.LyricLine(70_000L + i * 6_000, 75_500L + i * 6_000, t, t.split(' ').mapIndexed { k, w -> com.mouara.music.lyrics.LyricWord(70_000L + i * 6_000 + k * 900, 70_800L + i * 6_000 + k * 900, w) }) }, true, "LRCLIB")
        com.mouara.music.playback.NowPlaying.lyrics.value = l; com.mouara.music.playback.NowPlaying.line.value = 2
        Library.adopt { it.copy(lines = listOf(com.mouara.music.data.KeptLine(songs[0], words[2], 82_000), com.mouara.music.data.KeptLine(songs[3], "Rindu ini tak pandai berhenti", 40_000))) }
        rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Library) }; page(Route.LyricsEdit(songs[0]), "lyrics-edit"); page(Route.LyricsSync(songs[0]), "lyrics-sync"); page(Route.KeptLines, "lines"); page(Route.FindByLyrics, "find-lyrics"); page(Route.SettingsPage("lyrics"), "lyrics-settings")
        ui { Nav.playerOpen = true; Nav.lyricsOpen = true }; snap("42-lyrics"); sheet("lyrics-tools") { com.mouara.music.ui.player.lyricsToolsSheet(songs[0]) }; sheet("line") { com.mouara.music.ui.player.lyricLineSheet(songs[0], l, 2) }
        listOf("cover", "colour", "paper", "night").forEach { k -> Opt.cardStyle.value = k; sheet("card-$k") { com.mouara.music.ui.player.lyricCardSheet(songs[0], words, 2) } }
        ui { com.mouara.music.ui.player.Karaoke.start() }; snap("42-karaoke"); ui { com.mouara.music.ui.player.Karaoke.close(); Nav.lyricsOpen = false; Nav.playerOpen = false }; com.mouara.music.playback.NowPlaying.lyrics.value = null
    }
}

class LookSound42Test : Look42() {
    @Test fun sound() {
        Prefs.theme.value = "dark"; play()
        com.mouara.music.playback.AudioFx.setPoints(com.mouara.music.playback.EqPoint.start.mapIndexed { i, p -> p.copy(db = listOf(5f, -3f, 0f, 4f, -2f)[i]) }); Opt.ambience.value = "rain=40,waves=20"; Opt.volumeCap.value = 70
        rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Library) }; page(Route.Equalizer, "studio"); page(Route.Equalizer, "studio2") { scroll(4) }; page(Route.Equalizer, "studio3") { scroll(7) }
        page(Route.EqPoints, "points"); page(Route.Ambience, "ambience"); page(Route.Hearing, "hearing"); com.mouara.music.playback.AudioFx.resetAll()
    }
}

class LookDiscover42Test : Look42() {
    @Test fun discover() {
        Prefs.theme.value = "dark"; play()
        val kr = listOf(com.mouara.music.yt.Shelf("Carta video", (0..3).map { com.mouara.music.yt.Playlist("pl$it", "Top 100 Malaysia", "Carta", songs[it].thumbnail) }), com.mouara.music.yt.Shelf("Artis teratas", (0..4).map { songs[it] }, style = com.mouara.music.yt.ShelfStyle.List))
        com.mouara.music.ui.screens.PageCache.put("charts:MY", com.mouara.music.yt.Page(kr)); com.mouara.music.ui.screens.PageCache.put("versions:d0", mapOf(com.mouara.music.data.RadioMaker.Kind.Live to songs.subList(3, 5), com.mouara.music.data.RadioMaker.Kind.Cover to songs.subList(6, 8)))
        com.mouara.music.ui.screens.PageCache.put("credits:d0", listOf("Dinyanyikan oleh" to listOf("Mouara Band"), "Ditulis oleh" to listOf("A. Rahman", "N. Hashim"))); com.mouara.music.ui.screens.PageCache.put("unheard", listOf("Nadia Rahman" to songs.subList(9, 12), "Kota Senja" to songs.subList(12, 14)))
        Library.adopt { it.copy(notes = mapOf("d0" to SongNote(songs[0], 4, listOf("Hujan", "Memandu"), "Lagu masa balik kampung.", 3)), playlists = listOf(LocalPlaylist("p1", "Malam Minggu", songs.take(6)), LocalPlaylist("p2", "Gim", songs.drop(6))), pins = listOf("playlist:p1", "playlist:p2")) }
        rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Radio) }; snap("42-radio"); page(Route.RadioMaker(songs.take(2)), "radio-maker"); page(Route.Charts, "charts"); page(Route.Unheard, "unheard"); page(Route.SongPage(songs[0]), "song-page"); page(Route.SongPage(songs[0]), "song-page2") { scroll(6) }; page(Route.HomeOrder, "home-order"); page(Route.SettingsPage("widgets"), "widgets-page"); page(Route.SettingsPage("widgets"), "widgets-page2") { scroll(1) }
        ui { while (Nav.depth > 1) Nav.pop(); Opt.homePins.value = true; Opt.homeOrder.value = "greet,pins,keep,quick"; Nav.select(Tab.Home) }; snap("42-home")
        val r = com.mouara.music.yt.SearchResult(items = songs.take(6), shelves = listOf(com.mouara.music.yt.Shelf("Lagu", songs.take(6)))); ui { com.mouara.music.ui.screens.SearchState.query = "hujan"; com.mouara.music.ui.screens.SearchState.submitted = "hujan"; com.mouara.music.ui.screens.SearchState.result = r; com.mouara.music.ui.screens.SearchState.length = 2; Nav.select(Tab.Search) }; snap("42-search")
        ui { com.mouara.music.ui.screens.SearchState.query = ""; com.mouara.music.ui.screens.SearchState.submitted = ""; com.mouara.music.ui.screens.SearchState.result = null; com.mouara.music.ui.screens.SearchState.length = 0 }
        sheet("tasker") { Opt.tasker.value = true }
    }
}

class LookComfort42Test : Look42() {
    @Test fun comfort() {
        Prefs.theme.value = "dark"; play(); val now = System.currentTimeMillis()
        Library.adopt { it.copy(playlists = listOf(LocalPlaylist("p1", "Lagu Kanak", songs.take(6)), LocalPlaylist("p2", "Doa & Zikir", songs.drop(6)), LocalPlaylist("p3", "Tidur", songs.drop(3))), first = songs.mapIndexed { i, s -> s.id to now - i * 24L * 24 * 3600_000 }.toMap()) }
        com.mouara.music.core.Profiles.save(com.mouara.music.core.Profile("Kereta", "car", com.mouara.music.core.Profiles.take(), devices = listOf("8:Honda"))); com.mouara.music.core.Profiles.save(com.mouara.music.core.Profile("Malam", "night", com.mouara.music.core.Profiles.take(), 22, 6))
        com.mouara.music.core.Changes.names["theme"] = "Tema"; com.mouara.music.core.Changes.names["fade_secs"] = "Peralihan licin"; com.mouara.music.core.Changes.list.value = listOf(com.mouara.music.core.Changes.Change("theme", "light", "dark", now), com.mouara.music.core.Changes.Change("fade_secs", "0", "5", now))
        rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Library) }; page(Route.Stats, "stats2") { scroll(4) }; page(Route.StatsCompare, "stats-compare"); page(Route.ArtistGraph("Nadia Rahman"), "artist-graph"); page(Route.StatsPlaylists, "stats-lists")
        page(Route.Profiles, "profiles"); page(Route.Changed, "changed"); page(Route.Voice, "voice"); page(Route.Guide, "guide"); page(Route.SettingsPage("drive"), "drive-settings"); page(Route.SettingsPage("general"), "general"); sheet("news") { com.mouara.music.ui.settings.newsSheet() }
        com.mouara.music.drive.DrivePrefs.favourite("Kampung", "Kuala Pilah"); com.mouara.music.drive.DrivePrefs.bigger.value = true; ui { com.mouara.music.drive.Drive.start() }; snap("42-drive-big"); ui { com.mouara.music.drive.Drive.stop() }; com.mouara.music.drive.DrivePrefs.bigger.reset(); com.mouara.music.drive.DrivePrefs.places.reset()
        Prefs.deskFace.value = 4; ui { com.mouara.music.ui.desk.Desk.open = true }; snap("42-flip"); ui { com.mouara.music.ui.desk.Desk.open = false }; Prefs.deskFace.value = 5; go(8); ui { com.mouara.music.ui.desk.Desk.open = true; com.mouara.music.ui.desk.Focus.toggle() }; snap("42-focus"); ui { com.mouara.music.ui.desk.Desk.open = false; com.mouara.music.ui.desk.Focus.reset() }; Prefs.deskFace.reset()
        Opt.kidsLists.value = "p1,p2,p3"; ui { com.mouara.music.ui.library.Kids.start() }; snap("42-kids"); ui { Opt.kidsOn.value = false }; com.mouara.music.core.Profiles.prefs.forEach { it.reset() }; com.mouara.music.core.Changes.list.value = emptyList()
    }
}
