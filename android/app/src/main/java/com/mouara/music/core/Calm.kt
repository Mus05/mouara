package com.mouara.music.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import com.mouara.music.App
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** The pace of every Compose animation: the phone's own setting times "Animation speed". */
object Pace : MotionDurationScale {
    @Volatile var system = 1f
    override val scaleFactor: Float get() = if (system <= 0f) 0f else system * 100f / Fx.motionSpeed.value.coerceIn(25, 400)

    @OptIn(InternalComposeUiApi::class)
    fun install() = WindowRecomposerPolicy.setFactory { root -> root.createLifecycleAwareWindowRecomposer(Pace) }
}

/** The phone's battery, screen and "remove animations", for [Fx.calm], [Eco] and desk mode. */
object Phone {
    val battery = MutableStateFlow(-1)
    val charging = MutableStateFlow(false)
    /** Android's own battery saver. */
    val saver = MutableStateFlow(false)
    /** Somebody may be looking. */
    val screen = MutableStateFlow(true)
    private val still = MutableStateFlow(false)

    fun watch(ctx: Context) {
        read(ctx)
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { i?.let(::battery) } }
        // A sticky broadcast: the present state comes back at once.
        runCatching { ctx.registerReceiver(r, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()?.let(::battery)
        val power = ctx.getSystemService(PowerManager::class.java)
        saver.value = power?.isPowerSaveMode == true; screen.value = power?.isInteractive != false
        val q = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                when (i?.action) {
                    Intent.ACTION_SCREEN_ON -> screen.value = true
                    Intent.ACTION_SCREEN_OFF -> screen.value = false
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> saver.value = power?.isPowerSaveMode == true
                }
            }
        }
        runCatching { ctx.registerReceiver(q, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED).apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) }) }
        App.scope.launch {
            combine(Eco.mode.flow, Eco.below.flow, battery, charging, saver) { m, l, b, c, s -> Eco.decide(m, l, b, c, s) }.collect { Eco.on.value = it }
        }
        App.scope.launch { combine(Eco.resting(Fx.ecoBattery), still) { e, s -> e || s || Safe.off(Safe.Part.Effects) }.collect { Fx.calm.value = it } }
        App.scope.launch {
            combine(battery, charging, com.mouara.music.playback.NowPlaying.playing, Eco.on) { b, c, p, e -> EcoMeter.feed(b, c, p, e, android.os.SystemClock.elapsedRealtime()) }.collect { }
        }
    }

    /** Again whenever the app comes to the front: the user may have changed it meanwhile. */
    fun read(ctx: Context) {
        Pace.system = runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
        still.value = Pace.system <= 0f
    }

    private fun battery(i: Intent) {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level >= 0 && scale > 0) battery.value = level * 100 / scale
        charging.value = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    }
}
