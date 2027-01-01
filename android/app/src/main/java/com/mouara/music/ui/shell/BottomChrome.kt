package com.mouara.music.ui.shell

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import androidx.compose.foundation.gestures.detectTapGestures
import com.mouara.music.R
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
import com.mouara.music.ui.player.PlayerOpen
import com.mouara.music.ui.alive.TapFx
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.glass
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
 * What floats at the foot (6.0), as on the PC: a pill of glass with the signs of the menu, the chosen one on white, and above it
 * the pill of the player.
 *
 * Scrolling folds them into one row: the menu gathers into one round sign while the player glides down beside it, lands and
 * settles; scrolling back lifts it up again. The finger leads every step, and all of it happens while laying out and drawing:
 * nothing is recomposed.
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

private val BarH = 58.dp
/** The round sign the menu gathers into. */
private val SmallH = 54.dp
private val MiniH = 64.dp
private val BarGap = 8.dp
/** Height of it all, with the player and without. */
internal val PaneOpen = MiniH + BarGap + BarH
internal val PaneBare = BarH

/** How much lower things may rest on the folded bar. */
private val Drop = PaneOpen - SmallH

/** The same signs, in the same order, as in the menu of Mouara on the PC. */
private val tabs = listOf(Tab.Home, Tab.Search, Tab.Library, Tab.Explore, Tab.Radio, Tab.Geng)

/** For buttons floating just above the bar: they come down and go up together with the small player. */
@Composable
fun Modifier.restOnChrome(): Modifier {
    val song by NowPlaying.song.collectAsState()
    if (LocalDesk.current || song == null) return this
    return graphicsLayer { translationY = Chrome.fall * Drop.toPx() }
}

