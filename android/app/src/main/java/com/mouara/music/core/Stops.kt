package com.mouara.music.core

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import kotlin.math.abs

/** Why the music went silent although nobody stopped it: Android ended the app. It says why, if it is asked at the next start. */
object Stops {
    enum class Why { Memory, Swiped, Phone, Crash, Update, Unknown }
    class Stop(val at: Long, val why: Why)

    /** The last time music was known to be playing; 0 once it was stopped on purpose. */
    private val alive = long("stops_alive", 0)
    private val list = str("stops_list", "")
    val prefs: List<Pref<*>> get() = listOf(alive, list)

    fun playing(now: Long = System.currentTimeMillis()) { alive.value = now }
    fun quiet() { if (alive.value != 0L) alive.value = 0 }

    val all: List<Stop> get() = list.value.split(',').mapNotNull { s -> val (a, w) = s.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null; a.toLongOrNull()?.let { Stop(it, runCatching { Why.valueOf(w) }.getOrDefault(Why.Unknown)) } }
    fun forget() { list.value = "" }

    /** The player starts: did it end in the middle of a song last time? */
    fun look(ctx: Context) {
        val at = alive.value; if (at == 0L) return
        alive.value = 0
        add(Stop(at, ask(ctx, at)))
    }

    internal fun add(s: Stop) { list.value = (listOf(s) + all).take(10).joinToString(",") { "${it.at}:${it.why.name}" } }

    private fun ask(ctx: Context, at: Long): Why {
        if (Build.VERSION.SDK_INT < 30) return Why.Unknown
        val all = runCatching { ctx.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(ctx.packageName, 0, 8) }.getOrNull().orEmpty()
        val e = all.filter { it.processName == ctx.packageName }.minByOrNull { abs(it.timestamp - at) }?.takeIf { it.timestamp > at - 60_000 } ?: return Why.Unknown
        return why(e.reason)
    }

    internal fun why(reason: Int): Why = when (reason) {
        ApplicationExitInfo.REASON_LOW_MEMORY -> Why.Memory
        ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> Why.Swiped
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> Why.Crash
        16 /* REASON_PACKAGE_UPDATED, Android 14 */ -> Why.Update
        ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, ApplicationExitInfo.REASON_OTHER, 14 /* REASON_FREEZER */ -> Why.Phone
        else -> Why.Unknown
    }

    fun explain(w: Why): String = when (w) {
        Why.Memory -> tr("Memori telefon penuh, Android menutup Mouara", "The phone ran out of memory and Android closed Mouara")
        Why.Swiped -> tr("Mouara ditutup dari senarai app atau tetapan", "Mouara was closed from recent apps or settings")
        Why.Phone -> tr("Telefon menutup Mouara untuk menjimatkan bateri", "The phone closed Mouara to save battery")
        Why.Crash -> tr("Mouara ranap", "Mouara crashed"); Why.Update -> tr("Mouara dikemas kini", "Mouara was updated"); Why.Unknown -> tr("Android tidak memberitahu sebabnya", "Android did not say why")
    }
}
