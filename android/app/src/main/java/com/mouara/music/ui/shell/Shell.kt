package com.mouara.music.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import com.mouara.music.ui.player.PlayerOpen
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.ui.platform.LocalConfiguration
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
    Tab.Geng -> if (selected) R.drawable.io_people else R.drawable.io_people_outline
    Tab.Library -> if (selected) R.drawable.io_library else R.drawable.io_library_outline
    Tab.Search -> R.drawable.io_search
}

fun tabLabel(t: Tab) = when (t) {
    Tab.Home -> tr("Utama", "Home")
    Tab.Explore -> tr("Teroka", "Explore")
    Tab.Radio -> "Radio"
    Tab.Geng -> "Geng"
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
    // The same whether the bar is open or folded: changing it would lay out every page anew at the end of a scroll.
    val chromePad = navBottom + if (wide) PaneBare + 12.dp else if (hasSong) PaneOpen + 14.dp else PaneBare + 14.dp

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
    AskHost()
    // Another page: the songs chosen on the last one are let go.
    LaunchedEffect(Nav.current, Nav.tab) { com.mouara.music.ui.components.Pick.close() }
    BackHandler(enabled = com.mouara.music.ui.components.Pick.open) { com.mouara.music.ui.components.Pick.close() }

    // One light and one tilt for all glass on the screen.
    val palette by NowPlaying.palette.collectAsState(); val lead by NowPlaying.accent.collectAsState()
    val light = remember(palette, lead) { com.mouara.music.ui.glass.Light.of(palette, lead) }
    val level = remember { mutableStateOf(Offset.Zero) }
    val tilt = if (Fx.on(Fx.tiltLight)) com.mouara.music.ui.player.rememberTilt() else level
    CompositionLocalProvider(com.mouara.music.ui.glass.LocalLight provides light, com.mouara.music.ui.glass.LocalTiltLight provides tilt, LocalWide provides wide, LocalChromePadding provides chromePad, com.mouara.music.ui.components.LocalRows provides com.mouara.music.ui.components.rowStyle()) {
        Box(Modifier.fillMaxSize().background(c.bg).watchFinger()) {
            // Behind the open player nothing of this is visible, so it is not drawn. The recording below keeps its last
            // picture for the glass of menus and sheets.
            Box(Modifier.fillMaxSize().drawWithContent { if (!Cover.hidesPage) drawContent() }) {
                // Everything the overlays (menus, sheets) may refract.
                Box(Modifier.fillMaxSize().layerBackdrop(rootBackdrop)) {
                    // The screen content: recorded so the tab bar and mini player can bend it.
                    val sunk = sinking()
                    Box(Modifier.fillMaxSize().sinks(sunk)) {
                        Box(Modifier.fillMaxSize().layerBackdrop(contentBackdrop).nestedScroll(scrollWatcher)) { com.mouara.music.ui.glass.LightField(Modifier.fillMaxSize()); ScreenHost() }
                        CompositionLocalProvider(LocalBackdrop provides contentBackdrop) { if (!com.mouara.music.ui.components.Pick.open) BottomChrome(hasSong, wide); PickBar(); OfflineNote() }
                    }
                }
            }
            CompositionLocalProvider(LocalBackdrop provides rootBackdrop, LocalDrift provides Drift.front) {
                Box(Modifier.fillMaxSize().sinks(sinking())) { PlayerHost() }
                com.mouara.music.ui.player.VideoFullscreenHost()
                com.mouara.music.drive.DriveHost()
                com.mouara.music.ui.desk.DeskHost()
                com.mouara.music.ui.player.KaraokeHost()
                com.mouara.music.ui.library.KidsHost()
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
            // The pages are clear glass over one light, so the old one is gone before the new one is really there.
            val settle = spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.82f, stiffness = 300f)
            if (sameTab && way == "fade") fadeIn(tween(240, 60)) togetherWith fadeOut(tween(110))
            else if (sameTab && way == "zoom") (androidx.compose.animation.scaleIn(spring(dampingRatio = 0.86f, stiffness = 340f), if (deeper) 0.88f else 1.08f) + fadeIn(tween(220, 60))) togetherWith
                (androidx.compose.animation.scaleOut(tween(200), if (deeper) 1.06f else 0.92f) + fadeOut(tween(110)))
            else if (!sameTab) (fadeIn(tween(260, 50)) + slideInVertically(settle) { it / 26 }) togetherWith fadeOut(tween(100))
            else if (deeper) (slideInHorizontally(settle) { it / 5 } + fadeIn(tween(240, 60))) togetherWith (slideOutHorizontally(tween(200)) { -it / 10 } + fadeOut(tween(110)))
            else (slideInHorizontally(settle) { -it / 10 } + fadeIn(tween(240, 60))) togetherWith (slideOutHorizontally(tween(200)) { it / 5 } + fadeOut(tween(110)))
        },
        label = "screens",
    ) { (tab, route, depth) ->
        holder.SaveableStateProvider(Nav.pageKey(tab, depth, route)) {
            Box(Modifier.fillMaxSize()) { RouteContent(route) }
        }
    }
}

@Composable
private fun PlayerHost() {
    // It does not slide in: the small cover grows into the disc while the page fades (ui/player/GlassPlayer.kt).
    val open = Nav.playerOpen
    LaunchedEffect(open) {
        if (!open) Cover.settled = false
        PlayerOpen.go(open)
        // A moment later, so the page has been drawn at least once when the app opens straight into the player.
        if (open) { kotlinx.coroutines.delay(120); Cover.settled = true }
    }
    val there by remember { androidx.compose.runtime.derivedStateOf { PlayerOpen.p.value > 0.001f } }
    if (open || there) {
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
