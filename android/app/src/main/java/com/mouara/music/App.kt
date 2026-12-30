package com.mouara.music

import android.app.Application
import android.content.Context
import android.content.Intent
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.mouara.music.core.CrashLog
import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.core.Safe
import com.mouara.music.data.Library
import com.mouara.music.lyrics.LyricsRepo
import com.mouara.music.playback.Quality
import com.mouara.music.yt.Streams
import com.mouara.music.yt.YouTube

class App : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        instance = this
        CrashLog.install(this)
        Safe.begin(this)
        // The page for when nothing else opens needs the language and the updater, and must not touch the rest.
        if (Safe.ownProcess(this)) { runCatching { Prefs.init(this) }; return }
        if (Safe.on) { begin(true); return }
        begin(false)
    }

    /** [careful]: after crashes at the start. Every step may fail without taking the others along, so a widget can still play music. */
    private fun begin(careful: Boolean) {
        fun step(what: String, block: () -> Unit) { if (!careful) block() else runCatching(block).onFailure { CrashLog.note(what, it) } }
        step("prefs") { Prefs.init(this) }
        step("library") { Library.init(this) }
        step("parts") { parts() }
        step("youtube") { applyLocale(); restoreAccount() }
        // Accounts and gangs are extras: whatever goes wrong there, the music opens.
        if (!careful && !Safe.off(Safe.Part.Account)) runCatching { com.mouara.music.account.Account.start(this) }.onFailure { CrashLog.note("account", it) }
    }

    private fun parts() {
        com.mouara.music.core.Pace.install()
        com.mouara.music.core.Phone.watch(this)
        // What Android was told is lost when the app is stopped by force.
        if (com.mouara.music.playback.Alarms.pref.value.isNotEmpty()) runCatching { com.mouara.music.playback.Alarms.schedule(this) }
        runCatching { com.mouara.music.data.Covers.init(this) }.onFailure { CrashLog.note("covers", it) }
        com.mouara.music.core.Changes.start()
        if (com.mouara.music.core.Opt.releaseNotes.value) runCatching { com.mouara.music.data.Releases.schedule(this) }
        Quality.appContext = this
        if (!Safe.off(Safe.Part.Video)) com.mouara.music.ui.player.HdWeb.install()
        LyricsRepo.cacheDir = cacheDir; LyricsRepo.filesDir = filesDir
        Streams.store = Prefs.keyValue
        Streams.log = { tag, msg -> if (BuildConfig.DEBUG) android.util.Log.d("Mouara/$tag", msg) }
    }

    fun applyLocale() {
        YouTube.setLocale(Prefs.region.value, if (Prefs.language.value == "ms") "ms" else "en")
    }

    /** Puts the saved YouTube Music sign-in back into InnerTube. */
    fun restoreAccount() {
        val cookie = Prefs.ytCookie.value
        if (cookie.isBlank()) return
        // Sessions saved by 1.0 kept the raw "id||" value, which makes every signed-in request fail with HTTP 500.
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

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(Net.okHttp)
        .crossfade(true)
        .respectCacheHeaders(false)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.22).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(300L * 1024 * 1024).build() }
        .build()

    companion object {
        lateinit var instance: App
            private set
        val ctx: Context get() = instance

        /** For work that must outlive the screen that started it (sync after sign-in, auto-sync). A failure is noted and does not close the app. */
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> CrashLog.note("background", e) },
        )

        fun startActivity(i: Intent) = instance.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
