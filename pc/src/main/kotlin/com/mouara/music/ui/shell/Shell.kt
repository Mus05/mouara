package com.mouara.music.ui.shell

import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.TransformOrigin
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.Velocity
import com.mouara.music.ui.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import com.mouara.music.ui.LocalConfiguration
import com.mouara.music.ui.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.OverlayHost
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.glass.LocalBackdrop
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.glass.kit.LiquidBottomTab
import com.mouara.music.ui.glass.kit.LiquidBottomTabs
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.alive.TapFxHost
import com.mouara.music.ui.alive.watchFinger
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.player.NowPlayingScreen
import com.mouara.music.ui.screens.RouteContent
import com.mouara.music.ui.theme.M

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
}

private val tabs = listOf(Tab.Home, Tab.Explore, Tab.Radio, Tab.Library)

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
    val chromePad = when {
        desktop -> if (hasSong) PlayerBarHeight + 28.dp else 20.dp
        wide -> navBottom + 84.dp
        Chrome.collapsed -> navBottom + 90.dp
        else -> navBottom + if (hasSong) 156.dp else 92.dp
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
                val k = (Chrome.kick.value + consumed.y / (travel * 18f)).coerceIn(-0.05f, 0.05f)
                chromeScope.launch {
                    Chrome.kick.snapTo(k)
                    Chrome.kick.animateTo(0f, spring(dampingRatio = 0.32f, stiffness = 210f))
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
                    val inset = if (desktop) SidebarWidth else 0.dp
                    if (desktop) Spacer(Modifier.width(inset))
                    // The screen content: recorded so the tab bar and mini player can bend it.
                    Box(Modifier.weight(1f).fillMaxHeight().layerBackdrop(contentBackdrop).nestedScroll(scrollWatcher)) {
                        // Screens size their grids from the pane they sit in, not from the whole window.
                        CompositionLocalProvider(
                            LocalConfiguration provides com.mouara.music.ui.Configuration((conf.screenWidthDp - inset.value).toInt(), conf.screenHeightDp),
                        ) { ScreenHost() }
                    }
                }
                CompositionLocalProvider(LocalBackdrop provides contentBackdrop) {
                    if (desktop) DesktopChrome(hasSong) else if (wide) WideChrome(hasSong) else PhoneChrome(hasSong)
                }
            }
            CompositionLocalProvider(LocalBackdrop provides rootBackdrop) {
                PlayerHost()
                com.mouara.music.ui.alive.RecapHost()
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
private fun PhoneChrome(hasSong: Boolean) {
    val c = M.c
    Box(Modifier.fillMaxSize()) {
        // Soft fade so content does not collide with the floating chrome.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp)
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, c.bg.copy(alpha = if (c.dark) 0.55f else 0.35f)))),
        )
        // Both layouts morph into each other from one progress value (scroll-linked), instead of a hard swap.
        val p = Chrome.progress
        val showFull by remember(hasSong) { derivedStateOf { !hasSong || p.value < 0.995f } }
        val showSmall by remember(hasSong) { derivedStateOf { hasSong && p.value > 0.005f } }
        val q = { if (hasSong) p.value else 0f }
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 8.dp).widthIn(max = 620.dp).graphicsLayer { jelly() }) {
            if (showFull) Column(
                Modifier.align(Alignment.BottomCenter).graphicsLayer { fullLayer(q()) },
            ) {
                if (hasSong) {
                    MiniPlayer(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TabBar(Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    SearchCircle()
                }
            }
            if (showSmall) Row(
                Modifier.align(Alignment.BottomCenter).graphicsLayer { smallLayer(q()) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(tabIcon(Nav.tab.takeIf { it != Tab.Search } ?: Tab.Home, true), { Chrome.collapsed = false }, size = 60.dp, iconSize = 24.dp, tint = c.accent)
                Spacer(Modifier.width(10.dp))
                MiniPlayer(Modifier.weight(1f), compact = true)
                Spacer(Modifier.width(10.dp))
                SearchCircle()
            }
        }
    }
}

@Composable
private fun SearchCircle() {
    val c = M.c
    val selected = Nav.tab == Tab.Search
    GlassIconButton(
        R.drawable.io_search, { Chrome.collapsed = false; Nav.select(Tab.Search) }, size = 64.dp, iconSize = 24.dp,
        tint = if (selected) c.accent else c.text,
    )
}

@Composable
private fun TabBar(modifier: Modifier = Modifier) {
    val c = M.c
    val labels by Prefs.navLabels.flow.collectAsState()
    val selected = tabs.indexOf(Nav.tab).coerceAtLeast(0)
    LiquidBottomTabs(
        selectedTabIndex = { tabs.indexOf(Nav.tab).coerceAtLeast(0) },
        onTabSelected = { i -> Nav.select(tabs[i]) },
        backdrop = LocalBackdrop.current,
        tabsCount = tabs.size,
        modifier = modifier,
        accent = c.accent,
        light = !c.dark,
        barHeight = 64.dp,
    ) {
        tabs.forEachIndexed { i, t ->
            LiquidBottomTab({ Nav.select(t) }) {
                TabIcon(tabIcon(t, i == selected), tabLabel(t), c.text, i == selected)
                if (labels) Text(tabLabel(t), style = M.t.caption2.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1)
            }
        }
    }
}

/**
 * Landscape: the same floating chrome as portrait (liquid tab bar with labels, mini player, search, and the
 * collapse-on-scroll behaviour), laid out in one row because the screen is short.
 */
@Composable
private fun WideChrome(hasSong: Boolean) {
    val c = M.c
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(96.dp)
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, c.bg.copy(alpha = if (c.dark) 0.55f else 0.35f)))),
        )
        // Same scroll-linked morph and jelly as portrait, laid out in one row.
        val p = Chrome.progress
        val showFull by remember(hasSong) { derivedStateOf { !hasSong || p.value < 0.995f } }
        val showSmall by remember(hasSong) { derivedStateOf { hasSong && p.value > 0.005f } }
        val q = { if (hasSong) p.value else 0f }
        Box(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 8.dp).fillMaxWidth()
                .graphicsLayer { jelly() },
        ) {
            if (showFull) Row(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter).graphicsLayer { fullLayer(q()) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
            ) {
                TabBar(Modifier.weight(1f, fill = false).widthIn(max = 460.dp))
                if (hasSong) {
                    Spacer(Modifier.width(10.dp))
                    MiniPlayer(Modifier.weight(1f).widthIn(max = 460.dp))
                }
                Spacer(Modifier.width(10.dp))
                SearchCircle()
            }
            if (showSmall) Row(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter).graphicsLayer { smallLayer(q()) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
            ) {
                GlassIconButton(tabIcon(Nav.tab.takeIf { it != Tab.Search } ?: Tab.Home, true), { Chrome.collapsed = false }, size = 60.dp, iconSize = 24.dp, tint = c.accent)
                Spacer(Modifier.width(10.dp))
                MiniPlayer(Modifier.weight(1f).widthIn(max = 620.dp), compact = true)
                Spacer(Modifier.width(10.dp))
                SearchCircle()
            }
        }
    }
}

