package com.mouara.music.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mouara.music.App
import com.mouara.music.MainActivity
import com.mouara.music.R
import com.mouara.music.core.Net
import com.mouara.music.core.Opt
import com.mouara.music.core.Shortcuts
import com.mouara.music.core.tr
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.ArtistPage
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.util.Calendar

/** Something by an artist that is followed. [fresh]: it came out after Mouara began to look. */
@Serializable
data class Release(val album: Album, val artistId: String, val artist: String, val at: Long, val fresh: Boolean = false)

/** What the artists that are followed have brought out: looked up on their own pages, at most a few times a day. */
object Releases {
    @Serializable
    data class Shelf(val known: Map<String, List<String>> = emptyMap(), val looked: Map<String, Long> = emptyMap(), val list: List<Release> = emptyList(), val seenAt: Long = 0)

    val state = MutableStateFlow(Shelf())
    val busy = MutableStateFlow(false)
    private var file: File? = null
    private val one = Mutex()
    private const val HOUR = 3600_000L
    /** Artists asked about in one go; the ones not asked for longest come first. */
    private const val AT_ONCE = 80

    private suspend fun open(ctx: Context) = withContext(Dispatchers.IO) {
        if (file != null) return@withContext
        val f = File(ctx.filesDir, "releases.json"); file = f
        runCatching { Net.json.decodeFromString(Shelf.serializer(), f.readText()) }.onSuccess { state.value = it }
    }
    private suspend fun keep(s: Shelf) { state.value = s; withContext(Dispatchers.IO) { runCatching { file?.writeText(Net.json.encodeToString(Shelf.serializer(), s)) } } }

    /** Returns what is new since the last time. */
    suspend fun look(ctx: Context, artists: List<Artist>, force: Boolean = false, now: Long = System.currentTimeMillis()): List<Release> = one.withLock {
        open(ctx)
        val was = state.value; val ids = artists.mapTo(HashSet()) { it.id }
        val ask = artists.filter { force || now - (was.looked[it.id] ?: 0L) > 6 * HOUR }.sortedBy { was.looked[it.id] ?: 0L }.take(AT_ONCE)
        if (ask.isEmpty()) { if (was.list.any { it.artistId !in ids }) keep(was.copy(list = was.list.filter { it.artistId in ids })); return@withLock emptyList() }
        busy.value = true
        try {
            val gate = Semaphore(3)
            val pages = coroutineScope { ask.map { a -> async { gate.withPermit { try { a to YouTube.artist(a.id) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } } } }.awaitAll() }.filterNotNull()
            val (next, new) = add(was, pages, now)
            keep(next.copy(list = next.list.filter { it.artistId in ids }, known = next.known.filterKeys { it in ids }, looked = next.looked.filterKeys { it in ids }))
            new
        } finally { busy.value = false }
    }

    /** The first look at an artist only learns what there is; this year's things are shown, but they are no news. */
    internal fun add(was: Shelf, pages: List<Pair<Artist, ArtistPage>>, now: Long): Pair<Shelf, List<Release>> {
        val year = Calendar.getInstance().run { timeInMillis = now; get(Calendar.YEAR) }
        val known = LinkedHashMap(was.known); val looked = LinkedHashMap(was.looked); val new = ArrayList<Release>(); val old = ArrayList<Release>()
        pages.forEach { (a, p) ->
            val all = p.shelves.flatMap { it.items }.filterIsInstance<Album>().distinctBy { it.browseId }
            val before = known[a.id]
            fun recent(x: Album, back: Int) = x.year?.toIntOrNull()?.let { it >= year - back } ?: false
            all.forEach { x ->
                val r = Release(if (x.artists.isEmpty()) x.copy(artists = listOf(com.mouara.music.yt.ArtistRef(a.title, a.id))) else x, a.id, a.title, now)
                if (before == null) { if (recent(x, 0)) old += r.copy(at = now - 1) }
                // Shelves change their order: an old album that shows up for the first time is not new.
                else if (x.browseId !in before && recent(x, 1)) new += r.copy(fresh = true)
            }
            known[a.id] = ((before.orEmpty()) + all.map { it.browseId }).distinct().takeLast(300); looked[a.id] = now
        }
        val list = (new + old + was.list).distinctBy { it.album.browseId }.sortedWith(compareByDescending<Release> { it.fresh }.thenByDescending { it.at }.thenByDescending { it.album.year }).take(200)
        return was.copy(known = known, looked = looked, list = list) to new
    }

    suspend fun load(ctx: Context) { one.withLock { open(ctx) } }
    suspend fun seen() { if (file != null) keep(state.value.copy(seenAt = System.currentTimeMillis())) }

    // ---------------------------------------------------------------- once a day, when it is wanted
    private const val JOB = 7102
    private const val CHANNEL = "releases"

    fun schedule(ctx: Context) {
        val s = ctx.getSystemService(JobScheduler::class.java) ?: return
        if (!Opt.releaseNotes.value) { s.cancel(JOB); return }
        if (s.getPendingJob(JOB) != null) return
        runCatching { s.schedule(JobInfo.Builder(JOB, ComponentName(ctx, ReleasesJob::class.java)).setPeriodic(12 * HOUR).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build()) }
    }

    fun tell(ctx: Context, new: List<Release>) {
        if (new.isEmpty() || !Opt.releaseNotes.value) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        ctx.getSystemService(NotificationManager::class.java)?.createNotificationChannel(NotificationChannel(CHANNEL, tr("Keluaran baharu", "New releases"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = Intent(ctx, MainActivity::class.java).setAction("com.mouara.music.RELEASES").putExtra(Shortcuts.GO, "releases").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val lines = new.take(6).map { "${it.artist} · ${it.album.title}" }
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_stat_mouara).setContentTitle(if (new.size == 1) tr("Baharu daripada ${new[0].artist}", "New from ${new[0].artist}") else tr("${new.size} keluaran baharu", "${new.size} new releases"))
            .setContentText(if (new.size == 1) new[0].album.title else lines.joinToString(", ")).setStyle(NotificationCompat.BigTextStyle().bigText(if (new.size == 1) new[0].album.title else lines.joinToString("\n")))
            .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(ctx, JOB, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        runCatching { NotificationManagerCompat.from(ctx).notify(JOB, n) }
    }
}

class ReleasesJob : JobService() {
    private var job: Job? = null
    override fun onStartJob(p: JobParameters): Boolean {
        job = App.scope.launch { runCatching { val a = withContext(Dispatchers.IO) { Library.data.value.artists }; Releases.tell(applicationContext, Releases.look(applicationContext, a)) }; jobFinished(p, false) }
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { job?.cancel(); return true }
}
