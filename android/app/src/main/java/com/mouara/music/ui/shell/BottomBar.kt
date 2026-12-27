package com.mouara.music.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.alive.TapFx
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.player.PlayerMorph
import com.mouara.music.ui.player.PlayerMorph.hold
import com.mouara.music.ui.player.ease
import com.mouara.music.ui.player.part
import com.mouara.music.ui.theme.M
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The bottom bar (3.1): the original trio of small player, tabs and search, with movement of its own.
 *  - Choosing a tab: the sign under the old one gathers into a drop, leaps over the bar and lands under the new one, whose
 *    icon fills from below like a glass.
 *  - Scrolling: the tabs draw together into one round button and the small player comes down beside it. Every point in
 *    between is a real place, led by the finger; nothing is faded from one bar to another.
 *  - The small player grows into the big one (see PlayerMorph).
 */

private val tabs = listOf(Tab.Home, Tab.Explore, Tab.Radio, Tab.Library)

private val BarH = 62.dp
private val BarGap = 10.dp
private val Drop = 12.dp

@Composable
internal fun BottomBar(hasSong: Boolean, wide: Boolean) {
    val c = M.c
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val fold = { if (hasSong) Chrome.progress.value.coerceIn(0f, 1f) else 0f }
    val two = hasSong && !wide
    Box(Modifier.fillMaxSize()) {
        // The page fades out before it reaches the bar, so nothing collides with it.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(nav + if (two) 186.dp else 118.dp)
                .graphicsLayer { translationY = if (two) fold() * 66.dp.toPx() else 0f }
                .background(Brush.verticalGradient(0f to c.bg.copy(alpha = 0f), 0.72f to c.bg.copy(alpha = 0.90f), 1f to c.bg)),
        )
        BoxWithConstraints(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 10.dp)
                .widthIn(max = if (wide) 900.dp else 620.dp).fillMaxWidth().height(if (two) BarH * 2 + BarGap else BarH).graphicsLayer { jelly() },
        ) {
            val density = LocalDensity.current
            val w = constraints.maxWidth.toFloat()
            val h = with(density) { BarH.toPx() }; val gap = with(density) { BarGap.toPx() }
            val low = if (two) h + gap else 0f // top of the lower row
            // Landscape has one row: tabs, song, search.
            val tabsW = if (!wide || !hasSong) w - h - gap else minOf(with(density) { 420.dp.toPx() }, (w - h - gap * 2) * 0.52f)

            Place({ t -> Rect(Offset(0f, low), Size(lerp(tabsW, h, ease(part(t, 0f, 0.62f))), h)) }, fold) { TabBar(tabsW, fold) }
            if (hasSong) {
                Place({ t ->
                    val x = if (wide) lerp(tabsW + gap, h + gap, ease(part(t, 0f, 0.62f))) else lerp(0f, h + gap, ease(part(t, 0f, 0.62f)))
                    val end = if (wide) w - h - gap else lerp(w, w - h - gap, ease(part(t, 0f, 0.62f)))
                    Rect(x, low * ease(part(t, 0.22f, 1f)), end, low * ease(part(t, 0.22f, 1f)) + h)
                }, fold) { SmallPlayer(fold) }
            }
            Place({ Rect(Offset(w - h, low), Size(h, h)) }, fold) { SearchButton() }
            Leap(tabsW, low, fold)
        }
    }
}

/** A child whose place and width follow [t] during layout only, without recomposing. */
@Composable
private fun Place(at: (Float) -> Rect, t: () -> Float, content: @Composable () -> Unit) {
    Box(Modifier.layout { m, cons ->
        val r = at(t())
        val pl = m.measure(Constraints.fixed(r.width.roundToInt().coerceAtLeast(1), r.height.roundToInt().coerceAtLeast(1)))
        layout(cons.maxWidth, cons.maxHeight) { pl.place(r.left.roundToInt(), r.top.roundToInt()) }
    }) { content() }
}

// ---------------------------------------------------------------------------------------------- tabs

