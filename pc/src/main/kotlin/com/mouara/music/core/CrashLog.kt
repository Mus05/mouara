package com.mouara.music.core

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Keeps the last crashes on disk so they can be opened from Settings → About. */
object CrashLog {
    val file: File get() = File(AppDirs.data, "crash.log")

    fun install() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            record(t.name, e)
            prev?.uncaughtException(t, e)
        }
    }

    fun record(where: String, e: Throwable) {
        runCatching {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val text = buildString {
                append("=== $stamp · Mouara PC ${AppDirs.VERSION} · ${System.getProperty("os.name")} ${System.getProperty("os.version")} · $where\n")
                append(e.stackTraceToString().take(8000)).append("\n")
            }
            val f = file
            val old = if (f.exists()) f.readText().takeLast(40_000) else ""
            f.writeText(old + text)
        }
    }

    fun read(): String = file.takeIf { it.exists() }?.readText().orEmpty()
    fun clear() { file.delete() }
}
