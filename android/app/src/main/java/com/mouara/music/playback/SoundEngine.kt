package com.mouara.music.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** Centre frequencies of Mouara's ten equalizer bands. */
val EQ_BANDS = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

/** A room for the spatial effect. [surround] is how much of the ambience is placed around and above the listener. */
class Space(
    val key: String, val size: Float, val t60: Float, val damp: Float, val preMs: Float,
    val early: Float, val late: Float, val surround: Float,
)

val SPACES = listOf(
    Space("off", 0.6f, 0.4f, 7000f, 0f, 0f, 0f, 0f),
    Space("dome", 0.70f, 0.55f, 8500f, 4f, 0.42f, 0.15f, 1f),
    Space("studio", 0.55f, 0.35f, 7500f, 2f, 0.38f, 0.15f, 0.35f),
    Space("room", 0.75f, 0.65f, 6500f, 6f, 0.40f, 0.24f, 0.45f),
    Space("cinema", 1.05f, 0.95f, 4800f, 12f, 0.50f, 0.27f, 0.95f),
    Space("concert", 1.30f, 2.1f, 5200f, 22f, 0.34f, 0.40f, 0.6f),
    Space("stadium", 1.60f, 3.2f, 4000f, 42f, 0.28f, 0.48f, 0.7f),
)

/** Everything the engine needs, immutable: the UI builds a new one, the audio thread glides towards it. */
class SoundParams(
    val on: Boolean = false,
    val bands: FloatArray = FloatArray(EQ_BANDS.size), // dB
    val bass: Float = 0f,       // 0..1
    val clarity: Float = 0f,    // 0..1
    val resonance: Float = 0f,  // 0..1
    val width: Float = 0f,      // 0..1
    val vocal: Float = 0f,      // -1 (karaoke) .. 1 (voice forward)
    val space: String = "off",
    val spaceAmount: Float = 0f, // 0..1
    val orbit: Float = 0f,      // 0..1
    val night: Float = 0f,      // 0..1
    val headphones: Boolean = true,
    // 4.2
    /** Free filters, four numbers each: kind (0 bell, 1 low shelf, 2 high shelf), Hz, dB, Q. */
    val points: FloatArray = FloatArray(0),
    val mono: Boolean = false,
    val balance: Float = 0f,    // -1 left .. 1 right
    val cross: Float = 0f,      // 0..1, each ear hears a little of the other side
) {
    /** Nothing to do: the samples are passed on untouched. */
    val neutral: Boolean
        get() = !on || (bands.all { it == 0f } && bass == 0f && clarity == 0f && resonance == 0f && width == 0f && vocal == 0f &&
            (space == "off" || spaceAmount == 0f) && orbit == 0f && night == 0f && points.indices.none { it % 4 == 2 && points[it] != 0f } && !mono && balance == 0f && cross == 0f)
}

/** Second-order filter, stereo, double precision (31 Hz at 48 kHz needs it). */
internal class Biquad {
    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0; private var a1 = 0.0; private var a2 = 0.0
    private var l1 = 0.0; private var l2 = 0.0; private var r1 = 0.0; private var r2 = 0.0

    private fun set(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) {
        this.b0 = b0 / a0; this.b1 = b1 / a0; this.b2 = b2 / a0; this.a1 = a1 / a0; this.a2 = a2 / a0
    }

    private inline fun design(fs: Int, f: Float, q: Double, block: (c: Double, alpha: Double) -> Unit) {
        val w = 2 * PI * min(f.toDouble(), fs * 0.45) / fs
        block(cos(w), sin(w) / (2 * q))
    }

    fun peak(fs: Int, f: Float, q: Double, db: Float) = design(fs, f, q) { c, al ->
        val a = 10.0.pow(db / 40.0)
        set(1 + al * a, -2 * c, 1 - al * a, 1 + al / a, -2 * c, 1 - al / a)
    }

