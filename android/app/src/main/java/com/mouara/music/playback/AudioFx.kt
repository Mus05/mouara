package com.mouara.music.playback

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.Handler
import android.os.Looper
import com.mouara.music.App
import com.mouara.music.core.Net
import com.mouara.music.core.Opt
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable

@Serializable
data class SavedEq(val name: String, val bands: List<Float>, val points: List<EqPoint> = emptyList())

/**
 * The sound settings, from the UI to [SoundEngine]. Since 2.0 Mouara does its own processing instead of using the
 * phone's effects, which differ from maker to maker and are often missing.
 */
object AudioFx {
    val processor = SoundProcessor()
    var sessionId = 0
        private set

    val bands: List<Int> = EQ_BANDS.toList()
    const val RANGE = 12f
    /** The ten band levels in dB. */
    val levels = MutableStateFlow(List(EQ_BANDS.size) { 0f })
    val saved = MutableStateFlow<List<SavedEq>>(emptyList())
    /** Free filters next to the ten bands: up to [SoundEngine.MAX_POINTS]. */
    val points = MutableStateFlow<List<EqPoint>>(emptyList())
    fun setPoints(l: List<EqPoint>) { load(); points.value = l.take(SoundEngine.MAX_POINTS); Opt.eqPoints.value = EqPoint.write(points.value); if (l.isNotEmpty()) { Prefs.eqEnabled.value = true; Prefs.fxOn.value = true }; apply() }
    /** Ten bands that did not come from one of the presets here (AutoEq, a code, the hearing check). */
    fun setBands(l: List<Float>, name: String = "Custom") { load(); store(List(EQ_BANDS.size) { l.getOrElse(it) { 0f }.coerceIn(-RANGE, RANGE) }, name); Prefs.eqEnabled.value = true; Prefs.fxOn.value = true; apply() }
    /** True while the "original" button is held. */
    val bypass = MutableStateFlow(false)
    /** What the sound goes to now: decides how the spatial effect is built. */
    val headphones = MutableStateFlow(false)
    /** How loud the singer is while the karaoke screen is open (-100..0); null leaves it to the settings. */
    val voice = MutableStateFlow<Int?>(null)

