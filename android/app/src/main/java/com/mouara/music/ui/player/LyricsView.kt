package com.mouara.music.ui.player

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import com.mouara.music.core.tr
import com.mouara.music.lyrics.LyricLine
import com.mouara.music.lyrics.LyricsParser
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.rememberPlaybackClock
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.fontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Lines switch a touch early so the eye lands on them as they are sung. */
private const val LEAD_MS = 140L

/**
 * Apple-Music-style synced lyrics, rebuilt for 1.7 to move smoothly:
 *  - a frame clock (not the 200 ms player ticker) drives the active line and the word fill;
 *  - the word fill is a soft-edged mask drawn over one laid-out text, so nothing re-lays out per frame;
 *  - when the line changes the list jumps instantly, then every line springs back into place with a small
 *    stagger (lines further down follow later), the "flowing" motion of Apple Music;
 *  - blur and dimming animate in the graphics layer only.
 */
@Composable
fun LyricsView(fg: Color, modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(vertical = 120.dp)) {
    val lyrics by NowPlaying.lyrics.collectAsState()
    val loading by NowPlaying.lyricsLoading.collectAsState()
    val size by Prefs.lyricsSize.flow.collectAsState()
    val align by Prefs.lyricsAlign.flow.collectAsState()
    val blurOn by Prefs.lyricsBlur.flow.collectAsState()
    val glow by Prefs.lyricsGlow.flow.collectAsState()
    val fontKey by Prefs.lyricsFont.flow.collectAsState()
    val motion = Fx.lyricsFlow.now(); val gap = Fx.lyricsGap.now(); val weight = Fx.lyricsWeight.now(); val blurBy = Fx.lyricsBlurAmount.now() / 100f
    val accent by NowPlaying.accent.collectAsState()
    val lit = if (Fx.lyricsColor.now() == "song" && fg == Color.White) androidx.compose.ui.graphics.lerp(Color(accent), Color.White, 0.35f) else fg
    val edge = Fx.lyricsEdge.now(); val dots = Fx.lyricsDots.now()
    // Two fingers change the size of the words; it is kept when they are lifted.
    var pinch by remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    val everywhere by Prefs.lyricsOffset.flow.collectAsState()
    val playingId = NowPlaying.song.collectAsState().value?.id
    val here by remember(playingId) { com.mouara.music.data.Library.data.map { it.tweaks[playingId]?.words ?: 0 }.distinctUntilChanged() }.collectAsState(com.mouara.music.data.Library.tweak(playingId.orEmpty()).words)
    val offset = everywhere + here
    val family = remember(fontKey) { fontFamily(fontKey) }
    val state = rememberLazyListState()
    val density = LocalDensity.current
    val screenH = LocalConfiguration.current.screenHeightDp
    val clock = rememberPlaybackClock()
    val l = lyrics
    // Recomposes only when the index changes, not every frame.
    val active by remember(l, offset) { derivedStateOf { l?.indexAt(clock.value + offset + LEAD_MS) ?: -1 } }
    var userScrollAt by remember { mutableLongStateOf(0L) }
    var paused by remember { mutableStateOf(false) }
    val watcher = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) userScrollAt = System.currentTimeMillis()
                return Offset.Zero
            }
        }
    }
    // Per-line spring offsets for the staggered follow.
    val shifts = remember(l) { HashMap<Int, Animatable<Float, *>>() }
    val scope = rememberCoroutineScope()

    /** Brings line [idx] to ~30% from the top: instant scroll, then the lines spring after it with a stagger. */
    suspend fun follow(idx: Int, flow: Boolean = true) {
        if (l == null || !l.synced || idx < 0) return
        val anchor = (state.layoutInfo.viewportSize.height * 0.30f).toInt().takeIf { it > 0 }
            ?: with(density) { (screenH * 0.25f).dp.roundToPx() }
        val target = idx.coerceAtMost((l.lines.size - 1).coerceAtLeast(0))
        val info = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == target }
        if (info == null) {
            state.scrollToItem(target)
            val again = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == target } ?: return
            state.scrollBy((again.offset - state.layoutInfo.viewportStartOffset - anchor).toFloat())
            return
        }
        val delta = (info.offset - state.layoutInfo.viewportStartOffset - anchor).toFloat()
        if (abs(delta) < 1f) return
        val visible = state.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Int }
        val flows = flow && motion != "fade" && Fx.moves
        if (flows) visible.forEach { i -> shifts[i]?.snapTo((shifts[i]?.value ?: 0f) + delta) }
        state.scrollBy(delta)
        if (!flows) return
        val bouncy = motion == "bounce"
        visible.forEach { i ->
            val a = shifts[i] ?: return@forEach
            val order = (i - target + 1).coerceIn(0, 10)
            scope.launch {
                delay(order * (if (bouncy) 42L else 32L))
                a.animateTo(0f, if (bouncy) spring(dampingRatio = 0.52f, stiffness = 210f) else spring(dampingRatio = 0.86f, stiffness = 170f))
            }
        }
    }
    LaunchedEffect(l) {
        state.scrollToItem(0)
        if (l == null || !l.synced) return@LaunchedEffect
        snapshotFlow { active }.distinctUntilChanged().collectLatest { idx ->
            if (System.currentTimeMillis() - userScrollAt < 2500) return@collectLatest
            runCatching { follow(idx) }
        }
    }
    // Words without times can only drift by, at a pace of the listener's choice.
    val pace = com.mouara.music.core.Opt.lyricsScroll.now(); val rolls by NowPlaying.playing.collectAsState()
    LaunchedEffect(l, pace, rolls) {
        if (l == null || l.synced || pace <= 0 || !rolls) return@LaunchedEffect
        var last = 0L
        while (true) androidx.compose.runtime.withFrameMillis { t ->
            val dt = if (last == 0L) 0L else (t - last).coerceAtMost(100); last = t
            val info = state.layoutInfo; val seen = info.visibleItemsInfo; val dur = NowPlaying.duration.value
            if (dt > 0 && dur > 0 && seen.isNotEmpty() && System.currentTimeMillis() - userScrollAt > 2600) {
                val all = seen.sumOf { it.size }.toFloat() / seen.size * info.totalItemsCount + gap / 2 * density.density * info.totalItemsCount
                state.dispatchRawDelta(all / dur * dt * pace / 100f)
            }
        }
    }
    // After the user stops scrolling for a moment, go back to following the song.
    LaunchedEffect(userScrollAt) {
        if (userScrollAt == 0L) return@LaunchedEffect
        paused = true
        delay(2600)
        paused = false
        if (!state.isScrollInProgress) runCatching { follow(active, flow = false) }
    }
    Box(modifier.fillMaxSize()) {
        when {
            l == null && loading -> com.mouara.music.ui.alive.Spinner(fg.copy(alpha = 0.6f), 40.dp, 2.5.dp, Modifier.align(Alignment.Center))
            l == null -> Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.ic_message_square_quote), null, tint = fg.copy(alpha = 0.5f), modifier = Modifier.size(40.dp))
                Spacer(Modifier.height(12.dp))
                Text(tr("Lirik tiada untuk lagu ini", "No lyrics for this song"), style = M.t.headline, color = fg.copy(alpha = 0.8f), textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Text(tr("Cari, tulis atau import", "Find, write or import"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = fg, modifier = Modifier.clip(CircleShape).background(fg.copy(alpha = 0.16f)).pressable({ NowPlaying.song.value?.let(::lyricsToolsSheet) }).padding(horizontal = 18.dp, vertical = 10.dp))
            }
            else -> LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize().then(if (edge) Modifier.fadingEdges() else Modifier).pinches({ z -> pinch = (pinch * z).coerceIn(20f / size, 44f / size) }) { Prefs.lyricsSize.value = (size * pinch); pinch = 1f }.nestedScroll(watcher),
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(if (l.synced) gap.dp else (gap / 2).dp),
            ) {
                // Kept as an item for the whole song (it only fades) so the list never jumps when it goes away.
                if (l.synced && (l.lines.firstOrNull()?.start ?: 0) > 2500) item(key = "intro") { InterludeDots(fg, visible = active < 0, dots) }
                items(l.lines.size, key = { it }) { i ->
                    val ln = l.lines[i]
                    val shift = remember(i) { Animatable(0f) }
                    DisposableEffect(i, shifts) { shifts[i] = shift; onDispose { if (shifts[i] === shift) shifts.remove(i) } }
                    LyricLineView(
                        ln, i, active, l.synced, if (i == active) lit else fg, size * pinch, align, blurOn && Build.VERSION.SDK_INT >= 31, glow, family,
                        clock = clock, offsetMs = offset, shift = { shift.value }, weight = weight, blurBy = blurBy, pauseTo = if (dots) l.pauseAfter(i) else 0L,
                    onLong = { NowPlaying.song.value?.let { lyricLineSheet(it, l, i) } }) { if (l.synced) PlayerConn.seek(com.mouara.music.playback.VideoMode.toVideo(ln.start)) }
                }
                item(key = "src") {
                    Text(
                        tr("Lirik oleh ", "Lyrics by ") + l.source + tr(" · Alat lirik", " · Lyrics tools"), style = M.t.caption, color = fg.copy(alpha = 0.45f),
                        modifier = Modifier.pressable({ NowPlaying.song.value?.let(::lyricsToolsSheet) }).padding(horizontal = 28.dp, vertical = 24.dp),
                    )
                }
            }
        }
        // "Back to the current line" while the user is looking elsewhere.
        if (l != null && l.synced && paused && active >= 0) Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).clip(CircleShape).background(fg.copy(alpha = 0.16f))
                .pressable({ userScrollAt = 0L; paused = false; scope.launch { runCatching { follow(active) } } })
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_arrow_down), null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(6.dp))
            Text(tr("Baris semasa", "Current line"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = fg)
        }
    }
}

