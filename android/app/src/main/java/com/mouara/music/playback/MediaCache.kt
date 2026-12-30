package com.mouara.music.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.FilteringMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.mouara.music.core.Prefs
import com.mouara.music.yt.Song
import java.io.File

/**
 * Two caches: an LRU playback cache (songs played recently) and a permanent downloads cache.
 * Reads go downloads → playback cache → network, so downloaded songs play fully offline.
 */
object MediaCache {
    private var playback: SimpleCache? = null
    private var downloads: SimpleCache? = null
    private lateinit var app: Context

    fun init(ctx: Context) {
        if (playback != null) return
        app = ctx.applicationContext
        val db = StandaloneDatabaseProvider(app)
        val mb = Prefs.cacheMb.value.coerceIn(128, 8192).toLong()
        playback = SimpleCache(File(app.cacheDir, "media"), LeastRecentlyUsedCacheEvictor(mb * 1024 * 1024), db)
        downloads = SimpleCache(File(app.filesDir, "downloads"), NoOpCacheEvictor(), db)
    }

    val keyFactory = CacheKeyFactory { spec: DataSpec ->
        val u = spec.uri
        if (u.scheme != SCHEME) spec.key ?: u.toString()
        else {
            val id = u.lastPathSegment.orEmpty()
            if (u.host == HOST_VIDEO) "v:$id" else Quality.cacheKey(id)
        }
    }

    private fun upstream(): CacheDataSource.Factory {
        val net = RoutingDataSource.Factory(app, YtDataSource.Factory(playback))
        return CacheDataSource.Factory()
            .setCache(playback!!)
            .setCacheKeyFactory(keyFactory)
            .setUpstreamDataSourceFactory(net)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /** Data source used by the player. */
    fun playerFactory(): CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(downloads!!)
        .setCacheKeyFactory(keyFactory)
        .setUpstreamDataSourceFactory(upstream())
        .setCacheWriteDataSinkFactory(null)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** Fetches a whole song into the playback cache. Blocking: call from a worker thread. Stops when [wanted] says no. */
    fun fill(id: String, wanted: () -> Boolean): Boolean = runCatching {
        val spec = DataSpec.Builder().setUri("$SCHEME://$HOST_AUDIO/$id").build()
        CacheWriter(upstream().createDataSource(), spec, null) { _, _, _ -> if (!wanted()) throw java.io.InterruptedIOException() }.cache()
    }.isSuccess

    /** Writes a whole song into the permanent downloads cache. Blocking: call from a worker thread. */
    fun download(song: Song, onProgress: (Float) -> Unit = {}): Boolean {
        val from = CacheDataSource.Factory()
            .setCache(downloads!!)
            .setCacheKeyFactory { "a:${song.id}" }
            .setUpstreamDataSourceFactory(RoutingDataSource.Factory(app, YtDataSource.Factory(downloads) { Quality.forDownload() }))
        val spec = DataSpec.Builder().setUri("$SCHEME://$HOST_AUDIO/${song.id}").build()
        // A stream that YouTube cuts off is replaced by another one; that file starts from the beginning.
        repeat(4) {
            val r = runCatching { CacheWriter(from.createDataSource(), spec, null) { len, done, _ -> if (len > 0) onProgress(done.toFloat() / len) }.cache() }
            if (r.isSuccess) return true
            if (r.exceptionOrNull() is RefusedException) removeDownload(song.id)
        }
        return false
    }

    fun removeDownload(id: String) { runCatching { downloads?.removeResource("a:$id") } }

    /** The whole song is in the permanent downloads cache. */
    fun isDownloaded(id: String): Boolean {
        val c = downloads ?: return false
        val len = androidx.media3.datasource.cache.ContentMetadata.getContentLength(c.getContentMetadata("a:$id"))
        return len > 0 && c.isCached("a:$id", 0, len)
    }

    /** Forgets what was fetched of one song, downloads excepted. */
    fun dropPlayback(id: String) { val c = playback ?: return; runCatching { c.keys.filter { it.startsWith("s:$id:") }.forEach { c.removeResource(it) } } }

    fun playbackBytes(): Long = playback?.cacheSpace ?: 0L
    fun downloadBytes(): Long = downloads?.cacheSpace ?: 0L

    fun clearPlayback() {
        val c = playback ?: return
        c.keys.toList().forEach { runCatching { c.removeResource(it) } }
    }
}

/** Songs are one progressive audio stream. An item with a video merges the picture with the video's best audio. */
class MouaraMediaSourceFactory : MediaSource.Factory {
    private val progressive = ProgressiveMediaSource.Factory(MediaCache.playerFactory())

    override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory {
        progressive.setDrmSessionManagerProvider(drmSessionManagerProvider); return this
    }

    override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory {
        progressive.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy); return this
    }

    override fun getSupportedTypes(): IntArray = intArrayOf(androidx.media3.common.C.CONTENT_TYPE_OTHER)

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val sound = progressive.createMediaSource(mediaItem)
        val clip = mediaItem.clipId ?: return sound
        val picture = progressive.createMediaSource(MediaItem.fromUri("$SCHEME://$HOST_VIDEO/$clip"))
        // The sound comes first: the player takes the item (title, artwork) from it.
        return MergingMediaSource(false, true, sound, FilteringMediaSource(picture, androidx.media3.common.C.TRACK_TYPE_VIDEO))
    }
}
