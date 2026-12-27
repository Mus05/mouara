package com.mouara.music.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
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
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Round
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/*
 * The dock (3.0): one soft slab at the bottom instead of a tab bar, a mini player and a search button floating apart.
 * What is playing lies above the tabs; scrolling folds the slab down to a single row, scrolling back unfolds it.
 */

internal val tabs = listOf(Tab.Home, Tab.Explore, Tab.Radio, Tab.Library, Tab.Search)

private val TabRow = 54.dp
private val SongRowHeight = 60.dp
private val Pad = 8.dp
private val Slim = 68.dp
private val DockShape = RoundedRectangle(34.dp)

@Composable
internal fun Dock(hasSong: Boolean, wide: Boolean) {
    val c = M.c
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize()) {
        // The page fades out before it reaches the dock, so nothing shows through or beside it.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(nav + if (wide) 104.dp else 168.dp)
                .graphicsLayer { val v = if (hasSong) Chrome.progress.value else 0f; translationY = if (wide) 0f else v * 56.dp.toPx() }
                .background(Brush.verticalGradient(0f to c.bg.copy(alpha = 0f), 0.62f to c.bg.copy(alpha = 0.94f), 1f to c.bg)),
        )
        val p = Chrome.progress
        val q = { if (hasSong) p.value.coerceIn(0f, 1f) else 0f }
        val showFull by remember(hasSong) { derivedStateOf { !hasSong || p.value < 0.995f } }
        val showSlim by remember(hasSong) { derivedStateOf { hasSong && p.value > 0.005f } }
        // While Home shows the song in its large card there is no need to say it twice.
        val songIn = hasSong && !wide && !(Chrome.heroVisible && Nav.tab == Tab.Home && Nav.depth == 1)
        val song by animateFloatAsState(if (songIn) 1f else 0f, spring(dampingRatio = 0.82f, stiffness = 300f), label = "dock-song")
        Box(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 10.dp)
                .widthIn(max = if (wide) 860.dp else 620.dp).fillMaxWidth().graphicsLayer { jelly() }
                .layout { m, cons ->
                    val full = (Pad * 2 + TabRow + SongRowHeight * song).toPx()
                    val h = (full + (Slim.toPx() - full) * q()).roundToInt().coerceAtLeast(1)
                    val pl = m.measure(cons.copy(minHeight = h, maxHeight = h))
                    layout(pl.width, h) { pl.place(0, 0) }
                }
                .glass(DockShape, tint = c.card.copy(alpha = if (c.dark) 0.90f else 0.88f), lens = 14.dp, lensAmount = 20.dp),
        ) {
            if (showFull) {
                if (wide) Row(Modifier.align(Alignment.Center).graphicsLayer { leave(q()) }.padding(Pad), verticalAlignment = Alignment.CenterVertically) {
                    TabStrip(Modifier.weight(1f).widthIn(max = 430.dp))
                    if (hasSong) { Spacer(Modifier.width(14.dp)); SongStrip(Modifier.weight(1f)) }
                } else Column(Modifier.align(Alignment.BottomCenter).requiredHeight(Pad * 2 + TabRow + SongRowHeight * song).graphicsLayer { leave(q()) }.padding(Pad)) {
                    if (song > 0.02f) Box(Modifier.fillMaxWidth().height(SongRowHeight * song).graphicsLayer { alpha = ((song - 0.35f) / 0.65f).coerceIn(0f, 1f) }) {
                        SongStrip(Modifier.align(Alignment.TopCenter).requiredHeight(SongRowHeight).padding(bottom = 6.dp))
                    }
                    TabStrip()
                }
            }
            if (showSlim) Row(Modifier.fillMaxSize().graphicsLayer { arrive(q()) }.padding(Pad), verticalAlignment = Alignment.CenterVertically) {
                val t = Nav.tab
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(c.accent).pressable({ Chrome.collapsed = false }).semantics { contentDescription = tabLabel(t) },
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(tabIcon(t, true)), null, tint = c.onAccent, modifier = Modifier.size(21.dp)) }
                Spacer(Modifier.width(10.dp))
                SongStrip(Modifier.weight(1f), slim = true)
                if (t != Tab.Search) Box(
                    Modifier.size(46.dp).clip(CircleShape).pressable({ Chrome.collapsed = false; Nav.select(Tab.Search) }).semantics { contentDescription = tabLabel(Tab.Search) },
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.io_search), null, tint = c.text2, modifier = Modifier.size(21.dp)) }
            }
        }
    }
}