/** Full chrome fading/shrinking away as [v] goes 0 → 1. */
private fun androidx.compose.ui.graphics.GraphicsLayerScope.fullLayer(v: Float) {
    alpha = (1f - v * 1.5f).coerceIn(0f, 1f)
    scaleX = 1f - 0.07f * v; scaleY = scaleX
    translationY = v * 26.dp.toPx()
    transformOrigin = TransformOrigin(0.5f, 1f)
}

/** Compact chrome growing in as [v] goes 0 → 1. */
private fun androidx.compose.ui.graphics.GraphicsLayerScope.smallLayer(v: Float) {
    alpha = ((v - 0.3f) / 0.7f).coerceIn(0f, 1f)
    scaleX = 0.9f + 0.1f * v; scaleY = scaleX
    translationY = (1f - v) * 18.dp.toPx()
    transformOrigin = TransformOrigin(0.5f, 1f)
}

/** Liquid squash-and-stretch from the scroll speed ([Chrome.kick]), anchored at the bottom. */
private fun androidx.compose.ui.graphics.GraphicsLayerScope.jelly() {
    val k = Chrome.kick.value
    scaleY = 1f + k
    scaleX = 1f - k * 0.45f
    translationY = -k * 40f
    transformOrigin = TransformOrigin(0.5f, 1f)
}

