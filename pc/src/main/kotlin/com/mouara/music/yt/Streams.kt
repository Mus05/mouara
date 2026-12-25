package com.mouara.music.yt

import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.mouara.music.core.Net
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

/** Minimal persistent key/value seam so the stream stack also runs in plain JVM tests. */
interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun getLong(key: String): Long
    fun putLong(key: String, value: Long)

    object Memory : KeyValueStore {
        private val m = HashMap<String, Any>()
        override fun getString(key: String) = m[key] as? String
        override fun putString(key: String, value: String) { m[key] = value }
        override fun getLong(key: String) = m[key] as? Long ?: 0L
        override fun putLong(key: String, value: Long) { m[key] = value }
    }
}

/** Remote cipher hints from the MetrolistGroup Faraday registry (the only source InnerTubeX accepts). */
class MouaraPlayerConfigRepository(private val store: KeyValueStore) : PlayerConfigRepository {
    override val enabled: Boolean = true
    override val sourceUrl: String get() = DEFAULT_URL
    override val defaultSourceUrl: String get() = DEFAULT_URL
    override var cachedJson: String
        get() = store.getString("pc_json").orEmpty()
        set(v) = store.putString("pc_json", v)
    override var cachedAtMs: Long
        get() = store.getLong("pc_at")
        set(v) = store.putLong("pc_at", v)
    override var cachedSourceUrl: String
        get() = store.getString("pc_src").orEmpty()
        set(v) = store.putString("pc_src", v)
    override var cachedEtag: String
        get() = store.getString("pc_etag").orEmpty()
        set(v) = store.putString("pc_etag", v)

    companion object {
        const val DEFAULT_URL = "https://raw.githubusercontent.com/MetrolistGroup/faraday/master/registry/player_configs.json"
    }
}

enum class StreamQuality(val label: String, val audio: AudioQuality) {
    Best("Best", AudioQuality.HIGH),
    Auto("Automatic", AudioQuality.AUTO),
    DataSaver("Data saver", AudioQuality.LOW),
}

/** A resolved, playable stream plus everything the data source needs to read it safely. */
data class ResolvedStream(
    val videoId: String,
    val url: String,
    val headers: Map<String, String>,
    val contentLength: Long?,
    val mimeType: String?,
    val codecs: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val itag: Int,
    val loudnessDb: Double?,
    val expiresAtMs: Long,
    val chunkSize: Long,
    val client: String,
    val videoUrl: String? = null,
    val videoMime: String? = null,
    val videoHeight: Int? = null,
    val videoContentLength: Long? = null,
) {
    /** "Opus · 135 kbps" style badge shown under the progress bar. */
    val badge: String
        get() {
            val codec = when {
                codecs?.contains("opus", true) == true -> "Opus"
                codecs?.contains("mp4a", true) == true -> "AAC"
                mimeType?.contains("webm") == true -> "Opus"
                mimeType?.contains("mp4") == true -> "AAC"
                else -> "Audio"
            }
            val kbps = bitrate?.let { " · ${it / 1000} kbps" }.orEmpty()
            return codec + kbps
        }
}

object Streams {
    var store: KeyValueStore = KeyValueStore.Memory

    private val logger = InnerTubeLogger { e -> log(e.tag, "${e.level} ${e.message}") }
    var log: (String, String) -> Unit = { _, _ -> }

    private val extractor: InnerTubeExtractor by lazy {
        val tube = YouTube.tube
        val configStore = RemotePlayerConfigStore(tube.httpClient, MouaraPlayerConfigRepository(store), logger)
        val cipher = YouTubeCipherService(tube.httpClient, configStore, logger)
        InnerTubeExtractor(
            configParser = YtConfigParserImpl(tube.httpClient, tube, configStore, logger, cipherService = cipher),
            cipherService = cipher,
            innerTube = tube,
            logger = logger,
        )
    }

    private val cache = LinkedHashMap<String, ResolvedStream>()
    private val mutex = Mutex()

    suspend fun prewarm() { runCatching { extractor.prewarm() } }

    fun invalidate(videoId: String) {
        synchronized(cache) { cache.keys.removeAll { it.startsWith("$videoId|") } }
    }

    fun clearAll() = synchronized(cache) { cache.clear() }

    suspend fun resolve(videoId: String, quality: StreamQuality = StreamQuality.Best, wantVideo: Boolean = false, maxHeight: Int? = null): ResolvedStream {
        val key = "$videoId|${quality.name}|$wantVideo|$maxHeight"
        val now = Clock.System.now().toEpochMilliseconds()
        synchronized(cache) { cache[key]?.takeIf { it.expiresAtMs - 30_000 > now }?.let { return it } }
        return mutex.withLock {
            synchronized(cache) { cache[key]?.takeIf { it.expiresAtMs - 30_000 > now }?.let { return it } }
            val stream = extractOnce(videoId, quality, wantVideo, maxHeight, progressive = false)
                ?: extractOnce(videoId, quality, wantVideo, maxHeight, progressive = true)
                ?: throw YtException("No playable stream for $videoId")
            val resolved = stream.toResolved()
            synchronized(cache) {
                cache[key] = resolved
                while (cache.size > 48) cache.remove(cache.keys.first())
            }
            resolved
        }
    }

    private suspend fun extractOnce(videoId: String, quality: StreamQuality, wantVideo: Boolean, maxHeight: Int?, progressive: Boolean): ExtractedStream? {
        val hints = ContentHints(wantVideo = wantVideo, maxVideoHeight = maxHeight)
            .withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = true, allowProgressive = progressive)
        return runCatching { extractor.extract(videoId = videoId, hints = hints, audioQuality = quality.audio) }
            .onFailure { log("Streams", "extract failed ($videoId, progressive=$progressive): ${it::class.simpleName} ${it.message}") }
            .getOrNull()
            ?.takeIf { it.audioUrl.startsWith("http") && it.sabrBootstrap == null }
    }

    private fun ExtractedStream.toResolved(): ResolvedStream {
        val expires = expiresAt?.toEpochMilliseconds() ?: (Clock.System.now().toEpochMilliseconds() + 5 * 3600_000L)
        // Metrolist keeps direct audio requests around ~1 MiB so googlevideo never throttles or 403s them.
        val chunk = rangeChunkSizeBytes.takeIf { it in 64_000L..10_000_000L }?.coerceAtMost(1_048_576L) ?: 1_048_576L
        return ResolvedStream(
            videoId = videoId,
            url = audioUrl,
            headers = headers,
            contentLength = contentLengthBytes,
            mimeType = mimeType,
            codecs = codecs,
            bitrate = bitrate,
            sampleRate = sampleRate,
            itag = itag,
            loudnessDb = loudnessDb,
            expiresAtMs = expires,
            chunkSize = chunk,
            client = clientName,
            videoUrl = videoUrl?.takeIf { it != audioUrl },
            videoMime = videoMimeType,
            videoHeight = videoHeight,
            videoContentLength = videoContentLengthBytes,
        )
    }
}
