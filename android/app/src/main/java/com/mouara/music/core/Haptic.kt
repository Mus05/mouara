package com.mouara.music.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import com.mouara.music.App
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Small vibrations, in the strength the user chose. Silent when "Haptic feedback" is off. */
object Haptic {
    private val vibrator: Vibrator? by lazy { runCatching { App.ctx.getSystemService(Vibrator::class.java) }.getOrNull()?.takeIf { it.hasVibrator() } }
    private var last = 0L

    /** A notch passed: sliders, scrubbing. */
    fun tick() = buzz(0)
    /** A button pressed. */
    fun tap() = buzz(1)
    /** Something happened: liked, removed, found. */
    fun thump() = buzz(2)

    private fun buzz(kind: Int) {
        if (!Prefs.haptics.value) return
        val now = android.os.SystemClock.uptimeMillis()
        if (kind == 0 && now - last < 28) return
        last = now
        val step = (kind + Fx.hapticLevel.value - 2).coerceIn(0, 2)
        runCatching {
            val v = vibrator ?: return
            val e = if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(when (step) { 0 -> VibrationEffect.EFFECT_TICK; 1 -> VibrationEffect.EFFECT_CLICK; else -> VibrationEffect.EFFECT_HEAVY_CLICK })
            else VibrationEffect.createOneShot(longArrayOf(8, 14, 24)[step], intArrayOf(60, 120, 200)[step])
            if (Build.VERSION.SDK_INT >= 33) v.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            else @Suppress("DEPRECATION") v.vibrate(e, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
        }
    }
}

/** A tiny water "plip" under the finger. Off unless asked for, and silent when the phone is. */
object TouchSound {
    private var track: AudioTrack? = null

    fun play() {
        if (!Fx.touchSound.value) return
        runCatching {
            val am = App.ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            val t = track ?: make().also { track = it }
            if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.stop()
            t.reloadStaticData()
            t.play()
        }
    }

    private fun make(): AudioTrack {
        val rate = 44100
        val n = (rate * 0.07).toInt()
        var phase = 0.0
        val pcm = ShortArray(n) { i ->
            val s = i.toFloat() / rate
            phase += 2 * PI * (700f + 900f * (1f - exp(-s * 70f))) / rate
            (0.16f * (1f - exp(-s * 900f)) * exp(-s * 70f) * sin(phase).toFloat() * Short.MAX_VALUE).toInt().toShort()
        }
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build().also { it.write(pcm, 0, n) }
    }
}
