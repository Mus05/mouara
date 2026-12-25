package com.mouara.music.identify

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import com.mouara.music.core.Net
import com.mouara.music.core.tr
import com.mouara.music.yt.arr
import com.mouara.music.yt.get
import com.mouara.music.yt.str
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs
import kotlin.random.Random

/** What the recogniser heard. */
sealed interface IdOutcome {
    data class Found(val title: String, val artist: String, val art: String?, val album: String?) : IdOutcome
    data object NotFound : IdOutcome
    data class Failed(val message: String) : IdOutcome
}

/**
 * Listens through the microphone and names the song, using the same public recognition endpoint and request
 * format as Audile's ShazamRecognitionService. It asks after 3, 6, 9 and 12 seconds of audio, so a clear song is
 * found fast and a noisy room still gets a fair chance. Recording carries on while a request is in flight.
 */
object Recognizer {
    private const val RATE = 16_000
    private val checkpointsSec = listOf(3, 6, 9, 12)

    private val agents = listOf(
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:144.0) Gecko/20100101 Firefox/144.0",
    )

    /**
     * @param onLevel microphone loudness 0..1, for the pulsing circle.
     * @param onStage which attempt is being made (1..4).
     */
    @SuppressLint("MissingPermission")
    suspend fun listen(onLevel: (Float) -> Unit, onStage: (Int) -> Unit): IdOutcome = withContext(Dispatchers.IO) {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = runCatching {
            AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE))
        }.getOrNull()
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
            rec?.release()
            return@withContext IdOutcome.Failed(tr("Mikrofon tidak dapat dibuka", "Couldn't open the microphone"))
        }
        val all = ShortArray(RATE * checkpointsSec.last())
        var have = 0
        val buf = ShortArray(2048)
        val pending = checkpointsSec.map { it * RATE }.toMutableList()
        var lastError: String? = null
        /** Remembers an error and returns the match, if this answer is one. */
        fun found(r: IdOutcome): IdOutcome.Found? {
            when (r) {
                is IdOutcome.Found -> return r
                is IdOutcome.Failed -> lastError = r.message
                IdOutcome.NotFound -> Unit
            }
            return null
        }
        try {
            coroutineScope {
                rec.startRecording()
                var inFlight: Deferred<IdOutcome>? = null
                var attempt = 0
                var match: IdOutcome.Found? = null
                while (have < all.size && match == null) {
                    ensureActive()
                    val n = rec.read(buf, 0, buf.size)
                    if (n < 0) { lastError = tr("Mikrofon sedang digunakan app lain", "The microphone is busy in another app"); break }
                    if (n == 0) continue
                    val take = minOf(n, all.size - have)
                    System.arraycopy(buf, 0, all, have, take)
                    have += take
                    var peak = 0
                    for (i in 0 until n) peak = maxOf(peak, abs(buf[i].toInt()))
                    onLevel((peak / 32768f).coerceIn(0f, 1f))

                    // Collect a finished request before starting the next one.
                    val done = inFlight
                    if (done != null && done.isCompleted) {
                        match = found(done.await())
                        inFlight = null
                    }
                    if (match == null && pending.isNotEmpty() && have >= pending.first() && inFlight == null) {
                        pending.removeAt(0)
                        onStage(++attempt)
                        val snapshot = all.copyOf(have)
                        inFlight = async(Dispatchers.IO) { query(snapshot) }
                    }
                }
                runCatching { rec.stop() }
                onLevel(0f)
                // Recording is over: wait for the request still running, then make a final one with everything heard.
                val last = inFlight
                if (match == null && last != null) match = found(last.await())
                if (match == null && pending.isNotEmpty() && have >= RATE * checkpointsSec.first()) {
                    onStage(++attempt)
                    match = found(query(all.copyOf(have)))
                }
                match ?: lastError?.let { IdOutcome.Failed(it) } ?: IdOutcome.NotFound
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
            onLevel(0f)
        }
    }

    private fun query(pcm: ShortArray): IdOutcome {
        val gen = SignatureGenerator()
        gen.feed(pcm, pcm.size)
        val sig = "data:audio/vnd.shazam.sig;base64," + Base64.encodeToString(gen.encode(), Base64.NO_WRAP)
        val now = System.currentTimeMillis() / 1000
        val body = buildJsonObject {
            putJsonObject("geolocation") {
                put("altitude", Random.nextDouble() * 400 + 100)
                put("latitude", Random.nextDouble() * 180 - 90)
                put("longitude", Random.nextDouble() * 360 - 180)
            }
            putJsonObject("signature") {
                put("samplems", gen.sampleCount.toLong() * 1000 / RATE)
                put("timestamp", now)
                put("uri", sig)
            }
            put("timestamp", now)
            put("timezone", TimeZone.getDefault().id)
        }.toString()
        val url = "https://amp.shazam.com/discovery/v5/en/US/web/-/tag/${UUID.randomUUID().toString().uppercase()}/${UUID.randomUUID()}" +
            "?sync=true&webv3=true&sampling=true&connected=&shazamapiversion=v3&sharehub=true&video=v3"
        val req = Request.Builder().url(url)
            .header("User-Agent", agents.random())
            .header("Content-Language", "en_US")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        val text = try {
            Net.okHttp.newCall(req).execute().use { r ->
                when {
                    r.code == 429 -> return IdOutcome.Failed(tr("Terlalu banyak cubaan. Cuba sebentar lagi.", "Too many tries. Please wait a moment."))
                    !r.isSuccessful -> return IdOutcome.Failed(tr("Pelayan pengecaman ralat (${r.code})", "Recognition server error (${r.code})"))
                    else -> r.body.string()
                }
            }
        } catch (_: IOException) {
            return IdOutcome.Failed(tr("Tiada sambungan internet", "No internet connection"))
        }
        val json = runCatching { Net.json.parseToJsonElement(text) }.getOrNull() ?: return IdOutcome.NotFound
        val track = json["track"] ?: return IdOutcome.NotFound
        val title = track["title"].str ?: return IdOutcome.NotFound
        val artist = track["subtitle"].str.orEmpty()
        val art = track["images"]["coverarthq"].str ?: track["images"]["coverart"].str
        val album = track["sections"].arr.flatMap { it["metadata"].arr }.firstOrNull { it["title"].str == "Album" }?.get("text").str
        return IdOutcome.Found(title, artist, art, album)
    }
}
