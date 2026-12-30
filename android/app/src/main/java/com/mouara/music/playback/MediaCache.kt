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
import com.mouara.music.core.Opt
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
    /** Downloads on a memory card, when there is one and it is or was used. */
    private var card: SimpleCache? = null
    private lateinit var app: Context
    private lateinit var db: StandaloneDatabaseProvider

    fun init(ctx: Context) {
        if (playback != null) return
        app = ctx.applicationContext
        db = StandaloneDatabaseProvider(app)
        val mb = Prefs.cacheMb.value.coerceIn(128, 8192).toLong()
        playback = SimpleCache(File(app.cacheDir, "media"), LeastRecentlyUsedCacheEvictor(mb * 1024 * 1024), db)
        downloads = SimpleCache(File(app.filesDir, "downloads"), NoOpCacheEvictor(), db)
        // A card that is broken or was taken out must not keep the music from starting.
        cardFolder(app)?.let { d -> if (d.isDirectory || Opt.downloadCard.value) openCard(d) }
    }

    /** Where downloads lie on a card that can be taken out; null without one. The app's own folder there needs no permission. */
    fun cardFolder(ctx: Context): File? = runCatching {
        ctx.getExternalFilesDirs(null).drop(1).firstOrNull { it != null && android.os.Environment.getExternalStorageState(it) == android.os.Environment.MEDIA_MOUNTED && android.os.Environment.isExternalStorageRemovable(it) }?.let { File(it, "downloads") }
    }.getOrNull()

    private fun openCard(d: File): Boolean { if (card == null) card = runCatching { d.mkdirs(); SimpleCache(d, NoOpCacheEvictor(), db) }.getOrNull(); return card != null }
    /** From now on downloads go to the card. */
    fun useCard(): Boolean = playback != null && cardFolder(app)?.let(::openCard) == true
    private val stores: List<SimpleCache> get() = listOfNotNull(downloads, card)
    private fun target(): SimpleCache = card?.takeIf { Opt.downloadCard.value } ?: downloads!!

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
    fun playerFactory(): CacheDataSource.Factory = card.let { c -> val phone = reading(downloads!!, upstream()); if (c == null) phone else reading(c, phone) }

    private fun reading(from: SimpleCache, then: androidx.media3.datasource.DataSource.Factory?) = CacheDataSource.Factory()
        .setCache(from)
        .setCacheKeyFactory(keyFactory)
        .setUpstreamDataSourceFactory(then)
        .setCacheWriteDataSinkFactory(null)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** Fetches a whole song into the playback cache. Blocking: call from a worker thread. Stops when [wanted] says no. */
    fun fill(id: String, wanted: () -> Boolean): Boolean = runCatching {
        val spec = DataSpec.Builder().setUri("$SCHEME://$HOST_AUDIO/$id").build()
        CacheWriter(upstream().createDataSource(), spec, null) { _, _, _ -> if (!wanted()) throw java.io.InterruptedIOException() }.cache()
    }.isSuccess

    /** Writes a whole song into the permanent downloads cache. Blocking: call from a worker thread. */
    fun download(song: Song, onProgress: (Float) -> Unit = {}): Boolean {
        val to = target()
        val from = CacheDataSource.Factory()
            .setCache(to)
            .setCacheKeyFactory { "a:${song.id}" }
            .setUpstreamDataSourceFactory(RoutingDataSource.Factory(app, YtDataSource.Factory(to) { Quality.forDownload() }))
        val spec = DataSpec.Builder().setUri("$SCHEME://$HOST_AUDIO/${song.id}").build()
        // A stream that YouTube cuts off is replaced by another one; that file starts from the beginning.
        repeat(4) {
            val r = runCatching { CacheWriter(from.createDataSource(), spec, null) { len, done, _ -> if (len > 0) onProgress(done.toFloat() / len) }.cache() }
            if (r.isSuccess) return true
            if (r.exceptionOrNull() is RefusedException) removeDownload(song.id)
        }
        return false
    }

    fun removeDownload(id: String) { stores.forEach { runCatching { it.removeResource("a:$id") } } }

    private fun whole(c: SimpleCache, id: String): Boolean {
        val len = androidx.media3.datasource.cache.ContentMetadata.getContentLength(c.getContentMetadata("a:$id"))
        return len > 0 && c.isCached("a:$id", 0, len)
    }
    /** The whole song is in one of the permanent downloads caches. */
    fun isDownloaded(id: String): Boolean = stores.any { whole(it, id) }

    /** Bytes of one download, and when it was made. */
    fun sizeAndTime(id: String): Pair<Long, Long> { var n = 0L; var at = 0L; stores.forEach { c -> runCatching { c.getCachedSpans("a:$id").forEach { n += it.length; at = maxOf(at, it.lastTouchTimestamp) } } }; return n to at }

    /** Takes whole songs from the phone to the card, or back. Each is only removed from its old place once it is complete in the new one. Blocking. */
    fun move(ids: List<String>, toCard: Boolean, wanted: () -> Boolean = { true }, step: (Int) -> Unit = {}): Int {
        if (toCard && !useCard()) return 0
        val from = (if (toCard) downloads else card) ?: return 0; val to = (if (toCard) card else downloads) ?: return 0; var n = 0
        ids.forEachIndexed { i, id ->
            if (!wanted()) return n
            if (whole(from, id)) {
                if (!whole(to, id)) runCatching {
                    val f = CacheDataSource.Factory().setCache(to).setCacheKeyFactory { "a:$id" }.setUpstreamDataSourceFactory(CacheDataSource.Factory().setCache(from).setCacheKeyFactory { "a:$id" }.setCacheWriteDataSinkFactory(null).setUpstreamDataSourceFactory(null))
                    CacheWriter(f.createDataSource(), DataSpec.Builder().setUri("$SCHEME://$HOST_AUDIO/$id").build(), null, null).cache()
                }
                if (whole(to, id)) { runCatching { from.removeResource("a:$id") }; n++ } else runCatching { to.removeResource("a:$id") }
            }
            step(i + 1)
        }
        return n
    }

    /** Forgets what was fetched of one song, downloads excepted. */
    fun dropPlayback(id: String) { val c = playback ?: return; runCatching { c.keys.filter { it.startsWith("s:$id:") }.forEach { c.removeResource(it) } } }

    fun playbackBytes(): Long = playback?.cacheSpace ?: 0L
    fun downloadBytes(): Long = stores.sumOf { it.cacheSpace }
    fun cardBytes(): Long = card?.cacheSpace ?: 0L

    fun clearPlayback() {
        val c = playback ?: return
        c.keys.toList().forEach { runCatching { c.removeResource(it) } }
    }
}

/** Songs are one progressive audio stream. An item with a video merges the picture with the video's best audio. */
class MouaraMediaSourceFactory : MediaSource.Factory {
    private val progressive = ProgressiveMediaSource.Factory { MediaCache.playerFactory().createDataSource() } // asked anew each time: a memory card can join while the app runs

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
