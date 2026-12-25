package com.mouara.music.core

import java.io.File

/** Where Mouara keeps its files on this PC: settings in Roaming, caches in Local. */
object AppDirs {
    const val VERSION = "1.0.3"

    val data: File by lazy {
        val base = System.getProperty("mouara.data")
            ?: System.getenv("APPDATA")?.let { "$it\\Mouara" }
            ?: (System.getProperty("user.home") + "/.mouara")
        File(base).apply { mkdirs() }
    }

    val cache: File by lazy {
        val base = System.getProperty("mouara.cache")
            ?: System.getenv("LOCALAPPDATA")?.let { "$it\\Mouara\\cache" }
            ?: (System.getProperty("user.home") + "/.mouara/cache")
        File(base).apply { mkdirs() }
    }
}
