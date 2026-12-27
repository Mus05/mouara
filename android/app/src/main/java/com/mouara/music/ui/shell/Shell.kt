package com.mouara.music.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.alive.TapFxHost
import com.mouara.music.ui.alive.watchFinger
import com.mouara.music.ui.components.OverlayHost
import com.mouara.music.ui.glass.LocalBackdrop
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.player.NowPlayingScreen
import com.mouara.music.ui.screens.RouteContent
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.launch

/** Space screens must leave at the bottom for the floating chrome. */
val LocalChromePadding = compositionLocalOf { 160.dp }

/** True in landscape / wide windows, where the floating chrome sits in a single row. */
val LocalWide = compositionLocalOf { false }

object Chrome {
    /** Settled state (compact chrome). Setting it springs [progress] there. */
    var collapsed by mutableStateOf(false)
    /** 0 = full chrome … 1 = compact. Follows the scroll continuously, then springs to the nearest end. */
    val progress = androidx.compose.animation.core.Animatable(0f)
    /** Short-lived squash/stretch driven by scroll speed, so the floating bar feels liquid while you scroll. */
    val kick = androidx.compose.animation.core.Animatable(0f)
    /** Home's large card with the playing song is on screen, so the dock does not repeat it. */
    var heroVisible by mutableStateOf(false)
}

fun tabIcon(t: Tab, selected: Boolean) = when (t) {
    Tab.Home -> if (selected) R.drawable.io_home else R.drawable.io_home_outline
    Tab.Explore -> if (selected) R.drawable.io_grid else R.drawable.io_grid_outline
    Tab.Radio -> if (selected) R.drawable.io_radio else R.drawable.io_radio_outline
    Tab.Library -> if (selected) R.drawable.io_library else R.drawable.io_library_outline
    Tab.Search -> R.drawable.io_search
}

fun tabLabel(t: Tab) = when (t) {
    Tab.Home -> tr("Utama", "Home")
    Tab.Explore -> tr("Teroka", "Explore")
    Tab.Radio -> "Radio"
    Tab.Library -> tr("Pustaka", "Library")
    Tab.Search -> tr("Cari", "Search")
}

@Composable
fun MainShell() {
    val c = M.c
    val conf = LocalConfiguration.current
    val wide = conf.screenWidthDp > conf.screenHeightDp && conf.screenWidthDp >= 560
    val song by NowPlaying.song.collectAsState()
    val hasSong = song != null
    val rootBackdrop = rememberLayerBackdrop()
    val contentBackdrop = rememberLayerBackdrop()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val chromePad = when {
        wide -> navBottom + 92.dp
        Chrome.collapsed -> navBottom + 92.dp
        else -> navBottom + if (hasSong) 156.dp else 96.dp
    }

    BackHandler(enabled = Nav.depth > 1 || Nav.playerOpen || Nav.tab != Tab.Home) { Nav.pop() }

    val chromeScope = rememberCoroutineScope()
    val travel = with(LocalDensity.current) { 110.dp.toPx() }
    // Settled state changes (scroll end, buttons) spring the chrome there.
    LaunchedEffect(Chrome.collapsed) {
        Chrome.progress.animateTo(if (Chrome.collapsed) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 320f))
    }
    val scrollWatcher = remember(travel) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y == 0f) return Offset.Zero
                if (NowPlaying.song.value == null) return Offset.Zero
                // The chrome follows the content: shrinking as you scroll down, growing back as you scroll up.
                val next = (Chrome.progress.value - consumed.y / travel).coerceIn(0f, 1f)
                if (next != Chrome.progress.value) chromeScope.launch { Chrome.progress.snapTo(next) }
                val k = (Chrome.kick.value + consumed.y / (travel * 18f)).coerceIn(-0.035f, 0.035f)
                chromeScope.launch {
                    Chrome.kick.snapTo(k)
                    Chrome.kick.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 190f))
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val target = Chrome.progress.value > 0.5f
                if (target == Chrome.collapsed) Chrome.progress.animateTo(if (target) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 320f))
                else Chrome.collapsed = target
                return Velocity.Zero
            }
        }
    }

    CompositionLocalProvider(LocalWide provides wide, LocalChromePadding provides chromePad) {
        Box(Modifier.fillMaxSize().background(c.bg).watchFinger()) {
            // Everything the overlays (menus, sheets) may refract.
            Box(Modifier.fillMaxSize().layerBackdrop(rootBackdrop)) {
                Row(Modifier.fillMaxSize()) {
                    // The screen content: recorded so the tab bar and mini player can bend it.
                    Box(Modifier.weight(1f).fillMaxHeight().layerBackdrop(contentBackdrop).nestedScroll(scrollWatcher)) {
                        ScreenHost()
                    }
                }
                CompositionLocalProvider(LocalBackdrop provides contentBackdrop) {
                    Dock(hasSong, wide)
                }
            }
            CompositionLocalProvider(LocalBackdrop provides rootBackdrop) {
                PlayerHost()
                com.mouara.music.ui.player.VideoFullscreenHost()
                com.mouara.music.ui.alive.RecapHost()
                com.mouara.music.drive.DriveHost()
                com.mouara.music.ui.desk.DeskHost()
                OverlayHost()
            }
            TapFxHost()
        }
    }
}

@Composable
private fun ScreenHost() {
    val holder = rememberSaveableStateHolder()
    // Pages still open keep their place; a page that was closed forgets it, so opening it anew starts at the top.
    val open = Nav.openPages()
    val known = remember { mutableSetOf<String>() }
    LaunchedEffect(open) {
        kotlinx.coroutines.delay(700) // after the closing animation
        (known - open).forEach { holder.removeState(it) }
        known.clear(); known.addAll(open)
    }
    AnimatedContent(
        targetState = Triple(Nav.tab, Nav.current, Nav.depth),
        transitionSpec = {
            val sameTab = initialState.first == targetState.first
            if (!sameTab) fadeIn(tween(220)) togetherWith fadeOut(tween(160))
            else if (targetState.third >= initialState.third)
                (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 420f)) { it } + fadeIn(tween(120))) togetherWith
                    (slideOutHorizontally(tween(320)) { -it / 4 } + fadeOut(tween(260)))
            else (slideInHorizontally(tween(320)) { -it / 4 } + fadeIn(tween(200))) togetherWith
                (slideOutHorizontally(spring(dampingRatio = 0.9f, stiffness = 420f)) { it } + fadeOut(tween(200)))
        },
        label = "screens",
    ) { (tab, route, depth) ->
        holder.SaveableStateProvider(Nav.pageKey(tab, depth, route)) {
            Box(Modifier.fillMaxSize().background(M.c.bg)) { RouteContent(route) }
        }
    }
}

@Composable
private fun PlayerHost() {
    AnimatedVisibility(
        Nav.playerOpen,
        enter = slideInVertically(spring(dampingRatio = 0.95f, stiffness = 260f)) { it } + fadeIn(tween(120)),
        exit = slideOutVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeOut(tween(260)),
    ) {
        NowPlayingScreen(onClose = { Nav.playerOpen = false })
    }
}

/** Bottom padding every scrolling screen should add. */
@Composable
fun bottomPad(extra: Dp = 0.dp): PaddingValues = PaddingValues(bottom = LocalChromePadding.current + extra)