/** The words melt away at the top and the bottom. */
private fun Modifier.fadingEdges(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.09f to Color.Black, 0.88f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

/** Takes only gestures of two fingers, so scrolling stays as it was. */
@Composable
private fun Modifier.pinches(by: (Float) -> Unit, done: () -> Unit): Modifier {
    val now = androidx.compose.runtime.rememberUpdatedState(by); val end = androidx.compose.runtime.rememberUpdatedState(done)
    return pointerInput(Unit) {
    awaitEachGesture {
        var used = false
        do {
            val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            if (e.changes.count { it.pressed } >= 2) { val z = e.calculateZoom(); if (z != 1f) { used = true; now.value(z) }; e.changes.forEach { it.consume() } }
        } while (e.changes.any { it.pressed })
        if (used) end.value()
    }
    }
}

/** When the song pauses singing after line [i] for longer than this, the time it goes on; else 0. */
internal fun com.mouara.music.lyrics.Lyrics.pauseAfter(i: Int): Long {
    if (!synced) return 0L
    val end = lines[i].end; val next = lines.drop(i + 1).firstOrNull { !it.background }?.start ?: return 0L
    return if (end > lines[i].start && next - end > 7_000L) next else 0L
}

/** Counts down through an instrumental part under the line sung last. */
@Composable
private fun PauseDots(fg: Color, from: Long, to: Long, clock: State<Long>, offsetMs: Int) {
    val left by remember(to, offsetMs) { derivedStateOf { val at = clock.value + offsetMs; if (at in (from + 600)..(to - 400)) ((to - at + 999) / 1000).toInt() else 0 } }
    androidx.compose.animation.AnimatedVisibility(left > 0) {
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            com.mouara.music.ui.alive.DropsLoading(fg.copy(alpha = 0.8f), width = 46.dp)
            Spacer(Modifier.size(10.dp))
            com.mouara.music.ui.alive.RollTime("$left", M.t.headline, fg.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun InterludeDots(fg: Color, visible: Boolean, drops: Boolean) {
    val p by com.mouara.music.ui.alive.loop(0f, 1f, 1400, rest = 0.5f)
    val shown by animateFloatAsState(if (visible) 1f else 0f, tween(400), label = "dots-shown")
    Row(
        Modifier.padding(horizontal = 28.dp, vertical = 6.dp).graphicsLayer { alpha = shown; scaleX = 0.8f + 0.2f * shown; scaleY = scaleX },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(3) { i ->
            val a = 0.3f + 0.7f * (1f - abs(((p * 3f) - i).coerceIn(-1f, 2f) - 0.5f).coerceIn(0f, 1f))
            if (drops) androidx.compose.foundation.Canvas(Modifier.size(13.dp, 17.dp).graphicsLayer { alpha = a; val s = 0.78f + 0.3f * a; scaleX = s; scaleY = s; translationY = -5.dp.toPx() * (a - 0.3f) }) {
                // A drop: round below, pointed above.
                val w = this.size.width; val h = this.size.height; val r = w / 2
                drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(w / 2, 0f); cubicTo(w * 0.62f, h * 0.22f, w, h * 0.42f, w, h - r); arcTo(androidx.compose.ui.geometry.Rect(0f, h - 2 * r, w, h), 0f, 180f, false); cubicTo(0f, h * 0.42f, w * 0.38f, h * 0.22f, w / 2, 0f); close() }, fg)
            }
            else Box(Modifier.size(12.dp).graphicsLayer { alpha = a; scaleX = 0.8f + 0.3f * a; scaleY = 0.8f + 0.3f * a }.clip(CircleShape).background(fg))
        }
    }
}

/** Character range of each word inside the line text, so the mask can find where a word sits on screen. */
internal class WordSpan(val start: Long, val end: Long, val from: Int, val to: Int)

internal fun wordSpans(ln: LyricLine): List<WordSpan> {
    val words = LyricsParser.wordsWithSpaces(ln)
    val out = ArrayList<WordSpan>(words.size)
    var idx = 0
    for (w in words) {
        val core = w.text.trimEnd()
        val found = ln.text.indexOf(core, idx)
        if (found < 0) continue
        out += WordSpan(w.start, w.end, found, found + core.length)
        idx = found + core.length
    }
    return out
}

@Composable
private fun LyricLineView(
    ln: LyricLine, i: Int, active: Int, synced: Boolean, fg: Color, size: Float, align: String,
    blurOn: Boolean, glow: Boolean, family: FontFamily,
    clock: State<Long>, offsetMs: Int, shift: () -> Float, weight: Int, blurBy: Float, pauseTo: Long, onLong: () -> Unit, onClick: () -> Unit,
) {
    val isActive = synced && i == active
    val past = synced && active >= 0 && i < active
    val dist = if (!synced || active < 0) 0 else abs(i - active)
    val alpha by animateFloatAsState(if (!synced || isActive) 1f else if (ln.background) 0.26f else if (past) 0.3f else 0.36f, tween(420), label = "a")
    val lift by animateFloatAsState(if (isActive) 1.04f else 1f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), label = "s")
    val blur by animateFloatAsState(if (blurOn && synced && !isActive) dist.coerceAtMost(4) * 1.5f * blurBy else 0f, tween(420), label = "b")
    val end = ln.agent == "v2" || ln.agent?.endsWith("2") == true
    val textAlign = when { end -> TextAlign.End; align == "center" -> TextAlign.Center; else -> TextAlign.Start }
    val fontSize = (if (ln.background) size * 0.62f else size).sp
    val spans = remember(ln) { wordSpans(ln) }
    val wordSync = Prefs.lyricsWordSync.value && spans.isNotEmpty()
    val density = LocalDensity.current
    Column(
        Modifier.fillMaxWidth().pressable(onClick, onLong).padding(horizontal = 26.dp)
            .graphicsLayer {
                this.alpha = alpha
                translationY = shift()
                scaleX = lift; scaleY = lift
                transformOrigin = TransformOrigin(if (end) 1f else if (align == "center") 0.5f else 0f, 0.5f)
                val r = with(density) { blur.dp.toPx() }
                renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Decal) else null
            },
        horizontalAlignment = when (textAlign) { TextAlign.End -> Alignment.End; TextAlign.Center -> Alignment.CenterHorizontally; else -> Alignment.Start },
    ) {
        val style = M.t.title1.copy(
            fontFamily = family, fontSize = fontSize, lineHeight = fontSize * 1.18f, fontWeight = if (ln.background) FontWeight((weight - 200).coerceAtLeast(400)) else FontWeight(weight),
            shadow = if (glow && isActive) Shadow(fg.copy(alpha = 0.45f), blurRadius = 24f) else null,
        )
        if (isActive && wordSync) {
            WordFillText(ln.text, spans, style, textAlign, fg, clock, offsetMs)
        } else {
            Text(ln.text, style = style, color = fg, textAlign = textAlign)
        }
        val extra = listOfNotNull(ln.romanized, ln.translation)
        extra.forEach { e ->
            Text(e, style = M.t.headline.copy(fontFamily = family, fontSize = (size * 0.5f).sp), color = fg.copy(alpha = 0.7f), textAlign = textAlign, modifier = Modifier.padding(top = 4.dp))
        }
        if (isActive && pauseTo > 0) PauseDots(fg, ln.end, pauseTo, clock, offsetMs)
    }
}

