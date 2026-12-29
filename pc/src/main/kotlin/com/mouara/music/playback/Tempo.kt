package com.mouara.music.playback

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Plays faster or slower without changing the pitch, and higher or lower without changing the length. Short pieces of the
 * sound are laid over each other where they match best (WSOLA), then read faster or slower for the pitch. At 1x / 1x it
 * is not there at all: what goes in comes out untouched. One thread.
 */
class Tempo(private val rate: Int) {
    /** Wanted by the user; taken up with the next piece. */
    @Volatile var speed = 1f
    @Volatile var pitch = 1f

    private var stretch = 1.0
    private var read = 1.0
    private var live = false

    // Stereo frames waiting to be used.
    private var inBuf = FloatArray(rate)
    private var inFrames = 0
    // Stretched, waiting to be read at the speed of the pitch.
    private var midBuf = FloatArray(rate)
    private var midFrames = 0
    private var midAt = 1.0
    private val overlap = rate * 8 / 1000
    private val tail = FloatArray(overlap * 2)
    private var hasTail = false
    private var part = 0.0
    private var piece = 0
    private var seek = 0

    var out = FloatArray(rate); private set

    val active: Boolean get() = live
    /** Music that went in and has not come out yet, in milliseconds of the song. */
    val pendingMs: Long get() = if (!live) 0L else ((inFrames + (if (hasTail) overlap else 0) + midFrames * stretch) * 1000 / rate).toLong()

    fun reset() { inFrames = 0; midFrames = 0; midAt = 1.0; hasTail = false; part = 0.0; live = false }

    /** Takes [frames] of [a] and returns how many frames are in [out] now, or -1: use [a] itself. */
    fun process(a: FloatArray, frames: Int): Int {
        val s = speed.coerceIn(0.5f, 2f).toDouble(); val p = pitch.coerceIn(0.5f, 2f).toDouble()
        if (s == 1.0 && p == 1.0) {
            if (!live) return -1
            return leave(a, frames)
        }
        if (!live || stretch != s / p || read != p) {
            live = true; stretch = s / p; read = p
            // Longer pieces when slowing down, shorter when hurrying: like SoundTouch's rule of thumb.
            piece = (rate * (125.0 - 50.0 * stretch).coerceIn(50.0, 100.0) / 1000).toInt()
            seek = (rate * (28.0 - 6.0 * stretch).coerceIn(14.0, 25.0) / 1000).toInt()
        }
        push(a, frames)
        while (step()) { /* as long as there is enough to choose from */ }
        return pull()
    }

    private fun push(a: FloatArray, frames: Int) {
        if ((inFrames + frames) * 2 > inBuf.size) inBuf = inBuf.copyOf((inFrames + frames) * 3)
        System.arraycopy(a, 0, inBuf, inFrames * 2, frames * 2); inFrames += frames
    }

    private fun drop(frames: Int) {
        val n = frames.coerceAtMost(inFrames)
        System.arraycopy(inBuf, n * 2, inBuf, 0, (inFrames - n) * 2); inFrames -= n
    }

    private fun emit(a: FloatArray, from: Int, frames: Int) {
        if ((midFrames + frames) * 2 > midBuf.size) midBuf = midBuf.copyOf((midFrames + frames) * 3)
        System.arraycopy(a, from * 2, midBuf, midFrames * 2, frames * 2); midFrames += frames
    }

    /** The end of the last piece melts into the music at [at]. */
    private fun melt(at: Int) {
        if ((midFrames + overlap) * 2 > midBuf.size) midBuf = midBuf.copyOf((midFrames + overlap) * 3)
        for (i in 0 until overlap) { val k = i / overlap.toFloat(); for (ch in 0..1) midBuf[(midFrames + i) * 2 + ch] = tail[i * 2 + ch] * (1 - k) + inBuf[(at + i) * 2 + ch] * k }
        midFrames += overlap
    }

    private fun step(): Boolean {
        val go = stretch * (piece - overlap)
        val need = maxOf((go + part).toInt() + overlap, piece) + seek
        if (inFrames < need) return false
        val at = if (hasTail) best() else 0
        if (hasTail) melt(at) else emit(inBuf, 0, overlap)
        emit(inBuf, at + overlap, piece - 2 * overlap)
        System.arraycopy(inBuf, (at + piece - overlap) * 2, tail, 0, overlap * 2); hasTail = true
        part += go; val n = part.toInt(); part -= n
        drop(n)
        return true
    }

    /** Where the coming music is most like the end of the last piece. Coarse first, then every frame around the best. */
    private fun best(): Int {
        var top = -2.0; var where = 0
        var i = 0
        while (i < seek) { val v = like(i, 4); if (v > top) { top = v; where = i }; i += 6 }
        val from = (where - 6).coerceAtLeast(0); val to = (where + 6).coerceAtMost(seek - 1); top = -2.0
        for (j in from..to) { val v = like(j, 1); if (v > top) { top = v; where = j } }
        return where
    }

    private fun like(at: Int, every: Int): Double {
        var dot = 0.0; var e = 1e-9; var t = 1e-9; var i = 0
        while (i < overlap) {
            val a = tail[i * 2] + tail[i * 2 + 1]; val b = inBuf[(at + i) * 2] + inBuf[(at + i) * 2 + 1]
            dot += a * b; e += b * b; t += a * a; i += every
        }
        return dot / sqrt(e * t)
    }

    private fun room(frames: Int) { if (frames * 2 > out.size) out = FloatArray(frames * 3) }

    /** Reads what was stretched at the speed of the pitch, with a curve through four neighbours. */
    private fun pull(): Int {
        if (abs(read - 1.0) < 1e-6) { room(midFrames); System.arraycopy(midBuf, 0, out, 0, midFrames * 2); return midFrames.also { midFrames = 0; midAt = 1.0 } }
        room((midFrames / read).toInt() + 4)
        var n = 0
        while (midAt + 2 < midFrames) {
            val i = midAt.toInt(); val f = (midAt - i).toFloat()
            for (ch in 0..1) {
                val a = midBuf[(i - 1) * 2 + ch]; val b = midBuf[i * 2 + ch]; val c = midBuf[(i + 1) * 2 + ch]; val d = midBuf[(i + 2) * 2 + ch]
                out[n * 2 + ch] = b + 0.5f * f * (c - a + f * (2f * a - 5f * b + 4f * c - d + f * (3f * (b - c) + d - a)))
            }
            n++; midAt += read
        }
        val used = (midAt.toInt() - 1).coerceIn(0, midFrames)
        System.arraycopy(midBuf, used * 2, midBuf, 0, (midFrames - used) * 2); midFrames -= used; midAt -= used
        return n
    }

    /** Back to normal: what is still waiting comes out, and from then on the music passes by untouched. */
    private fun leave(a: FloatArray, frames: Int): Int {
        push(a, frames)
        if (hasTail && inFrames >= overlap + seek) { val at = best(); melt(at); drop(at + overlap) }
        emit(inBuf, 0, inFrames)
        read = 1.0
        val n = pull()
        reset()
        return n
    }
}
