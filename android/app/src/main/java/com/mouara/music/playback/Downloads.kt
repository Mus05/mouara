package com.mouara.music.playback

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.mutableStateMapOf
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.ui.components.Overlay
import com.mouara.music.yt.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Songs being saved on the phone: how far each has come, stopping one, and removing them again. Main thread. */
object Downloads {
    /** Song id → 0..1. */
    val running = mutableStateMapOf<String, Float>()
    private val jobs = HashMap<String, Job>()
    private val two = Semaphore(2)

    val done: StateFlow<Set<String>> by lazy {
        Library.data.map { d -> d.downloads.mapTo(HashSet()) { it.id } as Set<String> }.distinctUntilChanged().stateIn(App.scope, SharingStarted.Eagerly, Library.data.value.downloads.mapTo(HashSet()) { it.id })
    }

    fun onWifi(): Boolean {
        val cm = App.ctx.getSystemService(ConnectivityManager::class.java) ?: return true
        val c = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    /** Returns false when nothing was started. [quiet]: started by the app, not by a tap. */
    fun start(songs: List<Song>, quiet: Boolean = false): Boolean {
        val new = songs.filter { !it.isLocal && it.id !in running && !Library.isDownloaded(it.id) }.distinctBy { it.id }
        if (new.isEmpty()) return false
        if (Fx.downloadWifi.value && !onWifi()) {
            if (!quiet) Overlay.toast(tr("Muat turun menunggu Wi-Fi (Tetapan, Data)", "Downloads wait for Wi-Fi (Settings, Data)"), R.drawable.ic_wifi)
            return false
        }
        new.forEach { s ->
            running[s.id] = 0f
            jobs[s.id] = App.scope.launch {
                val me = coroutineContext[Job]; var ok = false
                try {
                    ok = two.withPermit { withContext(Dispatchers.IO) {
                        MediaCache.download(s) { p -> if (me?.isActive == false) throw CancellationException(); App.scope.launch(Dispatchers.Main) { if (s.id in running) running[s.id] = p } }
                    } }
                    if (ok) { Library.markDownloaded(s, true); Keep.trim(); DownloadNote.done(App.ctx, running.size - 1); if (com.mouara.music.core.Opt.lyricsOffline.value) App.scope.launch { com.mouara.music.lyrics.LyricsRepo.keep(s) } } else if (!quiet) Overlay.toast(tr("Tak dapat muat turun: ${s.title}", "Couldn't download: ${s.title}"), R.drawable.ic_octagon_exclamation_point)
                } finally {
                    running.remove(s.id); jobs.remove(s.id)
                    // Half a song is of no use. Only now, when nobody writes to it any more.
                    if (!ok) App.scope.launch(Dispatchers.IO) { if (!Library.isDownloaded(s.id) && s.id !in running) MediaCache.removeDownload(s.id) }
                }
            }
        }
        return true
    }

    fun cancel(id: String) { jobs[id]?.cancel(); running.remove(id) }
    fun cancelAll() = jobs.keys.toList().forEach(::cancel)

    fun remove(songs: List<Song>) {
        songs.forEach { Library.markDownloaded(it, false) }
        App.scope.launch(Dispatchers.IO) { songs.forEach { MediaCache.removeDownload(it.id); com.mouara.music.lyrics.LyricsRepo.unkeep(it.id) } }
    }

    /** "Download what I like". */
    fun liked(s: Song) { if (Fx.downloadLikes.value) start(listOf(s), quiet = true) }
}