/**
 * The sung part of the line is bright, the rest dim, with a soft moving edge inside the current word.
 * Two copies of one text: the dim one underneath, the bright one masked in the draw phase from the frame clock.
 */
@Composable
internal fun WordFillText(
    text: String, spans: List<WordSpan>, style: androidx.compose.ui.text.TextStyle, textAlign: TextAlign, fg: Color,
    clock: State<Long>, offsetMs: Int,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val feather = with(LocalDensity.current) { 18.dp.toPx() }
    val shine = Fx.on(Fx.wordGlow)
    Box(if (!shine) Modifier else Modifier.drawBehind {
        // A soft light travels with the voice.
        val lay = layout ?: return@drawBehind
        val pos = clock.value + offsetMs
        val w = spans.firstOrNull { pos in it.start..it.end } ?: return@drawBehind
        val p = (pos - w.start).toFloat() / (w.end - w.start).coerceAtLeast(1)
        val k = lay.getLineForOffset(w.from); val x0 = lay.getHorizontalPosition(w.from, true)
        val x1 = if (lay.getLineForOffset((w.to - 1).coerceAtLeast(w.from)) == k) lay.getHorizontalPosition(w.to.coerceAtMost(text.length), true) else lay.getLineRight(k)
        val at = Offset(x0 + (x1 - x0) * p, (lay.getLineTop(k) + lay.getLineBottom(k)) / 2); val r = (lay.getLineBottom(k) - lay.getLineTop(k)) * 1.15f
        drawCircle(Brush.radialGradient(listOf(fg.copy(alpha = 0.22f), fg.copy(alpha = 0f)), at, r), r, at)
    }) {
        Text(text, style = style.copy(shadow = null), color = fg.copy(alpha = 0.34f), textAlign = textAlign)
        Text(
            text, style = if (shine) style.copy(shadow = null) else style, color = fg, textAlign = textAlign, // a shadow is cut off square by the layer below
            onTextLayout = { layout = it },
            modifier = Modifier
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val lay = layout ?: return@drawWithContent
                    val pos = clock.value + offsetMs
                    // Sung x position on each visual line of the layout.
                    val lines = lay.lineCount
                    val sungX = FloatArray(lines) { Float.NaN } // NaN = nothing sung on that line yet
                    for (w in spans) {
                        val p = when {
                            pos >= w.end -> 1f
                            pos <= w.start -> 0f
                            else -> (pos - w.start).toFloat() / (w.end - w.start).coerceAtLeast(1)
                        }
                        if (p <= 0f) break
                        val line = lay.getLineForOffset(w.from)
                        val x0 = lay.getHorizontalPosition(w.from, true)
                        val x1 = lay.getHorizontalPosition((w.to).coerceAtMost(text.length), true)
                        val lineEnd = lay.getLineForOffset((w.to - 1).coerceAtLeast(w.from))
                        if (lineEnd != line) { // word wrapped across lines: treat the whole first line as sung once started
                            sungX[line] = lay.getLineRight(line)
                            sungX[lineEnd] = lay.getLineLeft(lineEnd) + (x1 - lay.getLineLeft(lineEnd)) * p
                        } else sungX[line] = x0 + (x1 - x0) * p
                        for (k in 0 until line) if (sungX[k].isNaN() || sungX[k] < lay.getLineRight(k)) sungX[k] = lay.getLineRight(k)
                    }
                    for (k in 0 until lines) {
                        val top = lay.getLineTop(k)
                        val bottom = lay.getLineBottom(k)
                        val x = sungX[k]
                        if (x.isNaN()) {
                            drawRect(Color.Black, Offset(0f, top), androidx.compose.ui.geometry.Size(size.width, bottom - top), blendMode = BlendMode.DstOut)
                        } else {
                            drawRect(
                                Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = x - feather / 2f, endX = x + feather / 2f),
                                Offset(x - feather / 2f, top), androidx.compose.ui.geometry.Size(size.width - x + feather / 2f, bottom - top),
                                blendMode = BlendMode.DstOut,
                            )
                        }
                    }
                },
        )
    }
}
