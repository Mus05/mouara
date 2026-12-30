package com.mouara.music.geng

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.core.graphics.scale
import com.mouara.music.App
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pictures made small enough to live in the database. Nothing of the original goes along: no place, no camera, no date. */
object Pictures {
    class Small(val base64: String, val ratio: Float)

    /** A square from the middle, for a face. */
    suspend fun square(uri: Uri, side: Int): String? = withContext(Dispatchers.IO) {
        val b = open(uri, side * 2) ?: return@withContext null
        val s = min(b.width, b.height); val cut = Bitmap.createBitmap(b, (b.width - s) / 2, (b.height - s) / 2, s, s)
        pack(cut.scale(side, side), 40_000)
    }

    suspend fun fit(uri: Uri): Small? = withContext(Dispatchers.IO) {
        val b = open(uri, 1280) ?: return@withContext null
        val f = min(1f, 1080f / max(b.width, b.height)); val small = if (f < 1f) b.scale((b.width * f).roundToInt().coerceAtLeast(1), (b.height * f).roundToInt().coerceAtLeast(1)) else b
        pack(small, Room.HEAVIEST * 3 / 4)?.let { Small(it, (small.width.toFloat() / small.height).coerceIn(0.4f, 2.6f)) }
    }

    private fun open(uri: Uri, about: Int): Bitmap? = runCatching {
        val cr = App.ctx.contentResolver
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }; cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
        var step = 1; while (max(size.outWidth, size.outHeight) / (step * 2) >= about) step *= 2
        val b = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = step }) } ?: return null
        // The way up is only a note in the file, which is left behind here.
        val turn = cr.openInputStream(uri)?.use { i -> when (android.media.ExifInterface(i).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f } } ?: 0f
        if (turn == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(turn) }, true)
    }.getOrNull()

    @Suppress("DEPRECATION")
    internal fun pack(b: Bitmap, most: Int): String? {
        for (q in listOf(80, 66, 50, 36, 22)) {
            val o = ByteArrayOutputStream(); b.compress(if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP, q, o)
            if (o.size() <= most) return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)
        }
        return null
    }
}

/** Records a voice note of at most a minute. */
class Recorder(private val scope: CoroutineScope) {
    class Note(val base64: String, val ms: Long, val wave: String)

    val ms = MutableStateFlow(0L)
    /** 0-1, now. */
    val level = MutableStateFlow(0f)
    private var rec: MediaRecorder? = null
    private var file: File? = null
    private var job: Job? = null
    private val levels = ArrayList<Int>()
    private var from = 0L
    val on: Boolean get() = rec != null

    @Suppress("DEPRECATION")
    fun start(ctx: Context, onFull: () -> Unit): Boolean {
        if (rec != null) return false
        val f = File(ctx.cacheDir, "voice-out.m4a"); file = f
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        val ok = runCatching {
            r.setAudioSource(MediaRecorder.AudioSource.MIC); r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1); r.setAudioSamplingRate(22_050); r.setAudioEncodingBitRate(32_000); r.setOutputFile(f.path); r.prepare(); r.start()
        }.isSuccess
        if (!ok) { runCatching { r.release() }; return false }
        rec = r; levels.clear(); from = android.os.SystemClock.elapsedRealtime(); ms.value = 0
        job = scope.launch {
            while (isActive) {
                delay(80)
                val a = runCatching { r.maxAmplitude }.getOrDefault(0); levels += a; level.value = loud(a) / 9f
                ms.value = android.os.SystemClock.elapsedRealtime() - from
                if (ms.value >= LONGEST) { onFull(); break }
            }
        }
        return true
    }

    /** The note; null when it was let go too soon or [keep] is false. */
    fun stop(keep: Boolean): Note? {
        val r = rec ?: return null; rec = null; job?.cancel(); level.value = 0f
        val t = android.os.SystemClock.elapsedRealtime() - from; ms.value = 0
        val ok = runCatching { r.stop() }.isSuccess; runCatching { r.release() }
        val f = file; file = null
        val bytes = if (keep && ok && t > 600) f?.takeIf { it.exists() }?.readBytes() else null
        f?.delete()
        val b = bytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) }?.takeIf { it.length <= Room.HEAVIEST } ?: return null
        return Note(b, t, wave(levels))
    }

    companion object {
        const val LONGEST = 60_000L
        internal fun loud(a: Int): Int = if (a <= 60) 0 else ((log10(a / 60.0) / log10(32767 / 60.0)) * 9).roundToInt().coerceIn(0, 9)

        /** Forty bars, whatever the length. */
        internal fun wave(l: List<Int>): String = if (l.isEmpty()) "" else (0 until 40).joinToString("") { i -> val a = i * l.size / 40; val b = max(a + 1, (i + 1) * l.size / 40); loud(l.subList(a.coerceAtMost(l.size - 1), b.coerceAtMost(l.size)).maxOrNull() ?: 0).toString() }
    }
}

/** Plays one voice note at a time; the music steps back for it. */
object VoicePlayer {
    /** Key of the message that sounds. */
    val key = MutableStateFlow<String?>(null)
    val part = MutableStateFlow(0f)
    val speed = MutableStateFlow(1f)
    /** 1, 1.5, 2 and round again; the next note begins with it too. */
    fun faster() { speed.value = when (speed.value) { 1f -> 1.5f; 1.5f -> 2f; else -> 1f }; mp?.let(::pace) }
    private fun pace(p: MediaPlayer) { runCatching { p.playbackParams = p.playbackParams.setSpeed(speed.value) } }
    private var mp: MediaPlayer? = null
    private var job: Job? = null
    private var focus: AudioFocusRequest? = null

    fun toggle(k: String, load: suspend () -> String?, onMissing: () -> Unit) {
        val same = key.value == k; stop(); if (same) return
        key.value = k
        job = App.scope.launch {
            val data = runCatching { load() }.getOrNull()
            if (data == null) { key.value = null; onMissing(); return@launch }
            val f = File(App.ctx.cacheDir, "voice-in.m4a"); withContext(Dispatchers.IO) { f.writeBytes(Base64.decode(data, Base64.DEFAULT)) }
            val a = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            val p = runCatching { MediaPlayer().apply { setAudioAttributes(a); setDataSource(f.path); prepare() } }.getOrNull()
            if (p == null) { key.value = null; onMissing(); return@launch }
            mp = p; p.setOnCompletionListener { stop() }
            focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(a).build().also { App.ctx.getSystemService(AudioManager::class.java)?.requestAudioFocus(it) }
            p.start(); pace(p)
            while (isActive && mp === p) { part.value = runCatching { p.currentPosition.toFloat() / p.duration.coerceAtLeast(1) }.getOrDefault(0f); delay(50) }
        }
    }

    fun stop() {
        val p = mp; mp = null; key.value = null; part.value = 0f; job?.cancel(); job = null
        runCatching { p?.release() }
        focus?.let { App.ctx.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(it) }; focus = null
    }
}
