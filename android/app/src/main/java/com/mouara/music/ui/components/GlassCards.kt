package com.mouara.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.core.Fx
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.alive.Spinner
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.glass.glassEdge
import com.mouara.music.ui.glass.pane
import com.mouara.music.ui.player.waveOf
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.launch

/*
 * The cards of 5.0: a picture with a slab of real glass on it, covers as discs with others at their edge, balls of glass
 * with coloured light in them, and tiles that light falls into.
 */

private val HeroShape = RoundedRectangle(38.dp)
private val SlabShape = RoundedRectangle(28.dp)

/** The pattern of a song as bars; the part already heard is bright. */
@Composable
private fun Wave(key: String, here: Boolean, modifier: Modifier) {
    val bars = remember(key) { waveOf(key, 36) }
    val pos = NowPlaying.position.collectAsState(); val dur = NowPlaying.duration.collectAsState()
    Canvas(modifier) {
        val done = if (here && dur.value > 0) pos.value.toFloat() / dur.value * bars.size else 0f
        val step = size.width / bars.size; val w = step * 0.5f
        bars.forEachIndexed { i, v -> val h = (size.height * v).coerceAtLeast(3.dp.toPx()); drawRoundRect(Color.White.copy(alpha = if (i < done) 0.96f else 0.42f), Offset(i * step + (step - w) / 2, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2)) }
    }
}

/** Painted ring of glass round a cover that fills 62 % of it. */
fun Modifier.ring(): Modifier = pane(CircleShape, strength = 0.55f).drawBehind {
    drawCircle(Brush.radialGradient(0f to Color.Transparent, 0.61f to Color.Transparent, 0.63f to Color.White.copy(alpha = 0.04f), 1f to Color.White.copy(alpha = 0.12f), radius = size.minDimension / 2f))
}

/** A ball of glass with light of its own colour in it. */
@Composable
fun GlassBall(color: Color, icon: Int?, title: String, modifier: Modifier = Modifier, size: Dp = 86.dp, busy: Boolean = false, onClick: () -> Unit) {
    val scope = rememberCoroutineScope(); val lit = remember { Animatable(0f) }
    Column(modifier.width(size + 6.dp).pressable(onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(size).onFinger({ if (Fx.moves) scope.launch { lit.animateTo(1f, spring(0.6f, 420f)) } }) { scope.launch { lit.animateTo(0f, spring(0.8f, 160f)) } }
                .clip(CircleShape).drawBehind {
                    val r = this.size.minDimension / 2f; val k = lit.value
                    drawCircle(Color(0xFF07080C))
                    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.42f + 0.25f * k), color.copy(alpha = 0f)), Offset(r * 0.8f, r * 0.6f), r * 1.25f))
                    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), Offset(r * 1.24f, r * 1.6f), r * (1.2f + 0.5f * k)))
                    // Light from below along the edge, and the window it stands at.
                    drawCircle(Brush.radialGradient(0f to Color.Transparent, 0.80f to Color.Transparent, 1f to Color.White.copy(alpha = 0.30f), center = Offset(r, r * 0.86f), radius = r * 1.14f))
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0f)), Offset(r * 0.66f, r * 0.48f), r * 0.24f), r * 0.24f, Offset(r * 0.66f, r * 0.48f))
                }.glassEdge(CircleShape, 0.6f),
            contentAlignment = Alignment.Center,
        ) {
            if (busy) Spinner(Color.White, 24.dp, 2.5.dp)
            else if (icon != null) Icon(painterResource(icon), null, tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(title, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = M.c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

