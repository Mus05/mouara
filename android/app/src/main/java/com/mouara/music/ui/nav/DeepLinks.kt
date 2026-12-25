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

    fun open(text: String, scope: CoroutineScope) {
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
            host == "youtu.be" -> play(path.trim('/').substringBefore('/'), list, scope)
            host == "youtube.com" || host == "music.youtube.com" -> when {
                path.startsWith("/watch") && !v.isNullOrBlank() -> play(v, list, scope)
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

    private fun play(videoId: String, list: String?, scope: CoroutineScope) {
        if (videoId.isBlank()) return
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
}
