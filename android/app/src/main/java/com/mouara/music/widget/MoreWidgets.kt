package com.mouara.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.widget.RemoteViews
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.mouara.music.MainActivity
import com.mouara.music.R
import com.mouara.music.core.Net
import com.mouara.music.core.Opt
import com.mouara.music.core.Prefs
import com.mouara.music.core.Safe
import com.mouara.music.core.Shortcuts
import com.mouara.music.core.formatMinutes
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.geng.Friend
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.toSong
import com.mouara.music.ui.screens.Listening
import com.mouara.music.yt.Song
import com.mouara.music.yt.hdArt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** What a friend listened to when this phone last heard of it. */
@Serializable
data class Heard(val name: String, val song: Song, val at: Long, val now: Boolean)

/** The widgets of 4.2: what comes next, playlists, the week, friends, and a small one. Plain RemoteViews like the others ([Widgets]). */
object MoreWidgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val art = object : LinkedHashMap<String, Bitmap>(24, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Bitmap>?) = size > 24 }
    val all = listOf(SmallWidgetReceiver::class.java, NextWidgetReceiver::class.java, ListsWidgetReceiver::class.java, WeekWidgetReceiver::class.java, FriendsWidgetReceiver::class.java)

    private fun ids(ctx: Context, c: Class<*>): IntArray = runCatching { AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, c)) }.getOrDefault(IntArray(0))

    fun refresh(ctx: Context) {
        if (Safe.off(Safe.Part.Widgets) || all.none { ids(ctx, it).isNotEmpty() }) return
        job?.cancel()
        job = scope.launch { delay(260); runCatching { push(ctx.applicationContext) } }
    }

    private suspend fun push(ctx: Context) {
        val m = AppWidgetManager.getInstance(ctx); val style = Prefs.widgetStyle.value; val accent = NowPlaying.accent.value; val now = NowPlaying.art.value
        fun has(c: Class<*>) = ids(ctx, c).takeIf { it.isNotEmpty() }
        has(SmallWidgetReceiver::class.java)?.let { m.updateAppWidget(it, small(ctx, Plate.make(now, accent, 380, 160, style))) }
        val card by lazy { Plate.make(now, accent, 900, 400, style) }
        has(NextWidgetReceiver::class.java)?.let { m.updateAppWidget(it, next(ctx, card, queue())) }
        has(ListsWidgetReceiver::class.java)?.let { m.updateAppWidget(it, lists(ctx, card, chosen(Library.data.value))) }
        has(WeekWidgetReceiver::class.java)?.let { m.updateAppWidget(it, week(ctx, card, Library.data.value)) }
        has(FriendsWidgetReceiver::class.java)?.let { m.updateAppWidget(it, friends(ctx, card, heard())) }
    }

    private fun act(ctx: Context, action: String, code: Int, more: Intent.() -> Unit = {}) = PendingIntent.getBroadcast(ctx, code, Intent(ctx, WidgetActionReceiver::class.java).setAction(action).apply(more), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun open(ctx: Context, to: String, code: Int) = PendingIntent.getActivity(ctx, code, Shortcuts.intent(ctx, to).setAction("com.mouara.music.W.$to"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun player(ctx: Context) = PendingIntent.getActivity(ctx, 90, Intent(ctx, MainActivity::class.java).putExtra("open_player", true).putExtra("open_lyrics", false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** A cover, small and round-cornered. From memory where possible: the same few come up again and again. */
    private suspend fun cover(ctx: Context, url: String?, size: Int = 120): Bitmap? {
        if (url == null) return null
        val k = "$url@$size"; synchronized(art) { art[k] }?.let { return it }
        val b = runCatching { ((coil.Coil.imageLoader(ctx).execute(ImageRequest.Builder(ctx).data(hdArt(url, 226)).size(226).allowHardware(false).build()) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap }.getOrNull() ?: return null
        return Plate.rounded(b, size, size * 0.2f).also { synchronized(art) { art[k] = it } }
    }
    private fun RemoteViews.pic(id: Int, b: Bitmap?) { if (b != null) setImageViewBitmap(id, b) else setImageViewResource(id, R.drawable.widget_note) }

    private val rows = intArrayOf(R.id.m_row0, R.id.m_row1, R.id.m_row2, R.id.m_row3); private val arts = intArrayOf(R.id.m_art0, R.id.m_art1, R.id.m_art2, R.id.m_art3); private val titles = intArrayOf(R.id.m_title0, R.id.m_title1, R.id.m_title2, R.id.m_title3); private val subs = intArrayOf(R.id.m_sub0, R.id.m_sub1, R.id.m_sub2)

    internal fun small(ctx: Context, plate: Bitmap) = RemoteViews(ctx.packageName, R.layout.widget_small).apply {
        setImageViewBitmap(R.id.m_bg, plate); pic(R.id.m_art0, NowPlaying.art.value?.let { Plate.rounded(it, 120, 60f) }); setImageViewResource(R.id.m_play, if (NowPlaying.playing.value) R.drawable.widget_pause_dark else R.drawable.widget_play_dark)
        setOnClickPendingIntent(R.id.m_root, player(ctx)); setOnClickPendingIntent(R.id.m_play, act(ctx, PlaybackService.ACTION_TOGGLE, 31)); setOnClickPendingIntent(R.id.m_next, act(ctx, PlaybackService.ACTION_NEXT, 32))
    }

    /** The next three songs with their places in the queue. */
    private suspend fun queue(): List<Pair<Int, Song>> = withContext(Dispatchers.Main) {
        val p = PlaybackService.instance?.player ?: return@withContext emptyList(); val t = p.currentTimeline; val out = ArrayList<Pair<Int, Song>>(); var i = p.currentMediaItemIndex
        while (out.size < 3 && !t.isEmpty) { i = t.getNextWindowIndex(i, androidx.media3.common.Player.REPEAT_MODE_OFF, p.shuffleModeEnabled); if (i < 0) break; p.getMediaItemAt(i).toSong()?.let { out += i to it } }
        out
    }

    internal suspend fun next(ctx: Context, plate: Bitmap, l: List<Pair<Int, Song>>) = RemoteViews(ctx.packageName, R.layout.widget_rows).apply {
        setImageViewBitmap(R.id.m_bg, plate); setTextViewText(R.id.m_head, if (l.isEmpty()) tr("Tiada lagu seterusnya", "Nothing comes next") else tr("Seterusnya", "Up next")); setOnClickPendingIntent(R.id.m_root, player(ctx))
        for (k in 0..2) { val x = l.getOrNull(k); setViewVisibility(rows[k], if (x == null) View.INVISIBLE else View.VISIBLE); if (x == null) continue
            pic(arts[k], cover(ctx, x.second.thumbnail)); setTextViewText(titles[k], x.second.title); setTextViewText(subs[k], x.second.artistText); setOnClickPendingIntent(rows[k], act(ctx, JUMP, 41 + k) { putExtra("at", x.first); putExtra("id", x.second.id) }) }
    }

    /** Pinned playlists first, then the ones used last. */
    internal fun chosen(d: LibraryData): List<LocalPlaylist> { val by = d.playlists.associateBy { "playlist:${it.id}" }; return (d.pins.mapNotNull { by[it] } + d.playlists.filter { "playlist:${it.id}" !in d.archived }).distinctBy { it.id }.filter { it.songs.isNotEmpty() || it.rule != null }.take(4) }

    internal suspend fun lists(ctx: Context, plate: Bitmap, l: List<LocalPlaylist>) = RemoteViews(ctx.packageName, R.layout.widget_lists).apply {
        setImageViewBitmap(R.id.m_bg, plate); setOnClickPendingIntent(R.id.m_root, open(ctx, "library", 50))
        for (k in 0..3) { val p = l.getOrNull(k); setViewVisibility(rows[k], if (p == null && k > 0) View.GONE else View.VISIBLE)
            if (p == null) { if (k == 0) { pic(arts[0], null); setTextViewText(titles[0], tr("Belum ada playlist", "No playlists yet")) }; continue }
            pic(arts[k], cover(ctx, p.cover, 200)); setTextViewText(titles[k], p.name); setOnClickPendingIntent(rows[k], act(ctx, LIST, 51 + k) { putExtra("id", p.id) }) }
    }

    internal fun week(ctx: Context, plate: Bitmap, d: LibraryData) = RemoteViews(ctx.packageName, R.layout.widget_week).apply {
        val s = Listening(d, 7); setImageViewBitmap(R.id.m_bg, plate); setTextViewText(R.id.m_head, tr("Minggu ini", "This week")); setTextViewText(R.id.m_title0, formatMinutes(s.ms)); setTextViewText(R.id.m_sub0, s.artists.firstOrNull()?.let { tr("Paling banyak: ", "Mostly ") + it.first } ?: tr("Belum ada lagu", "No songs yet"))
        setImageViewBitmap(R.id.m_art0, bars(s.week.map { it.second })); setOnClickPendingIntent(R.id.m_root, open(ctx, "stats", 60))
    }
    /** Today is the bright one. */
    internal fun bars(v: List<Long>): Bitmap {
        val w = 420; val h = 120; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG); val most = (v.maxOrNull() ?: 0).coerceAtLeast(1); val step = w / v.size.coerceAtLeast(1).toFloat()
        v.forEachIndexed { i, x -> p.color = if (i == v.lastIndex) -1 else 0x80FFFFFF.toInt(); val t = (h * x / most.toFloat()).coerceAtLeast(6f); c.drawRoundRect(RectF(i * step + step * 0.2f, h - t, (i + 1) * step - step * 0.2f, h.toFloat()), 9f, 9f, p) }
        return b
    }

    private val type = ListSerializer(Heard.serializer())
    fun heard(): List<Heard> = runCatching { Net.json.decodeFromString(type, Opt.friendSongs.value) }.getOrDefault(emptyList())
    /** Called whenever news of the gang arrives anyway; the widget never opens the line itself. */
    fun told(ctx: Context, l: List<Friend>, me: String?) {
        val new = l.filter { it.id != me && it.live.song != null }.map { Heard(it.person.name, it.live.song!!, if (it.live.listening) System.currentTimeMillis() else it.live.seen, it.live.listening) }; if (new.isEmpty()) return
        val was = heard(); val names = new.mapTo(HashSet()) { it.name }; val all = (new + was.filter { it.name !in names }.map { it.copy(now = false) }).sortedWith(compareByDescending<Heard> { it.now }.thenByDescending { it.at }).take(6)
        if (all.map { Triple(it.name, it.song.id, it.now) } != was.map { Triple(it.name, it.song.id, it.now) }) { Opt.friendSongs.value = Net.json.encodeToString(type, all); refresh(ctx) }
    }
    internal suspend fun friends(ctx: Context, plate: Bitmap, l: List<Heard>) = RemoteViews(ctx.packageName, R.layout.widget_rows).apply {
        setImageViewBitmap(R.id.m_bg, plate); setTextViewText(R.id.m_head, if (l.isEmpty()) tr("Belum ada lagu kawan. Buka tab Geng.", "No friends' songs yet. Open the Gang tab.") else tr("Kawan mendengar", "Friends listen to")); setOnClickPendingIntent(R.id.m_root, open(ctx, "geng", 70))
        for (k in 0..2) { val x = l.getOrNull(k); setViewVisibility(rows[k], if (x == null) View.INVISIBLE else View.VISIBLE); if (x == null) continue
            pic(arts[k], cover(ctx, x.song.thumbnail)); setTextViewText(titles[k], x.song.title); setTextViewText(subs[k], x.name + " · " + if (x.now) tr("sekarang", "now") else com.mouara.music.ui.geng.ago(x.at, System.currentTimeMillis())); setOnClickPendingIntent(rows[k], act(ctx, SONG, 71 + k) { putExtra("song", Net.json.encodeToString(Song.serializer(), x.song)) }) }
    }

    const val JUMP = "com.mouara.music.W_JUMP"; const val LIST = "com.mouara.music.W_LIST"; const val SONG = "com.mouara.music.W_SONG"

    /** A tap on a row. False: not one of these. */
    fun handle(ctx: Context, i: Intent): Boolean {
        val s = PlaybackService.instance
        when (i.action) {
            JUMP -> if (s == null) return false else s.player.let { p -> val at = i.getIntExtra("at", -1); if (at in 0 until p.mediaItemCount && p.getMediaItemAt(at).mediaId == i.getStringExtra("id")) { s.remote.seekTo(at, 0); s.remote.play() } else refresh(ctx) }
            LIST -> { val id = i.getStringExtra("id").orEmpty(); if (s == null) ctx.startActivity(Shortcuts.intent(ctx, "list:$id")) else playList(ctx, id) }
            SONG -> { val x = runCatching { Net.json.decodeFromString(Song.serializer(), i.getStringExtra("song").orEmpty()) }.getOrNull() ?: return true; if (s == null) ctx.startActivity(Shortcuts.intent(ctx, "song:${x.id}")) else { PlayerConn.connect(ctx.applicationContext); PlayerConn.playRadio(x) } }
            else -> return false
        }
        return true
    }

    fun playList(ctx: Context, id: String) {
        Library.playlist(id)?.rule?.let { Library.refill(id) }; val p = Library.playlist(id) ?: return
        if (p.songs.isNotEmpty()) { PlayerConn.connect(ctx.applicationContext); PlayerConn.play(p.songs, 0, from = p.name) }
    }
}

abstract class MoreWidget : AppWidgetProvider() { override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = MoreWidgets.refresh(context) }
class SmallWidgetReceiver : MoreWidget()
class NextWidgetReceiver : MoreWidget()
class ListsWidgetReceiver : MoreWidget()
class WeekWidgetReceiver : MoreWidget()
class FriendsWidgetReceiver : MoreWidget()