/** Floating glass mini player (art, title, like, play, next). Swipe sideways to skip, up to open. */
@Composable
fun MiniPlayer(modifier: Modifier = Modifier, compact: Boolean = false) {
    val c = M.c
    val song by NowPlaying.song.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    val pos by NowPlaying.position.collectAsState()
    val dur by NowPlaying.duration.collectAsState()
    val lib by Library.data.collectAsState()
    val s = song ?: return
    val liked = lib.likedAt.containsKey(s.id)
    var drag by remember { mutableStateOf(0f) }
    Box(
        modifier.height(if (compact) 60.dp else 64.dp)
            .glass(Capsule(), tint = c.glassTint)
            .pointerInput(s.id) {
                detectHorizontalDragGestures(onDragEnd = {
                    if (drag < -120) PlayerConn.next() else if (drag > 120) PlayerConn.prev()
                    drag = 0f
                }) { _, d -> drag += d }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, d -> if (d < -18) Nav.playerOpen = true }
            }
            .pressable({ Nav.playerOpen = true }),
    ) {
        // Thin progress line along the bottom edge.
        if (dur > 0) Box(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 26.dp).fillMaxWidth((pos.toFloat() / dur).coerceIn(0f, 1f)).height(2.dp)
                .clip(CircleShape).background(c.text.copy(alpha = 0.35f)),
        )
        Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(s.thumbnail, Modifier.size(if (compact) 44.dp else 48.dp).onGloballyPositioned { p ->
                if (compact == (Chrome.progress.value > 0.5f)) com.mouara.music.ui.alive.TapFx.target = p.boundsInRoot().center
            }, CircleShape, hdSize = 226)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, style = M.t.callout.copy(fontWeight = FontWeight.Bold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.artistText, style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!compact) Box(Modifier.size(40.dp).clip(CircleShape).pressable({ Library.toggleLike(s) }), contentAlignment = Alignment.Center) {
                Icon(painterResource(if (liked) R.drawable.io_heart else R.drawable.ic_heart), null, tint = if (liked) c.accent else c.text, modifier = Modifier.size(22.dp))
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(c.text).pressable({ PlayerConn.toggle() }),
                contentAlignment = Alignment.Center,
            ) {
                if (buffering && !playing) androidx.compose.material3.CircularProgressIndicator(color = c.bg, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                else Icon(painterResource(if (playing) R.drawable.io_pause else R.drawable.io_play), null, tint = c.bg,
                    modifier = Modifier.size(20.dp).graphicsLayer { translationX = if (playing) 0f else 1.5f })
            }
            Box(Modifier.size(42.dp).clip(CircleShape).pressable({ PlayerConn.next() }), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.io_play_forward), null, tint = c.text, modifier = Modifier.size(24.dp))
            }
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
        NowPlayingScreen(onClose = { Nav.playerOpen = false })
    }
}

/** Bottom padding every scrolling screen should add. */
@Composable
fun bottomPad(extra: Dp = 0.dp): PaddingValues = PaddingValues(bottom = LocalChromePadding.current + extra)

/** Tab icon that pops (squash, then a springy overshoot) when its tab becomes selected. */
@Composable
private fun TabIcon(icon: Int, label: String, tint: Color, selected: Boolean) {
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(selected) {
        if (selected) {
            pop.snapTo(0.78f)
            pop.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 520f))
        }
    }
    Icon(
        painterResource(icon), label, tint = tint,
        modifier = Modifier.size(24.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value; translationY = (1f - pop.value) * 10f },
    )
}