/**
 * The tabs. The chosen one is a filled pill with its name; the pill slides and stretches to the next tab, and can be
 * dragged along the row.
 */
@Composable
private fun TabStrip(modifier: Modifier = Modifier) {
    val c = M.c
    val named by Prefs.navLabels.flow.collectAsState()
    val chosen = tabs.indexOf(Nav.tab).coerceAtLeast(0)
    val at = remember { Animatable(chosen.toFloat()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(chosen) { at.animateTo(chosen.toFloat(), spring(dampingRatio = 0.72f, stiffness = 340f)) }
    BoxWithConstraints(modifier.fillMaxWidth().height(TabRow)) {
        val density = LocalDensity.current
        val pill = if (named) 116.dp else 68.dp
        val slot = (maxWidth - pill) / (tabs.size - 1)
        val slotPx = with(density) { slot.toPx() }
        val pillPx = with(density) { pill.toPx() }
        fun near(i: Int) = (1f - abs(at.value - i)).coerceIn(0f, 1f)
        Box(
            Modifier.fillMaxSize()
                .drawBehind {
                    val stretch = (abs(at.velocity) * 0.9f).coerceIn(0f, 14f).dp.toPx()
                    val squash = stretch * 0.22f
                    drawRoundRect(
                        c.accent, Offset(at.value * slotPx - stretch / 2, squash / 2), Size(pillPx + stretch, size.height - squash),
                        androidx.compose.ui.geometry.CornerRadius((size.height - squash) / 2),
                    )
                }
                .pointerInput(slotPx) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val i = at.value.roundToInt().coerceIn(0, tabs.lastIndex)
                            // Only a tab that was really moved to: reporting the present one counts as tapping it again.
                            if (tabs[i] != Nav.tab) Nav.select(tabs[i])
                            scope.launch { at.animateTo(i.toFloat(), spring(dampingRatio = 0.66f, stiffness = 360f)) }
                        },
                    ) { ch, d -> ch.consume(); scope.launch { at.snapTo((at.value + d / slotPx).coerceIn(0f, tabs.lastIndex.toFloat())) } }
                },
        ) {
            tabs.forEachIndexed { i, t ->
                Row(
                    Modifier
                        .layout { m, cons ->
                            // Tabs before the pill sit in their slots; the ones after it make room for its width.
                            val w = (slotPx + (pillPx - slotPx) * near(i)).roundToInt()
                            val x = i * slotPx + (pillPx - slotPx) * (i - at.value).coerceIn(0f, 1f)
                            val pl = m.measure(cons.copy(minWidth = w, maxWidth = w))
                            layout(cons.maxWidth, pl.height) { pl.place(x.roundToInt(), 0) }
                        }
                        .fillMaxSize().clip(Capsule()).pressable({ Nav.select(t) }).semantics { role = Role.Tab; selected = i == chosen; contentDescription = tabLabel(t) },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    val n = near(i)
                    val ink = lerp(c.text2, c.onAccent, n)
                    TabIcon(tabIcon(t, i == chosen), ink, i == chosen)
                    if (named && n > 0.05f) Text(
                        tabLabel(t), style = M.t.callout, color = ink, maxLines = 1, softWrap = false,
                        modifier = Modifier.graphicsLayer { alpha = ((n - 0.4f) / 0.6f).coerceIn(0f, 1f) }.layout { m, cons ->
                            val pl = m.measure(cons.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity))
                            val gap = 8.dp.roundToPx()
                            layout(((pl.width + gap) * n).roundToInt(), pl.height) { pl.place(gap, 0) }
                        },
                    )
                }
            }
        }
    }
}

