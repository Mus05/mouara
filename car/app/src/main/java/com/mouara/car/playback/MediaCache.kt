package com.mouara.car.playback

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
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.mouara.car.core.Prefs
import com.mouara.car.yt.Song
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
            when {
                u.host == HOST_VIDEO -> "v:$id:${Prefs.videoMaxHeight.value}"
                u.getQueryParameter("video") == "1" -> "va:$id"
                else -> "a:$id"
            }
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

    /** Writes a whole song into the permanent downloads cache. Blocking: call from a worker thread. */
    fun download(song: Song, onProgress: (Float) -> Unit = {}): Boolean {
        val ds = CacheDataSource.Factory()
            .setCache(downloads!!)
            .setCacheKeyFactory(keyFactory)
            .setUpstreamDataSourceFactory(RoutingDataSource.Factory(app, YtDataSource.Factory(downloads)))
            .createDataSource()
        val spec = DataSpec.Builder().setUri("$SCHEME://$HOST_AUDIO/${song.id}").build()
        return runCatching {
            CacheWriter(ds, spec, null) { len, done, _ -> if (len > 0) onProgress(done.toFloat() / len) }.cache()
            true
        }.getOrDefault(false)
    }

    fun removeDownload(id: String) { runCatching { downloads?.removeResource("a:$id") } }

    fun isCached(id: String): Boolean {
        val c = playback ?: return false
        val key = "a:$id"
        val len = androidx.media3.datasource.cache.ContentMetadata.getContentLength(c.getContentMetadata(key))
        return len > 0 && c.isCached(key, 0, len)
    }

    fun playbackBytes(): Long = playback?.cacheSpace ?: 0L
    fun downloadBytes(): Long = downloads?.cacheSpace ?: 0L

    fun clearPlayback() {
        val c = playback ?: return
        c.keys.toList().forEach { runCatching { c.removeResource(it) } }
    }
}

/** Plays audio items as one progressive stream and video items as audio + video tracks merged. */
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
        if (mediaItem.isVideoItem && mediaItem.isYouTube) {
            val id = mediaItem.mediaId
            val audio = progressive.createMediaSource(mediaItem.buildUpon().setUri("$SCHEME://$HOST_AUDIO/$id?video=1").build())
            val video = progressive.createMediaSource(MediaItem.Builder().setMediaId("$id#video").setUri("$SCHEME://$HOST_VIDEO/$id").build())
            return MergingMediaSource(true, true, audio, video)
        }
        return progressive.createMediaSource(mediaItem)
    }
}
