package com.mouara.music.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.mouara.music.MainActivity
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.tr

/** "Rest your ears": after so many hours of music with no break of ten minutes, one quiet notification. */
object EarRest {
    private var minutes = 0
    private var last = 0L

    /** Called about once a minute while music plays. Returns true when it is time for a rest. */
    internal fun count(now: Long, hours: Int): Boolean {
        if (hours <= 0) { minutes = 0; return false }
        if (now - last > 10 * 60_000L) minutes = 0
        last = now
        if (++minutes < hours * 60) return false
        minutes = 0
        return true
    }

    fun minute(ctx: Context) {
        if (!count(System.currentTimeMillis(), Fx.earRest.value)) return
        runCatching {
            val m = ctx.getSystemService(NotificationManager::class.java)
            m.createNotificationChannel(NotificationChannel("rest", tr("Peringatan rehat telinga", "Ear rest reminder"), NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(ctx, 7, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            m.notify(77, NotificationCompat.Builder(ctx, "rest").setSmallIcon(R.drawable.ic_stat_mouara).setContentTitle(tr("Rehatkan telinga sekejap", "Give your ears a rest"))
                .setContentText(tr("Kau dah mendengar ${Fx.earRest.value} jam tanpa henti.", "You have been listening for ${Fx.earRest.value} hours without a break.")).setContentIntent(open).setAutoCancel(true).build())
        }
    }
}
