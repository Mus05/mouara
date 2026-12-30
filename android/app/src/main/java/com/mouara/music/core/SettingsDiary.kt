package com.mouara.music.core

import com.mouara.music.App
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The settings as they were at the first start of each day, so a change nobody remembers can be taken back. */
object SettingsDiary {
    private const val KEEP = 14
    private val type = MapSerializer(String.serializer(), String.serializer())
    private val day get() = SimpleDateFormat("yyyyMMdd", Locale.US)
    private fun folder() = File(App.ctx.filesDir, "settings-diary")

    fun note(now: Long = System.currentTimeMillis()) {
        val f = File(folder().apply { mkdirs() }, day.format(Date(now)) + ".json")
        if (f.exists()) return
        f.writeText(Net.json.encodeToString(type, Prefs.exportable.associate { it.key to it.raw() }))
        folder().listFiles()?.sortedByDescending { it.name }?.drop(KEEP)?.forEach { it.delete() }
    }

    /** Newest first. */
    fun days(): List<File> = folder().listFiles()?.filter { it.name.endsWith(".json") }?.sortedByDescending { it.name }.orEmpty()
    /** The last day before the one of [now]. */
    fun before(now: Long): File? = days().firstOrNull { it.nameWithoutExtension < day.format(Date(now)) }

    fun label(f: File): String = runCatching { SimpleDateFormat("d MMM", if (Lang.ms) Locale("ms") else Locale.ENGLISH).format(day.parse(f.nameWithoutExtension)!!) }.getOrDefault(f.nameWithoutExtension)

    /** What is different now, by key. */
    fun changes(f: File): Int = read(f)?.let { m -> Prefs.exportable.count { p -> m[p.key].let { it != null && it != p.raw() } } } ?: 0

    private fun read(f: File): Map<String, String>? = runCatching { Net.json.decodeFromString(type, f.readText()) }.getOrNull()

    fun restore(f: File): Boolean {
        val m = read(f) ?: return false
        Prefs.exportable.forEach { p -> m[p.key]?.let { if (it != p.raw()) p.setRaw(it) } }
        // Whoever restores may end the process right after.
        Prefs.sp.edit().commit(); Lang.load()
        return true
    }
}
