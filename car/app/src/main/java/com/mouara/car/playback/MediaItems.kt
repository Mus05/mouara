package com.mouara.car.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mouara.car.core.Net
import com.mouara.car.yt.Song
import com.mouara.car.yt.hdArt

const val SCHEME = "mouara"
const val HOST_AUDIO = "yt"
const val HOST_VIDEO = "ytv"

/** Builds the player item. YouTube songs use mouara://yt/<id>, resolved lazily by [YtDataSource]. */
fun Song.toMediaItem(video: Boolean = false): MediaItem {
    val uri = localUri ?: "$SCHEME://$HOST_AUDIO/$id" + if (video) "?video=1" else ""
    val extras = Bundle().apply {
        putString("song", Net.json.encodeToString(Song.serializer(), this@toMediaItem))
        putBoolean("video", video)
    }
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artistText)
                .setAlbumTitle(album?.title)
                .setArtworkUri(hdArt(thumbnail, 720)?.let(Uri::parse))
                .setDurationMs(durationSec?.let { it * 1000L })
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setExtras(extras)
                .build(),
        ).build()
}

fun MediaItem.toSong(): Song? = mediaMetadata.extras?.getString("song")?.let {
    runCatching { Net.json.decodeFromString(Song.serializer(), it) }.getOrNull()
} ?: if (mediaId.isNotBlank()) Song(
    id = mediaId,
    title = mediaMetadata.title?.toString() ?: "",
    artists = listOfNotNull(mediaMetadata.artist?.toString()?.let { com.mouara.car.yt.ArtistRef(it) }),
    thumbnail = mediaMetadata.artworkUri?.toString(),
) else null

val MediaItem.isVideoItem: Boolean get() = mediaMetadata.extras?.getBoolean("video") == true

val MediaItem.isYouTube: Boolean get() = localConfiguration?.uri?.scheme == SCHEME
