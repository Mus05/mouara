package com.mouara.music.playback

import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import kotlinx.coroutines.flow.MutableStateFlow

/** Equalizer and sound styles. On PC these drive Mouara's own [Dsp] instead of Android's audio effects. */
object AudioFx {
    /** Band centre frequencies in Hz, and the level range in millibels. */
    val bands = MutableStateFlow(listOf(60, 230, 910, 3600, 14000))
    val range = MutableStateFlow(-1500 to 1500)
    val levels = MutableStateFlow(List(5) { 0 })
    val available = MutableStateFlow(true)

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

    private fun savedLevels(): List<Int> {
        val n = bands.value.size
        val raw = Prefs.eqBands.value.split(",").mapNotNull { it.toIntOrNull() }
        return if (raw.size == n) raw else List(n) { 0 }
    }

    fun applyAll() {
        levels.value = savedLevels()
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
        applyStyle()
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
        PlayerConn.engine.dsp.configure(
            eqOn = Prefs.eqEnabled.value,
            levels = levels.value,
            bassStrength = if (s == "Warm") 450 else Prefs.bassBoost.value,
            widthStrength = if (s == "Spatial") 850 else Prefs.virtualizer.value,
            style = s,
        )
    }

    fun setBass(v: Int) { Prefs.bassBoost.value = v; applyStyle() }
    fun setVirtualizer(v: Int) { Prefs.virtualizer.value = v; applyStyle() }
}
