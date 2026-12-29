package com.mouara.music.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Saving battery. [on] says whether it is time to; each switch says what then rests. Whoever does the work asks [rests].
 * What costs nothing to save (nobody sees the screen while it is off) is always saved, without any switch.
 */
object Eco {
    val mode = str("eco_mode", "auto")        // off | auto | on
    val below = int("eco_below", 20)          // %, for "auto"
    val screen = bool("eco_screen", true)     // 60 Hz
    val net = bool("eco_net", true)           // whole songs at once, the gang's line only while it is used, saving less often
    val island = bool("eco_island", true)
    val sensors = bool("eco_sensors", true)   // shake and turn over
    /** The phone's sound chip decodes by itself while the screen is off. Off to begin with: not every phone does it well. */
    val chip = bool("eco_chip", false)
    val prefs: List<Pref<*>> get() = listOf(mode, below, screen, net, island, sensors, chip)

    val on = MutableStateFlow(false)
    val quiet: Boolean get() = rests(net)

    fun rests(p: Pref<Boolean>): Boolean = on.value && p.value
    fun resting(p: Pref<Boolean>): Flow<Boolean> = combine(on, p.flow) { a, b -> a && b }.distinctUntilChanged()

    internal fun decide(mode: String, below: Int, battery: Int, charging: Boolean, saver: Boolean): Boolean = when (mode) {
        "on" -> true
        "off" -> false
        else -> !charging && (saver || battery in 0..below)
    }
}

/**
 * How much music costs on this very phone, with saving and without: every percent the battery loses while music plays is
 * put down with the time it took. No guesses, so it stays empty until there is something to say.
 */
object EcoMeter {
    private val saveMs = long("eco_m_save_ms", 0); private val savePct = int("eco_m_save_pct", 0)
    private val fullMs = long("eco_m_full_ms", 0); private val fullPct = int("eco_m_full_pct", 0)
    val prefs: List<Pref<*>> get() = listOf(saveMs, savePct, fullMs, fullPct)

    /** Percent an hour; null while less than an hour has been measured. */
    fun rate(saving: Boolean): Float? {
        val ms = if (saving) saveMs.value else fullMs.value; val p = if (saving) savePct.value else fullPct.value
        return if (ms < 3600_000L || p < 2) null else p * 3600_000f / ms
    }

    private var level = -1
    private var at = 0L
    private var saving = false

    /** Told of every change. A stretch only counts when music played on battery from one percent to the next, all in one mode. */
    @Synchronized fun feed(battery: Int, charging: Boolean, playing: Boolean, eco: Boolean, now: Long) {
        if (battery < 0) return
        if (charging || !playing || eco != saving || battery > level && level >= 0) { level = if (charging || !playing) -1 else battery; at = 0; saving = eco; return }
        if (level < 0) { level = battery; at = 0; return }
        if (battery == level) return
        // The first percent had begun before anybody looked.
        if (at > 0) add(level - battery, now - at)
        level = battery; at = now
    }

    private fun add(pct: Int, ms: Long) {
        val m = if (saving) saveMs else fullMs; val p = if (saving) savePct else fullPct
        // Old habits fade: an update or an older battery shows after a while.
        if (m.value > 40 * 3600_000L) { m.value /= 2; p.value /= 2 }
        m.value += ms; p.value += pct
    }

    fun forget() { prefs.forEach { it.reset() }; level = -1; at = 0 }
}
