package com.mouara.music.yt

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ArtistRef(val name: String, val id: String? = null)

@Serializable
data class AlbumRef(val title: String, val id: String? = null)

@Serializable
sealed interface YtItem {
    val key: String
    val title: String
    val thumbnail: String?
}

@Serializable
@SerialName("song")
data class Song(
    val id: String,
    override val title: String,
    val artists: List<ArtistRef> = emptyList(),
    val album: AlbumRef? = null,
    val durationSec: Int? = null,
    override val thumbnail: String? = null,
    val explicit: Boolean = false,
    val isVideo: Boolean = false,
    val year: String? = null,
    val setVideoId: String? = null,
    /** content:// or file:// for songs imported from the device. */
    val localUri: String? = null,
    val playsLabel: String? = null,
) : YtItem {
    override val key: String get() = "song:$id"
    val artistText: String get() = artists.joinToString(", ") { it.name }.ifBlank { "" }
    val isLocal: Boolean get() = localUri != null
}

@Serializable
@SerialName("album")
data class Album(
    val browseId: String,
    override val title: String,
    val artists: List<ArtistRef> = emptyList(),
    val year: String? = null,
    override val thumbnail: String? = null,
    val playlistId: String? = null,
    val explicit: Boolean = false,
    val kind: String? = null,
) : YtItem {
    override val key: String get() = "album:$browseId"
    val artistText: String get() = artists.joinToString(", ") { it.name }
}

@Serializable
@SerialName("artist")
data class Artist(
    val id: String,
    override val title: String,
    override val thumbnail: String? = null,
    val subtitle: String? = null,
) : YtItem {
    override val key: String get() = "artist:$id"
}

@Serializable
@SerialName("playlist")
data class Playlist(
    val id: String,
    override val title: String,
    val author: String? = null,
    override val thumbnail: String? = null,
    val countLabel: String? = null,
    /** True for Mouara's own playlists stored on the device. */
    val local: Boolean = false,
) : YtItem {
    override val key: String get() = "playlist:$id"
}

/** Navigation tile such as a mood / genre button. */
@Serializable
@SerialName("mood")
data class Mood(
    override val title: String,
    val browseId: String,
    val params: String? = null,
    val color: Long? = null,
) : YtItem {
    override val key: String get() = "mood:$browseId:$params"
    override val thumbnail: String? get() = null
}

enum class ShelfStyle { Carousel, QuickPicks, List, Moods, Grid }

data class Shelf(
    val title: String,
    val items: List<YtItem>,
    val subtitle: String? = null,
    val style: ShelfStyle = ShelfStyle.Carousel,
    val moreBrowseId: String? = null,
    val moreParams: String? = null,
)

data class Chip(val title: String, val params: String?)

data class Page(
    val shelves: List<Shelf>,
    val chips: List<Chip> = emptyList(),
    val continuation: String? = null,
)

data class AlbumPage(
    val album: Album,
    val songs: List<Song>,
    val description: String? = null,
    val subtitle: String? = null,
    val totalDuration: String? = null,
    val more: List<Shelf> = emptyList(),
)

data class ArtistPage(
    val artist: Artist,
    val banner: String?,
    val description: String?,
    val subscribers: String?,
    val shuffleEndpoint: Pair<String?, String?>? = null,
    val radioEndpoint: Pair<String?, String?>? = null,
    val shelves: List<Shelf>,
    val channelId: String? = null,
)

data class PlaylistPage(
    val playlist: Playlist,
    val songs: List<Song>,
    val description: String? = null,
    val subtitle: String? = null,
    val continuation: String? = null,
)

data class SearchResult(
    val top: YtItem? = null,
    val shelves: List<Shelf> = emptyList(),
    val items: List<YtItem> = emptyList(),
    val continuation: String? = null,
)

data class Suggestions(val queries: List<String>, val items: List<YtItem>)

data class NextResult(
    val songs: List<Song>,
    val continuation: String?,
    val lyricsBrowseId: String?,
    val relatedBrowseId: String?,
    val playlistId: String?,
    val title: String? = null,
)

data class AccountInfo(val name: String, val handle: String?, val avatar: String?, val email: String? = null)

enum class SearchFilter(val params: String?, val label: String) {
    All(null, "All"),
    Songs("EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D", "Songs"),
    Videos("EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D", "Videos"),
    Albums("EgWKAQIYAWoKEAkQChAFEAMQBA%3D%3D", "Albums"),
    Artists("EgWKAQIgAWoKEAkQChAFEAMQBA%3D%3D", "Artists"),
    Playlists("EgeKAQQoADgBagwQDhAKEAMQBRAJEAQ%3D", "Playlists"),
    Community("EgeKAQQoAEABagoQAxAEEAoQCRAF", "Community"),
}

/** Upgrades YouTube artwork urls to a crisp square of [size] px (HD artwork, no client upscaling needed). */
private val sizeWh = Regex("=w\\d+-h\\d+.*$")
private val sizeS = Regex("=s\\d+.*$")

fun hdArt(url: String?, size: Int = 1200): String? {
    if (url == null) return null
    return when {
        url.contains("googleusercontent.com") || url.contains("ggpht.com") ->
            url.replace(sizeWh, "=w$size-h$size-l90-rj")
                .replace(sizeS, "=s$size")
                .let { if (!it.contains('=')) "$it=w$size-h$size-l90-rj" else it }
        url.contains("i.ytimg.com/vi/") -> {
            val id = url.substringAfter("/vi/").substringBefore('/')
            if (size > 480) "https://i.ytimg.com/vi/$id/maxresdefault.jpg" else "https://i.ytimg.com/vi/$id/hqdefault.jpg"
        }
        else -> url
    }
}

/** i.ytimg.com fallback used when maxresdefault does not exist. */
fun ytThumbFallback(url: String?): String? =
    if (url != null && url.contains("maxresdefault")) url.replace("maxresdefault", "hqdefault") else null

fun parseDuration(text: String?): Int? {
    if (text.isNullOrBlank()) return null
    val parts = text.trim().split(':').map { it.toIntOrNull() ?: return null }
    return when (parts.size) {
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        2 -> parts[0] * 60 + parts[1]
        1 -> parts[0]
        else -> null
    }
}

fun formatDuration(sec: Long): String {
    val s = sec.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%d:%02d".format(m, r)
}
