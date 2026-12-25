package com.mouara.car.car

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mouara.car.MainActivity
import com.mouara.car.core.Prefs

/**
 * Opens Mouara Car when the head unit starts. Head units send BOOT_COMPLETED on a cold start; many Chinese units
 * only "wake" (ACC on) and send QUICKBOOT_POWERON or their own ACC broadcasts instead, so those are listened to too.
 * On Android 10+ an app may only open itself from the background when it holds "Display over other apps"
 * (Settings → Car asks for it). The last queue resumes by itself when Prefs.resumeOnStart is on.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        // App.onCreate has already run (and initialised Prefs) before any receiver is called.
        if (!Prefs.carBootStart.value) return
        runCatching {
            ctx.startActivity(
                Intent(ctx, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("car_boot", true),
            )
        }
    }
}
