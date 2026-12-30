package com.mouara.music.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Opt
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.widget.MoreWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Lets Tasker, MacroDroid and the like steer the player: a broadcast with one of [actions]. Only when switched on in the
 * settings, because Android cannot tell which app a broadcast came from.
 */
class ControlReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) { if (Opt.tasker.value) run(ctx.applicationContext, i.action.orEmpty().removePrefix(HEAD), i) }

    companion object {
        const val HEAD = "com.mouara.music.control."
        val actions = listOf("PLAY", "PAUSE", "TOGGLE", "NEXT", "PREVIOUS", "LIKE", "SHUFFLE", "PLAYLIST", "SLEEP")

        internal fun run(ctx: Context, what: String, i: Intent) {
            if (what !in actions) return
            val s = PlaybackService.instance
            if (s == null) {
                // The player sleeps: it can be woken to play on, but Android may refuse that while the app is not in use.
                if (what == "PLAY" || what == "TOGGLE" || what == "PLAYLIST") runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, PlaybackService::class.java).setAction(PlaybackService.ACTION_CONTROL).putExtra("what", what).putExtra("name", i.getStringExtra("name"))) }
                return
            }
            s.obey(what, i.getStringExtra("name"), i.getIntExtra("minutes", i.getStringExtra("minutes")?.trim()?.toIntOrNull() ?: 0))
        }
    }
}

/** Quick settings: like the song that plays. */
class LikeTile : TileService() {
    private var scope: CoroutineScope? = null
    override fun onStartListening() { scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { s -> s.launch { combine(NowPlaying.song, Library.data) { a, d -> a to (a != null && a.id in d.likedAt) }.collect { (a, on) ->
        qsTile?.apply { state = if (a == null) Tile.STATE_UNAVAILABLE else if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; label = tr("Suka lagu ini", "Like this song"); if (Build.VERSION.SDK_INT >= 29) subtitle = a?.title ?: tr("Tiada lagu", "No song"); updateTile() } } } } }
    override fun onStopListening() { scope?.cancel(); scope = null }
    override fun onClick() { val s = PlaybackService.instance; if (s != null) s.toggleLike() else NowPlaying.song.value?.let { Library.toggleLike(it) } }
}

/** Quick settings: the sleep timer. A tap goes from off to 15, 30, 60 minutes and off again. */
class SleepTile : TileService() {
    private var scope: CoroutineScope? = null
    override fun onStartListening() { scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { s -> s.launch { NowPlaying.sleepAt.collect { at ->
        qsTile?.apply { state = if (PlaybackService.instance == null) Tile.STATE_UNAVAILABLE else if (at > 0) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; label = tr("Pemasa tidur", "Sleep timer"); if (Build.VERSION.SDK_INT >= 29) subtitle = if (at > 0) tr("Tamat ", "Ends ") + android.text.format.DateFormat.format("HH:mm", at) else tr("Mati", "Off"); updateTile() } } } } }
    override fun onStopListening() { scope?.cancel(); scope = null }
    override fun onClick() { val s = PlaybackService.instance ?: return; val at = NowPlaying.sleepAt.value; s.setSleepTimer(following(if (at > 0) ((at - System.currentTimeMillis()) / 60_000.0).let { Math.ceil(it).toInt() } else 0)) }
    companion object { internal fun following(left: Int) = when { left <= 0 -> 15; left <= 15 -> 30; left <= 30 -> 60; else -> 0 } }
}

/** Tells when everything asked for is on the phone, if nobody is looking. */
object DownloadNote {
    private var n = 0; private var job: Job? = null
    /** After each song; [left] are still on their way. */
    fun done(ctx: Context, left: Int) {
        n++; if (left > 0 || !Opt.downloadNote.value) { if (left == 0) n = 0; return }
        job?.cancel(); job = App.scope.launch {
            kotlinx.coroutines.delay(1500); if (Downloads.running.isNotEmpty()) return@launch
            val k = n; n = 0; if (k == 0 || androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return@launch
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return@launch
            ctx.getSystemService(android.app.NotificationManager::class.java)?.createNotificationChannel(android.app.NotificationChannel("downloads", tr("Muat turun siap", "Downloads finished"), android.app.NotificationManager.IMPORTANCE_LOW))
            val open = android.app.PendingIntent.getActivity(ctx, 7103, com.mouara.music.core.Shortcuts.intent(ctx, "downloads"), android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
            runCatching { androidx.core.app.NotificationManagerCompat.from(ctx).notify(7103, androidx.core.app.NotificationCompat.Builder(ctx, "downloads").setSmallIcon(R.drawable.ic_stat_mouara).setContentTitle(tr("Muat turun siap", "Downloads finished")).setContentText(tr("$k lagu ada dalam telefon", if (k == 1) "1 song is on the phone" else "$k songs are on the phone")).setAutoCancel(true).setContentIntent(open).build()) }
        }
    }
}