/** The one leap going on: from where to which tab, and how far it is. */
private object Hop {
    var from by mutableFloatStateOf(0f)
    var to by mutableIntStateOf(0)
    val u = Animatable(1f)
    /** Search was open since the last leap: coming back is a leap too. */
    var wasAway = false
    /** Where the sign is right now, in tabs. */
    val x: Float get() = lerp(from, to.toFloat(), ease(part(u.value, 0.18f, 0.72f)))
    /** How full the icon of tab [i] is. */
    fun fill(i: Int): Float = when {
        Nav.tab == Tab.Search -> if (i == to) 1f - part(u.value, 0f, 0.35f) else 0f
        i == to -> ease(part(u.value, 0.66f, 1f))
        abs(from - i) < 0.01f -> 1f - ease(part(u.value, 0f, 0.30f))
        else -> 0f
    }
}

@Composable
private fun SearchButton() {
    val c = M.c
    val on = Nav.tab == Tab.Search
    val pop = remember { Animatable(1f) }
    LaunchedEffect(on) { if (on) pop.snapTo(0.7f); pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 380f)) } // also finishes a pop that was cut short
    Box(
        Modifier.fillMaxSize().glass(CircleShape, tint = c.glassTint).pressable({ Chrome.collapsed = false; Nav.select(Tab.Search) })
            .semantics { role = Role.Tab; selected = on; contentDescription = tabLabel(Tab.Search) },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(R.drawable.io_search), null, tint = if (on) c.mark else c.text, modifier = Modifier.size(22.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = (1f - pop.value) * 50f }) }
}

/** The tabs in [full] pixels; as they fold, the chosen one stays and the others are drawn in behind it. */
@Composable
private fun TabBar(full: Float, fold: () -> Float) {
    val c = M.c
    val named by Prefs.navLabels.flow.collectAsState()
    val searching = Nav.tab == Tab.Search
    val chosen = tabs.indexOf(Nav.tab)
    LaunchedEffect(Nav.tab) {
        if (chosen < 0) { Hop.u.snapTo(0f); Hop.u.animateTo(1f, tween(420, easing = LinearEasing)); return@LaunchedEffect }
        if (chosen == Hop.to && Hop.u.value >= 1f && !Hop.wasAway) return@LaunchedEffect
        Hop.wasAway = false
        Hop.from = if (Hop.u.value < 1f) Hop.x else Hop.to.toFloat()
        Hop.to = chosen
        if (Prefs.motion.value == "reduced") Hop.u.snapTo(1f)
        else { Hop.u.snapTo(0f); Hop.u.animateTo(1f, tween(620, easing = LinearEasing)) }
    }
    LaunchedEffect(searching) { if (searching) Hop.wasAway = true }
    val density = LocalDensity.current
    val pad = with(density) { 4.dp.toPx() }; val h = with(density) { BarH.toPx() }
    val slot = (full - pad * 2) / tabs.size
    val rest = c.text.copy(alpha = if (c.dark) 0.10f else 0.065f)
    Box(
        Modifier.fillMaxSize().glass(Capsule(), tint = c.glassTint)
            .drawBehind { if (Nav.tab != Tab.Search) seat(slot, pad, h, fold(), rest, c.mark) }
            .pointerInput(Unit) {
                // A flick along the bar goes to the neighbour.
                var dx = 0f
                detectHorizontalDragGestures(onDragEnd = {
                    val i = tabs.indexOf(Nav.tab)
                    if (i >= 0 && abs(dx) > 44.dp.toPx() && !Chrome.collapsed) tabs.getOrNull(i + if (dx > 0) 1 else -1)?.let(Nav::select)
                    dx = 0f
                }, onDragCancel = { dx = 0f }) { ch, d -> ch.consume(); dx += d }
            },
    ) {
        tabs.forEachIndexed { i, t ->
            val on = i == chosen
            Column(
                Modifier
                    .layout { m, cons ->
                        val v = ease(part(fold(), 0f, 0.62f))
                        val pl = m.measure(Constraints.fixed(slot.roundToInt(), cons.maxHeight))
                        // Everything moves towards the middle of the round button; the chosen tab arrives exactly there.
                        val open = pad + slot * i; val closed = h / 2f - slot / 2f + (i - Hop.to) * slot * 0.30f
                        layout(cons.maxWidth, cons.maxHeight) { pl.place(lerp(open, closed, v).roundToInt(), 0) }
                    }
                    .graphicsLayer { alpha = if (i == Hop.to) 1f else 1f - part(fold(), 0f, 0.34f) }
                    .fillMaxHeight().clip(Capsule())
                    .pressable({ if (Chrome.collapsed && i == Hop.to) Chrome.collapsed = false else if (!Chrome.collapsed) Nav.select(t) })
                    .semantics { role = Role.Tab; selected = on; contentDescription = tabLabel(t) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Box(Modifier.graphicsLayer {
                    val land = if (i == Hop.to && Nav.tab != Tab.Search) sin(part(Hop.u.value, 0.70f, 1f) * PI.toFloat()) else 0f
                    translationY = (if (named) lerp(0f, 8.dp.toPx(), ease(part(fold(), 0.2f, 0.8f))) else 0f) + land * 2.5.dp.toPx()
                    scaleY = 1f - 0.12f * land; scaleX = 1f + 0.07f * land
                }) { FillingIcon(tabIcon(t, false), tabIcon(t, true), c.text, c.mark) { Hop.fill(i) } }
                if (named) Text(
                    tabLabel(t), style = M.t.caption2.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = lerp(c.text, c.mark, if (on) 1f else 0f), maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp).graphicsLayer { alpha = 1f - part(fold(), 0f, 0.4f) },
                )
            }
        }
    }
}

