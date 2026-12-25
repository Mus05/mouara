package com.mouara.car.playback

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
import com.mouara.car.core.Net
import com.mouara.car.core.Prefs
import com.mouara.car.yt.ResolvedStream
import com.mouara.car.yt.StreamQuality
import com.mouara.car.yt.Streams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream

object Quality {
    lateinit var appContext: Context

    /** Picks the quality setting for the current network (Wi-Fi vs metered mobile data). */
    fun current(): StreamQuality {
        val metered = runCatching {
            val cm = appContext.getSystemService(ConnectivityManager::class.java)
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            caps != null && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        }.getOrDefault(false)
        val key = if (metered) Prefs.qualityMobile.value else Prefs.quality.value
        return when (key) {
            "auto" -> StreamQuality.Auto
            "saver" -> StreamQuality.DataSaver
            else -> StreamQuality.Best
        }
    }

    fun online(): Boolean = runCatching {
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)
}

/**
 * Reads YouTube media for `mouara://yt/<id>` (audio) and `mouara://ytv/<id>` (video track).
 *
 * The stream is fetched as a chain of bounded `Range:` requests (~1 MiB, like Metrolist) instead of one
 * open-ended request, which is what googlevideo throttles or answers with 403. A 403/410 mid-song
 * re-resolves a fresh URL and continues from the same byte, so the listener never hears a gap.
 */
class YtDataSource(private val cache: Cache?) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var videoId = ""
    private var videoTrack = false
    private var wantVideo = false
    private var stream: ResolvedStream? = null
    private var position = 0L
    private var end = 0L
    private var total = 0L
    private var response: Response? = null
    private var body: InputStream? = null
    private var chunkLeft = 0L
    private var opened = false
    private var spec: DataSpec? = null

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        uri = dataSpec.uri
        videoId = dataSpec.uri.lastPathSegment ?: throw IOException("No video id")
        videoTrack = dataSpec.uri.host == HOST_VIDEO
        wantVideo = videoTrack || dataSpec.uri.getQueryParameter("video") == "1"
        transferInitializing(dataSpec)
        val s = resolve(force = false)
        total = (if (videoTrack) s.videoContentLength else s.contentLength)?.takeIf { it > 0 } ?: probeLength(s)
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
        val s = runBlocking(Dispatchers.IO) {
            Streams.resolve(videoId, Quality.current(), wantVideo = wantVideo, maxHeight = Prefs.videoMaxHeight.value)
        }
        stream = s
        if (!videoTrack) NowPlaying.onStreamResolved(videoId, s)
        return s
    }

    private fun urlOf(s: ResolvedStream) = if (videoTrack) s.videoUrl ?: throw IOException("No video stream") else s.url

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
        val chunk = if (videoTrack) maxOf(s.chunkSize, 2_097_152L) else s.chunkSize
        val last = minOf(end, position + chunk) - 1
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
                if (r.code == 200 && position > 0) {
                    // Server ignored the range: skip forward to where we are.
                    body?.skip(position)
                }
            }
            403, 410, 401, 404 -> {
                r.close()
                if (attempt < 2) { resolve(force = true); openChunk(attempt + 1); return }
                throw HttpDataSource.InvalidResponseCodeException(r.code, r.message, null, emptyMap(), spec ?: DataSpec(uri!!), ByteArray(0))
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

    class Factory(private val cache: Cache?) : DataSource.Factory {
        override fun createDataSource(): DataSource = YtDataSource(cache)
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
