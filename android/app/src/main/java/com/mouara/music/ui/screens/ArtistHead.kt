package com.mouara.music.ui.screens

import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.ui.alive.Pull
import com.mouara.music.ui.components.Artwork

/*
 * The artist's picture (5.0). At rest it is a round picture in the middle; pulled down or tapped it grows to the whole
 * width, and as the page scrolls it sinks into the camera hole of the phone like a drop.
 */

private val Round = 136.dp

@Stable
class ArtistHead(private val scrolled: () -> Float, private val pulled: () -> Float) {
    /** Opened by a tap. */
    var open by mutableStateOf(false)
    internal val grown = Animatable(0f)
    /** 0 = round, 1 = the whole width. */
    val wide: Float get() = maxOf(grown.value, (pulled() / 260f).coerceIn(0f, 1f)).let { it * it * (3 - 2 * it) }
    val gone: Float get() = scrolled()
}

@Composable
internal fun rememberArtistHead(scrolled: () -> Float, stretch: Pull?): ArtistHead {
    val h = remember { ArtistHead(scrolled) { stretch?.y ?: 0f } }
    LaunchedEffect(h.open) { if (Fx.moves) h.grown.animateTo(if (h.open) 1f else 0f, spring(0.78f, 170f)) else h.grown.snapTo(if (h.open) 1f else 0f) }
    return h
}

/** The room the picture needs in the list: it grows with it. A tap opens the picture and closes it again. */
@Composable
internal fun ArtistRoom(head: ArtistHead, top: Dp) {
    val width = LocalConfiguration.current.screenWidthDp.dp
    Box(Modifier.fillMaxWidth().layout { m, room ->
        val h = lerp((top + 48.dp + Round + 12.dp).toPx(), (width.coerceAtMost(520.dp) * 1.02f).toPx(), head.wide).toInt()
        val p = m.measure(Constraints.fixed(room.maxWidth, h)); layout(p.width, h) { p.place(0, 0) }
    }.pointerInput(Unit) { detectTapGestures { Haptic.tap(); head.open = !head.open } })
}

/** Lies over the page and draws the picture where it belongs just now. */
@Composable
internal fun ArtistPicture(head: ArtistHead, url: String?, round: String?, top: Dp) {
    val view = LocalView.current; val d = LocalDensity.current
    // The real camera hole, if the phone tells where it is; otherwise the picture leaves through the upper edge.
    val hole = remember(view) {
        val r = if (Build.VERSION.SDK_INT >= 29) runCatching { view.rootWindowInsets?.displayCutout?.boundingRectTop }.getOrNull()?.takeIf { !it.isEmpty } else null
        if (r == null) null else Offset(r.exactCenterX(), r.exactCenterY()) to (minOf(r.width(), r.height()) / 2f).coerceIn(with(d) { 7.dp.toPx() }, with(d) { 16.dp.toPx() })
    }
    val goo = remember { if (Build.VERSION.SDK_INT >= 31) gooEffect(with(d) { 9.dp.toPx() }) else null }
    val way = { (head.gone / with(d) { 150.dp.toPx() }).coerceIn(0f, 1f) }
    Box(Modifier.fillMaxSize()) {
        fun place(size: Size): Triple<Offset, Size, Float> = with(d) {
            val m = way().let { it * it * (3 - 2 * it) }; val e = head.wide * (1f - m)
            val end = hole?.first ?: Offset(size.width / 2f, -14.dp.toPx())
            val s0 = lerp(Round.toPx(), (hole?.second ?: 10.dp.toPx()) * 1.5f, m)
            val w = lerp(s0, size.width, e); val h = lerp(s0, minOf(size.width, 520.dp.toPx()) * 1.12f, e)
            val rest = Offset(size.width / 2f, (top + 48.dp + Round / 2).toPx() - head.gone * 0.35f * (1f - m))
            val c = Offset(lerp(rest.x, end.x, m), lerp(lerp(rest.y, end.y, m), h / 2f, e))
            Triple(c, Size(w, h), lerp(s0 / 2f, 0f, e))
        }
        // The dark drop: picture and camera hole run into each other.
        if (goo != null) Canvas(Modifier.fillMaxWidth().height(top + 320.dp).graphicsLayer { val m = way(); renderEffect = if (m > 0.02f && m < 0.995f) goo else null; alpha = if (m > 0.02f && m < 0.995f) 1f else 0f }) {
            val m = way(); if (m <= 0.02f || m >= 0.995f) return@Canvas
            val (c, s, _) = place(Size(size.width, size.height))
            val end = hole?.first ?: Offset(size.width / 2f, -14.dp.toPx())
            drawCircle(Color.Black, (hole?.second ?: 12.dp.toPx()) * (1f + 0.5f * kotlin.math.sin(Math.PI.toFloat() * ((m - 0.3f) / 0.7f).coerceIn(0f, 1f))), end)
            drawRoundRect(Color.Black, Offset(c.x - s.width / 2, c.y - s.height / 2), s, CornerRadius(s.width / 2))
        }
        Box(Modifier.fillMaxSize().layout { m, room ->
            val size = Size(room.maxWidth.toFloat(), room.maxHeight.toFloat()); val (c, s, _) = place(size)
            val p = m.measure(Constraints.fixed(s.width.toInt().coerceAtLeast(1), s.height.toInt().coerceAtLeast(1)))
            layout(room.maxWidth, room.maxHeight) { p.place((c.x - s.width / 2).toInt(), (c.y - s.height / 2).toInt()) }
        }) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                val m = way(); alpha = 1f - ((m - 0.25f) / 0.55f).coerceIn(0f, 1f)
                val r = (1f - head.wide * (1f - m)); shape = RoundedRectangle((minOf(size.width, size.height) / 2f * r).toDp()); clip = true
            }.graphicsLayer { compositingStrategy = if (head.wide > 0.02f) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent {
                drawContent()
                val e = head.wide
                if (e > 0.02f) drawRect(Brush.verticalGradient(0f to Color.Black, lerp(1f, 0.55f, e) to Color.Black, 1f to Color.Black.copy(alpha = 1f - e)), blendMode = BlendMode.DstIn)
            }) {
                Artwork(url ?: round, Modifier.fillMaxSize(), RoundedRectangle(0.dp), hdSize = 1440)
            }
        }
    }
}

/** Blur, then keep only what is dark enough: neighbours melt together with a clean edge. */
@androidx.annotation.RequiresApi(31)
private fun gooEffect(radius: Float) = runCatching {
    val sharp = ColorMatrixColorFilter(floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 26f, -11f * 255f))
    RenderEffect.createColorFilterEffect(sharp, RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL)).asComposeRenderEffect()
}.getOrNull()
