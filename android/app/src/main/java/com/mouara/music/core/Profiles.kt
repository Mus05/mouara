package com.mouara.music.core

import com.mouara.music.App
import com.mouara.music.playback.AudioFx
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.util.Calendar

/** Settings under a name (home, car, night), changed by hand or by the hour and the device that is connected. */
@Serializable
data class Profile(val name: String, val icon: String = "home", val values: Map<String, String> = emptyMap(), /** Hours; equal: not by the clock. */ val from: Int = 0, val to: Int = 0, /** Keys of Devices. */ val devices: List<String> = emptyList()) {
    val timed: Boolean get() = from != to
    fun now(hour: Int) = timed && if (from < to) hour in from until to else hour >= from || hour < to
}

object Profiles {
    private val file = str("prof_list", ""); val active = str("prof_active", ""); private val base = str("prof_base", "")
    val prefs: List<Pref<*>> get() = listOf(file, active, base)
    private val type = ListSerializer(Profile.serializer()); private val map = kotlinx.serialization.builtins.MapSerializer(kotlinx.serialization.serializer<String>(), kotlinx.serialization.serializer<String>())
    val all: List<Profile> get() = runCatching { Net.json.decodeFromString(type, file.value) }.getOrDefault(emptyList())
    val flow get() = file.flow
    private fun write(l: List<Profile>) { file.value = Net.json.encodeToString(type, l) }

    /** What a profile holds: how the app sounds, looks and plays. Never language, region or what belongs to the library. */
    private val keys by lazy { val no = setOf<Pref<*>>(Prefs.language, Prefs.region, Prefs.appIcon, Prefs.eqSaved, Prefs.startTab, Opt.savedSearches, Opt.homeOrder, Prefs.keepHistory, Prefs.keepSearches); Prefs.exportable.filterNot { it in no } }
    fun take(): Map<String, String> = keys.associate { it.key to it.raw() }
    private fun put(m: Map<String, String>) { keys.forEach { p -> m[p.key]?.let { if (it != p.raw()) p.setRaw(it) } }; AudioFx.reload() }

    fun save(p: Profile) = write(all.filterNot { it.name.equals(p.name, true) } + p)
    fun drop(name: String) { if (active.value == name) leave(); write(all.filterNot { it.name == name }) }

    /** What was changed while a profile was on belongs to it. */
    private fun keep() { val n = active.value; if (n.isNotEmpty()) write(all.map { if (it.name == n) it.copy(values = take()) else it }) }
    fun use(name: String) {
        if (active.value == name) return; val p = all.firstOrNull { it.name == name } ?: return
        if (active.value.isEmpty()) base.value = Net.json.encodeToString(map, take()) else keep()
        active.value = name; put(p.values)
    }
    /** Back to the settings from before the first profile. */
    fun leave() { if (active.value.isEmpty()) return; keep(); active.value = ""; runCatching { Net.json.decodeFromString(map, base.value) }.onSuccess(::put) }

    private var chosen: String? = null
    /** Which profile the clock and the device ask for; the device counts more. A choice by hand stays until that changes. */
    fun wanted(hour: Int, device: String?): String = (all.firstOrNull { device != null && device in it.devices } ?: all.firstOrNull { it.now(hour) })?.name.orEmpty()
    fun check(device: String?, hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        if (all.none { it.timed || it.devices.isNotEmpty() }) return
        val w = wanted(hour, device); val was = chosen; chosen = w
        if (was == w || (was == null && w == active.value)) return
        if (w.isEmpty()) { if (was != null) leave() } else use(w)
    }
    val deviceNow = MutableStateFlow<String?>(null)
}