/** What is playing: cover, words, heart, and a button inside the ring of time. Swipe sideways to skip, up to open. */
@Composable
fun SongStrip(modifier: Modifier = Modifier, slim: Boolean = false) {
    val c = M.c
    val song by NowPlaying.song.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    val pos by NowPlaying.position.collectAsState()
    val dur by NowPlaying.duration.collectAsState()
    val lib by Library.data.collectAsState()
    val s = song ?: return
    val liked = lib.likedAt.containsKey(s.id)
    var drag by remember { mutableFloatStateOf(0f) }
    val lean by animateFloatAsState(drag, spring(dampingRatio = 0.7f, stiffness = 500f), label = "lean")
    Row(
        modifier.fillMaxWidth().height(54.dp).clip(Round.m)
            .pointerInput(s.id) {
                detectHorizontalDragGestures(onDragEnd = {
                    if (drag < -120) PlayerConn.next() else if (drag > 120) PlayerConn.prev()
                    drag = 0f
                }, onDragCancel = { drag = 0f }) { _, d -> drag += d }
            }
            .pointerInput(Unit) { detectVerticalDragGestures { _, d -> if (d < -18) Nav.playerOpen = true } }
            .pressable({ Nav.playerOpen = true }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).graphicsLayer { translationX = lean * 0.35f; alpha = 1f - (abs(lean) / 700f).coerceIn(0f, 0.6f) }, verticalAlignment = Alignment.CenterVertically) {
            Artwork(s.thumbnail, Modifier.size(if (slim) 48.dp else 50.dp).onGloballyPositioned { p ->
                if (slim == (Chrome.progress.value > 0.5f) && !Chrome.heroVisible) TapFx.target = p.boundsInRoot().center
            }, Round.s, hdSize = 226)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, style = M.t.callout, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.artistText, style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!slim) Box(Modifier.size(42.dp).clip(CircleShape).pressable({ Library.toggleLike(s) }), contentAlignment = Alignment.Center) {
            Icon(painterResource(if (liked) R.drawable.io_heart else R.drawable.ic_heart), null, tint = if (liked) c.love else c.text2, modifier = Modifier.size(20.dp))
        }
        RingButton(if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f, playing, buffering, 46.dp)
        Box(Modifier.size(44.dp).clip(CircleShape).pressable({ PlayerConn.next() }), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.io_play_skip_forward), null, tint = c.text, modifier = Modifier.size(19.dp))
        }
    }
}

/** Play or pause, with the song's progress running around it. */
@Composable
private fun RingButton(progress: Float, playing: Boolean, buffering: Boolean, size: Dp) {
    val c = M.c
    Box(
        Modifier.size(size).clip(CircleShape).pressable({ PlayerConn.toggle() }).drawBehind {
            val w = 3.dp.toPx(); val r = Size(this.size.width - w, this.size.height - w); val o = Offset(w / 2, w / 2)
            drawArc(c.chip, 0f, 360f, false, o, r, style = Stroke(w))
            drawArc(c.accent, -90f, 360f * progress, false, o, r, style = Stroke(w, cap = StrokeCap.Round))
        },
        contentAlignment = Alignment.Center,
    ) {
        if (buffering && !playing) CircularProgressIndicator(color = c.text, strokeWidth = 1.8.dp, modifier = Modifier.size(18.dp))
        else Icon(painterResource(if (playing) R.drawable.io_pause else R.drawable.io_play), null, tint = c.text, modifier = Modifier.size(18.dp).graphicsLayer { translationX = if (playing) 0f else 1.5f })
    }
}

/** Tab icon that pops (squash, then a springy overshoot) when its tab becomes selected. */
@Composable
private fun TabIcon(icon: Int, tint: androidx.compose.ui.graphics.Color, selected: Boolean) {
    val pop = remember { Animatable(1f) }
    LaunchedEffect(selected) { if (selected) { pop.snapTo(0.72f); pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 380f)) } }
    Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(22.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
}

/** The full dock fading as it folds ([v] 0 → 1). */
private fun GraphicsLayerScope.leave(v: Float) {
    alpha = (1f - v * 1.8f).coerceIn(0f, 1f)
    scaleX = 1f - 0.04f * v; scaleY = scaleX
    transformOrigin = TransformOrigin(0.5f, 1f)
}

/** The single row coming in as the dock folds ([v] 0 → 1). */
private fun GraphicsLayerScope.arrive(v: Float) {
    alpha = ((v - 0.4f) / 0.6f).coerceIn(0f, 1f)
    scaleX = 0.94f + 0.06f * v; scaleY = scaleX
}

/** Squash and stretch from the scroll speed ([Chrome.kick]), anchored at the bottom. */
private fun GraphicsLayerScope.jelly() {
    val k = Chrome.kick.value
    scaleY = 1f + k
    scaleX = 1f - k * 0.45f
    translationY = -k * 40f
    transformOrigin = TransformOrigin(0.5f, 1f)
}
