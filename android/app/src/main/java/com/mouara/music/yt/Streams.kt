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

/** What to ask YouTube for. The numbers are what it usually serves; the player shows what really arrived. */
enum class StreamQuality(val audio: AudioQuality) {
    /** 256 kbps, only given to YouTube Premium accounts; everybody else gets [Best]. */
    Max(AudioQuality.HIGH),
    /** Opus, about 160 kbps. */
    Best(AudioQuality.HIGH),
    /** AAC, about 128 kbps. */
    Balanced(AudioQuality.MP4),
    /** About 50 kbps. */
    DataSaver(AudioQuality.LOW),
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

    /** How often each song's stream was cut off. Every step asks YouTube in a more modest way. */
    private val cuts = java.util.concurrent.ConcurrentHashMap<String, Int>()
    /** YouTube did not serve this account's "premium" stream to the end: not asked for again until the app restarts. */
    @Volatile var premiumRefused = false

    /** The stream now in use stopped before its end with a refusal; the next [resolve] takes another one. */
    fun refused(videoId: String) {
        cuts.merge(videoId, 1, Int::plus)
        invalidate(videoId)
    }

    fun invalidate(videoId: String) {
        synchronized(cache) { cache.keys.removeAll { it.startsWith("$videoId|") } }
    }

    fun clearAll() = synchronized(cache) { cache.clear() }

    /** A stream that was already looked up and is still valid. */
    fun peek(videoId: String, quality: StreamQuality): ResolvedStream? = fresh("$videoId|${quality.name}")

    private fun fresh(key: String): ResolvedStream? =
        synchronized(cache) { cache[key]?.takeIf { it.expiresAtMs - 30_000 > Clock.System.now().toEpochMilliseconds() } }

    private suspend fun cached(key: String, get: suspend () -> ExtractedStream?): ResolvedStream {
        fresh(key)?.let { return it }
        return mutex.withLock {
            fresh(key)?.let { return it }
            val resolved = (get() ?: throw YtException("No playable stream for ${key.substringBefore('|')}")).toResolved()
            synchronized(cache) {
                cache[key] = resolved
                while (cache.size > 64) cache.remove(cache.keys.first())
            }
            resolved
        }
    }

    /** Tests answer here instead of YouTube, whose answer to made-up songs comes sooner or later. */
    internal var stub: (suspend (String) -> ResolvedStream)? = null

    suspend fun resolve(videoId: String, quality: StreamQuality = StreamQuality.Best): ResolvedStream = stub?.invoke(videoId) ?: cached("$videoId|${quality.name}") {
        val cut = cuts[videoId] ?: 0
        // Only YouTube can tell whether the account is Premium, and what it hands to others stops after the first part.
        val premium = if (quality == StreamQuality.Max && YouTube.signedIn && !premiumRefused && cut == 0)
            whole(2) { extractOnce(videoId, quality, progressive = false, premium = true) }.also { if (it == null) premiumRefused = true }
        else null
        premium
            ?: (if (cut < 2) whole(3) { extractOnce(videoId, quality, progressive = false) } else null)
            ?: whole(3) { extract(videoId, ContentHints(playbackClientOverrideId = "VISIONOS").withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = true, allowProgressive = false), quality.audio) }
            ?: extractOnce(videoId, quality, progressive = true)
    }

    /**
     * Now and then YouTube hands out an address that is broken from the start: the first megabyte (58 seconds of music)
     * comes, the rest is refused for good. A new address is fine. So the very end of the file is tried before the song
     * starts, and a broken address is thrown away.
     */
    private suspend fun whole(tries: Int, get: suspend () -> ExtractedStream?): ExtractedStream? {
        repeat(tries) { n ->
            val s = get() ?: return null
            val length = s.contentLengthBytes?.takeIf { it > 0 } ?: return s
            if (!isCut(s.audioUrl, s.headers, length)) return s
            log("Streams", "address ${n + 1} stops early (itag ${s.itag}, ${s.clientName})")
        }
        return null
    }

    /** True only when YouTube refuses the last byte. A slow or lost connection says nothing about the address. */
    internal suspend fun isCut(url: String, headers: Map<String, String>, length: Long): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val req = okhttp3.Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.header("Accept-Encoding", "identity").header("Range", "bytes=${length - 1}-${length - 1}").build()
            Net.okHttp.newCall(req).execute().use { it.code in setOf(401, 403, 404, 410) }
        }.getOrDefault(false)
    }

    /**
     * The picture: one plain MP4 (H.264, 360p), the only kind YouTube hands to other apps in full. It is small, every
     * phone decodes it in hardware, and it seeks well. Sharper pictures are only for YouTube's own player.
     */
    suspend fun resolveVideo(videoId: String): ResolvedStream = cached("$videoId|video") {
        val hints = ContentHints(playbackClientOverrideId = "IOS_PRODUCER")
            .withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = true, allowProgressive = true)
        extract(videoId, hints, AudioQuality.HIGH)?.takeIf { it.mimeType?.startsWith("video/") == true }
    }

    private suspend fun extractOnce(videoId: String, quality: StreamQuality, progressive: Boolean, premium: Boolean = false): ExtractedStream? {
        val hints = ContentHints().withPremium(premium)
            .withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = true, allowProgressive = progressive)
        return extract(videoId, hints, quality.audio)
    }

    private suspend fun extract(videoId: String, hints: ContentHints, audio: AudioQuality): ExtractedStream? =
        runCatching { extractor.extract(videoId = videoId, hints = hints, audioQuality = audio) }
            .onFailure { log("Streams", "extract failed ($videoId): ${it::class.simpleName} ${it.message}") }
            .getOrNull()
            ?.takeIf { it.audioUrl.startsWith("http") && it.sabrBootstrap == null }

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
        )
    }
}
