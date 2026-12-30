package com.mouara.music.playback

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mouara.music.App
import com.mouara.music.MainActivity
import com.mouara.music.R
import com.mouara.music.core.CrashLog
import com.mouara.music.core.Net
import com.mouara.music.core.Pref
import com.mouara.music.core.long
import com.mouara.music.core.str
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.yt.Song
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.util.Calendar

/** Wakes up with a song. [days]: 1 Monday … 7 Sunday; empty: once. [source]: liked | downloads | queue | list:<playlist id>. */
@Serializable
data class Alarm(val id: Int, val hour: Int, val minute: Int, val days: Set<Int> = emptySet(), val on: Boolean = true, val source: String = "liked", val rise: Boolean = true)

/** Alarm clocks: which there are, and telling Android about the next one. What rings is [Ringer]. */
object Alarms {
    private val saved = str("alarms", "")
    /** A snoozed alarm: when, and which. */
    private val again = long("alarm_again", 0); private val againId = com.mouara.music.core.int("alarm_again_id", 0)
    val prefs: List<Pref<*>> get() = listOf(saved, again, againId)
    val pref: Pref<String> get() = saved
    const val SNOOZE = 9
    private const val ID = "alarm_id"

    val all: List<Alarm> get() = runCatching { Net.json.decodeFromString(ListSerializer(Alarm.serializer()), saved.value) }.getOrDefault(emptyList())
    private fun write(l: List<Alarm>) { saved.value = Net.json.encodeToString(ListSerializer(Alarm.serializer()), l.sortedBy { it.hour * 60 + it.minute }) }

    fun put(ctx: Context, a: Alarm) { write(all.filterNot { it.id == a.id } + a); schedule(ctx) }
    fun remove(ctx: Context, a: Alarm) { write(all.filterNot { it.id == a.id }); if (againId.value == a.id) again.value = 0; schedule(ctx) }
    fun newId() = (all.maxOfOrNull { it.id } ?: 0) + 1

    /** When [a] rings next, strictly after [now]. */
    fun next(a: Alarm, now: Long = System.currentTimeMillis()): Long {
        for (d in 0..7) {
            val c = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, d); set(Calendar.HOUR_OF_DAY, a.hour); set(Calendar.MINUTE, a.minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
            val day = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
            if (c.timeInMillis > now && (a.days.isEmpty() || day in a.days)) return c.timeInMillis
        }
        return now + 24 * 3600_000L
    }

    /** The first one of all that are on, the snoozed one included. */
    fun upcoming(now: Long = System.currentTimeMillis()): Pair<Long, Alarm>? {
        val l = all.filter { it.on }.map { next(it, now) to it }.toMutableList()
        if (again.value > now) all.firstOrNull { it.id == againId.value }?.let { l += again.value to it }
        return l.minByOrNull { it.first }
    }

    fun allowed(ctx: Context): Boolean = Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    private fun intent(ctx: Context, id: Int = 0) = PendingIntent.getBroadcast(ctx, 7300, Intent(ctx, AlarmReceiver::class.java).setAction(AlarmReceiver.RING).putExtra(ID, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Android only ever knows the next one. Called after every change, at every start, and after the phone was switched on. */
    fun schedule(ctx: Context, now: Long = System.currentTimeMillis()) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val n = upcoming(now)
        if (n == null) { am.cancel(intent(ctx)); return }
        if (!allowed(ctx)) return
        val show = PendingIntent.getActivity(ctx, 7301, Intent(ctx, MainActivity::class.java).putExtra(com.mouara.music.core.Shortcuts.GO, "alarms").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(n.first, show), intent(ctx, n.second.id)) }.onFailure { CrashLog.note("alarm", it) }
    }

    internal fun rang(ctx: Context, id: Int): Alarm? {
        val a = all.firstOrNull { it.id == id }
        if (againId.value == id) again.value = 0
        if (a != null && a.days.isEmpty()) write(all.map { if (it.id == id) it.copy(on = false) else it })
        schedule(ctx); return a
    }

    fun snooze(ctx: Context, a: Alarm, now: Long = System.currentTimeMillis()) { again.value = now + SNOOZE * 60_000L; againId.value = a.id; schedule(ctx, now) }
    internal fun idOf(i: Intent) = i.getIntExtra(ID, 0)

    /** What it plays: only what is on the phone when there is no internet. Empty: the phone's own alarm sound has to do. */
    fun songs(a: Alarm, d: LibraryData, online: Boolean, here: (Song) -> Boolean, queue: List<Song>): List<Song> {
        val l = when { a.source == "downloads" -> d.downloads; a.source == "queue" -> queue; a.source.startsWith("list:") -> d.playlists.firstOrNull { "list:${it.id}" == a.source }?.songs.orEmpty(); else -> d.liked }
        val can = if (online) l else l.filter(here)
        return can.shuffled().ifEmpty { if (online) d.liked.shuffled() else (d.downloads + d.local).filter(here).shuffled() }.take(60)
    }