/** The outline, and the full icon rising inside it to [level] with a small wave on top. */
@Composable
private fun FillingIcon(line: Int, full: Int, ink: Color, mark: Color, level: () -> Float) {
    Box(Modifier.size(23.dp)) {
        Icon(painterResource(line), null, tint = ink, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 1f - part(level(), 0.75f, 1f) })
        val path = remember { Path() }
        Icon(painterResource(full), null, tint = mark, modifier = Modifier.fillMaxSize().drawWithContent {
            val v = level()
            if (v >= 0.999f) drawContent()
            else if (v > 0.001f) {
                val y = size.height * (1f - v); val a = 2.4.dp.toPx() * sin(v * PI.toFloat())
                path.reset(); path.moveTo(0f, y)
                path.cubicTo(size.width * 0.33f, y - a, size.width * 0.66f, y + a, size.width, y)
                path.lineTo(size.width, size.height); path.lineTo(0f, size.height); path.close()
                clipPath(path) { this@drawWithContent.drawContent() }
            }
        })
    }
}

/** The quiet sign under the chosen tab: gathers up before a leap and opens again after it, a little too wide at first. */
private fun DrawScope.seat(slot: Float, pad: Float, h: Float, fold: Float, rest: Color, mark: Color) {
    val u = Hop.u.value
    val drop = Drop.toPx()
    val gather = 1f - ease(part(u, 0f, 0.24f)); val open = overshoot(part(u, 0.70f, 1f))
    val v = ease(part(fold, 0f, 0.62f))
    fun draw(i: Float, g: Float, hot: Float) {
        if (g <= 0f) return
        val full = lerp(slot, h - pad * 2, v)
        val w = lerp(drop, full, g); val t = lerp(drop, h - pad * 2, g.coerceAtMost(1.03f))
        val x = lerp(pad + slot * (i + 0.5f), h / 2f, v)
        val at = Offset(x - w / 2f, (h - t) / 2f); val r = CornerRadius(minOf(w, t) / 2f)
        // Grey while it is wide, rose only once it is nearly a drop.
        if (hot < 1f) drawRoundRect(rest, at, Size(w, t), r)
        if (hot > 0f) drawRoundRect(mark.copy(alpha = hot), at, Size(w, t), r)
    }
    if (u >= 1f) draw(Hop.to.toFloat(), 1f, 0f)
    else {
        if (u < 0.24f) draw(Hop.from, gather, ease(part(1f - gather, 0.55f, 1f)))
        if (u > 0.70f) draw(Hop.to.toFloat(), open, 1f - ease(part(open, 0f, 0.42f)))
    }
}

private fun overshoot(x: Float): Float { val y = x - 1f; return 1f + 2.6f * y * y * y + 1.6f * y * y }

