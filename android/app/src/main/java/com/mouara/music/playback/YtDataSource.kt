package com.mouara.music.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.yt.ResolvedStream
import com.mouara.music.yt.StreamQuality
import com.mouara.music.yt.Streams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream

object Quality {
    lateinit var appContext: Context

    fun metered(): Boolean = runCatching {
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps != null && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }.getOrDefault(false)

    /** The setting that counts on the current network (Wi-Fi or mobile data). */
    fun pref() = if (metered()) Prefs.qualityMobile else Prefs.quality

    fun current(): StreamQuality = if (com.mouara.music.core.Fx.dataSaver.value && metered()) StreamQuality.DataSaver else of(pref().value)

    private fun of(key: String): StreamQuality = when (key) {
        "max" -> StreamQuality.Max
        "balanced" -> StreamQuality.Balanced
        "saver" -> StreamQuality.DataSaver
        "auto" -> if (!metered() || downKbps() !in 1..1499) StreamQuality.Best else StreamQuality.DataSaver // 0 = not known
        else -> StreamQuality.Best
    }

    private fun downKbps(): Int = runCatching {
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.linkDownstreamBandwidthKbps
    }.getOrNull() ?: 0

    fun forDownload(): StreamQuality = of(Prefs.qualityDownload.value)

    private class Choice(val quality: StreamQuality, val key: String)
    private val chosen = java.util.concurrent.ConcurrentHashMap<String, Choice>()

    /**
     * One song is read in many pieces. Its quality and cache file are decided at the first piece and then kept, so a
     * switch from Wi-Fi to mobile data (or a finished download) can never splice two different files together.
     */
    private fun choice(id: String): Choice = chosen.getOrPut(id) {
        if (MediaCache.isDownloaded(id)) Choice(forDownload(), "a:$id") else current().let { Choice(it, "s:$id:${it.name}") }
    }

    /** After failures: the smallest stream, which YouTube gives out most readily, in a file of its own. */
    fun modest(id: String) { if (!MediaCache.isDownloaded(id)) chosen[id] = Choice(StreamQuality.DataSaver, "s:$id:${StreamQuality.DataSaver.name}") }

    fun forSong(id: String): StreamQuality = choice(id).quality
    fun cacheKey(id: String): String = choice(id).key
    fun keepOnly(ids: Set<String>) { chosen.keys.retainAll(ids) }

    fun online(): Boolean = runCatching {
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)
}

/**
 * YouTube will not serve (the rest of) this stream. A FileNotFoundException on purpose: the player's own loader does not
 * retry those. It would go on at the same byte, and the replacement is another file.
 */
class RefusedException(code: Int, at: Long) : java.io.FileNotFoundException("HTTP $code at byte $at")

/**
 * Reads YouTube media for `mouara://yt/<id>` (sound) and `mouara://video/<id>` (picture).
 *
 * The stream is fetched as a chain of bounded `Range:` requests (~1 MiB, like Metrolist) instead of one
 * open-ended request, which is what googlevideo throttles or answers with 403. A 403/410 mid-song
 * re-resolves a fresh URL and continues from the same byte, so the listener never hears a gap. If that one is refused
 * too, or is a different file, [RefusedException] tells the service to start over with another stream.
 */
