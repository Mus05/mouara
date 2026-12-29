package com.mouara.music.ui.shell

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import com.mouara.music.ui.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kyant.shapes.Capsule
import com.mouara.music.R
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.ui.alive.PlayPauseIcon
import com.mouara.music.ui.alive.SlideIn
import com.mouara.music.ui.alive.Spinner
import com.mouara.music.ui.alive.heartBurst
import com.mouara.music.ui.alive.sheen
import com.mouara.music.ui.components.Overlay
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.alive.TapFx
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.glass.GlassLevel
import com.mouara.music.ui.glass.LocalBackdrop
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.glass.glassLevel
import com.mouara.music.ui.glass.kit.InteractiveHighlight
import com.mouara.music.ui.glass.kit.LiquidBottomTab
import com.mouara.music.ui.glass.kit.LiquidBottomTabs
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.theme.M
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/*
 * The floating bar at the bottom: small player, liquid glass tabs (tap or drag the bead) and search.
 *
 * Scrolling (3.2): there is one small player and one tab bar, and they move. As the page scrolls the tab bar gathers
 * into one round button while the player glides down beside it like a drop, lands and settles; scrolling back lifts it
 * up again. The finger leads every step, and all of it happens while laying out and drawing: nothing is recomposed.
 */

/** Where the floating bar is between open and folded. */
object Chrome {
    /** Settled state (folded). Changing it springs [progress] there. */
    var collapsed by mutableStateOf(false)

    /** 0 = open … 1 = folded. Follows the scroll, then springs to the nearest end; it may swing a little past the ends. */
    var progress by mutableFloatStateOf(0f)
        private set

    /** Short-lived squash and stretch from the scroll speed, so the bar feels liquid while you scroll. */
    var kick by mutableFloatStateOf(0f)
        private set

    private var settling: Job? = null
    private var kicking: Job? = null
    private var goal = 0f

    /** The page moved by [dy] pixels; [travel] of them fold the bar completely. */
    internal fun follow(dy: Float, travel: Float, scope: CoroutineScope) {
        settling?.cancel()
        progress = (progress.coerceIn(0f, 1f) - dy / travel).coerceIn(0f, 1f)
        nudge(scope, (kick + dy / (travel * 18f)).coerceIn(-0.05f, 0.05f), 0.32f, 210f)
    }

    /** The scroll ended: go to the nearer end. */
    internal fun release(scope: CoroutineScope) { collapsed = progress > 0.5f; settle(scope) }

    internal fun settle(scope: CoroutineScope) {
        val to = if (collapsed) 1f else 0f
        if (settling?.isActive == true && goal == to) return
        settling?.cancel()
        goal = to
        if (progress == to) return
        val calm = !Fx.moves
        settling = scope.launch { animate(progress, to, animationSpec = spring(if (calm) 1f else 0.66f, if (calm) 500f else 300f, 0.0005f)) { v, _ -> progress = v } }
    }

    /** A small push: jumps to [from] and swings back. */
    fun nudge(scope: CoroutineScope, from: Float, damping: Float, stiffness: Float) {
        kicking?.cancel()
        kick = from
        if (!Fx.moves) { kick = 0f; return }
        kicking = scope.launch { animate(from, 0f, animationSpec = spring(damping, stiffness, 0.0005f)) { v, _ -> kick = v } }
    }

    /** Sideways part of the fold: the tabs gather, the player makes room for them. 0..1. */
    internal val gather: Float get() = smooth(part(progress, 0f, 0.58f))

    /** The way down: starts when the tabs are nearly out of the way, and swings a little past the end when it lands. */
    internal val fall: Float get() = when (val p = progress) {
        in 0f..1f -> smooth(part(p, 0.14f, 1f))
        else -> if (p > 1f) 1f + (p - 1f) * 0.9f else p * 0.9f
    }
}