/** The drop in the air, above the bar and not cut off by it, with a smaller one behind it and a splash where it lands. */
@Composable
private fun Leap(full: Float, top: Float, fold: () -> Float) {
    val c = M.c
    Canvas(Modifier.fillMaxSize()) {
        val u = Hop.u.value
        if (u >= 1f || u <= 0.16f || fold() > 0.05f || Nav.tab == Tab.Search) return@Canvas
        val pad = 4.dp.toPx(); val h = BarH.toPx(); val slot = (full - pad * 2) / tabs.size
        val r = Drop.toPx() / 2f
        val arc = h / 2f + 3.dp.toPx()
        fun at(q: Float): Offset {
            val s = ease(q)
            return Offset(pad + slot * (lerp(Hop.from, Hop.to.toFloat(), s) + 0.5f), top + h / 2f - sin(s * PI.toFloat()) * arc)
        }
        val q = part(u, 0.18f, 0.72f)
        if (q > 0f && q < 1f) {
            val tail = at((q - 0.11f).coerceAtLeast(0f)); val head = at(q)
            drawCircle(c.mark.copy(alpha = 0.55f), r * 0.56f, tail)
            val d = head - at((q - 0.03f).coerceAtLeast(0f))
            val speed = (d.getDistance() / (9.dp.toPx())).coerceIn(0f, 1f)
            // Drawn out along the way it flies.
            rotate(atan2(d.y, d.x) * 180f / PI.toFloat(), head) {
                val a = r * (1f + 0.55f * speed); val b = r * (1f - 0.24f * speed)
                drawOval(c.mark, Offset(head.x - a, head.y - b), Size(a * 2, b * 2))
            }
        }
        val s = part(u, 0.72f, 0.98f)
        if (s > 0f && s < 1f) {
            val o = at(1f)
            for (k in 0 until 4) {
                val side = if (k % 2 == 0) -1f else 1f; val far = if (k < 2) 1f else 0.6f
                val x = o.x + side * far * 30.dp.toPx() * s; val y = o.y - sin(s * PI.toFloat()) * 21.dp.toPx() * (1.35f - far * 0.55f)
                drawCircle(c.mark.copy(alpha = (1f - s) * 0.8f), r * (0.42f - 0.12f * far), Offset(x, y))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------- small player

/** What is playing: a cover that turns with the music, words, heart, play, next. Sideways skips; up, or a tap, opens. */
@Composable
private fun SmallPlayer(fold: () -> Float) {
    val c = M.c
    val song by NowPlaying.song.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    val motion by Prefs.motion.flow.collectAsState()
    val lib by Library.data.collectAsState()
    val s = song ?: return
    val liked = lib.likedAt.containsKey(s.id)
    val scope = rememberCoroutineScope()
    var drag by remember { mutableFloatStateOf(0f) }
    val lean by animateFloatAsState(drag, spring(dampingRatio = 0.62f, stiffness = 460f), label = "lean")
    val index by PlayerConn.index.collectAsState()
    val last = remember { intArrayOf(index) }
    val dir = remember(s.id) { val d = if (index < last[0]) -1 else 1; last[0] = index; d }
    // The cover turns like a record while it plays, and simply stops where it is.
    LaunchedEffect(playing, motion) {
        if (!playing || motion == "reduced") return@LaunchedEffect
        var before = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            if (PlayerMorph.p.value <= 0f) PlayerMorph.spin.floatValue = (PlayerMorph.spin.floatValue + (now - before) / 1e9f * 20f).let { if (it > 180f) it - 360f else it }
            before = now
        }
    }
    Box(
        Modifier.fillMaxSize()
            .onGloballyPositioned { PlayerMorph.bar = PlayerMorph.resting(it) }
            .graphicsLayer { alpha = 1f - part(PlayerMorph.f, 0.02f, 0.08f); translationX = lean * 0.10f }
            .glass(Capsule(), tint = c.glassTint)
            .pointerInput(s.id) {
                detectHorizontalDragGestures(onDragEnd = {
                    if (drag < -120) PlayerConn.next() else if (drag > 120) PlayerConn.prev()
                    drag = 0f
                }, onDragCancel = { drag = 0f }) { _, d -> drag += d }
            }
            .pointerInput(Unit) { hold(scope) }
            .pressable({ Nav.playerOpen = true }),
    ) {
        SongLine(Modifier.align(Alignment.BottomStart))
        Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).onGloballyPositioned {
                val r = PlayerMorph.resting(it)
                PlayerMorph.cover = r; TapFx.target = r.center
            }.graphicsLayer { rotationZ = PlayerMorph.spin.floatValue; translationX = lean * 0.12f }) {
                AnimatedContent(s.thumbnail, transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(320)) }, label = "small-cover") { Artwork(it, Modifier.size(46.dp), CircleShape, hdSize = 226) }
            }
            Spacer(Modifier.width(11.dp))
            // A new song rolls in from the side it came from.
            AnimatedContent(
                s, Modifier.weight(1f).graphicsLayer { translationX = lean * 0.30f; alpha = 1f - (abs(lean) / 640f).coerceIn(0f, 0.7f) }, contentKey = { it.id }, contentAlignment = Alignment.CenterStart, label = "small-words",
                transitionSpec = {
                    (slideInVertically(spring(dampingRatio = 0.74f, stiffness = 300f)) { it * dir } + fadeIn(tween(220))) togetherWith (slideOutVertically(tween(220)) { -it * dir } + fadeOut(tween(160))) using SizeTransform(clip = false)
                },
            ) { now ->
                Column(Modifier.fillMaxWidth()) {
                    Text(now.title, style = M.t.callout, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(now.artistText, style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // The heart steps aside as the bar folds.
            Box(
                Modifier.layout { m, cons -> val v = 1f - ease(part(fold(), 0.1f, 0.7f)); val pl = m.measure(cons); layout((pl.width * v).roundToInt(), pl.height) { pl.place(((pl.width * v - pl.width) / 2f).roundToInt(), 0) } }
                    .graphicsLayer { alpha = 1f - part(fold(), 0f, 0.45f) }.size(42.dp).clip(CircleShape).pressable({ Library.toggleLike(s) }),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(if (liked) R.drawable.io_heart else R.drawable.ic_heart), null, tint = if (liked) c.love else c.text, modifier = Modifier.size(21.dp)) }
            Spacer(Modifier.width(2.dp))
            Box(Modifier.size(43.dp).clip(CircleShape).background(c.accent).pressable({ PlayerConn.toggle() }), contentAlignment = Alignment.Center) {
                if (buffering && !playing) CircularProgressIndicator(color = c.onAccent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else PlayPause(playing, c.onAccent, 19.dp)
            }
            Box(Modifier.size(42.dp).clip(CircleShape).pressable({ PlayerConn.next() }), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.io_play_forward), null, tint = c.text, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** The song's time as a hairline along the foot of the small player. */
@Composable
private fun SongLine(modifier: Modifier) {
    val c = M.c
    val pos by NowPlaying.position.collectAsState()
    val dur by NowPlaying.duration.collectAsState()
    val f by animateFloatAsState(if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f, tween(260, easing = LinearEasing), label = "line")
    Canvas(modifier.fillMaxWidth().padding(start = 66.dp, end = 66.dp).height(2.dp)) {
        drawRoundRect(c.line, size = size, cornerRadius = CornerRadius(size.height / 2))
        if (f > 0f) drawRoundRect(c.text, size = Size(size.width * f, size.height), cornerRadius = CornerRadius(size.height / 2))
    }
}

/** Play turning into pause and back: the old sign shrinks away with a quarter turn, the new one springs out. */
@Composable
fun PlayPause(playing: Boolean, tint: Color, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val v by animateFloatAsState(if (playing) 1f else 0f, spring(dampingRatio = 0.58f, stiffness = 420f), label = "play-pause")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.io_play), if (playing) null else com.mouara.music.core.tr("Main", "Play"), tint = tint, modifier = Modifier.fillMaxSize().graphicsLayer {
            val k = 1f - v; alpha = part(k, 0.35f, 0.8f); val z = 0.3f + 0.7f * k; scaleX = z; scaleY = z; rotationZ = 90f * v; translationX = this.size.width * 0.06f
        })
        Icon(painterResource(R.drawable.io_pause), if (playing) com.mouara.music.core.tr("Jeda", "Pause") else null, tint = tint, modifier = Modifier.fillMaxSize().graphicsLayer {
            alpha = part(v, 0.35f, 0.8f); val z = 0.3f + 0.7f * v; scaleX = z; scaleY = z; rotationZ = -90f * (1f - v)
        })
    }
}

/** Squash and stretch from the scroll speed ([Chrome.kick]), anchored at the bottom. */
private fun GraphicsLayerScope.jelly() {
    val k = Chrome.kick.value
    scaleY = 1f + k
    scaleX = 1f - k * 0.45f
    translationY = -k * 40f
    transformOrigin = TransformOrigin(0.5f, 1f)
}
