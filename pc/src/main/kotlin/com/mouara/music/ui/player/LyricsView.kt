package com.mouara.music.ui.player

import com.mouara.music.ui.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.mouara.music.ui.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import com.mouara.music.ui.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.lyrics.LyricLine
import com.mouara.music.lyrics.LyricsParser
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.fontFamily
import kotlin.math.abs

/**
 * Apple-Music-style synced lyrics: big bold lines, the current one bright and gently lifted,
 * words filling in as they are sung, distant lines blurred, tap a line to jump there.
 */
@Composable
fun LyricsView(fg: Color, modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(vertical = 120.dp)) {
    val lyrics by NowPlaying.lyrics.collectAsState()
    val loading by NowPlaying.lyricsLoading.collectAsState()
    val line by NowPlaying.line.collectAsState()
    val size by Prefs.lyricsSize.flow.collectAsState()
    val align by Prefs.lyricsAlign.flow.collectAsState()
    val blurOn by Prefs.lyricsBlur.flow.collectAsState()
    val glow by Prefs.lyricsGlow.flow.collectAsState()
    val fontKey by Prefs.lyricsFont.flow.collectAsState()
    val family = remember(fontKey) { fontFamily(fontKey) }
    val state = rememberLazyListState()
    val density = LocalDensity.current
    val screenH = LocalConfiguration.current.screenHeightDp
    var userScrollAt by remember { mutableLongStateOf(0L) }
    val watcher = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (source == NestedScrollSource.UserInput) userScrollAt = System.currentTimeMillis()
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    val l = lyrics
    LaunchedEffect(l) { state.scrollToItem(0) }
    LaunchedEffect(l) {
        snapshotFlow { NowPlaying.line.value }.collect { idx ->
            if (l == null || !l.synced || idx < 0) return@collect
            if (System.currentTimeMillis() - userScrollAt < 3500) return@collect
            val offset = with(density) { -(screenH * 0.22f).dp.roundToPx() }
            runCatching { state.animateScrollToItem(idx, offset) }
        }
    }
    Box(modifier.fillMaxSize()) {
        when {
            l == null && loading -> CircularProgressIndicator(color = fg.copy(alpha = 0.6f), strokeWidth = 2.5.dp, modifier = Modifier.align(Alignment.Center).size(28.dp))
            l == null -> Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.ic_message_square_quote), null, tint = fg.copy(alpha = 0.5f), modifier = Modifier.size(40.dp))
                Spacer(Modifier.height(12.dp))
                Text(tr("Lirik tiada untuk lagu ini", "No lyrics for this song"), style = M.t.headline, color = fg.copy(alpha = 0.8f), textAlign = TextAlign.Center)
            }
            else -> LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize().nestedScroll(watcher),
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(if (l.synced) 18.dp else 10.dp),
            ) {
                if (l.synced && line < 0 && (l.lines.firstOrNull()?.start ?: 0) > 2500) item(key = "intro") { InterludeDots(fg) }
                items(l.lines.size, key = { it }) { i ->
                    val ln = l.lines[i]
                    LyricLineView(
                        ln, i, line, l.synced, fg, size, align, blurOn && Build.VERSION.SDK_INT >= 31, glow, family,
                    ) { if (l.synced) PlayerConn.seek(ln.start) }
                }
                item(key = "src") {
                    Text(
                        tr("Lirik oleh ", "Lyrics by ") + l.source, style = M.t.caption, color = fg.copy(alpha = 0.45f),
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun InterludeDots(fg: Color) {
    val t = rememberInfiniteTransition(label = "dots")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "p")
    Row(Modifier.padding(horizontal = 28.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(3) { i ->
            val a = 0.3f + 0.7f * (1f - abs(((p * 3f) - i).coerceIn(-1f, 2f) - 0.5f).coerceIn(0f, 1f))
            Box(Modifier.size(12.dp).graphicsLayer { alpha = a; scaleX = 0.8f + 0.3f * a; scaleY = 0.8f + 0.3f * a }.clip(CircleShape).background(fg))
        }
    }
}


@Composable
private fun LyricLineView(
    ln: LyricLine, i: Int, active: Int, synced: Boolean, fg: Color, size: Float, align: String,
    blurOn: Boolean, glow: Boolean, family: androidx.compose.ui.text.font.FontFamily, onClick: () -> Unit,
) {
    val isActive = synced && i == active
    val dist = if (!synced || active < 0) 0 else abs(i - active)
    val alpha by animateFloatAsState(if (!synced || isActive) 1f else if (ln.background) 0.28f else 0.34f, tween(380), label = "a")
    val lift by animateFloatAsState(if (isActive) 1.03f else 1f, spring(dampingRatio = 0.7f, stiffness = 260f), label = "s")
    val blurDp = if (blurOn && synced && !isActive) (dist.coerceAtMost(4) * 1.4f).dp else 0.dp
    val end = ln.agent == "v2" || ln.agent?.endsWith("2") == true
    val textAlign = when { end -> TextAlign.End; align == "center" -> TextAlign.Center; else -> TextAlign.Start }
    val fontSize = (if (ln.background) size * 0.62f else size).sp
    val pos = if (isActive) NowPlaying.position.collectAsState().value else 0L
    val words = remember(ln) { LyricsParser.wordsWithSpaces(ln) }
    val wordSync = Prefs.lyricsWordSync.value && words.isNotEmpty()
    Column(
        Modifier.fillMaxWidth().pressable(onClick).padding(horizontal = 26.dp)
            .graphicsLayer {
                this.alpha = alpha
                scaleX = lift; scaleY = lift
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (end) 1f else if (align == "center") 0.5f else 0f, 0.5f)
            }
            .then(if (blurDp > 0.dp) Modifier.blur(blurDp) else Modifier),
        horizontalAlignment = when (textAlign) { TextAlign.End -> Alignment.End; TextAlign.Center -> Alignment.CenterHorizontally; else -> Alignment.Start },
    ) {
        val style = M.t.title1.copy(
            fontFamily = family, fontSize = fontSize, lineHeight = fontSize * 1.18f, fontWeight = if (ln.background) FontWeight.SemiBold else FontWeight.ExtraBold,
            shadow = if (glow && isActive) Shadow(fg.copy(alpha = 0.45f), blurRadius = 24f) else null,
        )
        if (isActive && wordSync) {
            val text = buildAnnotatedString {
                words.forEach { w ->
                    val p = when {
                        pos >= w.end -> 1f
                        pos <= w.start -> 0f
                        else -> (pos - w.start).toFloat() / (w.end - w.start).coerceAtLeast(1)
                    }
                    withStyle(SpanStyle(color = fg.copy(alpha = 0.38f + 0.62f * p))) { append(w.text) }
                }
            }
            Text(text, style = style, textAlign = textAlign)
        } else {
            Text(ln.text, style = style, color = fg, textAlign = textAlign)
        }
        val extra = listOfNotNull(ln.romanized, ln.translation)
        extra.forEach { e ->
            Text(e, style = M.t.headline.copy(fontFamily = family, fontSize = (size * 0.5f).sp), color = fg.copy(alpha = 0.7f), textAlign = textAlign, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