    fun lowShelf(fs: Int, f: Float, db: Float) = design(fs, f, 0.707) { c, al ->
        val a = 10.0.pow(db / 40.0); val s = 2 * sqrt(a) * al
        set(a * ((a + 1) - (a - 1) * c + s), 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - s),
            (a + 1) + (a - 1) * c + s, -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - s)
    }

    fun highShelf(fs: Int, f: Float, db: Float) = design(fs, f, 0.707) { c, al ->
        val a = 10.0.pow(db / 40.0); val s = 2 * sqrt(a) * al
        set(a * ((a + 1) + (a - 1) * c + s), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - s),
            (a + 1) - (a - 1) * c + s, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - s)
    }

    fun lowPass(fs: Int, f: Float, q: Double = 0.707) = design(fs, f, q) { c, al -> set((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + al, -2 * c, 1 - al) }
    fun highPass(fs: Int, f: Float, q: Double = 0.707) = design(fs, f, q) { c, al -> set((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al) }
    fun bandPass(fs: Int, f: Float, q: Double) = design(fs, f, q) { c, al -> set(al, 0.0, -al, 1 + al, -2 * c, 1 - al) }

    fun left(x: Float): Float { val y = b0 * x + l1; l1 = b1 * x - a1 * y + l2; l2 = b2 * x - a2 * y; return y.toFloat() }
    fun right(x: Float): Float { val y = b0 * x + r1; r1 = b1 * x - a1 * y + r2; r2 = b2 * x - a2 * y; return y.toFloat() }
    fun clear() { l1 = 0.0; l2 = 0.0; r1 = 0.0; r2 = 0.0 }
}

/** Ring buffer read a fixed or fractional number of samples back. */
internal class DelayLine(maxSamples: Int) {
    private val size = Integer.highestOneBit(max(2, maxSamples + 2)) * 2
    private val mask = size - 1
    private val buf = FloatArray(size)
    private var w = 0
    fun push(x: Float) { w = (w + 1) and mask; buf[w] = x }
    fun at(back: Int) = buf[(w - back) and mask]
    fun at(back: Float): Float { val i = back.toInt(); val f = back - i; return at(i) * (1 - f) + at(i + 1) * f }
    fun clear() = buf.fill(0f)
}

/**
 * Mouara's own sound engine: ten-band equalizer, deep bass, resonance, clarity, voice control, spatial rooms, 8D
 * orbit, night mode and a true-peak-safe limiter. Runs on the decoded samples inside the player, so it sounds the
 * same on every phone and never fights with the phone's own effects (Dolby Atmos included).
 *
 * Audio thread only, except [target]. Interleaved stereo floats, -1..1.
 */
class SoundEngine(private val fs: Int) {
    @Volatile var target = SoundParams()

    private val n = EQ_BANDS.size
    private val eq = Array(n) { Biquad() }
    private val eqDb = FloatArray(n)
    private var bass = 0f; private var clarity = 0f; private var resonance = 0f; private var width = 0f
    private var vocal = 0f; private var amount = 0f; private var orbit = 0f; private var night = 0f; private var pre = 1f
    private var head = 1f
    private val pt = Array(MAX_POINTS) { Biquad() }; private val ptDb = FloatArray(MAX_POINTS); private val ptHz = FloatArray(MAX_POINTS) { 1000f }; private val ptQ = FloatArray(MAX_POINTS) { 1f }; private val ptKind = IntArray(MAX_POINTS)
    private var mono = 0f; private var balance = 0f; private var cross = 0f
    private val farL = DelayLine(ms(1f).toInt()); private val farR = DelayLine(ms(1f).toInt()); private var fl = 0f; private var fr = 0f
    private var space = SPACES[0]
    /** 0 = original samples, 1 = processed; glides, so switching anything (and A/B) never clicks. */
    private var wet = 0f

    private val bassShelf = Biquad(); private val bassLow = Biquad(); private val bassBand = Biquad()
    private val airShelf = Biquad(); private val airHigh = Biquad()
    private val body1 = Biquad(); private val body2 = Biquad(); private val body3 = Biquad(); private val warm = Biquad()
    private val voiceHp = Biquad(); private val voiceLp = Biquad()
    private val sideHp = Biquad()

    private fun ms(v: Float) = (v * fs / 1000f)

    // Spatial: crossfeed, surround ambience, early reflections, late reverb.
    private val inL = DelayLine(ms(140f).toInt()); private val inR = DelayLine(ms(140f).toInt())
    private var xl = 0f; private var xr = 0f
    private val ap1 = DelayLine(ms(13f).toInt()); private val ap2 = DelayLine(ms(13f).toInt())
    private val rearL = DelayLine(ms(2f).toInt()); private val rearR = DelayLine(ms(2f).toInt())
    private var shL = 0f; private var shR = 0f
    private val height = Biquad()
    private val tapsL = floatArrayOf(7.1f, 13.7f, 19.3f, 27.1f, 38.9f, 51.7f)
    private val tapsR = floatArrayOf(8.9f, 11.9f, 21.7f, 29.9f, 35.3f, 55.1f)
    private val tapG = floatArrayOf(0.62f, -0.5f, 0.42f, 0.34f, -0.27f, 0.2f)
    private val lens = floatArrayOf(29.7f, 37.1f, 41.1f, 43.7f, 53.3f, 59.9f, 67.1f, 73.9f)
    private val fdn = Array(8) { DelayLine(ms(lens[it] * 1.7f).toInt() + 2) }
    private val fdnLen = IntArray(8); private val fdnGain = FloatArray(8); private val fdnLp = FloatArray(8); private val fdnOut = FloatArray(8)
    private var damp = 0.5f

    // 8D orbit.
    private var angle = 0.0
    private val orbL = DelayLine(ms(2f).toInt()); private val orbR = DelayLine(ms(2f).toInt())
    private var olp = 0f; private var orp = 0f
    private var gL = 1f; private var gR = 1f; private var dL = 0f; private var dR = 0f; private var mL = 0f; private var mR = 0f

    private var env = 0f; private var nightGain = 1f

    // Limiter: sliding minimum of the needed gain, then a box average of the same length, so no peak slips through.
    private val look = max(16, (fs * 0.002f).toInt())
    private val limL = FloatArray(look); private val limR = FloatArray(look)
    private val need = FloatArray(look) { 1f }; private val box = FloatArray(look) { 1f }
    private var li = 0; private var boxSum = look.toDouble(); private var rel = 1f; private var lowest = 1f
    private val release = 1f - exp(-1f / (fs * 0.12f))

    init {
        bassLow.lowPass(fs, 110f); bassBand.bandPass(fs, 190f, 0.7)
        airHigh.highPass(fs, 5200f)
        body1.bandPass(fs, 112f, 2.6); body2.bandPass(fs, 224f, 3.0); body3.bandPass(fs, 2300f, 1.6); warm.lowPass(fs, 3200f)
        voiceHp.highPass(fs, 150f); voiceLp.lowPass(fs, 7800f)
        sideHp.highPass(fs, 220f); height.peak(fs, 7600f, 1.2, 5f)
        room(SPACES[1]); tune(true)
    }

    private fun room(s: Space) {
        space = s
        for (i in 0 until 8) {
            fdnLen[i] = ms(lens[i] * s.size).toInt().coerceAtLeast(8)
            fdnGain[i] = 10f.pow(-3f * (fdnLen[i].toFloat() / fs) / s.t60)
        }
        damp = 1f - exp((-2.0 * PI * s.damp / fs)).toFloat()
    }

    fun reset() {
        (eq.toList() + listOf(bassShelf, bassLow, bassBand, airShelf, airHigh, body1, body2, body3, warm, voiceHp, voiceLp, sideHp, height)).forEach { it.clear() }
        pt.forEach { it.clear() }; farL.clear(); farR.clear(); fl = 0f; fr = 0f
        listOf(inL, inR, ap1, ap2, rearL, rearR, orbL, orbR).forEach { it.clear() }
        fdn.forEach { it.clear() }; fdnLp.fill(0f)
        xl = 0f; xr = 0f; shL = 0f; shR = 0f; olp = 0f; orp = 0f; env = 0f; nightGain = 1f
        limL.fill(0f); limR.fill(0f); need.fill(1f); box.fill(1f); boxSum = look.toDouble(); rel = 1f; lowest = 1f
    }

    private fun glide(cur: Float, to: Float): Float { val v = cur + (to - cur) * 0.08f; return if (abs(v - to) < 0.0004f) to else v }

    /** One control step (every [BLOCK] frames): glide towards [target] and retune only the filters that moved. */
    private fun tune(all: Boolean) {
        val t = target
        val on = !t.neutral
        // While fading out keep the old sound; the settings underneath only have to be right once it is audible.
        if (on || all) {
            var loud = 0f
            for (i in 0 until n) {
                val to = t.bands[i].coerceIn(-15f, 15f)
                val v = if (all || wet == 0f) to else (eqDb[i] + (to - eqDb[i]) * 0.08f).let { if (abs(it - to) < 0.01f) to else it }
                if (v != eqDb[i] || all) {
                    eqDb[i] = v
                    val f = EQ_BANDS[i].toFloat()
                    when (i) { 0 -> eq[i].lowShelf(fs, 44f, v); n - 1 -> eq[i].highShelf(fs, 11500f, v); else -> eq[i].peak(fs, f, 1.35, v) }
                }
                loud = max(loud, v)
            }
            var up = 0f
            for (i in 0 until MAX_POINTS) {
                val there = i * 4 + 3 < t.points.size; val jump = all || wet == 0f || ptDb[i] == 0f
                val db = if (there) t.points[i * 4 + 2].coerceIn(-18f, 18f) else 0f; val hz = if (there) t.points[i * 4 + 1].coerceIn(20f, 20_000f) else ptHz[i]; val q = if (there) t.points[i * 4 + 3].coerceIn(0.2f, 10f) else ptQ[i]; val kind = if (there) t.points[i * 4].toInt() else ptKind[i]
                // Another kind of filter: down to nothing first, then up again as the new one.
                val to = if (kind != ptKind[i] && !jump) 0f else db
                val v = if (all || wet == 0f) to else (ptDb[i] + (to - ptDb[i]) * 0.08f).let { if (abs(it - to) < 0.01f) to else it }
                val f = if (jump) hz else (ptHz[i] * (hz / ptHz[i]).pow(0.12f)).let { if (abs(it - hz) < 0.5f) hz else it }; val w = if (jump) q else (ptQ[i] + (q - ptQ[i]) * 0.12f).let { if (abs(it - q) < 0.005f) q else it }
                val k = if (jump) kind else ptKind[i]
                if (v != ptDb[i] || f != ptHz[i] || w != ptQ[i] || k != ptKind[i] || all) {
                    if (ptDb[i] == 0f && v != 0f) pt[i].clear()
                    ptDb[i] = v; ptHz[i] = f; ptQ[i] = w; ptKind[i] = k
                    when (k) { 1 -> pt[i].lowShelf(fs, f, v); 2 -> pt[i].highShelf(fs, f, v); else -> pt[i].peak(fs, f, w.toDouble(), v) }
                }
                up = max(up, v)
            }
            loud = max(0f, loud) + up
            fun g(cur: Float, to: Float) = if (all || wet == 0f) to else glide(cur, to)
            mono = g(mono, if (t.mono) 1f else 0f); balance = g(balance, t.balance.coerceIn(-1f, 1f)); cross = g(cross, if (t.headphones) t.cross else 0f)
            val b = g(bass, t.bass); if (b != bass || all) { bass = b; bassShelf.lowShelf(fs, 95f, 8.5f * b) }
            val c = g(clarity, t.clarity); if (c != clarity || all) { clarity = c; airShelf.highShelf(fs, 8200f, 4.5f * c) }
            resonance = g(resonance, t.resonance); width = g(width, t.width); vocal = g(vocal, t.vocal)
            orbit = g(orbit, t.orbit); night = g(night, t.night); head = g(head, if (t.headphones) 1f else 0f)
            pre = g(pre, 10f.pow(-(max(0f, loud) * 0.5f + 3f * bass + 1.5f * clarity + 1.5f * resonance) / 20f))
            // A different room: fade the old one out first, then move.
            val want = SPACES.firstOrNull { it.key == t.space } ?: SPACES[0]
            val to = if (want.key == "off") 0f else t.spaceAmount
            if (want.key != "off" && want !== space) {
                if (amount < 0.02f || wet == 0f || all) { room(want); fdn.forEach { it.clear() }; fdnLp.fill(0f); amount = 0f } else amount = glide(amount, 0f)
            } else amount = g(amount, to)
        }
        val w = if (on) 1f else 0f
        wet += (w - wet).coerceIn(-0.05f, 0.05f)
        if (orbit > 0f) {
            angle += 2 * PI * (0.05 + 0.13 * orbit) * BLOCK / fs
            if (angle > 2 * PI) angle -= 2 * PI
        }
    }

    /** Processes [frames] stereo frames of [x] in place. */
    fun process(x: FloatArray, frames: Int) {
        var i = 0
        while (i < frames) {
            val m = min(BLOCK, frames - i)
            val was = wet
            tune(false)
            if (was == 0f && wet == 0f) { i += m; continue } // untouched, bit for bit
            block(x, i, m, was)
            i += m
        }
    }

    private fun block(x: FloatArray, from: Int, m: Int, wetFrom: Float) {
        val sideGain = 1f + 0.9f * width
        val spatial = amount > 0.0005f
        val sur = space.surround * amount
        val earlyG = space.early * amount; val lateG = space.late * amount * 1.15f
        val pre0 = ms(space.preMs)
        val xf = 0.30f * sur * head
        val rear = 0.85f * sur
        val dry = 1f / (1f + 0.35f * amount + 0.16f * xf)
        val lp700 = 1f - exp((-2.0 * PI * 750 / fs)).toFloat()
        val lpFar = 1f - exp((-2.0 * PI * 2100 / fs)).toFloat()
        val itd = ms(0.28f).toInt(); val itdRear = ms(0.55f).toInt()
        val a1 = ms(5.3f).toInt(); val a2 = ms(8.9f).toInt()
        val p0 = pre0.toInt()
        for (q in 0 until 6) {
            tl[q] = (ms(tapsL[q] * space.size) + pre0).toInt().coerceAtMost(maxTap)
            tr[q] = (ms(tapsR[q] * space.size) + pre0).toInt().coerceAtMost(maxTap)
        }

        // Orbit targets for the end of this block; everything in between is interpolated.
        val px = sin(angle).toFloat(); val pz = cos(angle).toFloat()
        val near = 0.5f * (1f + px)
        val tgL = sqrt(1f - 0.86f * near) * 1.12f; val tgR = sqrt(1f - 0.86f * (1f - near)) * 1.12f
        val tdL = max(0f, px) * ms(0.62f); val tdR = max(0f, -px) * ms(0.62f)
        val back = 0.35f * max(0f, -pz)
        val tmL = min(0.92f, 0.85f * max(0f, px) + back); val tmR = min(0.92f, 0.85f * max(0f, -px) + back)

        for (k in 0 until m) {
            val f = k.toFloat() / m
            val at = (from + k) * 2
            val oL = x[at]; val oR = x[at + 1]
            var l = oL * pre; var r = oR * pre

            for (b in 0 until n) if (eqDb[b] != 0f) { l = eq[b].left(l); r = eq[b].right(r) }

            for (b in 0 until MAX_POINTS) if (ptDb[b] != 0f) { l = pt[b].left(l); r = pt[b].right(r) }

            if (bass > 0f) {
                // Real low end, plus its harmonics so small speakers seem to reach lower than they do.
                val deep = tanh(bassLow.left((l + r) * 0.5f) * 3.2f)
                val harm = bassBand.left(deep * abs(deep)) * 0.85f * bass
                l = bassShelf.left(l) + harm; r = bassShelf.right(r) + harm
            }
            if (resonance > 0f) {
                // Wooden body and gentle valve warmth.
                val wl = warm.left(l); val wr = warm.right(r)
                l += resonance * (body1.left(l) * 0.42f + body2.left(l) * 0.34f + body3.left(l) * 0.16f + (tanh(wl * 1.8f + 0.18f) - 0.178f - wl) * 0.30f)
                r += resonance * (body1.right(r) * 0.42f + body2.right(r) * 0.34f + body3.right(r) * 0.16f + (tanh(wr * 1.8f + 0.18f) - 0.178f - wr) * 0.30f)
            }
            if (clarity > 0f) {
                l = airShelf.left(l); r = airShelf.right(r)
                val hl = airHigh.left(l); val hr = airHigh.right(r)
                l += clarity * 0.22f * tanh(hl * 4f); r += clarity * 0.22f * tanh(hr * 4f)
            }
            if (vocal != 0f) {
                val centre = voiceLp.left(voiceHp.left((l + r) * 0.5f))
                if (vocal < 0f) { l += vocal * centre; r += vocal * centre }
                else { val s = (l - r) * 0.5f * vocal * 0.45f; l += centre * 0.75f * vocal - s; r += centre * 0.75f * vocal + s }
            }
            if (width > 0f) {
                val s = sideHp.left((l - r) * 0.5f) * (sideGain - 1f)
                l += s; r -= s
            }
            if (spatial) {
                inL.push(l); inR.push(r)
                // Each ear also hears the opposite speaker, later and duller: moves the sound out of the head.
                xl += (inR.at(itd) - xl) * lp700; xr += (inL.at(itd) - xr) * lp700
                var sl = (l + xl * xf) * dry; var sr = (r + xr * xf) * dry
                // Ambience (what differs between the channels) is spread out and placed behind and above.
                val amb = height.left((l - r) * 0.5f)
                val u1 = amb - 0.6f * ap1.at(a1); val v1 = 0.6f * u1 + ap1.at(a1); ap1.push(u1)
                val u2 = amb - 0.6f * ap2.at(a2); val v2 = 0.6f * u2 + ap2.at(a2); ap2.push(u2)
                rearL.push(v1); rearR.push(-v2)
                shL += (rearR.at(itdRear) - shL) * lpFar; shR += (rearL.at(itdRear) - shR) * lpFar
                sl += rear * (v1 + 0.5f * shL); sr += rear * (-v2 + 0.5f * shR)
                // First reflections of the walls.
                var el = 0f; var er = 0f
                for (q in 0 until 6) {
                    el += tapG[q] * inR.at(tl[q])
                    er += tapG[q] * inL.at(tr[q])
                }
                sl += earlyG * el; sr += earlyG * er
                // The tail of the room.
                val feedIn = (inL.at(p0) + inR.at(p0)) * 0.35f + el * 0.12f
                val feedSide = (inL.at(p0) - inR.at(p0)) * 0.35f
                var sum = 0f
                for (q in 0 until 8) {
                    val o = fdn[q].at(fdnLen[q])
                    fdnLp[q] += (o - fdnLp[q]) * damp
                    val g = fdnLp[q] * fdnGain[q]
                    fdnOut[q] = g; sum += g
                }
                sum *= 0.25f
                for (q in 0 until 8) fdn[q].push(fdnOut[q] - sum + (if (q and 1 == 0) feedIn + feedSide else feedIn - feedSide) + 1e-18f)
                sl += lateG * (fdnOut[0] - fdnOut[2] + fdnOut[4] - fdnOut[6]) * 0.7f
                sr += lateG * (fdnOut[1] - fdnOut[3] + fdnOut[5] - fdnOut[7]) * 0.7f
                l = sl; r = sr
            }
            if (orbit > 0f) {
                val mid = (l + r) * 0.5f; val s = (l - r) * 0.5f * 0.45f
                orbL.push(mid + s); orbR.push(mid - s)
                val a = orbL.at(dL + (tdL - dL) * f); val c = orbR.at(dR + (tdR - dR) * f)
                olp += (a - olp) * lpFar; orp += (c - orp) * lpFar
                val ml = mL + (tmL - mL) * f; val mr = mR + (tmR - mR) * f
                val ol = (a + (olp - a) * ml) * (gL + (tgL - gL) * f); val or = (c + (orp - c) * mr) * (gR + (tgR - gR) * f)
                val o = min(1f, orbit * 4f)
                l += (ol - l) * o; r += (or - r) * o
            }
            if (night > 0f) {
                val p = max(abs(l), abs(r))
                env += (p - env) * (if (p > env) nightUp else nightDown)
                if (k and 15 == 0) {
                    val db = 20f * log10(env + 1e-5f)
                    val cut = if (db > -30f) (db + 30f) * 0.62f else 0f
                    nightGain = 10f.pow((13f - cut) * night / 20f)
                }
                l *= nightGain; r *= nightGain
            }

            if (cross > 0f) {
                // As from speakers: the other side comes a little later, and without its high notes.
                farL.push(l); farR.push(r); fl += (farR.at(itd) - fl) * lp700; fr += (farL.at(itd) - fr) * lp700
                val c = 0.55f * cross; val keep = 1f / (1f + 0.6f * c); l = (l + fl * c) * keep; r = (r + fr * c) * keep
            }
            if (mono > 0f) { val mid = (l + r) * 0.5f; l += (mid - l) * mono; r += (mid - r) * mono }
            if (balance > 0f) l *= 1f - balance else if (balance < 0f) r *= 1f + balance

            // Limiter.
            val p = max(abs(l), abs(r))
            val want = if (p > CEIL) CEIL / p else 1f
            val old = need[li]
            need[li] = want
            if (want <= lowest) lowest = want
            else if (old <= lowest) { var mn = 1f; for (v in need) if (v < mn) mn = v; lowest = mn }
            rel = if (lowest < rel) lowest else rel + (lowest - rel) * release
            boxSum += rel - box[li]; box[li] = rel
            val gain = (boxSum / look).toFloat()
            val outL = limL[li] * gain; val outR = limR[li] * gain
            limL[li] = l; limR[li] = r
            li = if (li + 1 == look) 0 else li + 1

            val wv = wetFrom + (wet - wetFrom) * f
            x[at] = if (wv >= 1f) outL else oL + (outL - oL) * wv
            x[at + 1] = if (wv >= 1f) outR else oR + (outR - oR) * wv
        }
        gL = tgL; gR = tgR; dL = tdL; dR = tdR; mL = tmL; mR = tmR
    }

    private val maxTap = ms(139f).toInt()
    private val tl = IntArray(6); private val tr = IntArray(6)
    private val nightUp = 1f - exp(-1f / (fs * 0.004f))
    private val nightDown = 1f - exp(-1f / (fs * 0.35f))

    companion object {
        const val BLOCK = 64
        const val MAX_POINTS = 10
        const val CEIL = 0.97f
    }
}
