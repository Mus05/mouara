package com.mouara.music.geng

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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.mouara.music.App
import com.mouara.music.MainActivity
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Something worth a notification. */
internal data class Ring(val place: Place, val title: String, val text: String, val at: Long)

/**
 * Tells about new messages while Mouara is not on screen. At once while the app is alive (music playing keeps it so);
 * otherwise a small job looks about every quarter of an hour, because sending a push would need a paid server.
 */
object Bell {
    private const val CHANNEL = "geng"
    private const val TALK = "geng_talk"
    private var since = 0L
    private var job: Job? = null
    /** Newest message already told about, by place. */
    private val told = HashMap<String, Long>()

    fun start(ctx: Context, c: GengClient, scope: CoroutineScope) {
        val m = ctx.getSystemService(NotificationManager::class.java) ?: return
        m.createNotificationChannel(NotificationChannel(CHANNEL, tr("Mesej geng", "Gang messages"), NotificationManager.IMPORTANCE_HIGH))
        scope.launch {
            combine(c.cloud.uid, GengPrefs.member.flow, GengPrefs.rings.flow, com.mouara.music.core.Eco.resting(com.mouara.music.core.Eco.net)) { u, m, r, eco -> if (u == null || !m || !r) 0 else if (eco) 60 else 15 }
                .distinctUntilChanged().collect { schedule(ctx, it) }
        }
        since = GengPrefs.rungAt.value
        job?.cancel()
        job = scope.launch {
            c.gangs.filterNotNull().map { it.keys to it.mapValues { g -> g.value.name } }.distinctUntilChanged().collectLatest { (gangs, names) ->
                coroutineScope {
                    gangs.forEach { g -> launch { c.friends(g).collect { com.mouara.music.widget.MoreWidgets.told(ctx, it, c.me) } } }
                    gangs.forEach { g -> launch { combine(Inbox(c).channels(g), c.channels(g), c.friends(g)) { n, ch, f -> channelRings(c.me.orEmpty(), g, names[g].orEmpty(), n, ch, f) }.collect { ring(ctx, it) } } }
                    if (gangs.isNotEmpty()) launch { combine(Inbox(c).direct(), combine(gangs.map { c.friends(it) }) { l -> l.flatMap { it }.associateBy { it.id } }) { n, f -> directRings(c.me.orEmpty(), n, f) }.collect { ring(ctx, it) } }
                }
            }
        }
    }

    internal fun channelRings(me: String, g: String, gang: String, n: Inbox.News, ch: Map<String, Channel>, f: List<Friend>): List<Ring> = n.unread.mapNotNull { c ->
        val l = n.last[c] ?: return@mapNotNull null; val name = ch[c]?.name ?: return@mapNotNull null
        if (l.by == me || ChatPrefs.has(ChatPrefs.blocked, l.by)) null else Ring(Place(g, c), "#$name · $gang", (f.firstOrNull { it.id == l.by }?.person?.name?.let { "$it: " } ?: "") + l.text, l.at)
    }

    internal fun directRings(me: String, n: Inbox.News, f: Map<String, Friend>): List<Ring> = n.unread.filterNot { ChatPrefs.has(ChatPrefs.blocked, it) }.mapNotNull { u -> n.last[u]?.let { l -> f[u]?.let { Ring(Place.between(l.gang, me, u), it.person.name, l.text, l.at) } } }