private fun part(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
private fun smooth(x: Float) = x * x * (3f - 2f * x)

private val BarH = 64.dp
private val SmallH = 60.dp
private val BarGap = 10.dp

/** How far the small player comes down, which is also how much lower things may rest on the folded bar. */
private val Drop = 66.dp

private val tabs = listOf(Tab.Home, Tab.Explore, Tab.Radio, Tab.Library)

/** For buttons floating just above the bar: they come down and go up together with the small player. */
@Composable
fun Modifier.restOnChrome(): Modifier {
    val song by NowPlaying.song.collectAsState()
    if (LocalWide.current || song == null) return this
    return graphicsLayer { translationY = Chrome.fall * Drop.toPx() }
}

@Composable
internal fun BottomChrome(hasSong: Boolean, wide: Boolean) {
    val c = M.c
    // Without a song there is nothing to make room for, so the bar stays open.
    val gather = { if (hasSong) Chrome.gather else 0f }
    val fall = { if (hasSong) Chrome.fall else 0f }
    Box(Modifier.fillMaxSize()) {
        // Soft fade so content does not collide with the floating bar.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (wide) 96.dp else 120.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, c.bg.copy(alpha = if (c.dark) 0.55f else 0.35f)))),
        )
        Layout(
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 8.dp)
                .then(if (wide) Modifier else Modifier.widthIn(max = 620.dp)).fillMaxWidth().graphicsLayer { jelly() },
            content = {
                TabBar(gather)
                SearchCircle()
                if (hasSong) MiniPlayer(gather, fall)
            },
        ) { parts, room ->
            val w = room.maxWidth
            val h = BarH.roundToPx(); val small = SmallH.roundToPx(); val gap = BarGap.roundToPx()
            val g = gather(); val f = fall()
            val inset = (h - small) / 2f
            // Open: tabs and search in one row, the player above them (beside them in landscape).
            val share = (w - h - gap * 2) / 2
            val tabsW = when { !wide -> w - h - gap; hasSong -> minOf(460.dp.roundToPx(), share); else -> minOf(460.dp.roundToPx(), w - h - gap) }
            val start = when { !wide -> 0; hasSong -> (w - (tabsW + gap + share + gap + h)) / 2; else -> (w - (tabsW + gap + h)) / 2 }
            val top = if (hasSong && !wide) h + gap else 0 // of the lower row
            val searchOpen = when { !wide -> w - h; hasSong -> start + tabsW + gap + share + gap; else -> start + tabsW + gap }
            val searchX = lerp(searchOpen.toFloat(), (w - h).toFloat(), g)

            val bar = parts[0].measure(Constraints.fixed(tabsW, h))
            val search = parts[1].measure(Constraints())
            val player = parts.getOrNull(2)
            val left = lerp(if (wide) (start + tabsW + gap).toFloat() else 0f, (small + gap).toFloat(), g)
            val right = lerp(if (wide) (searchOpen - gap).toFloat() else w.toFloat(), (w - h - gap).toFloat(), g)
            val y = if (wide) inset * g else lerp(0f, top + inset, f)
            val mini = player?.measure(Constraints.fixed((right - left).roundToInt().coerceAtLeast(1), lerp(h.toFloat(), small.toFloat(), (if (wide) g else f).coerceIn(0f, 1f)).roundToInt()))
            layout(w, top + h) {
                bar.place(lerp(start.toFloat(), 0f, g).roundToInt(), top)
                search.place(searchX.roundToInt(), top)
                mini?.place(left.roundToInt(), y.roundToInt())
            }
        }
    }
}

/** Liquid squash-and-stretch from the scroll speed ([Chrome.kick]), anchored at the bottom. */
private fun GraphicsLayerScope.jelly() {
    val k = Chrome.kick
    scaleY = 1f + k
    scaleX = 1f - k * 0.45f
    translationY = -k * 40f
    transformOrigin = TransformOrigin(0.5f, 1f)
}

@Composable
private fun SearchCircle() {
    val c = M.c
    val selected = Nav.tab == Tab.Search
    GlassIconButton(
        R.drawable.io_search, { Haptic.tap(); Chrome.collapsed = false; Nav.select(Tab.Search) }, size = BarH, iconSize = 24.dp,
        tint = if (selected) c.accent else c.text, contentDescription = tr("Cari", "Search"),
    )
}

