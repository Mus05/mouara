package com.mouara.music.playback

import com.mouara.music.core.Net
import com.mouara.music.core.Opt
import com.mouara.music.core.Pref
import com.mouara.music.core.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/** One free filter: a bell (0), a low shelf (1) or a high shelf (2). */
@Serializable
data class EqPoint(val kind: Int = 0, val hz: Float = 1000f, val db: Float = 0f, val q: Float = 1f, val on: Boolean = true) {
    companion object {
        private val type = ListSerializer(serializer())
        fun read(s: String): List<EqPoint> = if (s.isBlank()) emptyList() else runCatching { Net.json.decodeFromString(type, s) }.getOrDefault(emptyList()).filter { it.hz in 10f..24_000f && it.q > 0f && abs(it.db) <= 30f }.take(SoundEngine.MAX_POINTS)
        fun write(l: List<EqPoint>): String = if (l.isEmpty()) "" else Net.json.encodeToString(type, l)
        /** Where a listener begins: five places spread over what can be heard. */
        val start get() = listOf(EqPoint(1, 80f), EqPoint(0, 250f), EqPoint(0, 1000f), EqPoint(0, 3500f), EqPoint(2, 10_000f))
    }
}

/** The whole sound as it stands: to come back to it, to compare two, or to keep one for each device. */
@Serializable
data class SoundShot(val values: Map<String, String>) {
    companion object {
        private val prefs: List<Pref<*>> get() = listOf(Prefs.eqEnabled, Prefs.eqBands10, Prefs.eqPreset, Prefs.soundStyle, Prefs.bassBoost, Prefs.virtualizer, Prefs.fxOn, Prefs.fxSpace, Prefs.fxSpaceAmount, Prefs.fxClarity, Prefs.fxResonance, Prefs.fxVocal, Prefs.fxOrbit, Prefs.fxNight) + Opt.sound
        fun take() = SoundShot(prefs.associate { it.key to it.raw() })
        private val type = MapSerializer(String.serializer(), serializer())

        fun all(): Map<String, SoundShot> = runCatching { Net.json.decodeFromString(type, Opt.deviceSounds.value) }.getOrDefault(emptyMap())
        /** Music moved from one device to another ([from] may be long gone: it is the last one known). */
        fun moved(from: String?, to: String?) {
            if (to == null || from == to) return
            Opt.lastDevice.value = to
            if (!Opt.soundByDevice.value) return
            val m = LinkedHashMap(all()); if (!from.isNullOrEmpty()) { m.remove(from); m[from] = take() }
            while (m.size > 20) m.remove(m.keys.first())
            Opt.deviceSounds.value = Net.json.encodeToString(type, m)
            // A device seen for the first time begins with what is heard now.
            m[to]?.use()
        }
    }

    fun use() { prefs.forEach { p -> values[p.key]?.let { if (it != p.raw()) p.setRaw(it) } }; AudioFx.reload() }
}

/** The two sounds being compared on the sound page. */
object Compare {
    val slots = MutableStateFlow<List<SoundShot?>>(listOf(null, null))
    val at = MutableStateFlow(-1)
    /** Once A and B are kept a tap goes from one to the other; what was changed meanwhile stays with the one it was changed in. */
    fun tap(i: Int) {
        val s = slots.value.toMutableList(); val now = at.value
        if (now >= 0 && now != i) s[now] = SoundShot.take()
        if (s[i] == null) s[i] = SoundShot.take() else if (now != i) s[i]!!.use()
        slots.value = s; at.value = i
    }
    fun clear() { slots.value = listOf(null, null); at.value = -1 }
}

/** How loud the sound leaves Mouara: the average of the last moments and the highest peak, in dB below full scale. */
object Meter {
    @Volatile var watching = 0
    @Volatile var level = -90f; private set
    @Volatile var peak = -90f; private set
    private var power = 0.0
    fun feed(x: FloatArray, frames: Int) {
        var sum = 0.0; var top = 0f
        for (i in 0 until frames * 2) { val v = x[i]; sum += v * v; top = max(top, abs(v)) }
        // About 0.4 seconds, as long as an ear needs to judge.
        val a = (frames / 19_200.0).coerceAtMost(1.0); power += (sum / (frames * 2).coerceAtLeast(1) - power) * a
        level = (20 * log10(sqrt(power) + 1e-5)).toFloat(); val p = 20 * log10(top + 1e-5f); peak = if (p > peak) p else (peak - frames / 48_000f * 12f).coerceAtLeast(p)
    }
}