    private val watching: Boolean get() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun ring(ctx: Context, all: List<Ring>) {
        val new = all.filter { it.at > maxOf(since, told[it.place.mark] ?: 0) && wanted(it) }
        if (new.isEmpty()) return
        new.forEach { told[it.place.mark] = it.at }
        GengPrefs.rungAt.value = maxOf(GengPrefs.rungAt.value, new.maxOf { it.at })
        if (!ChatPrefs.quietNow()) com.mouara.music.drive.Speaker.messages(new.map { it.title.substringBefore(" · ").removePrefix("#") to it.text })
        if (watching || !GengPrefs.rings.value || ChatPrefs.quietNow()) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        new.forEach { r ->
            val open = Intent(ctx, MainActivity::class.java).setAction("com.mouara.music.GENG." + r.place.mark).putExtra(TALK, listOf(r.place.gang, r.place.channel, r.place.a, r.place.b, r.title.substringBefore(" · ").removePrefix("#")).joinToString("\n"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_stat_mouara).setContentTitle(r.title).setContentText(r.text).setStyle(NotificationCompat.BigTextStyle().bigText(r.text))
                .setWhen(r.at).setShowWhen(true).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_MESSAGE).setPriority(NotificationCompat.PRIORITY_HIGH)
                .addAction(Answer.action(ctx, r.place))
                .setContentIntent(PendingIntent.getActivity(ctx, r.place.mark.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
            runCatching { NotificationManagerCompat.from(ctx).notify(r.place.mark, 71, n) }
        }
    }

    internal fun wanted(r: Ring) = !ChatPrefs.has(ChatPrefs.muted, r.place.mark)

    /** The place was opened: its notification has done its work. */
    fun quiet(place: Place) { runCatching { NotificationManagerCompat.from(App.ctx).cancel(place.mark, 71) } }

    /** Opens the talk a notification was about. */
    fun open(i: Intent?): Boolean {
        val p = i?.getStringExtra(TALK)?.split('\n')?.takeIf { it.size == 5 } ?: return false
        i.removeExtra(TALK)
        Nav.playerOpen = false; if (Nav.tab != Tab.Geng) Nav.select(Tab.Geng)
        GengPrefs.here.value = p[0]
        Nav.push(Route.GengChat(Place(p[0], p[1], p[2], p[3]), p[4])); return true
    }

    /** Every [minutes], or not at all (0). */
    private fun schedule(ctx: Context, minutes: Int) {
        val s = ctx.getSystemService(JobScheduler::class.java) ?: return
        if (minutes == 0) { s.cancel(JOB); return }
        if (s.getPendingJob(JOB)?.intervalMillis == minutes * 60_000L) return
        runCatching { s.schedule(JobInfo.Builder(JOB, ComponentName(ctx, BellJob::class.java)).setPeriodic(minutes * 60_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(false).build()) }
    }

    private const val JOB = 7101
}

/** Being started is enough: the app connects by itself, and [Bell] tells what is new. This only keeps it awake meanwhile. */
class BellJob : JobService() {
    private var job: Job? = null
    override fun onStartJob(p: JobParameters): Boolean {
        val c = Geng.client ?: return false
        job = App.scope.launch { runCatching { withTimeoutOrNull(25_000) { Line.hold { delay(6000) } } }; jobFinished(p, false) }
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { job?.cancel(); return false }
}

/** Writing back from the notification itself. */
class Answer : android.content.BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val text = androidx.core.app.RemoteInput.getResultsFromIntent(i)?.getCharSequence(KEY)?.toString()?.trim().orEmpty(); val p = i.getStringExtra(PLACE)?.split('\n')?.takeIf { it.size == 4 } ?: return
        val place = Place(p[0], p[1], p[2], p[3]); val c = Geng.client
        if (text.isEmpty() || c == null) { Bell.quiet(place); return }
        // A receiver may take about ten seconds; the line has to be opened in them.
        val wait = goAsync()
        App.scope.launch {
            val ok = withTimeoutOrNull(9000) { runCatching { Line.hold { Room(c, place).say(text) } }.isSuccess } == true
            if (ok) Bell.quiet(place) else {
                // What was written must not be lost: it waits in the chat.
                ChatPrefs.draft(place.mark, text)
                runCatching { NotificationManagerCompat.from(ctx).notify(place.mark, 71, NotificationCompat.Builder(ctx, "geng").setSmallIcon(R.drawable.ic_stat_mouara).setContentTitle(tr("Belum dihantar", "Not sent yet")).setContentText(tr("Balasan kau menunggu dalam chat.", "Your reply is waiting in the chat.")).setAutoCancel(true).build()) }
            }
            wait.finish()
        }
    }

    companion object {
        private const val KEY = "text"; private const val PLACE = "place"
        internal fun action(ctx: Context, p: Place): NotificationCompat.Action {
            val i = Intent(ctx, Answer::class.java).setAction("com.mouara.music.ANSWER." + p.mark).putExtra(PLACE, listOf(p.gang, p.channel, p.a, p.b).joinToString("\n"))
            val at = PendingIntent.getBroadcast(ctx, p.mark.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            return NotificationCompat.Action.Builder(R.drawable.ic_reply, tr("Balas", "Reply"), at).addRemoteInput(androidx.core.app.RemoteInput.Builder(KEY).setLabel(tr("Balas", "Reply")).build()).setAllowGeneratedReplies(true).build()
        }
    }
}
