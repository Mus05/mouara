package com.mouara.music.core

import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** The phone's small vibrations. A PC has none; the calls stay, so the screens are the same code as on the phone. */
object Haptic {
    fun tick() {}
    fun tap() {}
    fun thump() {}
}

/** A tiny water "plip" under the pointer. Off unless asked for. */
object TouchSound {
    @Volatile private var clip: Clip? = null

    fun play() {
        if (!Fx.touchSound.value || System.getProperty("mouara.mute") == "true") return
        // Opening a sound line takes a moment, and the click must not wait for it.
        thread(isDaemon = true, name = "mouara-touch") { runCatching { sound() } }
    }

    @Synchronized
    private fun sound() {
        val c = clip ?: AudioSystem.getClip().also { it.open(AudioFormat(RATE, 16, 1, true, false), plip(), 0, plip().size); clip = it }
        c.stop(); c.framePosition = 0; c.start()
    }

    private const val RATE = 44100f

    internal fun plip(): ByteArray {
        val n = (RATE * 0.07f).toInt(); var phase = 0.0
        val out = ByteArray(n * 2)
        for (i in 0 until n) {
            val s = i / RATE
            phase += 2 * PI * (700f + 900f * (1f - exp(-s * 70f))) / RATE
            val v = (0.16f * (1f - exp(-s * 900f)) * exp(-s * 70f) * sin(phase).toFloat() * Short.MAX_VALUE).toInt()
            out[i * 2] = v.toByte(); out[i * 2 + 1] = (v shr 8).toByte()
        }
        return out
    }
}
