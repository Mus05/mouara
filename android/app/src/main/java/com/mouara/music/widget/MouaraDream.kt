package com.mouara.music.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.service.dreams.DreamService
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import com.mouara.music.core.Fx
import com.mouara.music.core.Lang
import com.mouara.music.playback.NowPlaying
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The phone's screen saver while it charges: a clock, the cover and the song. A plain View, because a dream is no activity. */
class MouaraDream : DreamService() {
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false; isFullscreen = true; isScreenBright = false
        setContentView(DreamFace(this))
    }
}

class DreamFace(ctx: Context) : View(ctx) {
    private val bold = runCatching { Typeface.create(androidx.core.content.res.ResourcesCompat.getFont(ctx, com.mouara.music.R.font.plus_jakarta_sans), Typeface.BOLD) }.getOrDefault(Typeface.DEFAULT_BOLD)
    private val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold }; private val pic = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private var tick: Runnable? = null
    /** For tests: a fixed moment. */
    internal var at: Long? = null

    override fun onAttachedToWindow() { super.onAttachedToWindow(); tick = object : Runnable { override fun run() { invalidate(); postDelayed(this, 15_000 - System.currentTimeMillis() % 15_000) } }.also { post(it) } }
    override fun onDetachedFromWindow() { tick?.let(::removeCallbacks); tick = null; super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val now = at ?: System.currentTimeMillis(); val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density; val minute = (now / 60_000).toInt()
        c.drawColor(0xFF000000.toInt())
        val art: Bitmap? = NowPlaying.art.value; val s = NowPlaying.song.value; val wide = w > h; val side = minOf(w, h) * if (wide) 0.5f else 0.46f
        // Everything moves a little each minute, so nothing burns into the screen.
        c.translate(((minute * 7) % 21 - 10) * d, ((minute * 5) % 25 - 12) * d)
        glow.shader = RadialGradient(w / 2, h * 0.4f, maxOf(w, h) * 0.55f, (NowPlaying.accent.value and 0xFFFFFF) or 0x38000000, 0, Shader.TileMode.CLAMP); c.drawRect(-w, -h, 2 * w, 2 * h, glow)
        val h24 = when (Fx.deskHours.value) { "12" -> false; "24" -> true; else -> android.text.format.DateFormat.is24HourFormat(context) }; val lang = if (Lang.ms) Locale("ms", "MY") else Locale.ENGLISH
        val time = SimpleDateFormat(if (h24) "HH:mm" else "h:mm", Locale.US).format(Date(now)); val date = SimpleDateFormat("EEEE, d MMMM", lang).format(Date(now))
        fun line(t: String, size: Float, alpha: Int, cx: Float, y: Float, room: Float) { p.textSize = size; p.color = (alpha shl 24) or 0xFFFFFF; p.textAlign = Paint.Align.CENTER; c.drawText(TextUtils.ellipsize(t, p, room, TextUtils.TruncateAt.END).toString(), cx, y, p) }
        val has = art != null && s != null; val cx = if (wide && has) w * 0.68f else w / 2; val top = if (wide || !has) h * 0.44f else h * 0.26f; val room = if (wide && has) w * 0.52f else w * 0.86f
        val big = minOf(room * 0.34f, h * 0.24f); line(time, big, 0xE6, cx, top, room); line(date, big * 0.17f, 0xA6, cx, top + big * 0.34f, room)
        if (has) {
            val x = if (wide) w * 0.22f else w / 2; val y = if (wide) h / 2 else h * 0.56f; val r = RectF(x - side / 2, y - side / 2, x + side / 2, y + side / 2)
            pic.shader = BitmapShader(art!!, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { val z = side / minOf(art.width, art.height); setScale(z, z); postTranslate(r.centerX() - art.width * z / 2, r.centerY() - art.height * z / 2) }) }; pic.alpha = 215
            c.drawRoundRect(r, 22 * d, 22 * d, pic)
            val ty = if (wide) top + big * 0.34f + 52 * d else r.bottom + 40 * d; line(s!!.title, 19 * d, 0xD9, cx, ty, room); line(s.artistText, 15 * d, 0x8C, cx, ty + 25 * d, room)
        }
    }
}
