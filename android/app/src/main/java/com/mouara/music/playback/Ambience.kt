package com.mouara.music.playback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.mouara.music.App
import com.mouara.music.core.Opt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Rain, waves and a fan, made on the spot: nothing to download, never the same twice, and no end to loop at. */
class Noise(private val rate: Int, seed: Int = 7) {
    private val r = Random(seed)
    private val on = FloatArray(3)
    // Rain: a wide hiss, and drops that ring for a moment somewhere between left and right.
    private val hp = FloatArray(2); private val lp = FloatArray(2); private var gust = 0.8f; private var gustTo = 0.8f
    private class Drop { var a = 0f; var fade = 0f; var p = 0.0; var step = 0.0; var l = 0f; var r = 0f }
    private val drops = Array(12) { Drop() }
    // Waves: each has its own length and height.
    private val brown = FloatArray(2); private val low = FloatArray(2); private val hiss = FloatArray(2); private var wave = 0.35; private var step = 1.0 / (9.0 * rate); private var high = 1f
    // Fan: air, and the hum of the blades.
    private val air = FloatArray(2); private val air2 = FloatArray(2); private var hum = 0.0; private var slow = 0.0

    private fun k(hz: Float) = 1f - exp(-2.0 * PI * hz / rate).toFloat()
    private val kHp = k(900f); private val kLp = k(7200f); private val kBrown = k(28f); private val kAir = k(420f)

    /** [rain], [waves], [fan]: 0..1. Interleaved stereo. */
    fun fill(out: FloatArray, frames: Int, rain: Float, waves: Float, fan: Float) {
        for (i in 0 until frames) {
            on[0] += (rain - on[0]) * 0.0002f; on[1] += (waves - on[1]) * 0.0002f; on[2] += (fan - on[2]) * 0.0002f
            var l = 0f; var rr = 0f
            if (on[0] > 0.0005f) {
                if (r.nextInt(rate) == 0) gustTo = 0.6f + r.nextFloat() * 0.4f
                gust += (gustTo - gust) * 0.00002f
                if (r.nextInt(rate) < 34) drops.firstOrNull { it.a < 0.002f }?.let { d -> d.a = 0.05f + r.nextFloat().pow(3) * 0.22f; d.fade = exp(-1.0 / (rate * (0.004 + r.nextFloat() * 0.012))).toFloat(); d.p = 0.0; d.step = 2 * PI * (1400 + r.nextInt(3600)) / rate; val pan = r.nextFloat(); d.l = sqrt(1 - pan); d.r = sqrt(pan) }
                for (c in 0..1) { val w = r.nextFloat() * 2 - 1; hp[c] += (w - hp[c]) * kHp; lp[c] += (w - hp[c] - lp[c]) * kLp; val v = lp[c] * 0.30f * gust * on[0]; if (c == 0) l += v else rr += v }
                drops.forEach { d -> if (d.a >= 0.002f) { val v = (sin(d.p) * d.a).toFloat() * on[0]; l += v * d.l; rr += v * d.r; d.p += d.step; d.a *= d.fade } }
            }
            if (on[1] > 0.0005f) {
                wave += step; if (wave >= 1) { wave -= 1.0; step = 1.0 / ((7.0 + r.nextFloat() * 6) * rate); high = 0.65f + r.nextFloat() * 0.35f }
                // Slowly in, quicker out.
                val x = if (wave < 0.6) wave / 0.6 else 1 - (wave - 0.6) / 0.4; val e = ((0.5 - 0.5 * cos(PI * x)).pow(1.4)).toFloat() * high
                for (c in 0..1) { val w = r.nextFloat() * 2 - 1; brown[c] += (w - brown[c]) * kBrown; low[c] += (w - low[c]) * (0.02f + 0.16f * e); hiss[c] += (w - hiss[c]) * kLp
                    val v = (brown[c] * 1.6f * (0.35f + 0.65f * e) + low[c] * 0.85f * e + (w - hiss[c]) * 0.05f * e * e) * on[1]; if (c == 0) l += v else rr += v }
            }
            if (on[2] > 0.0005f) {
                slow += 2 * PI * 0.13 / rate; hum += 2 * PI * 86.0 / rate; if (hum > 2 * PI * 1000) hum -= 2 * PI * 1000
                val h = (sin(hum) * 0.05 + sin(hum * 2) * 0.03 + sin(hum * 3) * 0.012).toFloat(); val breath = 1f + 0.06f * sin(slow).toFloat()
                for (c in 0..1) { val w = r.nextFloat() * 2 - 1; air[c] += (w - air[c]) * kAir; air2[c] += (air[c] - air2[c]) * kAir * 2; val v = (air2[c] * 2.4f + w * 0.012f + h) * breath * on[2]; if (c == 0) l += v else rr += v }
            }
            out[i * 2] = soft(l); out[i * 2 + 1] = soft(rr)
        }
    }

