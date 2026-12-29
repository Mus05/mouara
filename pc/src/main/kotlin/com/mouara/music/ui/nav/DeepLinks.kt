package com.mouara.music.ui.nav

import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Overlay
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.net.URI
import java.net.URLDecoder

/** Opens pasted links: YouTube / YouTube Music songs, playlists, albums, artists. */
object DeepLinks {
    sealed interface Goal {
        data class Play(val videoId: String, val list: String?) : Goal
        data class Page(val route: Route) : Goal
        data object Unknown : Goal
    }

    /** What a link leads to, without opening anything. */
    fun read(text: String): Goal {
        val url = Regex("https?://\\S+").find(text)?.value ?: return Goal.Unknown
        val uri = runCatching { URI(url) }.getOrNull() ?: return Goal.Unknown
        val host = uri.host.orEmpty().lowercase().removePrefix("www.").removePrefix("m."); val path = uri.path.orEmpty()
        val asked = uri.rawQuery.orEmpty().split('&').filter { '=' in it }.associate { it.substringBefore('=') to runCatching { URLDecoder.decode(it.substringAfter('='), "UTF-8") }.getOrDefault("") }
        val v = asked["v"].orEmpty(); val list = asked["list"]?.takeIf { it.isNotBlank() }
        fun after(p: String) = path.removePrefix(p).substringBefore('/')
        return when {
            host == "youtu.be" -> after("/").let { if (it.isBlank()) Goal.Unknown else Goal.Play(it, list) }
            host != "youtube.com" && host != "music.youtube.com" -> Goal.Unknown
            path.startsWith("/watch") && v.isNotBlank() -> Goal.Play(v, list)
            path.startsWith("/shorts/") && after("/shorts/").isNotBlank() -> Goal.Play(after("/shorts/"), null)
            path.startsWith("/playlist") && list != null -> Goal.Page(Route.PlaylistPage(list))
            path.startsWith("/channel/") && after("/channel/").isNotBlank() -> Goal.Page(Route.ArtistPage(after("/channel/")))
            path.startsWith("/browse/") -> after("/browse/").let { id ->
                when {
                    id.isBlank() -> Goal.Unknown
                    id.startsWith("MPRE") -> Goal.Page(Route.AlbumPage(id))
                    id.startsWith("VL") -> Goal.Page(Route.PlaylistPage(id.removePrefix("VL")))
                    id.startsWith("UC") -> Goal.Page(Route.ArtistPage(id))
                    else -> Goal.Page(Route.Browse("YouTube Music", id))
                }
            }
            else -> Goal.Unknown
        }
    }

    fun open(text: String, scope: CoroutineScope) {
        when (val g = read(text)) {
            is Goal.Page -> Nav.push(g.route)
            Goal.Unknown -> Overlay.toast(tr("Pautan ini tidak disokong", "This link isn't supported"), R.drawable.ic_link)
            is Goal.Play -> scope.launch {
                val r = runCatching { YouTube.next(g.videoId, playlistId = g.list) }.getOrNull()
                val songs = r?.songs.orEmpty()
                if (r == null || songs.isEmpty()) { Overlay.toast(tr("Pautan tidak dapat dibuka", "Couldn't open that link"), R.drawable.ic_link); return@launch }
                PlayerConn.play(songs, songs.indexOfFirst { it.id == g.videoId }.coerceAtLeast(0), from = r.title ?: "YouTube Music", radio = g.list == null)
                Nav.playerOpen = true
            }
        }
    }
}