    fun days(a: Alarm): String {
        val names = listOf(tr("Isn", "Mon"), tr("Sel", "Tue"), tr("Rab", "Wed"), tr("Kha", "Thu"), tr("Jum", "Fri"), tr("Sab", "Sat"), tr("Aha", "Sun"))
        return when { a.days.isEmpty() -> tr("Sekali", "Once"); a.days.size == 7 -> tr("Setiap hari", "Every day"); a.days == setOf(1, 2, 3, 4, 5) -> tr("Isnin hingga Jumaat", "Monday to Friday"); a.days == setOf(6, 7) -> tr("Hujung minggu", "Weekend"); else -> a.days.sorted().joinToString(", ") { names[it - 1] } }
    }
}

/** The time has come, or the phone was switched on or its clock changed. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        when (i.action) {
            RING -> {
                val a = Alarms.rang(ctx, Alarms.idOf(i)) ?: return
                runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, PlaybackService::class.java).setAction(PlaybackService.ACTION_ALARM).putExtra("id", a.id)) }.onFailure { CrashLog.note("alarm", it); Ringer.tone(ctx) }
            }
            STOP -> Ringer.stop(false)
            LATER -> Ringer.later(ctx)
            else -> { Alarms.schedule(ctx); com.mouara.music.geng.Plans.again(ctx) }
        }
    }
    companion object { const val RING = "com.mouara.music.ALARM"; const val STOP = "com.mouara.music.ALARM_STOP"; const val LATER = "com.mouara.music.ALARM_LATER" }
}

/** The alarm that is ringing now. It has to be heard: a song that does not start within twenty seconds gives way to the phone's own alarm sound. */
object Ringer {
    val now = MutableStateFlow<Alarm?>(null)
    private var watch: Job? = null
    private var tone: MediaPlayer? = null
    private const val CHANNEL = "alarm"
    const val NOTE = 72
    private const val PATIENCE = 20_000L

    fun start(s: PlaybackService, a: Alarm) {
        now.value = a; show(s, a)
        val songs = Alarms.songs(a, Library.data.value, Quality.online(), { it.isLocal || MediaCache.isDownloaded(it.id) }, s.shot()?.songs.orEmpty())
        if (songs.isEmpty()) tone(s) else s.wake(songs, a.rise)
        watch?.cancel()
        watch = s.launchMain {
            delay(PATIENCE); if (now.value != null && !s.player.isPlaying) tone(s)
            // Nobody is there: after half an hour it gives up, and does not play all day.
            delay(30 * 60_000L); stop(false)
        }
    }

    fun tone(ctx: Context) {
        if (tone != null) return
        val uri = RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        tone = runCatching { MediaPlayer().apply { setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()); setDataSource(ctx, uri); isLooping = true; prepare(); start() } }.onFailure { CrashLog.note("alarm tone", it) }.getOrNull()
    }

    /** [music]: the song may go on, as music. */
    fun stop(music: Boolean) {
        now.value = null; watch?.cancel(); watch = null
        runCatching { tone?.stop(); tone?.release() }; tone = null
        runCatching { App.ctx.getSystemService(NotificationManager::class.java)?.cancel(NOTE) }
        PlaybackService.instance?.awake(music)
    }

    fun later(ctx: Context) { now.value?.let { Alarms.snooze(ctx, it) }; stop(false) }

    private fun act(ctx: Context, action: String, code: Int) = PendingIntent.getBroadcast(ctx, code, Intent(ctx, AlarmReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun show(ctx: Context, a: Alarm) {
        val m = ctx.getSystemService(NotificationManager::class.java) ?: return
        m.createNotificationChannel(NotificationChannel(CHANNEL, tr("Penggera", "Alarm"), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        val open = PendingIntent.getActivity(ctx, 7302, Intent(ctx, com.mouara.music.ui.alarm.AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            m.notify(NOTE, NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_stat_mouara).setContentTitle("%02d:%02d".format(a.hour, a.minute)).setContentText(tr("Selamat bangun", "Time to wake up"))
                .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX).setOngoing(true).setContentIntent(open).setFullScreenIntent(open, true)
                .addAction(0, tr("Tunda ${Alarms.SNOOZE} minit", "Snooze ${Alarms.SNOOZE} min"), act(ctx, AlarmReceiver.LATER, 7303)).addAction(0, tr("Berhenti", "Stop"), act(ctx, AlarmReceiver.STOP, 7304)).build())
        }
    }
}
