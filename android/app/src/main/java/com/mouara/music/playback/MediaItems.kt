package com.mouara.music.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mouara.music.core.Net
import com.mouara.music.yt.Song
import com.mouara.music.yt.hdArt

const val SCHEME = "mouara"
const val HOST_AUDIO = "yt"
const val HOST_VIDEO = "video"

/**
 * Builds the player item. YouTube songs use mouara://yt/<id>, resolved lazily by [YtDataSource]. With [clip] (the id
 * of its video) the item is still this song, but plays the video's picture and sound.
 */
fun Song.toMediaItem(clip: String? = null): MediaItem {
    val uri = localUri ?: if (clip != null) "$SCHEME://$HOST_AUDIO/$clip?clip=$clip" else "$SCHEME://$HOST_AUDIO/$id"
    val extras = Bundle().apply {
        putString("song", Net.json.encodeToString(Song.serializer(), this@toMediaItem))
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
    artists = listOfNotNull(mediaMetadata.artist?.toString()?.let { com.mouara.music.yt.ArtistRef(it) }),
    thumbnail = mediaMetadata.artworkUri?.toString(),
) else null

/** The video this item plays instead of the plain song, if any. */
val MediaItem.clipId: String? get() = localConfiguration?.uri?.takeIf { it.scheme == SCHEME }?.getQueryParameter("clip")

/** The YouTube id whose sound is played: the song's, or its video's. */
val MediaItem.soundId: String get() = clipId ?: mediaId

val MediaItem.isYouTube: Boolean get() = localConfiguration?.uri?.scheme == SCHEME