    //                                  31   62  125  250  500   1k   2k   4k   8k  16k
    val presets: Map<String, FloatArray> = linkedMapOf(
        "Flat" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Bass" to floatArrayOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Deep Bass" to floatArrayOf(9f, 7.5f, 4.5f, 1f, -1.5f, -1f, 0f, 1f, 2f, 2f),
        "Less Bass" to floatArrayOf(-7f, -5f, -3.5f, -1.5f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Treble" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0.5f, 2f, 3.5f, 5f, 6f),
        "Vocal" to floatArrayOf(-3f, -2.5f, -1.5f, 1f, 3f, 4f, 3.5f, 2f, 0.5f, -0.5f),
        "Pop" to floatArrayOf(-1f, 0.5f, 2f, 3f, 2.5f, 1f, 0f, 0.5f, 1.5f, 2f),
        "Rock" to floatArrayOf(5f, 4f, 2.5f, 0.5f, -1.5f, -1f, 1f, 3f, 4f, 4.5f),
        "Metal" to floatArrayOf(4f, 4.5f, 3f, -1f, -3f, -2f, 1.5f, 4f, 4.5f, 3.5f),
        "Hip-Hop" to floatArrayOf(6f, 5.5f, 3f, 2f, -1f, -0.5f, 1f, 0.5f, 2f, 3f),
        "R&B" to floatArrayOf(4f, 6f, 4.5f, 1f, -1.5f, -1f, 1.5f, 2f, 2.5f, 3f),
        "Electronic" to floatArrayOf(5.5f, 5f, 2f, 0f, -2f, 1f, 1f, 2f, 4.5f, 5f),
        "Dance" to floatArrayOf(6f, 6.5f, 3.5f, 0f, 1f, 2.5f, 3.5f, 3f, 2.5f, 1f),
        "K-Pop" to floatArrayOf(3.5f, 4f, 2f, 0f, -0.5f, 1.5f, 3f, 3.5f, 3.5f, 4f),
        "Ballad" to floatArrayOf(1f, 1.5f, 2f, 1.5f, 1f, 2f, 2.5f, 2f, 1.5f, 1.5f),
        "Dangdut" to floatArrayOf(3f, 5.5f, 5f, 1.5f, -1f, 1f, 3f, 3f, 2f, 2f),
        "Nasyid" to floatArrayOf(-2f, -1f, 1f, 2.5f, 3f, 3f, 2.5f, 2f, 2f, 1.5f),
        "Jazz" to floatArrayOf(3f, 2.5f, 1f, 1.5f, -1f, -1f, 0f, 1.5f, 2.5f, 3f),
        "Acoustic" to floatArrayOf(3.5f, 3.5f, 2.5f, 0.5f, 1f, 1f, 2.5f, 3f, 2.5f, 1.5f),
        "Classical" to floatArrayOf(3.5f, 3f, 2f, 1.5f, -1f, -1f, 0f, 1.5f, 2.5f, 3f),
        "Piano" to floatArrayOf(1.5f, 1f, 0f, 2f, 2.5f, 1f, 2.5f, 3.5f, 2.5f, 2.5f),
        "Lo-Fi" to floatArrayOf(2f, 3f, 3.5f, 2f, 1f, 0f, -1.5f, -3f, -5f, -7f),
        "Loudness" to floatArrayOf(6f, 4.5f, 1f, 0f, -1.5f, -1f, 0f, 0.5f, 4f, 5f),
        "Podcast" to floatArrayOf(-8f, -5f, -1f, 1f, 2f, 3f, 3.5f, 2.5f, 0f, -2f),
        "Small Speaker" to floatArrayOf(-6f, -3f, 4f, 4f, 2f, 0.5f, 1f, 2f, 3f, 2f),
        "Earbuds" to floatArrayOf(5f, 4f, 2f, 0f, 0f, 0f, -1f, 1.5f, 2f, 3.5f),
        "Car" to floatArrayOf(4f, 3.5f, -1.5f, -2.5f, 0f, 1.5f, 2.5f, 3f, 3f, 3.5f),
        "Late Night" to floatArrayOf(-4f, -2f, 0f, 1.5f, 2f, 2f, 1.5f, 1f, 0f, -1f),
    )

    /** One tap for a whole sound: everything except the equalizer curve, which stays yours. */
    class Scene(
        val key: String, val icon: Int, val space: String = "off", val amount: Int = 0, val bass: Int = 0, val clarity: Int = 0,
        val resonance: Int = 0, val width: Int = 0, val vocal: Int = 0, val orbit: Int = 0, val night: Int = 0,
    )

    val scenes = listOf(
        Scene("Normal", com.mouara.music.R.drawable.ic_circle_dot),
        Scene("Superb", com.mouara.music.R.drawable.ic_sparkles, "studio", 26, bass = 22, clarity = 38, resonance = 24, width = 24),
        Scene("Spatial", com.mouara.music.R.drawable.ic_headphones, "dome", 78, bass = 15, clarity = 25, width = 30),
        Scene("Cinema", com.mouara.music.R.drawable.ic_tv, "cinema", 70, bass = 45, clarity = 18, resonance = 15, width = 35),
        Scene("Concert", com.mouara.music.R.drawable.ic_mic_vocal, "concert", 62, bass = 30, clarity = 20, resonance = 20, width = 25),
        Scene("Stadium", com.mouara.music.R.drawable.ic_users, "stadium", 60, bass = 35, clarity = 25, width = 30),
        Scene("Studio", com.mouara.music.R.drawable.ic_audio_waveform, "studio", 45, clarity = 30, resonance = 10),
        Scene("Warm", com.mouara.music.R.drawable.ic_flame, "room", 18, bass = 25, resonance = 65),
        Scene("Bright", com.mouara.music.R.drawable.ic_sun, clarity = 75, width = 15),
        Scene("Bass", com.mouara.music.R.drawable.ic_speaker, bass = 85, resonance = 15),
        Scene("Vocal", com.mouara.music.R.drawable.ic_mic, clarity = 25, vocal = 60),
        Scene("Karaoke", com.mouara.music.R.drawable.ic_mic_off, "room", 25, vocal = -100),
        Scene("Orbit", com.mouara.music.R.drawable.ic_orbit, "dome", 35, bass = 15, orbit = 55),
        Scene("Night", com.mouara.music.R.drawable.ic_moon, resonance = 10, night = 80),
    )

    val spaceKeys = SPACES.map { it.key }

    fun presetLabel(k: String) = when (k) {
        "Flat" -> tr("Rata", "Flat"); "Deep Bass" -> tr("Bass dalam", "Deep Bass"); "Less Bass" -> tr("Kurang bass", "Less Bass")
        "Late Night" -> tr("Lewat malam", "Late Night"); "Classical" -> tr("Klasik", "Classical"); "Vocal" -> tr("Vokal", "Vocal")
        "Ballad" -> tr("Balada", "Ballad"); "Acoustic" -> tr("Akustik", "Acoustic"); "Small Speaker" -> tr("Pembesar suara kecil", "Small speaker")
        "Earbuds" -> tr("Fon telinga", "Earbuds"); "Car" -> tr("Kereta", "Car"); "Custom" -> tr("Sendiri", "Custom"); else -> k
    }

    fun styleLabel(k: String) = when (k) {
        "Normal" -> tr("Asal", "Original"); "Spatial" -> tr("Spatial 360", "Spatial 360"); "Cinema" -> tr("Pawagam", "Cinema"); "Concert" -> tr("Konsert", "Concert")
        "Stadium" -> tr("Stadium", "Stadium"); "Warm" -> tr("Hangat", "Warm"); "Bright" -> tr("Terang", "Bright"); "Bass" -> tr("Bass padu", "Big bass")
        "Vocal" -> tr("Vokal", "Vocal"); "Orbit" -> "8D"; "Night" -> tr("Malam", "Night"); "Custom" -> tr("Sendiri", "Custom"); else -> k
    }

    fun spaceLabel(k: String) = when (k) {
        "off" -> tr("Tiada", "None"); "dome" -> tr("Kubah 360", "360 dome"); "studio" -> "Studio"; "room" -> tr("Bilik", "Room")
        "cinema" -> tr("Pawagam", "Cinema"); "concert" -> tr("Konsert", "Concert hall"); else -> "Stadium"
    }

    // ------------------------------------------------------------------ player side

    private var devices: AudioDeviceCallback? = null

    fun attach(ctx: Context, session: Int) {
        load()
        watchDevices(ctx)
        if (session != 0 && session != sessionId) {
            announce(false)
            sessionId = session
            announce(true)
        }
        apply()
    }

    fun release(ctx: Context) {
        announce(false); sessionId = 0
        devices?.let { d -> runCatching { ctx.getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(d) } }
        devices = null
    }

    /** Lets the phone's own effects (Dolby Atmos, Dirac…) and equalizer apps find Mouara's sound. */
    private fun announce(open: Boolean) {
        if (sessionId == 0) return
        runCatching {
            App.ctx.sendBroadcast(
                Intent(if (open) AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION else AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
                    .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                    .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, App.ctx.packageName)
                    .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
            )
        }
    }

    private val worn = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 /* BLE headset */,
    )

