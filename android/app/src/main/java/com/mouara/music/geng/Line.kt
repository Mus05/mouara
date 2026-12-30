package com.mouara.music.geng

import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.mouara.music.core.Eco
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The open line to the gangs. It keeps the radio awake and takes one of the hundred places the free plan has for everybody
 * together, so it is open only while it is of use to somebody, and never for people without a gang.
 */
object Line {
    /** What speaks for an open line. */
    internal data class Need(
        val signedIn: Boolean, /** Is in a gang, as far as this phone remembers. */ val member: Boolean = false,
        val front: Boolean = false, /** One of the gang's screens is open. */ val gengScreen: Boolean = false,
        /** Music plays here, and the gang may see it. */ val seen: Boolean = false,
        /** Listening together, or on the way there. */ val jam: Boolean = false, val held: Boolean = false, val eco: Boolean = false,
    ) {
        val wanted: Boolean get() = signedIn && (jam || held || front && gengScreen || member && !eco && (front || seen))
    }

    private val held = MutableStateFlow(0)
    private var cloud: Cloud? = null

    fun manage(c: Cloud, scope: CoroutineScope) {
        cloud = c
        val front = MutableStateFlow(false)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { front.value = true }
            override fun onStop(owner: LifecycleOwner) { front.value = false }
        })
        // Nav has to exist before the flow looks at it: a flow may only read, and Nav fills its lists while it is made. Made in there it
        // fails for good, and the app cannot be opened at all (4.0).
        Nav.depth
        val screen = snapshotFlow { Nav.tab == Tab.Geng || Nav.current.let { it is Route.GengChat || it is Route.GengFriend || it is Route.GengList || it is Route.GengChart || it == Route.GengMe || it == Route.Sessions } }
        val jam = combine(Jams.session, Jams.joining) { s, j -> s != null || j != null }
        val who = combine(c.uid, GengPrefs.member.flow, front, screen) { u, m, f, s -> Need(u != null, m, f, s) }
        val what = combine(NowPlaying.playing, GengPrefs.shows.flow, com.mouara.music.core.Fx.privateSession.flow) { p, s, x -> p && s && !x }
        scope.launch {
            combine(who, what, jam, held, Eco.resting(Eco.net)) { n, seen, j, h, eco -> n.copy(seen = seen, jam = j, held = h > 0, eco = eco) }
                .map { it.wanted to it.eco }.distinctUntilChanged().collectLatest { (open, eco) ->
                    // Between two songs, or while something else is looked up, it is not worth closing.
                    if (!open) delay(if (eco) 10_000 else 45_000)
                    c.line(open)
                }
        }
    }

    /** Something has to be asked or told now, whatever the line would be for otherwise. */
    suspend fun <T> hold(block: suspend () -> T): T {
        val c = cloud ?: return block() // tests, where the line is always there
        held.update { it + 1 }
        try {
            if (!c.online.value && withTimeoutOrNull(12_000) { c.online.first { it } } == null) throw CloudError(CloudError.Kind.Offline)
            return block()
        } finally { held.update { it - 1 } }
    }
}