/** The liquid glass tabs. Folded, the chosen one is a round button that opens the bar again. */
@Composable
private fun TabBar(gather: () -> Float) {
    val c = M.c
    val labels by Prefs.navLabels.flow.collectAsState()
    val selected = tabs.indexOf(Nav.tab).coerceAtLeast(0)
    val frosted = glassLevel() == GlassLevel.Frosted
    Box(Modifier.fillMaxSize()) {
        LiquidBottomTabs(
            selectedTabIndex = { tabs.indexOf(Nav.tab).coerceAtLeast(0) },
            onTabSelected = { i -> Haptic.tap(); Nav.select(tabs[i]) },
            // The bead lies over the chosen tab and takes its touches.
            onReselect = { Haptic.tap(); Nav.select(Nav.tab) },
            onHold = { i -> Haptic.thump(); tabShortcuts(tabs[i]) },
            trail = Fx.on(Fx.tabTrail),
            backdrop = LocalBackdrop.current,
            tabsCount = tabs.size,
            modifier = Modifier.fillMaxSize(),
            accent = c.accent,
            light = !c.dark,
            barHeight = BarH,
            fold = gather,
            foldedSize = SmallH,
            // Without real glass the page's words would show through the tabs.
            surface = if (!frosted) Color.Unspecified else if (c.dark) Color(0xFF26262B).copy(alpha = 0.92f) else Color(0xFFFDFDFE).copy(alpha = 0.94f),
        ) {
            tabs.forEachIndexed { i, t ->
                val on = i == selected
                LiquidBottomTab({ Haptic.tap(); Nav.select(t) }, onLongClick = { Haptic.thump(); tabShortcuts(t) }, modifier = Modifier.graphicsLayer {
                    // Every tab is drawn towards the middle of the round button; only the chosen one is still there at the end.
                    translationX = (SmallH.toPx() / 2f - 4.dp.toPx() - size.width * (i + 0.5f)) * gather()
                }.graphicsLayer { alpha = if (on) 1f else 1f - part(gather(), 0f, 0.5f) }) {
                    TabIcon(tabIcon(t, on), tabLabel(t), c.text, c.accent, on, labels, gather)
                    if (labels) Text(
                        tabLabel(t), style = M.t.caption2.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1,
                        modifier = Modifier.graphicsLayer { alpha = 1f - part(gather(), 0f, 0.5f) },
                    )
                }
            }
        }
        val folded by remember(gather) { derivedStateOf { gather() > 0.5f } }
        if (folded) FoldedButton()
    }
}

/** Lies over the gathered tabs and takes the touch: opens the bar again, with the glow of the other glass buttons. */
@Composable
private fun FoldedButton() {
    val scope = rememberCoroutineScope()
    val hl = remember(scope) { InteractiveHighlight(scope) }
    Box(
        Modifier.padding(vertical = (BarH - SmallH) / 2).size(SmallH).clip(CircleShape).then(hl.modifier).then(hl.gestureModifier)
            .clickable(interactionSource = null, indication = null, role = Role.Button) { Chrome.collapsed = false },
    )
}

/** Tab icon that pops (squash, then a springy overshoot) when its tab becomes selected, and takes the accent as the bar folds. */
@Composable
private fun TabIcon(icon: Int, label: String, tint: Color, accent: Color, selected: Boolean, named: Boolean, gather: () -> Float) {
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(selected) {
        if (selected) {
            pop.snapTo(0.78f)
            pop.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 520f))
        }
    }
    val under = M.t.caption2.lineHeight
    Box(Modifier.size(24.dp).graphicsLayer {
        scaleX = pop.value; scaleY = pop.value
        // Without its name the icon moves to the middle.
        translationY = (1f - pop.value) * 10f + if (named) gather() * (under.toPx() + 2.dp.toPx()) / 2f else 0f
    }) {
        Icon(painterResource(icon), label, tint = tint, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (selected) 1f - gather() else 1f })
        if (selected) Icon(painterResource(icon), null, tint = accent, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = gather() })
    }
}