    private fun soft(v: Float) = if (abs(v) < 0.7f) v else (if (v > 0) 1 else -1) * (0.7f + 0.29f * (1 - exp(-(abs(v) - 0.7f) / 0.29f)))
    val silent: Boolean get() = on.all { it < 0.001f }
}

/** Background sounds under the music, or on their own. */
object Ambience {
    val kinds = listOf("rain", "waves", "fan")
    fun mix(s: String = Opt.ambience.value): Map<String, Int> = s.split(',').mapNotNull { p -> val k = p.substringBefore('='); val v = p.substringAfter('=', "").toIntOrNull(); if (k in kinds && v != null && v > 0) k to v.coerceAtMost(100) else null }.toMap()
    fun set(kind: String, v: Int) { val m = mix() + (kind to v); Opt.ambience.value = m.filterValues { it > 0 }.entries.joinToString(",") { "${it.key}=${it.value}" } }

    @Volatile private var want = floatArrayOf(0f, 0f, 0f)
    @Volatile private var thread: Thread? = null
    private var job: Job? = null

    /** Watches from now on what is wanted. Asked for by the player and by the page of these sounds. */
    fun start() {
        if (job != null) return
        job = App.scope.launch { combine(Opt.ambience.flow, Opt.ambienceFollows.flow, NowPlaying.playing) { m, f, p -> if (f && !p) emptyMap() else mix(m) }.distinctUntilChanged().collect { m -> play(m) } }
    }

    private fun play(m: Map<String, Int>) {
        // What sounds half as loud is a tenth of the power: the slider follows the ear.
        want = FloatArray(3) { i -> ((m[kinds[i]] ?: 0) / 100f).pow(1.7f) }
        if (m.isNotEmpty() && thread == null) thread = Thread(::run, "ambience").apply { isDaemon = true; start() }
    }

    private fun run() {
        val rate = 44_100; val n = 2048; val track = runCatching {
            val size = maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), n * 4 * 4)
            AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()).setBufferSizeInBytes(size).build().also { it.play() }
        }.getOrNull()
        if (track == null) { thread = null; return }
        val noise = Noise(rate, (System.nanoTime() and 0xffff).toInt()); val x = FloatArray(n * 2); val b = ShortArray(n * 2); val am = App.ctx.getSystemService(AudioManager::class.java); var turn = 0; var call = false
        try {
            while (true) {
                if (turn++ % 20 == 0) call = am?.mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION || it == AudioManager.MODE_RINGTONE }
                val w = if (call) floatArrayOf(0f, 0f, 0f) else want
                noise.fill(x, n, w[0], w[1], w[2]); for (i in b.indices) b[i] = (x[i] * 32_000f).toInt().toShort()
                if (track.write(b, 0, b.size) < 0) break
                if (noise.silent && want.all { it == 0f }) break
            }
        } catch (_: Exception) { } finally { runCatching { track.stop() }; track.release(); thread = null }
        // Asked for again in the very moment it ended.
        if (want.any { it > 0f } && thread == null) App.scope.launch { play(mix().takeIf { !Opt.ambienceFollows.value || NowPlaying.playing.value } ?: emptyMap()) }
    }
}