/** What was changed in the settings lately, each with its way back. */
object Changes {
    class Change(val key: String, val old: String, val new: String, val at: Long)
    val list = MutableStateFlow<List<Change>>(emptyList())
    /** Names of settings and of their values, as the pages show them. A page tells them while it is drawn. */
    val names = HashMap<String, String>(); val values = HashMap<Pair<String, String>, String>()
    private var last = HashMap<String, String>()
    private var quiet = false
    private val ears = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k != null) look(k) }

    fun start() { last = HashMap(Prefs.exportable.associate { it.key to it.raw() }); Prefs.sp.registerOnSharedPreferenceChangeListener(ears) }
    internal fun look(k: String, now: Long = System.currentTimeMillis()) {
        val p = Prefs.exportable.firstOrNull { it.key == k } ?: return; val new = p.raw(); val old = last.put(k, new) ?: return
        // Only what somebody can recognise again by its name.
        if (old == new || quiet || k !in names) return
        val before = list.value.firstOrNull { it.key == k }
        // A slider on its way is one change, not fifty.
        list.value = if (before != null && now - before.at < 60_000) (if (before.old == new) list.value - before else listOf(Change(k, before.old, new, now)) + (list.value - before)) else (listOf(Change(k, old, new, now)) + list.value).take(30)
    }
    fun undo(c: Change) { val p = Prefs.exportable.firstOrNull { it.key == c.key } ?: return; quiet = true; try { p.setRaw(c.old); last[c.key] = c.old } finally { quiet = false }; list.value = list.value - c; AudioFx.reload(); Lang.load(); runCatching { App.instance.applyLocale() } }
    fun say(k: String, v: String) = values[k to v] ?: when (v) { "true" -> tr("Hidup", "On"); "false" -> tr("Mati", "Off"); else -> v.take(24) }
}

/** What can be said to Mouara. Understood on the phone: only the words themselves come from its speech recognition. */
object Commands {
    data class Order(val what: String, val text: String = "", val number: Int = 0)
    private fun has(t: String, vararg w: String) = w.any { x -> Regex("(^| )" + Regex.escape(x) + "( |$)").containsMatchIn(t) }

    fun read(said: String): Order? {
        val t = said.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim(); if (t.isEmpty()) return null
        fun after(vararg w: String): String? = w.sortedByDescending { it.length }.firstNotNullOfOrNull { x -> if (t.startsWith("$x ")) t.removePrefix("$x ").trim().ifEmpty { null } else null }
        val n = Regex("\\d+").find(t)?.value?.toIntOrNull() ?: 0
        return when {
            has(t, "tidur", "sleep") && (n > 0 || has(t, "pemasa", "timer")) -> Order("sleep", number = if (n in 1..600) n else 30)
            t in setOf("jeda", "berhenti", "henti", "stop", "pause", "diam") -> Order("pause"); t in setOf("sambung", "main", "mainkan", "play", "resume", "teruskan") -> Order("play")
            t in setOf("seterusnya", "lagu seterusnya", "langkau", "next", "next song", "skip") -> Order("next"); t in setOf("sebelum", "lagu sebelum", "sebelumnya", "previous", "back", "previous song") -> Order("previous")
            has(t, "suka lagu ini", "suka", "like this", "like this song", "like") && t.length < 24 -> Order("like"); has(t, "mod memandu", "driving mode", "drive mode") -> Order("drive"); has(t, "karaoke") && t.length < 24 -> Order("karaoke")
            t in setOf("kuatkan", "kuat sikit", "louder", "volume up") -> Order("louder"); t in setOf("perlahankan", "perlahan sikit", "quieter", "volume down") -> Order("quieter")
            has(t, "rawak", "shuffle") && t.length < 34 -> Order("shuffle"); has(t, "lagu apa ini", "what song is this", "what is playing") -> Order("what")
            else -> after("main playlist", "mainkan playlist", "play playlist", "buka playlist", "open playlist")?.let { Order("list", it) } ?: after("cari", "search", "search for", "find")?.let { Order("search", it) } ?: after("main lagu", "mainkan lagu", "main", "mainkan", "pasang", "pasang lagu", "play", "play the song")?.let { Order("song", it) }
        }
    }
}
