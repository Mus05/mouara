package com.mouara.car

import android.app.Application
import android.content.Context
import android.content.Intent
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.mouara.car.core.CrashLog
import com.mouara.car.core.Net
import com.mouara.car.core.Prefs
import com.mouara.car.data.Library
import com.mouara.car.lyrics.LyricsRepo
import com.mouara.car.playback.Quality
import com.mouara.car.yt.Streams
import com.mouara.car.yt.YouTube

class App : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        instance = this
        CrashLog.install(this)
        Prefs.init(this)
        Library.init(this)
        Quality.appContext = this
        LyricsRepo.cacheDir = cacheDir
        Streams.store = Prefs.keyValue
        Streams.log = { tag, msg -> if (BuildConfig.DEBUG) android.util.Log.d("Mouara/$tag", msg) }
        applyLocale()
        restoreAccount()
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
        .crossfade(180)
        .respectCacheHeaders(false)
        // Head units have little RAM and storage: smaller caches than the phone app.
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.15).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(160L * 1024 * 1024).build() }
        .build()

    companion object {
        lateinit var instance: App
            private set
        val ctx: Context get() = instance

        /** For work that must outlive the screen that started it (sync after sign-in, auto-sync). */
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

        fun startActivity(i: Intent) = instance.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