class YtDataSource(private val cache: Cache?, private val quality: (String) -> StreamQuality) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var videoId = ""
    private var stream: ResolvedStream? = null
    private var position = 0L
    private var end = 0L
    private var total = 0L
    private var response: Response? = null
    private var body: InputStream? = null
    private var chunkLeft = 0L
    private var opened = false
    private var renewed = false
    private var spec: DataSpec? = null

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        uri = dataSpec.uri
        videoId = dataSpec.uri.lastPathSegment ?: throw IOException("No video id")
        transferInitializing(dataSpec)
        val s = resolve(force = false)
        total = s.contentLength?.takeIf { it > 0 } ?: probeLength(s)
        checkCachedLength(dataSpec)
        position = dataSpec.position
        if (position >= total) throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        end = if (dataSpec.length != C.LENGTH_UNSET.toLong()) minOf(total, position + dataSpec.length) else total
        openChunk(0)
        opened = true
        transferStarted(dataSpec)
        return end - position
    }

    private fun resolve(force: Boolean): ResolvedStream {
        if (force) Streams.invalidate(videoId)
        val picture = uri?.host == HOST_VIDEO
        val s = runBlocking(Dispatchers.IO) { if (picture) Streams.resolveVideo(videoId) else Streams.resolve(videoId, quality(videoId)) }
        stream = s
        if (!picture) NowPlaying.onStreamResolved(videoId, s)
        return s
    }

    private fun urlOf(s: ResolvedStream) = s.url

    /** If the cache holds bytes of a different file (another format), drop them so nothing gets mixed. */
    private fun checkCachedLength(dataSpec: DataSpec) {
        val c = cache ?: return
        val key = dataSpec.key ?: return
        val cachedLen = ContentMetadata.getContentLength(c.getContentMetadata(key))
        if (cachedLen != C.LENGTH_UNSET.toLong() && cachedLen != total) {
            runCatching { c.removeResource(key) }
            throw IOException("Cached format changed, retrying")
        }
    }

    private fun probeLength(s: ResolvedStream): Long {
        val req = Request.Builder().url(urlOf(s)).apply { s.headers.forEach { (k, v) -> header(k, v) } }
            .header("Range", "bytes=0-0").header("Accept-Encoding", "identity").build()
        Net.okHttp.newCall(req).execute().use { r ->
            val cr = r.header("Content-Range") ?: throw HttpDataSource.InvalidResponseCodeException(r.code, r.message, null, emptyMap(), DataSpec(Uri.parse(s.url)), ByteArray(0))
            return cr.substringAfter('/').toLongOrNull() ?: throw IOException("Unknown length")
        }
    }

    private fun openChunk(attempt: Int) {
        closeChunk()
        val s = stream ?: resolve(false)
        val chunk = s.chunkSize
        val last = minOf(end, position + chunk) - 1
        if (cutsForTest > 0 && position >= cutFrom && uri?.host != HOST_VIDEO) { cutsForTest--; refuse(403) }
        val req = Request.Builder().url(urlOf(s)).apply { s.headers.forEach { (k, v) -> header(k, v) } }
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
            .header("Range", "bytes=$position-$last")
            .build()
        val r = try {
            Net.okHttp.newCall(req).execute()
        } catch (e: IOException) {
            if (attempt < 3) { Thread.sleep(400L * (attempt + 1)); openChunk(attempt + 1); return }
            throw HttpDataSource.HttpDataSourceException(e, spec ?: DataSpec(uri!!), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, HttpDataSource.HttpDataSourceException.TYPE_OPEN)
        }
        when (r.code) {
            206, 200 -> {
                response = r
                body = r.body.byteStream()
                chunkLeft = last - position + 1
                renewed = false
                if (r.code == 200 && position > 0) {
                    // Server ignored the range: skip forward to where we are.
                    body?.skip(position)
                }
            }
            403, 410, 401, 404 -> {
                r.close()
                // An address may simply have expired: one new one. If that is refused as well, waiting will not help.
                if (renewed) refuse(r.code)
                renewed = true
                val n = resolve(force = true)
                if (n.itag != s.itag || (n.contentLength ?: total) != total) refuse(r.code)
                openChunk(attempt + 1)
                return
            }
            416 -> { r.close(); throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE) }
            else -> {
                r.close()
                if (attempt < 3) { Thread.sleep(500L * (attempt + 1)); openChunk(attempt + 1); return }
                throw HttpDataSource.InvalidResponseCodeException(r.code, r.message, null, emptyMap(), spec ?: DataSpec(uri!!), ByteArray(0))
            }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (position >= end) return C.RESULT_END_OF_INPUT
        if (chunkLeft <= 0L || body == null) openChunk(0)
        val want = minOf(length.toLong(), chunkLeft).toInt()
        val n = try {
            body!!.read(buffer, offset, want)
        } catch (e: IOException) {
            // Connection dropped mid-chunk: reopen from the exact byte.
            openChunk(1)
            body!!.read(buffer, offset, minOf(length.toLong(), chunkLeft).toInt())
        }
        if (n < 0) {
            if (position < end) { openChunk(1); return read(buffer, offset, length) }
            return C.RESULT_END_OF_INPUT
        }
        position += n
        chunkLeft -= n
        bytesTransferred(n)
        return n
    }

    private fun refuse(code: Int): Nothing {
        if (uri?.host != HOST_VIDEO) Streams.refused(videoId)
        throw RefusedException(code, position)
    }

    private fun closeChunk() {
        runCatching { body?.close() }
        runCatching { response?.close() }
        body = null
        response = null
        chunkLeft = 0
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        closeChunk()
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    companion object {
        /** Tests only: this many times the file is refused from [cutFrom] on, like YouTube does. */
        @Volatile internal var cutsForTest = 0
        @Volatile internal var cutFrom = 1_048_576L
    }

    class Factory(private val cache: Cache?, private val quality: (String) -> StreamQuality = Quality::forSong) : DataSource.Factory {
        override fun createDataSource(): DataSource = YtDataSource(cache, quality)
    }
}

/** Sends mouara:// to [YtDataSource] and everything else (content://, file://) to the default source. */
class RoutingDataSource(private val ctx: Context, private val yt: DataSource.Factory) : DataSource {
    private var current: DataSource? = null
    private val listeners = mutableListOf<androidx.media3.datasource.TransferListener>()

    override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) { listeners += transferListener }

    override fun open(dataSpec: DataSpec): Long {
        val ds = if (dataSpec.uri.scheme == SCHEME) yt.createDataSource() else DefaultDataSource.Factory(ctx).createDataSource()
        listeners.forEach { ds.addTransferListener(it) }
        current = ds
        return ds.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int) = current?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
    override fun getUri(): Uri? = current?.uri
    override fun getResponseHeaders(): Map<String, List<String>> = current?.responseHeaders ?: emptyMap()
    override fun close() { current?.close(); current = null }

    class Factory(private val ctx: Context, private val yt: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = RoutingDataSource(ctx, yt)
    }
}
