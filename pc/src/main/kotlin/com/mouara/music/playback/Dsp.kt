package com.mouara.music.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One RBJ biquad section with separate state for the left and right channel. */
private class Biquad {
    private var b0 = 1f; private var b1 = 0f; private var b2 = 0f; private var a1 = 0f; private var a2 = 0f
    private var lx1 = 0f; private var lx2 = 0f; private var ly1 = 0f; private var ly2 = 0f
    private var rx1 = 0f; private var rx2 = 0f; private var ry1 = 0f; private var ry2 = 0f
    var active = false; private set

    private fun set(nb0: Double, nb1: Double, nb2: Double, a0: Double, na1: Double, na2: Double) {
        b0 = (nb0 / a0).toFloat(); b1 = (nb1 / a0).toFloat(); b2 = (nb2 / a0).toFloat()
        a1 = (na1 / a0).toFloat(); a2 = (na2 / a0).toFloat()
    }

    fun peak(freq: Double, db: Double, q: Double) {
        active = abs(db) > 0.05
        if (!active) return
        val a = 10.0.pow(db / 40.0); val w = 2 * PI * freq / RATE; val al = sin(w) / (2 * q); val c = cos(w)
        set(1 + al * a, -2 * c, 1 - al * a, 1 + al / a, -2 * c, 1 - al / a)
    }

    fun shelf(freq: Double, db: Double, high: Boolean) {
        active = abs(db) > 0.05
        if (!active) return
        val a = 10.0.pow(db / 40.0); val w = 2 * PI * freq / RATE; val c = cos(w)
        val al = sin(w) / 2 * sqrt(2.0); val s = 2 * sqrt(a) * al
        if (high) set(a * ((a + 1) + (a - 1) * c + s), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - s),
            (a + 1) - (a - 1) * c + s, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - s)
        else set(a * ((a + 1) - (a - 1) * c + s), 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - s),
            (a + 1) + (a - 1) * c + s, -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - s)
    }

    fun run(x: FloatArray, frames: Int) {
        if (!active) return
        var i = 0
        while (i < frames * 2) {
            val l = x[i]
            val yl = b0 * l + b1 * lx1 + b2 * lx2 - a1 * ly1 - a2 * ly2
            lx2 = lx1; lx1 = l; ly2 = ly1; ly1 = yl; x[i] = yl
            val r = x[i + 1]
            val yr = b0 * r + b1 * rx1 + b2 * rx2 - a1 * ry1 - a2 * ry2
            rx2 = rx1; rx1 = r; ry2 = ry1; ry1 = yr; x[i + 1] = yr
            i += 2
        }
    }

    private companion object { const val RATE = 48_000.0 }
}

/** Equalizer, bass, stereo width and limiter applied to decoded audio (interleaved stereo floats, -1..1). */
class Dsp {
    val bandFreqs = listOf(60, 230, 910, 3600, 14000)
    private val bands = List(bandFreqs.size) { Biquad() }
    private val bass = Biquad()
    private val treble = Biquad()
    @Volatile private var width = 0f
    @Volatile private var drive = 1f
    @Volatile private var dirty: (() -> Unit)? = null

    /** [levels] are millibels per band; [bassStrength]/[widthStrength] are 0..1000 like Android's effects. */
    fun configure(eqOn: Boolean, levels: List<Int>, bassStrength: Int, widthStrength: Int, style: String) {
        dirty = {
            bands.forEachIndexed { i, b -> b.peak(bandFreqs[i].toDouble(), if (eqOn) levels.getOrElse(i) { 0 } / 100.0 else 0.0, 1.1) }
            bass.shelf(110.0, bassStrength.coerceIn(0, 1000) / 1000.0 * 9.0, high = false)
            treble.shelf(7500.0, if (style == "Bright") 3.5 else 0.0, high = true)
            width = widthStrength.coerceIn(0, 1000) / 1000f
            drive = if (style == "Night") 2.2f else 1f
        }
    }

    fun process(x: FloatArray, frames: Int, gain: Float) {
        dirty?.let { it(); dirty = null }
        bands.forEach { it.run(x, frames) }
        bass.run(x, frames)
        treble.run(x, frames)
        val w = width; val d = drive * gain
        var i = 0
        while (i < frames * 2) {
            var l = x[i]; var r = x[i + 1]
            if (w > 0f) { val m = (l + r) * 0.5f; val s = (l - r) * 0.5f * (1f + w * 1.2f); l = m + s; r = m - s }
            x[i] = limit(l * d); x[i + 1] = limit(r * d)
            i += 2
        }
    }

    /** Transparent below -3 dB, then bends smoothly so boosted audio never clips harshly. */
    private fun limit(v: Float): Float {
        val a = abs(v)
        if (a <= 0.7f) return v
        val o = 0.7f + 0.3f * (1f - 1f / (1f + (a - 0.7f) / 0.3f))
        return if (v < 0) -o else o
    }
}
