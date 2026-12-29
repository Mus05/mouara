package com.mouara.music.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.remember
import androidx.compose.ui.MotionDurationScale
import com.mouara.music.App
import com.sun.jna.Native
import com.sun.jna.Structure
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext

/** The pace of every Compose animation: "Animation speed" in Settings, and nothing moves when Windows says so. */
object Pace : MotionDurationScale {
    @Volatile var system = 1f
    override val scaleFactor: Float get() = if (system <= 0f) 0f else system * 100f / Fx.motionSpeed.value.coerceIn(25, 400)

    /**
     * On the phone a window can be given its own recomposer; Compose for desktop makes one by itself and offers no way in,
     * so the pace is put into the context its animations are started with: in the recomposer for everything composed later
     * (popups, lists), and in the composer at work, which took its copy before anybody could change it. First thing inside
     * every window. If a later Compose names things differently, animations simply run at their normal speed.
     */
    @Composable
    fun Here() { val composer = currentComposer; remember { install(composer) } }

    private fun install(composer: Composer): Boolean = runCatching {
        val effects = Recomposer::class.java.getDeclaredField("effectCoroutineContext").apply { isAccessible = true }
        Recomposer.runningRecomposers.value.forEach { info ->
            val r = info.javaClass.declaredFields.firstOrNull { it.type == Recomposer::class.java }?.apply { isAccessible = true }?.get(info) ?: return@forEach
            put(effects, r)
        }
        put(composer.javaClass.getDeclaredField("applyCoroutineContext").apply { isAccessible = true }, composer)
        true
    }.onFailure { if (com.mouara.music.App.debug || System.getProperty("mouara.script") != null) println("Pace: $it") }.getOrDefault(false)

    private fun put(f: java.lang.reflect.Field, of: Any) { val now = f.get(of) as CoroutineContext; if (now[MotionDurationScale] !== Pace) f.set(of, now + Pace) }
}

/** What Windows says about this PC: battery, "animation effects", the internet. Named like on the phone, so the screens are the same code. */
object Phone {
    /** 0..100, or -1 without a battery. */
    val battery = MutableStateFlow(-1)
    val charging = MutableStateFlow(false)
    val online = MutableStateFlow(true)
    private val still = MutableStateFlow(false)

    fun watch() {
        App.scope.launch(Dispatchers.IO) { while (true) { read(); delay(30_000) } }
        App.scope.launch(Dispatchers.IO) { while (true) { look(); delay(if (online.value) 30_000 else 8_000) } }
        App.scope.launch { combine(battery, charging, Fx.ecoBattery.flow, still) { b, c, eco, s -> calm(b, c, eco, s) }.collect { Fx.calm.value = it } }
    }

    internal fun calm(battery: Int, charging: Boolean, eco: Boolean, still: Boolean) = still || (eco && !charging && battery in 0..LOW)

    /** Again whenever the window comes to the front: the user may have changed it meanwhile. */
    fun read() {
        val w = Win.power ?: return
        runCatching {
            val p = Power(); if (w.GetSystemPowerStatus(p)) {
                val level = p.BatteryLifePercent.toInt() and 0xFF
                battery.value = if ((p.BatteryFlag.toInt() and 0x80) != 0 || level > 100) -1 else level
                charging.value = p.ACLineStatus.toInt() == 1
            }
        }
        runCatching {
            val on = IntByReference(1)
            if (Win.user?.SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION, 0, on, 0) == true) { Pace.system = if (on.value == 0) 0f else 1f; still.value = on.value == 0 }
        }
    }

    /** A name that cannot be looked up twice in a row: no internet. One failure may be the moment of changing networks. */
    private suspend fun look() {
        if (named()) { online.value = true; return }
        delay(2500)
        online.value = named()
    }

    private fun named() = runCatching { java.net.InetAddress.getByName("music.youtube.com") }.isSuccess

    /** The monitor stays on while something asks for it. UI thread: Windows ties the wish to the thread it came from. */
    fun keepAwake(on: Boolean) { runCatching { Win.power?.SetThreadExecutionState(if (on) (0x80000000 or 0x3).toInt() else 0x80000000.toInt()) } }

    private const val LOW = 15
    private const val SPI_GETCLIENTAREAANIMATION = 0x1042
}

@Suppress("PropertyName")
@Structure.FieldOrder("ACLineStatus", "BatteryFlag", "BatteryLifePercent", "SystemStatusFlag", "BatteryLifeTime", "BatteryFullLifeTime")
internal class Power : Structure() {
    @JvmField var ACLineStatus: Byte = 0
    @JvmField var BatteryFlag: Byte = 0
    @JvmField var BatteryLifePercent: Byte = 0
    @JvmField var SystemStatusFlag: Byte = 0
    @JvmField var BatteryLifeTime: Int = 0
    @JvmField var BatteryFullLifeTime: Int = 0
}

@Suppress("FunctionName")
internal interface PowerLib : StdCallLibrary {
    fun GetSystemPowerStatus(p: Power): Boolean
    fun SetThreadExecutionState(flags: Int): Int
}

@Suppress("FunctionName")
internal interface LookLib : StdCallLibrary { fun SystemParametersInfoW(action: Int, param: Int, out: IntByReference, ini: Int): Boolean }

private object Win {
    private val here = System.getProperty("os.name").startsWith("Windows")
    val power: PowerLib? by lazy { if (here) runCatching { Native.load("kernel32", PowerLib::class.java) }.getOrNull() else null }
    val user: LookLib? by lazy { if (here) runCatching { Native.load("user32", LookLib::class.java) }.getOrNull() else null }
}
