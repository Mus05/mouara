package com.mouara.music.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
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

/** The phone's battery and its "remove animations", for [Fx.calm] and desk mode. */
object Phone {
    val battery = MutableStateFlow(-1)
    val charging = MutableStateFlow(false)
    private val still = MutableStateFlow(false)

    fun watch(ctx: Context) {
        read(ctx)
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { i?.let(::battery) } }
        // A sticky broadcast: the present state comes back at once.
        runCatching { ctx.registerReceiver(r, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()?.let(::battery)
        App.scope.launch {
            combine(battery, charging, Fx.ecoBattery.flow, still) { b, c, eco, s -> s || (eco && !c && b in 0..LOW) }.collect { Fx.calm.value = it }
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

    private const val LOW = 15
}
