package com.mouara.music.data

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.mouara.music.core.tr
import com.mouara.music.yt.AlbumRef
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Songs already on the phone: a MediaStore scan, or files the user picks one by one. */
object LocalMusic {
    suspend fun scan(ctx: Context): List<Song> = withContext(Dispatchers.IO) {
        val out = mutableListOf<Song>()
        val cols = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID,
        )
        runCatching {
            ctx.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 30000", null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val artist = c.getString(2)?.takeUnless { it == "<unknown>" } ?: tr("Artis tidak diketahui", "Unknown artist")
                    out += Song(
                        id = "local:$id",
                        title = c.getString(1) ?: tr("Tanpa tajuk", "Untitled"),
                        artists = listOf(ArtistRef(artist)),
                        album = c.getString(3)?.let { AlbumRef(it) },
                        durationSec = (c.getLong(4) / 1000).toInt(),
                        thumbnail = "content://media/external/audio/albumart/${c.getLong(5)}",
                        localUri = uri.toString(),
                    )
                }
            }
        }
        out
    }

    /** Files picked through the system picker; read access is kept across restarts. */
    suspend fun fromUris(ctx: Context, uris: List<Uri>): List<Song> = withContext(Dispatchers.IO) {
        uris.mapNotNull { uri ->
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            runCatching {
                val mmr = MediaMetadataRetriever()
                mmr.setDataSource(ctx, uri)
                val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }?.substringBeforeLast('.') ?: tr("Lagu", "Song")
                val s = Song(
                    id = "local:doc:${uri.toString().hashCode()}",
                    title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: name,
                    artists = listOf(ArtistRef(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: tr("Fail saya", "My files"))),
                    album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.let { AlbumRef(it) },
                    durationSec = ((mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000).toInt(),
                    localUri = uri.toString(),
                )
                mmr.release()
                s
            }.getOrNull()
        }
    }
}
