package com.mouara.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.widget.RemoteViews
import com.mouara.music.MainActivity
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.formatTime
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Home screen widgets, all plain RemoteViews: rebuilt fully only when the song, artwork or play state
 * changes, with tiny partial updates for progress and the lyric line, so they never flicker.
 */
object Widgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    @Volatile private var plateWide: Bitmap? = null
    @Volatile private var platePill: Bitmap? = null
    @Volatile private var artSquare: Bitmap? = null
    @Volatile private var artSmall: Bitmap? = null
    @Volatile private var artRound: Bitmap? = null
    private var artFor: Bitmap? = null
    private var builtOnce = false

    private fun ids(ctx: Context, cls: Class<*>): IntArray =
        runCatching { AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, cls)) }.getOrDefault(IntArray(0))

    private fun any(ctx: Context) = listOf(NowPlayingWidgetReceiver::class.java, LyricWidgetReceiver::class.java, PillWidgetReceiver::class.java).any { ids(ctx, it).isNotEmpty() }

    fun refresh(ctx: Context) {
        if (com.mouara.music.core.Safe.off(com.mouara.music.core.Safe.Part.Widgets)) return
        MoreWidgets.refresh(ctx)
        if (!any(ctx)) return
        job?.cancel()
        job = scope.launch {
            delay(180)
            val art = NowPlaying.art.value
            if (art !== artFor || !builtOnce) {
                artFor = art; builtOnce = true
                val accent = NowPlaying.accent.value
                val style = Prefs.widgetStyle.value
                plateWide = Plate.make(art, accent, 900, 400, style)
                platePill = Plate.make(art, accent, 760, 160, style)
                artSquare = art?.let { Plate.rounded(it, 300, 54f) }
                artSmall = art?.let { Plate.rounded(it, 120, 26f) }
                artRound = art?.let { Plate.rounded(it, 160, 80f) }
            }
            runCatching { pushAll(ctx) }
        }
    }

    private fun pi(ctx: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(ctx, code, Intent(ctx, WidgetActionReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun openPi(ctx: Context, lyrics: Boolean = false): PendingIntent = PendingIntent.getActivity(
        ctx, if (lyrics) 91 else 90,
        Intent(ctx, MainActivity::class.java).putExtra("open_player", true).putExtra("open_lyrics", lyrics)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun setTimes(rv: RemoteViews, id: Int, progressId: Int) {
        val pos = NowPlaying.position.value
        val dur = NowPlaying.duration.value
        rv.setChronometer(id, SystemClock.elapsedRealtime() - pos, null, NowPlaying.playing.value)
        rv.setProgressBar(progressId, 1000, if (dur > 0) (pos * 1000 / dur).toInt().coerceIn(0, 1000) else 0, false)
    }

    private fun buildNow(ctx: Context): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_now).apply {
        val s = NowPlaying.song.value
        val playing = NowPlaying.playing.value
        plateWide?.let { setImageViewBitmap(R.id.w_bg, it) }
        val art = artSquare
        if (art != null) setImageViewBitmap(R.id.w_art, art) else setImageViewResource(R.id.w_art, R.drawable.widget_note)
        setTextViewText(R.id.w_title, s?.title ?: "Mouara")
        setTextViewText(R.id.w_artist, s?.artistText ?: tr("Sentuh untuk mula", "Tap to start listening"))
        setImageViewResource(R.id.w_play, if (playing) R.drawable.widget_pause_dark else R.drawable.widget_play_dark)
        val liked = s != null && Library.isLiked(s.id)
        setImageViewResource(R.id.w_like, if (liked) R.drawable.widget_heart_fill else R.drawable.widget_heart)
        setTextViewText(R.id.w_total, formatTime(NowPlaying.duration.value))
        setTimes(this, R.id.w_elapsed, R.id.w_progress)
        setOnClickPendingIntent(R.id.w_root, openPi(ctx))
        setOnClickPendingIntent(R.id.w_play, pi(ctx, PlaybackService.ACTION_TOGGLE, 1))
        setOnClickPendingIntent(R.id.w_next, pi(ctx, PlaybackService.ACTION_NEXT, 2))
        setOnClickPendingIntent(R.id.w_prev, pi(ctx, PlaybackService.ACTION_PREV, 3))
        setOnClickPendingIntent(R.id.w_like, pi(ctx, PlaybackService.ACTION_LIKE, 4))
    }

    private fun lyricTexts(): Pair<String, String> {
        val song = NowPlaying.song.value
        val l = NowPlaying.lyrics.value
        val i = NowPlaying.line.value
        val cur = l?.lines?.getOrNull(i)?.text?.ifBlank { "♪" }
        val main = when {
            song == null -> tr("Mainkan lagu, lirik akan muncul di sini", "Play a song and its lyrics show up here")
            l == null -> tr("Lirik tiada untuk lagu ini", "No lyrics for this song")
            !l.synced -> l.lines.firstOrNull { it.text.isNotBlank() }?.text ?: "♪"
            cur == null -> "♪  ♪  ♪"
            else -> cur
        }
        return main to NowPlaying.nextLineText()
    }

    private fun buildLyric(ctx: Context): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_lyric).apply {
        val s = NowPlaying.song.value
        plateWide?.let { setImageViewBitmap(R.id.l_bg, it) }
        val art = artSmall
        if (art != null) setImageViewBitmap(R.id.l_art, art) else setImageViewResource(R.id.l_art, R.drawable.widget_note)
        setTextViewText(R.id.l_title, s?.title ?: tr("Lirik", "Lyrics"))
        setTextViewText(R.id.l_artist, s?.artistText ?: "Mouara")
        setImageViewResource(R.id.l_play, if (NowPlaying.playing.value) R.drawable.widget_pause_dark else R.drawable.widget_play_dark)
        val (main, next) = lyricTexts()
        setTextViewText(R.id.l_line, main)
        setTextViewText(R.id.l_next, next)
        setTimes(this, R.id.l_elapsed, R.id.l_progress)
        setOnClickPendingIntent(R.id.l_root, openPi(ctx, lyrics = true))
        setOnClickPendingIntent(R.id.l_play, pi(ctx, PlaybackService.ACTION_TOGGLE, 11))
        setOnClickPendingIntent(R.id.l_next_btn, pi(ctx, PlaybackService.ACTION_NEXT, 12))
        setOnClickPendingIntent(R.id.l_prev_btn, pi(ctx, PlaybackService.ACTION_PREV, 13))
    }

    private fun buildPill(ctx: Context): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_pill).apply {
        val s = NowPlaying.song.value
        platePill?.let { setImageViewBitmap(R.id.p_bg, it) }
        val art = artRound
        if (art != null) setImageViewBitmap(R.id.p_art, art) else setImageViewResource(R.id.p_art, R.drawable.widget_note)
        setTextViewText(R.id.p_title, s?.title ?: "Mouara")
        setTextViewText(R.id.p_artist, s?.artistText ?: tr("Sentuh untuk mula", "Tap to start"))
        setImageViewResource(R.id.p_play, if (NowPlaying.playing.value) R.drawable.widget_pause_dark else R.drawable.widget_play_dark)
        setOnClickPendingIntent(R.id.p_root, openPi(ctx))
        setOnClickPendingIntent(R.id.p_play, pi(ctx, PlaybackService.ACTION_TOGGLE, 21))
        setOnClickPendingIntent(R.id.p_next, pi(ctx, PlaybackService.ACTION_NEXT, 22))
    }

    private fun pushAll(ctx: Context) {
        val m = AppWidgetManager.getInstance(ctx)
        ids(ctx, NowPlayingWidgetReceiver::class.java).takeIf { it.isNotEmpty() }?.let { m.updateAppWidget(it, buildNow(ctx)) }
        ids(ctx, LyricWidgetReceiver::class.java).takeIf { it.isNotEmpty() }?.let { m.updateAppWidget(it, buildLyric(ctx)) }
        ids(ctx, PillWidgetReceiver::class.java).takeIf { it.isNotEmpty() }?.let { m.updateAppWidget(it, buildPill(ctx)) }
    }

    /** Freshly placed widget: draw it right away. */
    fun onPlaced(ctx: Context) { builtOnce = false; refresh(ctx) }

    /** Every few seconds while playing: move the progress bars only. */
    fun updateProgress(ctx: Context) {
        if (com.mouara.music.core.Safe.off(com.mouara.music.core.Safe.Part.Widgets)) return
        val m = AppWidgetManager.getInstance(ctx)
        ids(ctx, NowPlayingWidgetReceiver::class.java).takeIf { it.isNotEmpty() }?.let {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_now); setTimes(rv, R.id.w_elapsed, R.id.w_progress)
            runCatching { m.partiallyUpdateAppWidget(it, rv) }
        }
        ids(ctx, LyricWidgetReceiver::class.java).takeIf { it.isNotEmpty() }?.let {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_lyric); setTimes(rv, R.id.l_elapsed, R.id.l_progress)
            runCatching { m.partiallyUpdateAppWidget(it, rv) }
        }
    }

    /** New lyric line: swap the two text lines only. */
    fun refreshLyrics(ctx: Context) {
        if (com.mouara.music.core.Safe.off(com.mouara.music.core.Safe.Part.Widgets)) return
        if (!Prefs.widgetLyrics.value) return
        val ly = ids(ctx, LyricWidgetReceiver::class.java)
        if (ly.isEmpty()) return
        val (main, next) = lyricTexts()
        val rv = RemoteViews(ctx.packageName, R.layout.widget_lyric)
        rv.setTextViewText(R.id.l_line, main)
        rv.setTextViewText(R.id.l_next, next)
        runCatching { AppWidgetManager.getInstance(ctx).partiallyUpdateAppWidget(ly, rv) }
    }
}

