package com.mouara.music.core

/**
 * App language. User-facing strings are written as tr("Melayu", "English") at the call site,
 * so both versions sit side by side and nothing can go missing from a separate file.
 */
object Lang {
    @Volatile var ms: Boolean = false
        private set

    fun load() { ms = Prefs.language.value == "ms" }

    fun set(code: String) {
        Prefs.language.value = code
        ms = code == "ms"
    }
}

fun tr(ms: String, en: String): String = if (Lang.ms) ms else en

fun formatTime(ms: Long): String {
    if (ms < 0) return "0:00"
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

fun formatMinutes(ms: Long): String {
    val min = ms / 60_000
    return if (min >= 60) tr("${min / 60} j ${min % 60} min", "${min / 60} h ${min % 60} min") else tr("$min min", "$min min")
}

fun plural(n: Int, one: String, many: String) = if (n == 1) "$n $one" else "$n $many"
