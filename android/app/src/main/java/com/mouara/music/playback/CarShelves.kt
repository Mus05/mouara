package com.mouara.music.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mouara.music.core.tr
import com.mouara.music.data.LibraryData
import com.mouara.music.data.Mixes
import com.mouara.music.yt.Song
import com.mouara.music.yt.hdArt

/** The library as Android Auto shows it: a few shelves, then playlists, then songs. A song's id says which list it was chosen from, so that the whole list plays on after it. */
object CarShelves {
    const val ROOT = "root"
    private const val MOST = 300
    private val sep = '|'

    private fun shelf(id: String, title: String, sub: String? = null, art: String? = null, songs: Boolean = true) = MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder().setTitle(title).setSubtitle(sub).setArtworkUri(hdArt(art, 400)?.takeIf { it.startsWith("http") }?.let(Uri::parse)).setIsBrowsable(true).setIsPlayable(false)
        .setMediaType(if (songs) MediaMetadata.MEDIA_TYPE_PLAYLIST else MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS).build()).build()
    fun root(): MediaItem = shelf(ROOT, "Mouara", songs = false)

    /** Null: there is nothing by that name. */
    fun children(id: String, d: LibraryData): List<MediaItem>? = when (id) {
        ROOT -> listOf(shelf("recent", tr("Baru dimainkan", "Recently played")), shelf("liked", tr("Lagu disukai", "Liked songs"), "${d.liked.size}"), shelf("lists", "Playlist", "${d.playlists.size}", songs = false), shelf("downloads", tr("Dimuat turun", "Downloads"), "${d.downloads.size}"))
        "lists" -> d.playlists.filter { "playlist:${it.id}" !in d.archived && (it.songs.isNotEmpty() || it.rule != null) }.take(MOST).map { shelf("list:${it.id}", it.name, "${it.songs.size} " + tr("lagu", "songs"), it.cover) } + (if (d.later.isEmpty()) emptyList() else listOf(shelf("later", tr("Dengar kemudian", "Listen later"), "${d.later.size}")))
        else -> songs(id, d)?.map { s -> s.toMediaItem().buildUpon().setMediaId("$id$sep${s.id}").setUri(null as Uri?).build() }
    }

    fun songs(id: String, d: LibraryData): List<Song>? = when {
        id == "recent" -> d.history.asSequence().map { it.song }.distinctBy { it.id }.take(60).toList(); id == "liked" -> d.liked.take(MOST); id == "downloads" -> d.downloads.take(MOST); id == "later" -> d.later.take(MOST)
        id.startsWith("list:") -> d.playlists.firstOrNull { it.id == id.removePrefix("list:") }?.let { p -> (if (p.rule != null) com.mouara.music.data.Rules.songs(p.rule, d) else p.songs).take(MOST) }
        else -> null
    }

    /** The list and the place in it behind a song chosen in the car. */
    fun chosen(mediaId: String, d: LibraryData): Pair<List<Song>, Int>? {
        val list = mediaId.substringBeforeLast(sep, ""); if (list.isEmpty()) return null
        val l = songs(list, d) ?: return null; val i = l.indexOfFirst { it.id == mediaId.substringAfterLast(sep) }
        return if (i < 0) null else l to i
    }
}