/** Floating glass mini player (art, title, like, play, next). Swipe sideways to skip, up to open. */
@Composable
private fun MiniPlayer(gather: () -> Float, fall: () -> Float) {
    val c = M.c
    val song by NowPlaying.song.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    val lib by Library.data.collectAsState()
    val s = song ?: return
    val liked = lib.likedAt.containsKey(s.id)
    val scope = rememberCoroutineScope()
    var drag by remember { mutableFloatStateOf(0f) }
    var told by remember { androidx.compose.runtime.mutableStateOf(false) }
    val ring = Fx.miniRing.now(); val follow = Fx.on(Fx.miniFollow); val spin = Fx.on(Fx.miniSpin); val slide = Fx.on(Fx.titleSlide); val marquee = Fx.on(Fx.miniMarquee)
    fun back() { scope.launch { animate(drag, 0f, animationSpec = spring(0.6f, 420f)) { v, _ -> drag = v } } }
    Box(
        Modifier.fillMaxSize()
            // On its way it is a drop: longer while it falls, a little flatter when it lands.
            .graphicsLayer {
                if (!Fx.moves) return@graphicsLayer
                val p = fall()
                val way = if (p in 0f..1f) sin(p * PI.toFloat()) else 0f
                val past = if (p > 1f) p - 1f else 0f
                scaleY = 1f + 0.10f * way - 1.6f * past
                scaleX = 1f - 0.035f * way + 0.35f * past
            }
            .glass(Capsule(), tint = c.glassTint)
            .pointerInput(s.id) {
                detectHorizontalDragGestures(onDragEnd = {
                    if (drag < -120) PlayerConn.next() else if (drag > 120) PlayerConn.prev()
                    told = false
                    if (follow) back() else drag = 0f
                }, onDragCancel = { told = false; back() }) { _, d ->
                    drag += d
                    val far = kotlin.math.abs(drag) > 120
                    if (far != told) { told = far; if (far) Haptic.tick() }
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, d -> if (d < -18) Nav.playerOpen = true }
            }
            .pressable({ Nav.playerOpen = true }),
    ) {
        if (!ring) SongLine(c.text.copy(alpha = 0.35f), Modifier.align(Alignment.BottomStart))
        if (Fx.on(Fx.glassSheen)) Box(Modifier.matchParentSize().clip(Capsule()).sheen(s.id, true, 0.26f))
        Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val turn = if (spin && playing) com.mouara.music.ui.alive.drifting(0f, 360f, 9000) else null
            Artwork(s.thumbnail, Modifier.then(if (ring) Modifier.songRing(c.accent, c.text.copy(alpha = 0.14f)) else Modifier).size(48.dp).onGloballyPositioned { TapFx.target = it.boundsInRoot().center }.graphicsLayer {
                val p = fall().coerceIn(0f, 1f)
                scaleX = lerp(1f, 44f / 48f, p); scaleY = scaleX
                transformOrigin = TransformOrigin(0f, 0.5f)
                rotationZ = if (!Fx.moves) 0f else -12f * sin(p * PI.toFloat()) + (turn?.value ?: 0f)
                // Inside the ring the cover is a little smaller.
                if (ring) { scaleX *= 0.88f; scaleY = scaleX; transformOrigin = TransformOrigin(0.5f, 0.5f) }
            }, CircleShape, hdSize = 226)
            // The cover gets a little smaller on the way down; the words move up to it.
            Spacer(Modifier.layout { m, _ -> val gap = lerp(10.dp.toPx(), 6.dp.toPx(), fall().coerceIn(0f, 1f)).roundToInt(); m.measure(Constraints.fixed(gap, 0)); layout(gap, 0) {} })
            Box(Modifier.weight(1f).then(if (follow) Modifier.graphicsLayer { translationX = drag * 0.55f; alpha = 1f - (kotlin.math.abs(drag) / 420f).coerceIn(0f, 0.7f) } else Modifier)) {
                SlideIn(s, slide, Modifier.fillMaxWidth(), { it.id }) { s -> Column(Modifier.fillMaxWidth()) {
                    Text(s.title, style = M.t.callout.copy(fontWeight = FontWeight.Bold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = if (marquee) Modifier.softEnd().basicMarquee(iterations = 3, initialDelayMillis = 3000, repeatDelayMillis = 4000) else Modifier)
                    Text(s.artistText, style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } }
            }
            // The heart steps aside as the bar folds, so the words keep their room.
            Box(
                Modifier.layout { m, room ->
                    val keep = 1f - gather()
                    val it = m.measure(room)
                    layout((it.width * keep).roundToInt(), it.height) { if (keep > 0.02f) it.place(((it.width * keep - it.width) / 2f).roundToInt(), 0) }
                }.graphicsLayer { alpha = 1f - part(gather(), 0f, 0.6f) }
                    .size(40.dp).heartBurst(liked, s.id, c.accent).clip(CircleShape).pressable({ if (liked) Haptic.tap() else Haptic.thump(); Library.toggleLike(s) }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(if (liked) R.drawable.io_heart else R.drawable.ic_heart), if (liked) tr("Buang suka", "Unlike") else tr("Suka", "Like"), tint = if (liked) c.accent else c.text, modifier = Modifier.size(22.dp))
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(c.text).pressable({ Haptic.tap(); PlayerConn.toggle() }),
                contentAlignment = Alignment.Center,
            ) {
                if (buffering && !playing) Spinner(c.bg, 20.dp, 2.dp)
                else PlayPauseIcon(playing, c.bg, 20.dp, 1.5f)
            }
            Box(Modifier.size(42.dp).clip(CircleShape).pressable({ Haptic.tap(); PlayerConn.next() }), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.io_play_forward), tr("Lagu seterusnya", "Next song"), tint = c.text, modifier = Modifier.size(24.dp))
            }
        }
    }
}