@Composable
internal fun BottomChrome(hasSong: Boolean) {
    // Without a song there is nothing to make room for, so the menu stays open.
    val gather = { if (hasSong) Chrome.gather else 0f }
    val fall = { if (hasSong) Chrome.fall else 0f }
    val scope = rememberCoroutineScope(); val drop = remember { MenuDrop(scope, tabs.indexOf(Nav.tab).coerceAtLeast(0)) }
    Box(Modifier.fillMaxSize()) {
        // Soft fade so content does not collide with the floating glass.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(176.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))),
        )
        Layout(
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 8.dp)
                .widthIn(max = 620.dp).fillMaxWidth().graphicsLayer { jelly() }
                // It sinks out of the way as the player opens.
                .graphicsLayer { val o = PlayerOpen.p.value; translationY = o * (PaneOpen + 60.dp).toPx(); alpha = 1f - PlayerOpen.part(0.5f, 0.95f) },
            content = {
                Menu(drop, gather)
                if (hasSong) MiniPlayer(gather, fall)
            },
        ) { parts, room ->
            val w = room.maxWidth; val h = BarH.roundToPx(); val small = SmallH.roundToPx(); val gap = BarGap.roundToPx(); val miniH = MiniH.roundToPx()
            val g = gather(); val f = fall(); val level = f.coerceIn(0f, 1f)
            drop.full = w
            val menuW = lerp(w.toFloat(), small.toFloat(), g).roundToInt(); val menuH = lerp(h.toFloat(), small.toFloat(), g).roundToInt()
            val menu = parts[0].measure(Constraints.fixed(menuW, menuH))
            val total = if (hasSong) PaneOpen.roundToPx() else h
            // The player lies above the menu, and beside its round sign when folded.
            val left = lerp(0f, small + gap.toFloat(), smooth(part(level, 0.10f, 0.85f))); val tall = lerp(miniH.toFloat(), small.toFloat(), level)
            val mini = parts.getOrNull(1)?.measure(Constraints.fixed((w - left).roundToInt().coerceAtLeast(1), tall.roundToInt()))
            layout(w, total) {
                menu.place(0, total - menuH)
                mini?.place(left.roundToInt(), lerp(0f, total - small.toFloat(), f).roundToInt())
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

/** Where search grows from (ui/screens/SearchScreen.kt). */
internal var searchSpot by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)
internal var searchTapped = false

/** The white drop behind the chosen sign. Places are counted in signs, so a change of size needs no measuring. */
@androidx.compose.runtime.Stable
internal class MenuDrop(private val scope: CoroutineScope, at: Int) {
    var left by mutableFloatStateOf(at.toFloat()); private set
    var right by mutableFloatStateOf(at.toFloat()); private set
    /** Width of the open menu in pixels: the signs keep their places while the menu folds round them. */
    var full = 1
    var held = false
    private var a: Job? = null; private var b: Job? = null

    /** The front edge hurries and the other follows, so it stretches on its way. */
    fun to(x: Float, quick: Boolean = false) {
        if (!Fx.moves) { a?.cancel(); b?.cancel(); left = x; right = x; return }
        val ahead = x >= (left + right) / 2f; val trail = Fx.tabTrail.value
        fun edge(front: Boolean) = if (!trail) spring<Float>(0.78f, if (quick) 2200f else 420f, 0.0008f) else if (front) spring(0.80f, if (quick) 2600f else 560f, 0.0008f) else spring(0.74f, if (quick) 620f else 230f, 0.0008f)
        a?.cancel(); b?.cancel()
        a = scope.launch { animate(left, x, animationSpec = edge(!ahead)) { v, _ -> left = v } }
        b = scope.launch { animate(right, x, animationSpec = edge(ahead)) { v, _ -> right = v } }
    }
}

internal fun choose(t: Tab) { Haptic.tap(); if (t == Tab.Search) searchTapped = Nav.tab != Tab.Search; Nav.select(t) }

/** A pill of glass with signs; the chosen one lies on white. Tap, hold for shortcuts, or pull the drop along. Folded it is one round button. */
@Composable
private fun Menu(drop: MenuDrop, gather: () -> Float) {
    val labels by Prefs.navLabels.flow.collectAsState(); val n = tabs.size; val scope = rememberCoroutineScope()
    LaunchedEffect(Nav.tab) { if (!drop.held) drop.to(tabs.indexOf(Nav.tab).coerceAtLeast(0).toFloat()) }
    val fills = Fx.tabFill.now(); val way = remember { androidx.compose.ui.graphics.Path() }
    Box(Modifier.fillMaxSize().glass(Capsule(), tint = Color(0xFF0A0C10).copy(alpha = 0.26f), blur = 10.dp, lens = 20.dp, lensAmount = 34.dp).clip(Capsule()).pointerInput(Unit) { detectTapGestures { } }) {
        // As wide as the open menu, whatever the glass round it is at the moment.
        Box(
            Modifier.layout { m, c -> val p = m.measure(Constraints.fixed(drop.full, c.maxHeight)); layout(c.maxWidth, c.maxHeight) { p.place(0, 0) } }
                // Every sign is drawn towards the middle of the round button; only the chosen one is still there at the end.
                .graphicsLayer { val slot = slot(drop.full, n); translationX = (SmallH.toPx() / 2f - pad() - slot * ((drop.left + drop.right) / 2f + 0.5f)) * gather() }
                .pointerInput(n) {
                    val slot = slot(size.width, n); var told = -1
                    fun at(x: Float) = ((x - pad()) / slot - 0.5f).coerceIn(0f, n - 1f)
                    detectHorizontalDragGestures(
                        onDragStart = { o -> drop.held = true; told = tabs.indexOf(Nav.tab); drop.to(at(o.x)) },
                        onDragCancel = { drop.held = false; drop.to(tabs.indexOf(Nav.tab).coerceAtLeast(0).toFloat()) },
                        onDragEnd = { drop.held = false; drop.to(told.coerceIn(0, n - 1).toFloat()); tabs.getOrNull(told)?.let { if (it != Nav.tab) choose(it) } },
                    ) { ch, _ -> ch.consume(); val x = at(ch.position.x); drop.to(x, quick = true); val i = x.roundToInt(); if (i != told) { told = i; Haptic.tick() } }
                }
                .drawBehind {
                    val s = slot(size.width.toInt(), n); val r = drop.shape(s, size.height, pad(), labels)
                    drawRoundRect(Color.White, r.topLeft, r.size, CornerRadius(minOf(r.width, r.height) / 2f))
                },
        ) {
            Row(Modifier.fillMaxSize().padding(horizontal = MenuPad)) {
                tabs.forEachIndexed { i, t ->
                    val on = Nav.tab == t
                    Box(
                        Modifier.weight(1f).fillMaxSize().then(if (t == Tab.Search) Modifier.onGloballyPositioned { searchSpot = it.boundsInRoot() } else Modifier)
                            .graphicsLayer { val g = gather(); alpha = if (on) 1f else 1f - part(g, 0f, 0.5f) }
                            .combinedClickable(interactionSource = null, indication = null, role = Role.Tab, onLongClick = { Haptic.thump(); tabShortcuts(t) }) { choose(t) }
                            .semantics { selected = on },
                        contentAlignment = Alignment.Center,
                    ) {
                        // White everywhere, and dark exactly where the drop is beneath it.
                        Sign(t, false, Color.White, labels, gather, Modifier)
                        Sign(t, true, Dark, labels, gather, Modifier.drawWithContent {
                            val s = slot(drop.full, n); val r = drop.shape(s, size.height, pad(), labels).translate(-(pad() + s * i), 0f)
                            if (r.right <= 0f || r.left >= size.width) return@drawWithContent
                            if (fills) { way.reset(); way.addRoundRect(androidx.compose.ui.geometry.RoundRect(r, CornerRadius(minOf(r.width, r.height) / 2f))); clipPath(way) { this@drawWithContent.drawContent() } }
                            else if (kotlin.math.abs((drop.left + drop.right) / 2f - i) < 0.5f) drawContent()
                        })
                    }
                }
            }
        }
        val folded by remember(gather) { derivedStateOf { gather() > 0.5f } }
        // Lies over the gathered signs and takes the touch: opens the menu again.
        if (folded) Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = tr("Buka menu", "Open the menu")) { Haptic.tap(); Chrome.collapsed = false })
    }
}

