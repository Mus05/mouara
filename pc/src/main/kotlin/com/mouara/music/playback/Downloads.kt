package com.mouara.music.playback

import androidx.compose.runtime.mutableStateMapOf
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.ui.components.Overlay
import com.mouara.music.yt.Song
import com.mouara.music.yt.Streams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Songs being kept on this PC: how far each has come, stopping one, and removing them again. UI thread. */
object Downloads {
    /** Song id → 0..1. */
    val running = mutableStateMapOf<String, Float>()
    private val jobs = HashMap<String, Job>()
    private val two = Semaphore(2)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val done: StateFlow<Set<String>> by lazy {
        Library.data.map { d -> d.downloads.mapTo(HashSet()) { it.id } as Set<String> }.distinctUntilChanged().stateIn(App.scope, SharingStarted.Eagerly, Library.data.value.downloads.mapTo(HashSet()) { it.id })
    }

    /** Returns false when nothing was started. [quiet]: started by the app, not by a click. */
    fun start(songs: List<Song>, quiet: Boolean = false): Boolean {
        val new = songs.filter { !it.isLocal && it.id !in running && !Library.isDownloaded(it.id) }.distinctBy { it.id }
        if (new.isEmpty()) return false
        new.forEach { s ->
            running[s.id] = 0f
            jobs[s.id] = scope.launch {
                var ok = false
                try {
                    ok = two.withPermit { withContext(Dispatchers.IO) { fetch(s) { p -> scope.launch { if (s.id in running) running[s.id] = p } } } }
                    if (ok) Library.markDownloaded(s, true) else if (!quiet) Overlay.toast(tr("Tak dapat muat turun: ${s.title}", "Couldn't download: ${s.title}"), R.drawable.ic_octagon_exclamation_point)
                } finally { running.remove(s.id); jobs.remove(s.id) }
            }
        }
        return true
    }

    /** The whole file into the audio cache (it appears there only when complete), with another stream if YouTube cuts one off. */
    private suspend fun fetch(s: Song, tell: (Float) -> Unit): Boolean {
        val me = kotlinx.coroutines.currentCoroutineContext()[Job]
        if (AudioCache.find(s.id) != null) return true
        repeat(3) { n ->
            var src: HttpChunkSource? = null
            try {
                val st = Quality.resolve(s.id, Quality.forDownload())
                src = HttpChunkSource(st, AudioCache.file(s.id, st.itag)) { null }
                val buf = ByteArray(65_536); var pos = 0L; var told = 0f
                while (true) {
                    if (me?.isActive == false) throw CancellationException()
                    val got = src.read(pos, buf, 0, buf.size); if (got <= 0) break
                    pos += got
                    val p = pos.toFloat() / src.length.coerceAtLeast(1); if (p - told > 0.02f) { told = p; tell(p) }
                }
                var waited = 0
                while (AudioCache.find(s.id) == null && waited++ < 50) delay(100)
                if (AudioCache.find(s.id) != null) return true
            } catch (e: CancellationException) { throw e
            } catch (e: java.io.IOException) { Streams.refused(s.id); if (n < 2) delay(600L * (n + 1))
            } catch (e: Exception) { if (n == 2) return false; delay(600)
            } finally { src?.close() }
        }
        return false
    }

    fun cancel(id: String) { jobs[id]?.cancel(); running.remove(id) }
    fun cancelAll() = jobs.keys.toList().forEach(::cancel)

    fun remove(songs: List<Song>) {
        songs.forEach { Library.markDownloaded(it, false) }
        App.scope.launch(Dispatchers.IO) { songs.forEach { AudioCache.remove(it.id) } }
    }

    /** "Download what I like". */
    fun liked(s: Song) { if (Fx.downloadLikes.value) scope.launch { start(listOf(s), quiet = true) } }
}