/** The last letters fade instead of being cut. In a layer of its own, so a moving title does not redraw the glass. */
private fun Modifier.softEnd(): Modifier = graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val w = 14.dp.toPx(); if (size.width > w) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - w, endX = size.width), Offset(size.width - w, 0f), Size(w + 1f, size.height), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
}

/** The time of the song as a ring around its cover. Read while drawing, like [SongLine]. */
@Composable
internal fun Modifier.songRing(color: Color, track: Color): Modifier {
    val pos = NowPlaying.position.collectAsState(); val dur = NowPlaying.duration.collectAsState()
    return drawBehind {
        val w = 2.4.dp.toPx(); val d = dur.value; val at = Offset(w / 2, w / 2); val box = Size(size.width - w, size.height - w)
        drawArc(track, 0f, 360f, false, at, box, style = Stroke(w))
        if (d > 0) drawArc(color, -90f, 360f * (pos.value.toFloat() / d).coerceIn(0f, 1f), false, at, box, style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** What the right button (or holding) offers on a tab, here and in the sidebar. */
internal fun tabShortcuts(t: Tab) = Overlay.sheet { dismiss ->
    com.mouara.music.ui.components.SheetTitle(tabLabel(t))
    @Composable fun item(text: String, icon: Int, act: () -> Unit) = com.mouara.music.ui.components.MenuItem(text, icon, onClick = act)
    fun list(k: String) { if (Nav.tab != t) Nav.select(t); dismiss(); Nav.push(com.mouara.music.ui.nav.Route.LibraryList(k)) }
    fun page(r: com.mouara.music.ui.nav.Route) { if (Nav.tab != t) Nav.select(t); dismiss(); Nav.push(r) }
    if (t == Nav.tab) item(tr("Segar semula (F5)", "Refresh (F5)"), R.drawable.ic_refresh_cw) { dismiss(); com.mouara.music.ui.alive.Refresh.now() }
    when (t) {
        Tab.Library -> { item(tr("Lagu disukai", "Liked songs"), R.drawable.ic_heart) { list("liked") }; item(tr("Playlist", "Playlists"), R.drawable.ic_list_music) { list("playlists") }
            item(tr("Dimuat turun", "Downloads"), R.drawable.ic_download) { list("downloads") }; item(tr("Sejarah", "History"), R.drawable.ic_clock) { list("history") } }
        Tab.Home -> { item(tr("Kenal lagu", "Identify a song"), R.drawable.ic_mic) { page(com.mouara.music.ui.nav.Route.Identify) }
            item(tr("Mod meja", "Desk mode"), R.drawable.ic_clock) { dismiss(); com.mouara.music.ui.desk.Desk.open = true }; item(tr("Tetapan", "Settings"), R.drawable.ic_settings) { page(com.mouara.music.ui.nav.Route.Settings) } }
        else -> { item(tr("Rawak lagu disukai", "Shuffle liked songs"), R.drawable.ic_shuffle) { dismiss(); val l = Library.data.value.liked; if (l.isEmpty()) Overlay.toast(tr("Belum ada lagu disukai", "No liked songs yet"), R.drawable.ic_heart) else PlayerConn.play(l, 0, shuffle = true, from = tr("Lagu disukai", "Liked songs")) }
            item(tr("Studio bunyi", "Sound studio"), R.drawable.ic_sliders_horizontal) { page(com.mouara.music.ui.nav.Route.Equalizer) }; item(tr("Kenal lagu", "Identify a song"), R.drawable.ic_mic) { page(com.mouara.music.ui.nav.Route.Identify) } }
    }
    Spacer(Modifier.size(6.dp))
}

/** Thin progress line along the bottom edge. The time is read while drawing, so five ticks a second redraw a line and nothing else. */
@Composable
private fun SongLine(color: Color, modifier: Modifier) {
    val pos = NowPlaying.position.collectAsState()
    val dur = NowPlaying.duration.collectAsState()
    Canvas(modifier.fillMaxWidth().padding(horizontal = 26.dp).height(2.dp)) {
        val d = dur.value
        if (d > 0) drawRoundRect(color, size = Size(size.width * (pos.value.toFloat() / d).coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height / 2f))
    }
}
