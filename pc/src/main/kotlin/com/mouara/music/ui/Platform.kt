package com.mouara.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/**
 * Desktop "back": Esc, the mouse back button and Alt+Left all pop the newest enabled handler,
 * the way the system back gesture does on the phone.
 */
object BackDispatcher {
    class Handle internal constructor(val enabled: () -> Boolean, val onBack: () -> Unit)
    private val stack = ArrayList<Handle>()

    fun add(enabled: () -> Boolean, onBack: () -> Unit): Handle = Handle(enabled, onBack).also { stack += it }
    fun remove(h: Handle) { stack -= h }

    /** Runs the newest enabled handler. Returns false when nothing handled it. */
    fun back(): Boolean {
        val h = stack.lastOrNull { it.enabled() } ?: return false
        h.onBack()
        return true
    }
}

@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val current by rememberUpdatedState(onBack)
    val on by rememberUpdatedState(enabled)
    DisposableEffect(Unit) {
        val h = BackDispatcher.add({ on }, { current() })
        onDispose { BackDispatcher.remove(h) }
    }
}

// ---------------------------------------------------------------------------------------------
// Small stand-ins for Android APIs the shared UI code refers to.

/** Loads a bundled vector icon by its [com.mouara.music.R] id. */
@Composable
fun painterResource(id: Int): androidx.compose.ui.graphics.painter.Painter =
    androidx.compose.ui.res.painterResource(com.mouara.music.R.path(id))

/** Size of the area screens lay themselves out in (the content pane, not the monitor). */
class Configuration(val screenWidthDp: Int, val screenHeightDp: Int) {
    val orientation: Int get() = if (screenWidthDp > screenHeightDp) ORIENTATION_LANDSCAPE else ORIENTATION_PORTRAIT

    companion object {
        const val ORIENTATION_PORTRAIT = 1
        const val ORIENTATION_LANDSCAPE = 2
    }
}

val LocalConfiguration = androidx.compose.runtime.compositionLocalOf { Configuration(1100, 760) }

/** Coil's platform context; on desktop there is nothing else a "context" is needed for. */
val LocalContext = androidx.compose.runtime.staticCompositionLocalOf { coil3.PlatformContext.INSTANCE }

/** Time that only runs forward. */
object SystemClock { fun uptimeMillis(): Long = System.nanoTime() / 1_000_000 }

/** Hue 0..360, strength and light 0..1 of a colour. */
fun hsvOf(argb: Int): FloatArray = java.awt.Color.RGBtoHSB((argb shr 16) and 255, (argb shr 8) and 255, argb and 255, null).also { it[0] *= 360f }

/** Desktop always has blur and runtime shaders, so every API-level check passes. */
object Build {
    object VERSION { const val SDK_INT = 36 }
    object VERSION_CODES {
        const val O = 26; const val P = 28; const val Q = 29; const val R = 30; const val S = 31
        const val S_V2 = 32; const val TIRAMISU = 33; const val UPSIDE_DOWN_CAKE = 34
    }
}
