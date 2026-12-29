package com.mouara.music.ui.shell

import com.mouara.music.ui.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.mouara.music.ui.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.tr
import com.mouara.music.ui.components.Overlay
import androidx.compose.ui.graphics.graphicsLayer
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.alive.Drift
import com.mouara.music.ui.alive.DriftClocks
import com.mouara.music.ui.alive.LocalDrift
import com.mouara.music.ui.alive.TapFxHost
import com.mouara.music.ui.alive.watchFinger
import com.mouara.music.ui.components.OverlayHost
import com.mouara.music.ui.glass.LocalBackdrop
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.player.NowPlayingScreen
import com.mouara.music.ui.screens.RouteContent
import com.mouara.music.ui.theme.M

/** Space screens must leave at the bottom for the floating chrome. */
val LocalChromePadding = compositionLocalOf { 160.dp }

/** True in landscape / wide windows, where the floating chrome sits in a single row. */
val LocalWide = compositionLocalOf { false }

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
    // Three layouts: desktop (sidebar + player bar), a single row of chrome (medium landscape windows) and phone (narrow).
    val desktop = conf.screenWidthDp >= 900 && conf.screenHeightDp >= 520
    val wide = desktop || (conf.screenWidthDp > conf.screenHeightDp && conf.screenWidthDp >= 560)
    val song by NowPlaying.song.collectAsState()
    val hasSong = song != null
    val rootBackdrop = rememberLayerBackdrop()
    val contentBackdrop = rememberLayerBackdrop()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The same whether the bar is open or folded: changing it would lay out every page anew at the end of a scroll.
    val chromePad = if (desktop) (if (hasSong) PlayerBarHeight + 28.dp else 20.dp) else navBottom + if (wide) 84.dp else if (hasSong) 156.dp else 92.dp

    BackHandler(enabled = Nav.depth > 1 || Nav.playerOpen || Nav.tab != Tab.Home) { Nav.pop() }

    val chromeScope = rememberCoroutineScope()
    val travel = with(LocalDensity.current) { 110.dp.toPx() }
    // Settled state changes (scroll end, buttons) spring the bar there.
    LaunchedEffect(Chrome.collapsed) { Chrome.settle(chromeScope) }
    val scrollWatcher = remember(travel) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                Drift.hold()
                // The bar follows the content: folding as you scroll down, opening as you scroll up.
                if (consumed.y != 0f && NowPlaying.song.value != null) Chrome.follow(consumed.y, travel, chromeScope)
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                Chrome.release(chromeScope)
                return Velocity.Zero
            }
        }
    }
    DriftClocks()
    ErrorNotes()
    // Another page: the songs chosen on the last one are let go.
    LaunchedEffect(Nav.current, Nav.tab) { com.mouara.music.ui.components.Pick.close() }
    BackHandler(enabled = com.mouara.music.ui.components.Pick.open) { com.mouara.music.ui.components.Pick.close() }

    CompositionLocalProvider(LocalWide provides wide, LocalChromePadding provides chromePad, com.mouara.music.ui.components.LocalRows provides com.mouara.music.ui.components.rowStyle()) {
        Box(Modifier.fillMaxSize().background(c.bg).watchFinger()) {
            // Behind the open player nothing of this is visible, so it is not drawn. The recording below keeps its last
            // picture for the glass of menus and sheets.
            Box(Modifier.fillMaxSize().drawWithContent { if (!Cover.hidesPage) drawContent() }) {
                // Everything the overlays (menus, sheets) may refract.
                Box(Modifier.fillMaxSize().layerBackdrop(rootBackdrop)) {
                    // The screen content: recorded so the tab bar and mini player can bend it.
                    val sunk = sinking()
                    Box(Modifier.fillMaxSize().sinks(sunk)) {
                        val inset = if (desktop) SidebarWidth else 0.dp
                        Box(Modifier.fillMaxSize().padding(start = inset).layerBackdrop(contentBackdrop).nestedScroll(scrollWatcher)) {
                            // Screens size their grids from the pane they sit in, not from the whole window.
                            CompositionLocalProvider(
                                LocalConfiguration provides com.mouara.music.ui.Configuration((conf.screenWidthDp - inset.value).toInt(), conf.screenHeightDp),
                            ) { ScreenHost() }
                        }
                        CompositionLocalProvider(LocalBackdrop provides contentBackdrop) {
                            if (desktop) DesktopChrome(hasSong) else BottomChrome(hasSong, wide)
                            Box(Modifier.fillMaxSize().padding(start = inset)) { PickBar(desktop); OfflineNote() }
                        }
                    }
                }
            }
            CompositionLocalProvider(LocalBackdrop provides rootBackdrop, LocalDrift provides Drift.front) {
                Box(Modifier.fillMaxSize().sinks(sinking())) { PlayerHost() }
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
            val way = Fx.pageMotion.value; val deeper = targetState.third >= initialState.third
            if (sameTab && way == "fade") fadeIn(tween(240)) togetherWith fadeOut(tween(200))
            else if (sameTab && way == "zoom") (androidx.compose.animation.scaleIn(spring(dampingRatio = 0.86f, stiffness = 340f), if (deeper) 0.88f else 1.08f) + fadeIn(tween(200))) togetherWith
                (androidx.compose.animation.scaleOut(tween(260), if (deeper) 1.08f else 0.88f) + fadeOut(tween(200)))
            else if (!sameTab) fadeIn(tween(220)) togetherWith fadeOut(tween(160))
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
        enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(tween(120)),
        exit = slideOutVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeOut(tween(260)),
    ) {
        val there = transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible
        // A moment later than that, so the page has been drawn at least once when the app opens straight into the player.
        LaunchedEffect(there) { if (there) kotlinx.coroutines.delay(300); Cover.settled = there }
        DisposableEffect(Unit) { onDispose { Cover.settled = false; Cover.held = false } }
        NowPlayingScreen(onClose = { Nav.playerOpen = false })
    }
}

/** Behind an open sheet or question the page steps back a little. */
@Composable
private fun sinking(): androidx.compose.runtime.State<Float> {
    val down = Fx.on(Fx.pageSink) && Overlay.entries.any { it.kind != Overlay.Kind.Popover && it.state.targetState }
    return androidx.compose.animation.core.animateFloatAsState(if (down) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 320f), label = "sink")
}

private fun Modifier.sinks(by: androidx.compose.runtime.State<Float>): Modifier = graphicsLayer {
    val v = by.value
    if (v > 0.001f) { val s = 1f - 0.055f * v; scaleX = s; scaleY = s; clip = true; shape = com.kyant.shapes.RoundedRectangle((30 * v).dp) }
}

/** What went wrong while playing. It was kept since 1.0 but never shown to anybody. */
@Composable
private fun ErrorNotes() {
    LaunchedEffect(Unit) { NowPlaying.error.collect { e -> if (!e.isNullOrBlank()) { Overlay.toast(e, R.drawable.ic_octagon_exclamation_point); NowPlaying.error.value = null } } }
}

/** Whether the open player hides the page completely: arrived, and not being pulled down. */
object Cover {
    internal var settled by mutableStateOf(false)
    /** The player is under the finger, or on its way back. */
    var held by mutableStateOf(false)
    val hidesPage: Boolean get() = Nav.playerOpen && settled && !held
}

/** Bottom padding every scrolling screen should add. */
@Composable
fun bottomPad(extra: Dp = 0.dp): PaddingValues = PaddingValues(bottom = LocalChromePadding.current + extra)
