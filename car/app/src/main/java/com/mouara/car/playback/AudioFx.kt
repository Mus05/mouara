package com.mouara.car.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import com.mouara.car.core.Prefs
import com.mouara.car.core.tr
import kotlinx.coroutines.flow.MutableStateFlow

/** Equalizer, bass, spatial and "sound styles" on the player's audio session. */
object AudioFx {
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    private var loud: LoudnessEnhancer? = null
    var sessionId = 0
        private set

    /** Band centre frequencies in Hz, and the level range in millibels. */
    val bands = MutableStateFlow(listOf(60, 230, 910, 3600, 14000))
    val range = MutableStateFlow(-1500 to 1500)
    val levels = MutableStateFlow(List(5) { 0 })
    val available = MutableStateFlow(false)

    /** Relative curves (-1..1) stretched over however many bands the phone has. */
    val presets: Map<String, List<Float>> = linkedMapOf(
        "Flat" to listOf(0f, 0f, 0f, 0f, 0f),
        "Acoustic" to listOf(0.3f, 0.15f, 0.1f, 0.25f, 0.3f),
        "Bass" to listOf(0.65f, 0.4f, 0f, -0.05f, 0f),
        "Vocal" to listOf(-0.15f, 0.05f, 0.4f, 0.3f, 0.05f),
        "Pop" to listOf(-0.05f, 0.25f, 0.35f, 0.15f, -0.05f),
        "Rock" to listOf(0.4f, 0.2f, -0.1f, 0.2f, 0.4f),
        "Electronic" to listOf(0.5f, 0.3f, 0f, 0.25f, 0.45f),
        "Hip-Hop" to listOf(0.55f, 0.35f, 0f, 0.1f, 0.25f),
        "Classical" to listOf(0.3f, 0.15f, -0.1f, 0.15f, 0.3f),
        "Late Night" to listOf(0.1f, 0.05f, 0.15f, 0.1f, -0.1f),
        "Treble" to listOf(-0.1f, -0.05f, 0.05f, 0.35f, 0.55f),
    )
    val styles = listOf("Normal", "Warm", "Bright", "Spatial", "Night")

    fun presetLabel(k: String) = when (k) {
        "Flat" -> tr("Rata", "Flat"); "Late Night" -> tr("Lewat malam", "Late Night"); "Classical" -> tr("Klasik", "Classical")
        "Treble" -> tr("Treble", "Treble"); "Vocal" -> tr("Vokal", "Vocal"); "Custom" -> tr("Sendiri", "Custom"); else -> k
    }

    fun styleLabel(k: String) = when (k) {
        "Warm" -> tr("Hangat", "Warm"); "Bright" -> tr("Terang", "Bright"); "Spatial" -> tr("Ruang", "Spatial")
        "Night" -> tr("Malam", "Night"); else -> k
    }

    fun attach(session: Int) {
        if (session == 0 || session == sessionId) return
        release()
        sessionId = session
        runCatching {
            eq = Equalizer(0, session).also { e ->
                val n = e.numberOfBands.toInt()
                bands.value = (0 until n).map { e.getCenterFreq(it.toShort()) / 1000 }
                val r = e.bandLevelRange
                range.value = r[0].toInt() to r[1].toInt()
            }
            bass = runCatching { BassBoost(0, session) }.getOrNull()
            virt = runCatching { Virtualizer(0, session) }.getOrNull()
            loud = runCatching { LoudnessEnhancer(session) }.getOrNull()
            available.value = true
        }.onFailure { available.value = false }
        applyAll()
    }

    fun release() {
        listOf(eq, bass, virt, loud).forEach { runCatching { it?.release() } }
        eq = null; bass = null; virt = null; loud = null; sessionId = 0
    }

    private fun savedLevels(): List<Int> {
        val n = bands.value.size
        val raw = Prefs.eqBands.value.split(",").mapNotNull { it.toIntOrNull() }
        return if (raw.size == n) raw else List(n) { 0 }
    }

    fun applyAll() {
        levels.value = savedLevels()
        val on = Prefs.eqEnabled.value
        eq?.let { e ->
            runCatching {
                e.enabled = on
                levels.value.forEachIndexed { i, l -> e.setBandLevel(i.toShort(), l.toShort()) }
            }
        }
        applyStyle()
    }

    fun setEnabled(on: Boolean) { Prefs.eqEnabled.value = on; applyAll() }

    fun setBand(i: Int, level: Int) {
        val l = levels.value.toMutableList()
        if (i !in l.indices) return
        l[i] = level.coerceIn(range.value.first, range.value.second)
        levels.value = l
        Prefs.eqBands.value = l.joinToString(",")
        Prefs.eqPreset.value = "Custom"
        if (!Prefs.eqEnabled.value) Prefs.eqEnabled.value = true
        runCatching { eq?.enabled = true; eq?.setBandLevel(i.toShort(), l[i].toShort()) }
    }

    fun applyPreset(name: String) {
        val p = presets[name] ?: return
        val n = bands.value.size
        val max = range.value.second
        val l = List(n) { i ->
            val x = if (n == 1) 0f else i * (p.size - 1f) / (n - 1f)
            val a = p[x.toInt().coerceAtMost(p.size - 1)]
            val b = p[(x.toInt() + 1).coerceAtMost(p.size - 1)]
            ((a + (b - a) * (x - x.toInt())) * max).toInt()
        }
        Prefs.eqBands.value = l.joinToString(",")
        Prefs.eqPreset.value = name
        Prefs.eqEnabled.value = name != "Flat"
        applyAll()
    }

    fun setStyle(s: String) { Prefs.soundStyle.value = s; applyStyle() }

    private fun applyStyle() {
        val s = Prefs.soundStyle.value
        runCatching {
            bass?.apply {
                val strength = when (s) { "Warm" -> 450; else -> Prefs.bassBoost.value }
                enabled = strength > 0
                if (strengthSupported) setStrength(strength.coerceIn(0, 1000).toShort())
            }
            virt?.apply {
                val strength = when (s) { "Spatial" -> 850; else -> Prefs.virtualizer.value }
                enabled = strength > 0
                if (strengthSupported) setStrength(strength.coerceIn(0, 1000).toShort())
            }
            loud?.apply {
                val gain = when (s) { "Bright" -> 350; "Night" -> 900; else -> 0 }
                enabled = gain > 0
                setTargetGain(gain)
            }
        }
    }

    fun setBass(v: Int) { Prefs.bassBoost.value = v; applyStyle() }
    fun setVirtualizer(v: Int) { Prefs.virtualizer.value = v; applyStyle() }
}
