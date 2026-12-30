package com.mouara.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.alive.PlayPauseIcon
import com.mouara.music.ui.alive.Spinner
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.glass.glassEdge
import com.mouara.music.ui.glass.pane
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.player.waveOf
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import com.mouara.music.yt.YtItem
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * The cards of 5.0: a picture with a slab of real glass on it, covers as discs with others at their edge, balls of glass
 * with coloured light in them, and tiles that light falls into.
 */

private val HeroShape = RoundedRectangle(38.dp)
private val SlabShape = RoundedRectangle(28.dp)

/** A tall cover with a slab of glass at its foot that bends the picture. [art] draws the picture. */
@Composable
fun HeroCard(item: YtItem, modifier: Modifier = Modifier, art: @Composable BoxScope.() -> Unit) {
    val picture = rememberLayerBackdrop()
    val now by NowPlaying.song.collectAsState(); val playing by NowPlaying.playing.collectAsState()
    val here = item is Song && now?.id == item.id
    Box(modifier.clip(HeroShape).glassEdge(HeroShape, 0.5f)) {
        Box(Modifier.fillMaxSize().layerBackdrop(picture), content = art)
        Column(
            Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth()
                .glass(SlabShape, backdrop = picture, tint = Color(0xFF090B11).copy(alpha = 0.30f), blur = 3.dp, lens = 22.dp, lensAmount = 38.dp, shadow = false)
                .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 13.dp),
        ) {
            Text(item.title, style = M.t.headline, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = subtitleOf(item)
            Text(if (here) (if (sub.isBlank()) "" else "$sub · ") + tr("tengah dimainkan", "playing now") else sub, style = M.t.footnote, color = Color.White.copy(alpha = 0.74f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth().padding(top = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Wave(item.key, here, Modifier.weight(1f).height(34.dp))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.95f)), contentAlignment = Alignment.Center) { PlayPauseIcon(here && playing, Color(0xFF0A0B0F), 20.dp, 1.5f) }
            }
        }
    }
}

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

/** What a tap on a big card does: the playing song opens the player instead of starting over. */
fun openHero(item: YtItem, open: () -> Unit) { if (item is Song && NowPlaying.song.value?.id == item.id) Nav.playerOpen = true else open() }

/** A cover inside a ring of glass, two others at its edge. They swing out under the finger. */
@Composable
fun DiscCard(covers: List<String?>, title: String, subtitle: String?, modifier: Modifier = Modifier, size: Dp = 158.dp, busy: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val scope = rememberCoroutineScope(); val swing = remember { Animatable(0f) }; val lively = Fx.on(Fx.mixFan)
    Column(modifier.width(size).pressable(onClick, onLongClick)) {
        Box(
            Modifier.size(size).then(if (!lively) Modifier else Modifier.onFinger({ scope.launch { swing.animateTo(1f, spring(0.5f, 380f)) } }) { scope.launch { swing.animateTo(0f, spring(0.42f, 220f)) } }),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.fillMaxSize().ring())
            covers.drop(1).take(2).forEachIndexed { i, url ->
                Artwork(url, Modifier.size(size * 0.28f).graphicsLayer {
                    val a = ((if (i == 0) -152f else 32f) + swing.value * 34f) * PI.toFloat() / 180f; val r = size.toPx() * (0.415f + 0.03f * swing.value)
                    translationX = cos(a) * r; translationY = sin(a) * r
                }.glassEdge(CircleShape, 0.55f), CircleShape, hdSize = 226)
            }
            Artwork(covers.firstOrNull(), Modifier.size(size * 0.62f).graphicsLayer { rotationZ = swing.value * 22f; val s = 1f + 0.03f * swing.value; scaleX = s; scaleY = s }, CircleShape, hdSize = 400)
            if (busy) Box(Modifier.size(size * 0.62f).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { Spinner(Color.White, 26.dp, 2.5.dp) }
        }
        Spacer(Modifier.height(9.dp))
        Text(title, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = M.c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) Text(subtitle, style = M.t.footnote, color = M.c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

/** A tile of glass; coloured light falls into its upper corner. */
@Composable
fun LightTile(title: String, color: Color, modifier: Modifier = Modifier, icon: Int? = null, onClick: () -> Unit) {
    val shape = RoundedRectangle(28.dp)
    Box(modifier.pane(shape).drawBehind {
        val at = Offset(size.width * 0.88f, size.height * 0.04f); val r = size.width * 0.66f
        drawRect(Brush.radialGradient(0f to color.copy(alpha = 0.95f), 0.45f to color.copy(alpha = 0.34f), 1f to color.copy(alpha = 0f), center = at, radius = r))
    }.pressable(onClick)) {
        if (icon != null) Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.padding(14.dp).size(22.dp))
        Text(title, style = M.t.headline, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).padding(14.dp))
    }
}