private val Dark = Color(0xFF0A0B0F)
private val MenuPad = 4.dp
private fun androidx.compose.ui.unit.Density.pad() = MenuPad.toPx()
private fun androidx.compose.ui.unit.Density.slot(w: Int, n: Int) = (w - pad() * 2) / n

/** The drop as a shape inside the open menu. A circle at rest, or as wide as its place where the signs have names. */
private fun MenuDrop.shape(slot: Float, h: Float, pad: Float, names: Boolean): androidx.compose.ui.geometry.Rect {
    val r = minOf(h - pad * 2, slot) / 2f; val half = if (names) slot / 2f else r
    return androidx.compose.ui.geometry.Rect(pad + slot * (minOf(left, right) + 0.5f) - half, h / 2f - if (names) h / 2f - pad else r, pad + slot * (maxOf(left, right) + 0.5f) + half, h / 2f + if (names) h / 2f - pad else r)
}

@Composable
private fun Sign(t: Tab, full: Boolean, ink: Color, named: Boolean, gather: () -> Float, modifier: Modifier) {
    // Fills its place, so the drop is cut out of it in the same measure everywhere.
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(if (t == Tab.Search) R.drawable.ic_search else tabIcon(t, full)), if (full) null else tabLabel(t), tint = ink, modifier = Modifier.size(if (named) 20.dp else 22.dp).graphicsLayer { if (named) translationY = gather() * 7.dp.toPx() })
        if (named) Text(tabLabel(t), style = M.t.caption2.copy(fontSize = 10.sp, letterSpacing = 0.sp), color = ink, maxLines = 1, softWrap = false, modifier = (if (full) Modifier.clearAndSetSemantics { } else Modifier).graphicsLayer { alpha = 1f - part(gather(), 0f, 0.5f) })
    } }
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
                scaleY = 1f + 0.05f * way - 0.8f * past
                scaleX = 1f - 0.02f * way + 0.2f * past
            }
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
            .pressable({ Nav.playerOpen = true })
            .glass(Capsule(), tint = Color(0xFF0A0C10).copy(alpha = 0.26f), blur = 13.dp, lens = 22.dp, lensAmount = 38.dp),
    ) {
        if (!ring) SongLine(c.text, Modifier.align(Alignment.BottomStart).padding(bottom = 5.dp).graphicsLayer { alpha = 1f - part(gather(), 0f, 0.5f) })
        if (Fx.on(Fx.glassSheen)) Box(Modifier.matchParentSize().clip(Capsule()).sheen(s.id, true, 0.26f))
        Row(Modifier.fillMaxSize().padding(start = 9.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val turn = if (spin && playing) com.mouara.music.ui.alive.drifting(0f, 360f, 9000) else null
            val borrowed = Prefs.playerStyle.now() == "disc"; val round = ring || spin
            Artwork(s.thumbnail, Modifier.then(if (ring) Modifier.songRing(c.accent, c.text.copy(alpha = 0.14f)) else Modifier).size(46.dp).onGloballyPositioned { if (PlayerOpen.p.value < 0.002f) TapFx.target = it.boundsInRoot().center }.graphicsLayer {
                val p = fall().coerceIn(0f, 1f)
                scaleX = lerp(1f, 38f / 46f, p); scaleY = scaleX
                transformOrigin = TransformOrigin(0f, 0.5f)
                // The disc borrows it on its way up.
                alpha = if (borrowed && PlayerOpen.p.value > 0.002f) 0f else 1f
                rotationZ = if (!Fx.moves) 0f else -7f * sin(p * PI.toFloat()) + (turn?.value ?: 0f)
                // Inside the ring the cover is a little smaller.
                if (ring) { scaleX *= 0.88f; scaleY = scaleX; transformOrigin = TransformOrigin(0.5f, 0.5f) }
            }, if (round) CircleShape else RoundedRectangle(14.dp), hdSize = 226)
            // The cover gets a little smaller on the way down; the words move up to it.
            Spacer(Modifier.layout { m, _ -> val gap = lerp(11.dp.toPx(), 3.dp.toPx(), fall().coerceIn(0f, 1f)).roundToInt(); m.measure(Constraints.fixed(gap, 0)); layout(gap, 0) {} })
            Box(Modifier.weight(1f).then(if (follow) Modifier.graphicsLayer { translationX = drag * 0.55f; alpha = 1f - (kotlin.math.abs(drag) / 420f).coerceIn(0f, 0.7f) } else Modifier)) {
                SlideIn(s, slide, Modifier.fillMaxWidth(), { it.id }) { s -> Column(Modifier.fillMaxWidth()) {
                    Text(s.title, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = if (marquee) Modifier.softEnd().basicMarquee(iterations = 3, initialDelayMillis = 3000, repeatDelayMillis = 4000) else Modifier)
                    Text(s.artistText, style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } }
            }
            // The heart steps aside as the bar folds, so the words keep their room.
            Box(
                Modifier.stepsAside(gather)
                    .size(40.dp).heartBurst(liked, s.id, c.accent).clip(CircleShape).pressable({ if (liked) Haptic.tap() else Haptic.thump(); Library.toggleLike(s) }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(if (liked) R.drawable.io_heart else R.drawable.ic_heart), if (liked) tr("Buang suka", "Unlike") else tr("Suka", "Like"), tint = if (liked) c.accent else c.text, modifier = Modifier.size(22.dp))
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).pressable({ Haptic.tap(); PlayerConn.toggle() }),
                contentAlignment = Alignment.Center,
            ) {
                if (buffering && !playing) Spinner(c.text, 22.dp, 2.dp)
                else PlayPauseIcon(playing, c.text, 24.dp, 1.5f)
            }
            // Folded there is room for one button only, and that is play.
            Box(Modifier.stepsAside(gather).size(42.dp).clip(CircleShape).pressable({ Haptic.tap(); PlayerConn.next() }), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.io_play_forward), tr("Lagu seterusnya", "Next song"), tint = c.text, modifier = Modifier.size(24.dp))
            }
        }
    }
}