/** Settings made by the AutoEq project, or by programs that write the same way. */
object AutoEq {
    class Found(val bands: List<Float>?, val points: List<EqPoint>, val name: String)

    fun read(text: String, name: String = "AutoEq"): Found? {
        val pts = Regex("Filter\\s*\\d*\\s*:\\s*ON\\s+(PK|PEQ|LSC|LS|LSQ|HSC|HS|HSQ)\\s+Fc\\s+([\\d.,]+)\\s*Hz\\s+Gain\\s+(-?[\\d.,]+)\\s*dB(?:\\s+Q\\s+([\\d.,]+))?", RegexOption.IGNORE_CASE).findAll(text).mapNotNull { m ->
            fun n(i: Int) = m.groupValues[i].replace(',', '.').toFloatOrNull()
            EqPoint(when (m.groupValues[1].uppercase().first()) { 'L' -> 1; 'H' -> 2; else -> 0 }, n(2) ?: return@mapNotNull null, n(3) ?: return@mapNotNull null, n(4) ?: 0.71f)
        }.filter { it.hz in 10f..24_000f && abs(it.db) <= 30f }.take(SoundEngine.MAX_POINTS).toList()
        if (pts.isNotEmpty()) return Found(null, pts, name)
        val line = Regex("GraphicEQ\\s*:(.*)", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1) ?: return null
        val curve = line.split(';').mapNotNull { p -> val (f, g) = p.trim().split(Regex("\\s+")).takeIf { it.size == 2 } ?: return@mapNotNull null; (f.toFloatOrNull() ?: return@mapNotNull null) to (g.toFloatOrNull() ?: return@mapNotNull null) }.sortedBy { it.first }
        if (curve.size < 5) return null
        // Such curves lie wholly below zero to leave room; only their shape counts here.
        val raw = EQ_BANDS.map { at(curve, it.toFloat()) }; val mid = raw.sorted()[raw.size / 2]
        return Found(raw.map { (Math.round((it - mid) * 2) / 2f).coerceIn(-AudioFx.RANGE, AudioFx.RANGE) }, emptyList(), name)
    }

    /** Between two points of [curve], evenly over the octaves. */
    internal fun at(curve: List<Pair<Float, Float>>, hz: Float): Float {
        val i = curve.indexOfFirst { it.first >= hz }; if (i < 0) return curve.last().second; if (i == 0) return curve.first().second
        val (f0, g0) = curve[i - 1]; val (f1, g1) = curve[i]; return if (f1 == f0) g1 else g0 + (g1 - g0) * (ln(hz / f0) / ln(f1 / f0))
    }
}

/**
 * A rough check of how one hears with these headphones, made into an equalizer. No medical test: neither the phone nor the
 * headphones are measured, so only the differences between the notes count.
 */
object Hearing {
    val notes = listOf(125, 250, 500, 1000, 2000, 4000, 8000, 12000)
    /** What an ordinary ear needs more or less than at 1 kHz (ISO 389-7, dB). */
    private val usual = listOf(19.7f, 8.8f, 2.0f, 0f, -3.7f, -7.8f, 10.2f, 9.8f)

    /** [heard]: the level (dB below full scale) at which each note was first heard; null when it never was. */
    fun bands(heard: List<Float?>): List<Float> {
        val off = notes.indices.map { i -> (heard.getOrNull(i) ?: -8f) - usual[i] }; val mid = off.sorted().let { (it[it.size / 2] + it[(it.size - 1) / 2]) / 2 }
        // Half of what is missing: as much as helps without tiring.
        val want = notes.indices.map { i -> notes[i].toFloat() to ((off[i] - mid) * 0.5f).coerceIn(-3f, 9f) }
        return EQ_BANDS.map { Math.round(AutoEq.at(want, it.toFloat()) * 2) / 2f }
    }
}
