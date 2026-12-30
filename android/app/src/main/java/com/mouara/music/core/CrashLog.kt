package com.mouara.music.core

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Keeps the last crashes on disk so they can be shared from Settings → About. */
object CrashLog {
    private var file: File? = null

    fun install(ctx: Context) {
        file = File(ctx.filesDir, "crash.log")
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            write("thread ${t.name}", e)
            runCatching { Safe.crashed() }
            prev?.uncaughtException(t, e)
        }
    }

    /** A failure that was contained (the app kept running) but is worth reporting. */
    fun note(where: String, e: Throwable) = write("$where (contained)", e)

    private fun write(where: String, e: Throwable) {
        runCatching {
            val f = file ?: return@runCatching
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val text = buildString {
                append("=== $stamp · Mouara ${com.mouara.music.BuildConfig.VERSION_NAME} · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}) · $where\n")
                append(e.stackTraceToString().take(8000)).append("\n")
            }
            val old = if (f.exists()) f.readText().takeLast(40_000) else ""
            f.writeText(old + text)
        }
    }

    fun read(): String = file?.takeIf { it.exists() }?.readText().orEmpty()
    fun clear() { file?.delete() }
}