/** Paints the liquid-glass plates behind the widgets (blurred cover, frost, curved light, rim glow). */
object Plate {
    private fun blur(src: Bitmap, w: Int, h: Int): Bitmap {
        val tiny = Bitmap.createScaledBitmap(src, 14, (14f * src.height / src.width).toInt().coerceAtLeast(1), true)
        val mid = Bitmap.createScaledBitmap(tiny, 56, (56f * tiny.height / tiny.width).toInt().coerceAtLeast(1), true)
        return Bitmap.createScaledBitmap(mid, w, h, true)
    }

    private fun square(src: Bitmap): Bitmap {
        val side = minOf(src.width, src.height)
        return Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
    }

    fun make(art: Bitmap?, accent: Int, w: Int, h: Int, style: String): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val r = RectF(0f, 0f, w.toFloat(), h.toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (style == "solid" || art == null) {
            p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), intArrayOf(0xFF0A0B0F.toInt(), accent, 0xFF14161E.toInt()), null, Shader.TileMode.CLAMP)
            if (style == "solid" && art != null) p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), intArrayOf(0xFF0A0B0F.toInt(), 0xFF1A1C24.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(r, p)
        } else {
            val sq = square(art)
            val side = maxOf(w, h)
            val img = blur(sq, side, side)
            p.shader = BitmapShader(img, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setTranslate(-(side - w) / 2f, -(side - h) / 2f) })
            }
            p.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.35f) })
            c.drawRect(r, p)
            p.colorFilter = null
        }
        if (style == "minimal") {
            p.shader = null; p.color = 0x99000000.toInt(); c.drawRect(r, p)
            return out
        }
        // Liquid glass (1.7): frost, artwork-coloured wash, a soft diagonal specular band, caustic glow and a vignette
        // that keeps the text readable. The rim and top sheen are separate drawables so they never get cropped.
        p.shader = null; p.color = 0x1FFFFFFF; c.drawRect(r, p)
        p.color = 0x47000000; c.drawRect(r, p)
        val wash = (accent and 0x00FFFFFF) or 0x4D000000
        p.shader = RadialGradient(0f, 0f, maxOf(w, h) * 0.9f, intArrayOf(wash, 0x00000000), null, Shader.TileMode.CLAMP)
        c.drawRect(r, p)
        p.shader = LinearGradient(w * 0.05f, 0f, w * 0.55f, h.toFloat(), intArrayOf(0x00FFFFFF, 0x2EFFFFFF, 0x00FFFFFF), floatArrayOf(0.3f, 0.5f, 0.7f), Shader.TileMode.CLAMP)
        c.drawRect(r, p)
        p.shader = RadialGradient(w * 0.85f, h * 1.25f, maxOf(w, h) * 0.6f, intArrayOf(0x24FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        c.drawRect(r, p)
        p.shader = RadialGradient(w / 2f, h / 2f, maxOf(w, h) * 0.75f, intArrayOf(0x00000000, 0x00000000, 0x40000000), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(r, p)
        return out
    }

    fun rounded(src: Bitmap, size: Int, radius: Float): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val crop = Bitmap.createScaledBitmap(square(src), size, size, true)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(crop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        Canvas(out).drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), radius, radius, p)
        return out
    }
}

class NowPlayingWidgetReceiver : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.onPlaced(context)
}

class LyricWidgetReceiver : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.onPlaced(context)
}

class PillWidgetReceiver : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.onPlaced(context)
}

/** Widget buttons land here and drive the player service directly. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (MoreWidgets.handle(context, intent)) return
        val s = PlaybackService.instance
        if (s == null) {
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("resume", true))
            return
        }
        val p = s.remote
        when (intent.action) {
            PlaybackService.ACTION_TOGGLE -> if (p.isPlaying) p.pause() else { p.prepare(); p.play() }
            PlaybackService.ACTION_NEXT -> p.seekToNext()
            PlaybackService.ACTION_PREV -> p.seekToPrevious()
            PlaybackService.ACTION_LIKE -> s.toggleLike()
        }
    }
}
