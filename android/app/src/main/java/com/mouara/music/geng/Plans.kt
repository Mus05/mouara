package com.mouara.music.geng

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.mouara.music.App
import com.mouara.music.MainActivity
import com.mouara.music.R
import com.mouara.music.core.Pref
import com.mouara.music.core.str
import com.mouara.music.core.tr

/** Reminds this phone of planned sessions it said yes to, ten minutes before. Works without the app and without a line. */
object Plans {
    /** "key\ttime\ttitle", one a line: what Android was asked to wake us for. */
    private val saved = str("plans_mine", "")
    val prefs: List<Pref<*>> get() = listOf(saved)
    const val EARLY = 10 * 60_000L

    private fun intent(ctx: Context, key: String, title: String = "") = PendingIntent.getBroadcast(ctx, key.hashCode(), Intent(ctx, PlanReceiver::class.java).setAction("com.mouara.music.PLAN.$key").putExtra("title", title), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Called with what the gang has planned whenever it is seen. [g] is part of the key, so one gang does not clear another's. */
    fun remember(ctx: Context, g: String, plans: Map<String, Plan>, me: String, now: Long = System.currentTimeMillis()) {
        val want = plans.filterValues { it.yes[me] == true && it.time - EARLY > now }.entries.associate { "$g/${it.key}" to it.value }
        val old = saved.value.split('\n').mapNotNull { l -> l.split('\t').takeIf { it.size == 3 }?.let { it[0] to (it[1].toLong() to it[2]) } }.toMap()
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        (old.keys.filter { it.startsWith("$g/") } - want.keys).forEach { am.cancel(intent(ctx, it)) }
        want.forEach { (k, p) -> if (old[k]?.first != p.time) runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.time - EARLY, intent(ctx, k, p.title)) } }
        val keep = old.filterKeys { !it.startsWith("$g/") }.filterValues { it.first > now } + want.mapValues { it.value.time to it.value.title.replace('\t', ' ').replace('\n', ' ') }
        saved.value = keep.entries.joinToString("\n") { "${it.key}\t${it.value.first}\t${it.value.second}" }
    }

    /** After the phone was switched on, everything it was told is forgotten. */
    fun again(ctx: Context, now: Long = System.currentTimeMillis()) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        saved.value.split('\n').mapNotNull { l -> l.split('\t').takeIf { it.size == 3 } }.filter { it[1].toLong() - EARLY > now }.forEach { runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it[1].toLong() - EARLY, intent(ctx, it[0], it[2])) } }
    }
}

class PlanReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val m = ctx.getSystemService(NotificationManager::class.java) ?: return
        m.createNotificationChannel(NotificationChannel("plans", tr("Rancangan sesi", "Planned sessions"), NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 7401, Intent(ctx, MainActivity::class.java).putExtra(com.mouara.music.core.Shortcuts.GO, "geng").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching { m.notify(i.action.hashCode(), NotificationCompat.Builder(ctx, "plans").setSmallIcon(R.drawable.ic_stat_mouara).setContentTitle(i.getStringExtra("title").orEmpty().ifBlank { tr("Dengar bersama", "Listening together") }).setContentText(tr("Bermula dalam 10 minit", "Starts in 10 minutes")).setContentIntent(open).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).build()) }
    }
}
