package com.mouara.music.ui.nav

import android.net.Uri
import com.mouara.music.core.tr
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.screens.SearchState
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Opens links shared to Mouara or tapped elsewhere: YouTube / YouTube Music songs, playlists, albums, artists. */
object DeepLinks {
    private val urlRegex = Regex("https?://\\S+")

    /** [shared]: sent here by another app, which may mean "for later" ([com.mouara.music.core.Opt.shareTo]). */
    fun open(text: String, scope: CoroutineScope, shared: Boolean = false) {
        when (val c = com.mouara.music.share.Codes.read(text)) {
            is com.mouara.music.share.Codes.ListPart -> { val g = com.mouara.music.share.Gathering(); g.add(c); if (g.full) { com.mouara.music.ui.library.Import.start(g.name, g.ids.map { com.mouara.music.share.ListImport.Row(id = it) }); Nav.push(Route.ImportList) } else com.mouara.music.ui.library.scanCode(g); return }
            is com.mouara.music.share.Codes.Sound -> { com.mouara.music.ui.library.CodeHooks.sound(c.json); return }
            is com.mouara.music.share.Codes.Look -> { com.mouara.music.ui.library.CodeHooks.look(c.json); return }
            null -> Unit
        }
        val url = urlRegex.find(text)?.value
        if (url == null) {
            // Plain shared text ("Song – Artist"): search for it.
            val q = text.trim().take(150)
            if (q.isNotBlank()) { SearchState.submit(q); Nav.select(Tab.Search) }
            return
        }
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        val host = uri.host.orEmpty().removePrefix("www.").removePrefix("m.")
        val path = uri.path.orEmpty()
        val v = uri.getQueryParameter("v")
        val list = uri.getQueryParameter("list")
        when {
            host == "youtu.be" -> play(path.trim('/').substringBefore('/'), list, scope, shared)
            host == "youtube.com" || host == "music.youtube.com" -> when {
                path.startsWith("/watch") && !v.isNullOrBlank() -> play(v, list, scope, shared)
                path.startsWith("/shorts/") -> play(path.removePrefix("/shorts/").substringBefore('/'), null, scope)
                path.startsWith("/playlist") && !list.isNullOrBlank() -> Nav.push(Route.PlaylistPage(list))
                path.startsWith("/browse/") -> {
                    val id = path.removePrefix("/browse/").substringBefore('/')
                    when {
                        id.startsWith("MPRE") -> Nav.push(Route.AlbumPage(id))
                        id.startsWith("VL") -> Nav.push(Route.PlaylistPage(id.removePrefix("VL")))
                        id.startsWith("UC") -> Nav.push(Route.ArtistPage(id))
                        id.isNotBlank() -> Nav.push(Route.Browse("YouTube Music", id))
                    }
                }
                path.startsWith("/channel/") -> Nav.push(Route.ArtistPage(path.removePrefix("/channel/").substringBefore('/')))
                else -> Overlay.toast(tr("Pautan ini tidak disokong", "This link isn't supported"))
            }
            else -> Overlay.toast(tr("Pautan ini tidak disokong", "This link isn't supported"))
        }
    }

    internal fun play(videoId: String, list: String?, scope: CoroutineScope, shared: Boolean = false) {
        if (videoId.isBlank()) return
        val how = if (shared) com.mouara.music.core.Opt.shareTo.value else "play"
        if (how != "play") { scope.launch { aside(videoId, how) }; return }
        scope.launch {
            val r = runCatching { YouTube.next(videoId, playlistId = list) }.getOrNull()
            val songs = r?.songs.orEmpty()
            if (r == null || songs.isEmpty()) {
                Overlay.toast(tr("Pautan tidak dapat dibuka", "Couldn't open that link"))
                return@launch
            }
            val start = songs.indexOfFirst { it.id == videoId }.coerceAtLeast(0)
            PlayerConn.play(songs, start, from = r.title ?: "YouTube Music", radio = list == null)
            Nav.playerOpen = true
        }
    }

    /** Into the queue without disturbing what plays. */
    private suspend fun aside(id: String, how: String) {
        val s = runCatching { YouTube.songs(listOf(id)).firstOrNull() }.getOrNull() ?: runCatching { YouTube.next(id).songs.firstOrNull { it.id == id } }.getOrNull()
        if (s == null) { Overlay.toast(tr("Pautan tidak dapat dibuka", "Couldn't open that link")); return }
        fun next() { PlayerConn.playNext(s); Overlay.toast(tr("Dimain seterusnya: ${s.title}", "Playing next: ${s.title}"), com.mouara.music.R.drawable.ic_list_ordered) }
        fun last() { PlayerConn.enqueue(s); Overlay.toast(tr("Ditambah ke barisan: ${s.title}", "Added to the queue: ${s.title}"), com.mouara.music.R.drawable.ic_list_music) }
        when (how) {
            "next" -> next(); "queue" -> last()
            else -> Overlay.sheet { dismiss ->
                com.mouara.music.ui.components.MenuHeader(s.title, s.artistText, s.thumbnail)
                com.mouara.music.ui.components.MenuItem(tr("Main sekarang", "Play now"), com.mouara.music.R.drawable.io_play) { dismiss(); PlayerConn.playRadio(s); Nav.playerOpen = true }
                com.mouara.music.ui.components.MenuItem(tr("Main seterusnya", "Play next"), com.mouara.music.R.drawable.ic_list_ordered) { dismiss(); next() }
                com.mouara.music.ui.components.MenuItem(tr("Tambah ke barisan", "Add to queue"), com.mouara.music.R.drawable.ic_list_music) { dismiss(); last() }
                com.mouara.music.ui.components.MenuItem(tr("Dengar kemudian", "Listen later"), com.mouara.music.R.drawable.ic_list_clock) { dismiss(); com.mouara.music.data.Library.later(listOf(s)); Overlay.toast(tr("Ditambah ke Dengar kemudian", "Added to Listen later"), com.mouara.music.R.drawable.ic_list_clock) }
            }
        }
    }
}
