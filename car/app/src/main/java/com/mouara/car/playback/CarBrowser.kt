package com.mouara.car.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.mouara.car.core.tr
import com.mouara.car.data.Library
import com.mouara.car.yt.SearchFilter
import com.mouara.car.yt.Song
import com.mouara.car.yt.YouTube
import com.mouara.car.yt.hdArt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * The media tree Android Auto (and any other media browser, e.g. a head unit's own media app) sees:
 * Liked songs, Recently played, Playlists, Downloads and Device music, plus voice / keyboard search.
 * Picking a song plays the whole list it came from, starting at that song.
 */
internal class CarBrowser(private val scope: CoroutineScope) {

    private val songs = ConcurrentHashMap<String, Song>()
    /** Song id -> the list (folder) it was last shown in, so a tap can queue the whole folder. */
    private val parentOf = ConcurrentHashMap<String, List<Song>>()
    private val searches = ConcurrentHashMap<String, List<Song>>()

    private fun folder(id: String, title: String, subtitle: String? = null, art: String? = null): MediaItem =
        MediaItem.Builder().setMediaId(id).setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(art?.let { hdArt(it, 320)?.let(Uri::parse) })
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build(),
        ).build()

    private fun list(items: List<MediaItem>, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))

    private fun songsOf(list: List<Song>): List<MediaItem> {
        list.forEach { songs[it.id] = it; parentOf[it.id] = list }
        return list.map { it.toMediaItem() }
    }

    fun root(params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, "Mouara"), params))

    fun children(parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val d = Library.data.value
        val all: List<MediaItem> = when {
            parentId == ROOT -> buildList {
                add(folder(LIKED, tr("Lagu disukai", "Liked songs"), "${d.liked.size}", d.liked.firstOrNull()?.thumbnail))
                add(folder(RECENT, tr("Dimainkan baru-baru ini", "Recently played"), null, d.history.firstOrNull()?.song?.thumbnail))
                if (d.playlists.isNotEmpty()) add(folder(PLAYLISTS, "Playlist", "${d.playlists.size}"))
                if (d.downloads.isNotEmpty()) add(folder(DOWNLOADS, tr("Muat turun", "Downloads"), "${d.downloads.size}"))
                if (d.local.isNotEmpty()) add(folder(LOCAL, tr("Muzik peranti", "Device music"), "${d.local.size}"))
            }
            parentId == LIKED -> songsOf(d.liked)
            parentId == RECENT -> songsOf(Library.recentSongs(60))
            parentId == DOWNLOADS -> songsOf(d.downloads)
            parentId == LOCAL -> songsOf(d.local)
            parentId == PLAYLISTS -> d.playlists.map { folder(PLAYLIST + it.id, it.name, "${it.songs.size}", it.cover) }
            parentId.startsWith(PLAYLIST) -> songsOf(Library.playlist(parentId.removePrefix(PLAYLIST))?.songs.orEmpty())
            else -> emptyList()
        }
        val from = (page * pageSize).coerceAtLeast(0)
        val slice = if (pageSize <= 0 || pageSize == Int.MAX_VALUE) all else all.drop(from).take(pageSize)
        return list(slice, params)
    }

    fun item(mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
        val s = songs[mediaId] ?: Library.data.value.liked.firstOrNull { it.id == mediaId }
        return Futures.immediateFuture(
            if (s != null) LibraryResult.ofItem(s.toMediaItem(), null) else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE),
        )
    }

    fun search(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?): ListenableFuture<LibraryResult<Void>> {
        scope.launch {
            val found = runCatching { YouTube.search(query, SearchFilter.Songs).items.filterIsInstance<Song>() }.getOrDefault(emptyList())
            searches[query] = found
            found.forEach { songs[it.id] = it; parentOf[it.id] = found }
            session.notifySearchResultChanged(browser, query, found.size, params)
        }
        return Futures.immediateFuture(LibraryResult.ofVoid())
    }

    fun searchResult(query: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val found = searches[query].orEmpty()
        val slice = if (pageSize <= 0 || pageSize == Int.MAX_VALUE) found else found.drop(page * pageSize).take(pageSize)
        return list(slice.map { it.toMediaItem() }, params)
    }

    /** Items from a browser arrive with only an id; turn them back into playable items. */
    fun resolve(items: List<MediaItem>): List<MediaItem> = items.map { mi ->
        if (mi.localConfiguration != null) mi
        else (songs[mi.mediaId] ?: mi.toSong())?.toMediaItem() ?: mi
    }

    /**
     * A single song picked in a folder plays that whole folder from the song. A voice request
     * ("play X on Mouara") arrives as a search query in requestMetadata and plays the first hit + radio.
     */
    fun setItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val one = items.singleOrNull()
        val query = one?.requestMetadata?.searchQuery
        if (one != null && one.mediaId.isBlank() && !query.isNullOrBlank()) {
            val f = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch {
                val found = runCatching { YouTube.search(query, SearchFilter.Songs).items.filterIsInstance<Song>() }.getOrDefault(emptyList())
                f.set(MediaSession.MediaItemsWithStartPosition(found.take(25).map { it.toMediaItem() }, 0, 0L))
            }
            return f
        }
        val folder = one?.let { parentOf[it.mediaId] }
        if (one != null && folder != null && one.localConfiguration == null) {
            val i = folder.indexOfFirst { it.id == one.mediaId }.coerceAtLeast(0)
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(folder.map { it.toMediaItem() }, i, 0L))
        }
        return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(resolve(items), startIndex, startPositionMs))
    }

    companion object {
        const val ROOT = "mouara:root"
        const val LIKED = "mouara:liked"
        const val RECENT = "mouara:recent"
        const val PLAYLISTS = "mouara:playlists"
        const val PLAYLIST = "mouara:pl:"
        const val DOWNLOADS = "mouara:downloads"
        const val LOCAL = "mouara:local"
    }
}