    private fun watchDevices(ctx: Context) {
        if (devices != null) return
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        fun look() { headphones.value = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in worn } }.getOrDefault(false); apply() }
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = look()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = look()
        }
        runCatching { am.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper())); devices = cb }
        look()
    }

    /** The phone maker's Dolby effect, if it has one: Mouara can open it but never contains it. */
    val dolbyOnPhone: Boolean by lazy {
        runCatching { AudioEffect.queryEffects().orEmpty().any { "dolby" in (it.name + " " + it.implementor).lowercase() } }.getOrDefault(false)
    }

    // ------------------------------------------------------------------ settings

    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        reload()
    }

    /** Also after a backup was restored. */
    fun reload() {
        val raw = Prefs.eqBands10.value.split(",").mapNotNull { it.toFloatOrNull() }
        levels.value = when {
            raw.size == EQ_BANDS.size -> raw
            // 1.x stored the phone's own bands (usually five) in hundredths of a dB: stretch them over ten.
            else -> Prefs.eqBands.value.split(",").mapNotNull { it.toIntOrNull() }.takeIf { it.size in 3..20 }?.let { old ->
                List(EQ_BANDS.size) { i ->
                    val x = i * (old.size - 1f) / (EQ_BANDS.size - 1); val a = x.toInt(); val b = minOf(a + 1, old.size - 1)
                    ((old[a] + (old[b] - old[a]) * (x - a)) / 100f).coerceIn(-RANGE, RANGE)
                }
            } ?: List(EQ_BANDS.size) { 0f }
        }
        points.value = EqPoint.read(Opt.eqPoints.value)
        saved.value = runCatching { Net.json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(SavedEq.serializer()), Prefs.eqSaved.value) }.getOrDefault(emptyList())
        apply()
    }

    fun apply() {
        val eq = Prefs.eqEnabled.value
        fun pct(v: Int, max: Float = 100f) = (v / max).coerceIn(-1f, 1f)
        processor.hiFi = Prefs.hiFi.value
        val worn = when (Prefs.fxOutput.value) { "head" -> true; "speaker" -> false; else -> headphones.value }
        // Which ear hears what is no effect: it stays when the effects are off or compared with the original.
        val mono = Opt.mono.value; val balance = pct(Opt.balance.value); val cross = if (worn) pct(Opt.crossfeed.value) else 0f
        if (!((Prefs.fxOn.value || (voice.value ?: 0) != 0) && !bypass.value)) processor.params = SoundParams(on = true, headphones = worn, mono = mono, balance = balance, cross = cross)
        else processor.params = SoundParams(
            on = true, points = if (eq) points.value.flatMap { p -> listOf(p.kind.toFloat(), p.hz, if (p.on) p.db else 0f, p.q) }.toFloatArray() else FloatArray(0), mono = mono, balance = balance, cross = cross,
            bands = if (eq) levels.value.toFloatArray() else FloatArray(EQ_BANDS.size),
            bass = pct(Prefs.bassBoost.value, 1000f), width = pct(Prefs.virtualizer.value, 1000f),
            clarity = pct(Prefs.fxClarity.value), resonance = pct(Prefs.fxResonance.value), vocal = pct(voice.value ?: Prefs.fxVocal.value),
            space = Prefs.fxSpace.value, spaceAmount = pct(Prefs.fxSpaceAmount.value), orbit = pct(Prefs.fxOrbit.value), night = pct(Prefs.fxNight.value),
            headphones = worn,
        )
        ChipSound.recheck()
    }

    fun setEnabled(on: Boolean) { load(); Prefs.eqEnabled.value = on; apply() }
    fun compare(original: Boolean) { bypass.value = original; apply() }

    private fun store(l: List<Float>, preset: String) {
        levels.value = l
        Prefs.eqBands10.value = l.joinToString(",") { "%.1f".format(java.util.Locale.ROOT, it) }
        Prefs.eqPreset.value = preset
    }

    fun setBand(i: Int, db: Float) {
        load()
        if (i !in levels.value.indices) return
        store(levels.value.toMutableList().also { it[i] = db.coerceIn(-RANGE, RANGE) }, "Custom")
        Prefs.eqEnabled.value = true
        apply()
    }

    fun applyPreset(name: String) {
        load()
        val own = if (name in presets) null else saved.value.firstOrNull { it.name == name }
        val p = presets[name] ?: own?.bands?.toFloatArray() ?: return
        // A preset of one's own brings its free filters; those built in have none, and leave them alone except for "Flat".
        if (own != null || name == "Flat") { points.value = own?.points.orEmpty(); Opt.eqPoints.value = EqPoint.write(points.value) }
        store(p.toList(), name)
        Prefs.eqEnabled.value = name != "Flat"
        apply()
    }

    fun savePreset(name: String) {
        val n = name.trim().take(24)
        if (n.isEmpty() || n in presets) return
        writeSaved(saved.value.filterNot { it.name == n } + SavedEq(n, levels.value, points.value))
        Prefs.eqPreset.value = n
    }

    fun deletePreset(name: String) { writeSaved(saved.value.filterNot { it.name == name }); if (Prefs.eqPreset.value == name) Prefs.eqPreset.value = "Custom" }

    private fun writeSaved(l: List<SavedEq>) {
        saved.value = l
        Prefs.eqSaved.value = Net.json.encodeToString(kotlinx.serialization.builtins.ListSerializer(SavedEq.serializer()), l)
    }

    fun setStyle(key: String) {
        val s = scenes.firstOrNull { it.key == key } ?: scenes[0]
        Prefs.fxOn.value = true
        Prefs.fxSpace.value = s.space; Prefs.fxSpaceAmount.value = s.amount
        Prefs.bassBoost.value = s.bass * 10; Prefs.virtualizer.value = s.width * 10
        Prefs.fxClarity.value = s.clarity; Prefs.fxResonance.value = s.resonance; Prefs.fxVocal.value = s.vocal
        Prefs.fxOrbit.value = s.orbit; Prefs.fxNight.value = s.night
        Prefs.soundStyle.value = s.key
        apply()
    }

    /** A slider was moved by hand. */
    fun tweaked() { Prefs.soundStyle.value = "Custom"; Prefs.fxOn.value = true; apply() }

    fun setSpace(key: String) {
        Prefs.fxSpace.value = key
        if (key != "off" && Prefs.fxSpaceAmount.value < 10) Prefs.fxSpaceAmount.value = 60
        tweaked()
    }

    fun resetAll() { Opt.mono.reset(); Opt.balance.reset(); Opt.crossfeed.reset(); applyPreset("Flat"); setStyle("Normal") }
}