/** Gives its room to the words as the bar folds. */
private fun Modifier.stepsAside(gather: () -> Float): Modifier = layout { m, room ->
    val keep = 1f - gather()
    val it = m.measure(room)
    layout((it.width * keep).roundToInt(), it.height) { if (keep > 0.02f) it.place(((it.width * keep - it.width) / 2f).roundToInt(), 0) }
}.graphicsLayer { alpha = 1f - part(gather(), 0f, 0.6f) }

/** The last letters fade instead of being cut. In a layer of its own, so a moving title does not redraw the glass. */
private fun Modifier.softEnd(): Modifier = graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val w = 14.dp.toPx(); if (size.width > w) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - w, endX = size.width), Offset(size.width - w, 0f), Size(w + 1f, size.height), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
}

/** The time of the song as a ring around its cover. Read while drawing, like [SongLine]. */
@Composable
private fun Modifier.songRing(color: Color, track: Color): Modifier {
    val pos = NowPlaying.position.collectAsState(); val dur = NowPlaying.duration.collectAsState()
    return drawBehind {
        val w = 2.4.dp.toPx(); val d = dur.value; val at = Offset(w / 2, w / 2); val box = Size(size.width - w, size.height - w)
        drawArc(track, 0f, 360f, false, at, box, style = Stroke(w))
        if (d > 0) drawArc(color, -90f, 360f * (pos.value.toFloat() / d).coerceIn(0f, 1f), false, at, box, style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** What a long press on a tab offers. */
internal fun tabShortcuts(t: Tab) = Overlay.sheet { dismiss ->
    com.mouara.music.ui.components.SheetTitle(tabLabel(t))
    @Composable fun item(text: String, icon: Int, act: () -> Unit) = com.mouara.music.ui.components.MenuItem(text, icon, onClick = act)
    fun list(k: String) { if (Nav.tab != t) Nav.select(t); dismiss(); Nav.push(com.mouara.music.ui.nav.Route.LibraryList(k)) }
    fun page(r: com.mouara.music.ui.nav.Route) { if (Nav.tab != t) Nav.select(t); dismiss(); Nav.push(r) }
    when (t) {
        Tab.Library -> { item(tr("Lagu disukai", "Liked songs"), R.drawable.ic_heart) { list("liked") }; item(tr("Playlist", "Playlists"), R.drawable.ic_list_music) { list("playlists") }
            item(tr("Dimuat turun", "Downloads"), R.drawable.ic_download) { list("downloads") }; item(tr("Sejarah", "History"), R.drawable.ic_clock) { list("history") } }
        Tab.Home -> { item(tr("Kenal lagu", "Identify a song"), R.drawable.ic_mic) { page(com.mouara.music.ui.nav.Route.Identify) }; item(tr("Mod memandu", "Driving mode"), R.drawable.ic_steering_wheel) { dismiss(); com.mouara.music.drive.Drive.start() }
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
    Canvas(modifier.fillMaxWidth().padding(start = 68.dp, end = 30.dp).height(2.5.dp)) {
        val d = dur.value; drawRoundRect(color.copy(alpha = 0.16f), cornerRadius = CornerRadius(size.height / 2f))
        if (d > 0) drawRoundRect(color, size = Size(size.width * (pos.value.toFloat() / d).coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height / 2f))
    }
}
