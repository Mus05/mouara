package com.mouara.music.ui.alive

import com.mouara.music.ui.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.util.lerp
import com.mouara.music.ui.shell.Cover
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * The clock of everything that drifts slowly for ever (aurora, light sweeps, the bobbing sun). Each of those used to run
 * at the full rate of the display, and every step made the glass bar blur the page again, even with nobody at the
 * mouse. One clock moves them all together about thirty times a second, stands still while a page is being scrolled, and
 * stops when nobody looks.
 */
class Drift internal constructor(private val page: Boolean) {
    internal var ms by mutableLongStateOf(0L)
    internal var users by mutableIntStateOf(0)
    /** Told within the very frame in which the clock moves on; a flow would hear of it one frame later and ask for another. */
    internal val steps = ArrayList<() -> Unit>()

    internal suspend fun run() = snapshotFlow { users > 0 && !(page && Cover.hidesPage) }.collectLatest { on ->
        if (!on) return@collectLatest
        var last = withInfiniteAnimationFrameMillis { it }
        while (true) {
            delay(26) // every second frame of a 60 Hz screen: an even pace looks calmer than a faster, uneven one
            withInfiniteAnimationFrameMillis { now ->
                // Time that passed while standing still is not made up for, so nothing jumps.
                if (!page || SystemClock.uptimeMillis() - heldAt !in 0L..140L) { ms += (now - last).coerceIn(0L, 60L); steps.forEach { it() } }
                last = now
            }
        }
    }

    companion object {
        /** For what lies on the pages, and for what lies over them (player, menus). */
        val page = Drift(true)
        val front = Drift(false)
        private var heldAt = -1000L

        /** A page is moving under the finger: leave the frames to it. */
        fun hold() { heldAt = SystemClock.uptimeMillis() }
    }
}

internal val LocalDrift = staticCompositionLocalOf { Drift.page }

/** For a window of its own (the small player): the page clock runs there too, also while the main window is closed. */
@Composable
internal fun DriftClock() { LaunchedEffect(Unit) { Drift.front.run() } }

@Composable
internal fun DriftClocks() {
    LaunchedEffect(Unit) { Drift.page.run() }
    LaunchedEffect(Unit) { Drift.front.run() }
}

/** A value going from [from] to [to] in [ms] and again, on the slow clock. Read it while drawing, not while composing. */
@Composable
internal fun drifting(from: Float, to: Float, ms: Int, reverse: Boolean = false): State<Float> {
    val clock = LocalDrift.current
    DisposableEffect(clock) { clock.users++; onDispose { clock.users-- } }
    return remember(clock, from, to, ms, reverse) {
        val start = clock.ms
        derivedStateOf {
            val t = (clock.ms - start).toFloat() / ms
            val turn = t.toInt(); val f = t - turn
            if (!reverse) lerp(from, to, f)
            else { val e = FastOutSlowInEasing.transform(f); if (turn % 2 == 0) lerp(from, to, e) else lerp(to, from, e) }
        }
    }
}
