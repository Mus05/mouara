package com.mouara.music

import com.mouara.music.core.AppDirs
import com.mouara.music.core.CrashLog
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.lyrics.LyricsRepo
import com.mouara.music.yt.Streams
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Named like on the phone, for the screens both share. */
object BuildConfig { const val VERSION_NAME = AppDirs.VERSION }

/** Process-wide start-up, the desktop counterpart of the Android Application class. */
object App {
    /** For work that must outlive the screen that started it (sync after sign-in, auto-sync). */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** The same, for work that touches what is on screen. */
    val ui = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val debug: Boolean = System.getProperty("mouara.debug") == "true"

    fun init() {
        CrashLog.install()
        // The packaged .exe has no console, so with -Dmouara.debug=true the log goes to debug.log instead.
        if (debug && System.console() == null) runCatching {
            System.setOut(java.io.PrintStream(java.io.FileOutputStream(java.io.File(AppDirs.data, "debug.log"), false), true))
        }
        Prefs.init()
        Library.init()
        com.mouara.music.core.Phone.watch()
        LyricsRepo.cacheDir = AppDirs.cache
        Streams.store = Prefs.keyValue
        Streams.log = { tag, msg -> if (debug) println("Mouara/$tag: $msg") }
        applyLocale()
        restoreAccount()
        Runtime.getRuntime().addShutdownHook(Thread {
            Library.saveNow()
            Prefs.store.flush()
        })
    }

    fun applyLocale() {
        YouTube.setLocale(Prefs.region.value, if (Prefs.language.value == "ms") "ms" else "en")
    }

    /** Puts the saved YouTube Music sign-in back into InnerTube. */
    fun restoreAccount() {
        val cookie = Prefs.ytCookie.value
        if (cookie.isBlank()) return
        val clean = YouTube.sanitizeDataSyncId(Prefs.ytDataSyncId.value)
        if (clean != Prefs.ytDataSyncId.value) Prefs.ytDataSyncId.value = clean
        YouTube.accountBroken = false
        runCatching {
            YouTube.tube.replaceSession(
                cookie = cookie,
                visitorData = Prefs.ytVisitor.value.ifBlank { null },
                dataSyncId = Prefs.ytDataSyncId.value.ifBlank { null },
                authUser = "0",
                useLoginForBrowse = true,
            )
        }
    }
}
