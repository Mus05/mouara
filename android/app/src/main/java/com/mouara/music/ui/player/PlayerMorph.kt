package com.mouara.music.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.geometry.center
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import com.mouara.music.core.Prefs
import com.mouara.music.ui.nav.Nav
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * The player is not a page that slides over the app (3.1): the small player in the bottom bar itself grows into it. One
 * number says how far, and a finger may hold it at any point: pulling the small player up, or the big one down.
 */
object PlayerMorph {
    /** 0 = resting in the bottom bar … 1 = the whole screen. Springs pass a little beyond; [f] never does. */
    val p = Animatable(0f)
    val f: Float get() = p.value.coerceIn(0f, 1f)

    /** The small player and its round cover, on screen. */
    var bar by mutableStateOf(Rect.Zero)
    var cover by mutableStateOf(Rect.Zero)

    /** How far the small cover has turned, in degrees: the big one unwinds from there. */
    val spin = mutableFloatStateOf(0f)

    /** How much smaller the page behind the player is drawn ([f] of the way). */
    val step: Float get() = 1f - 0.05f * f

    /** Where something in the bottom bar rests, whatever the page behind the player is doing right now. */
    fun resting(at: LayoutCoordinates): Rect {
        val r = Rect(at.positionInRoot(), Size(at.size.width.toFloat(), at.size.height.toFloat())); val z = step
        if (z >= 1f) return r
        val mid = at.findRootCoordinates().size.toSize().center
        return Rect(mid + (r.topLeft - mid) / z, r.size)
    }

    suspend fun settle(open: Boolean, velocity: Float = 0f) {
        val to = if (open) 1f else 0f
        if (Prefs.motion.value == "reduced") p.animateTo(to, tween(200))
        else p.animateTo(to, spring(dampingRatio = if (open) 0.84f else 0.94f, stiffness = if (open) 210f else 260f, visibilityThreshold = 0.0008f), velocity)
    }

    /** Follows a finger moving up and down; on release the player goes to the nearer end, or where it was thrown. */
    suspend fun PointerInputScope.hold(scope: CoroutineScope) {
        val v = VelocityTracker()
        fun travel() = (if (bar.isEmpty) 700.dp.toPx() else bar.top).coerceAtLeast(260.dp.toPx())
        fun drop() {
            val fling = -v.calculateVelocity().y / travel()
            val open = when { fling > 1.1f -> true; fling < -1.1f -> false; Nav.playerOpen -> f > 0.72f; else -> f > 0.22f }
            v.resetTracking()
            if (open != Nav.playerOpen) Nav.playerOpen = open // the host sees the change and settles it
            else scope.launch { settle(open, fling) }
        }
        detectVerticalDragGestures(onDragStart = { v.resetTracking() }, onDragEnd = { drop() }, onDragCancel = { drop() }) { ch, d ->
            v.addPointerInputChange(ch); ch.consume()
            scope.launch { p.snapTo((p.value - d / travel()).coerceIn(0f, 1f)) }
        }
    }
}

/** How far the player around this has grown. Screens drawn on their own (tests, previews) are simply whole. */
val LocalGrow = staticCompositionLocalOf<() -> Float> { { 1f } }

internal fun ease(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
internal fun part(x: Float, from: Float, to: Float) = ((x - from) / (to - from)).coerceIn(0f, 1f)

/** A rounded window somewhere inside a layer. */
internal data class Window(val rect: Rect, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rounded(RoundRect(rect, CornerRadius(radius.coerceIn(0f, minOf(rect.width, rect.height) / 2f))))
}

/** The page of the player, seen through a window that grows from the small player to the whole screen. */
@Composable
internal fun Modifier.growFromBar(): Modifier {
    val grow = LocalGrow.current
    return graphicsLayer {
        val f = grow()
        if (f >= 0.9995f) return@graphicsLayer
        val from = PlayerMorph.bar.takeIf { !it.isEmpty } ?: Rect(size.width * 0.04f, size.height * 0.84f, size.width * 0.96f, size.height * 0.91f)
        val round = lerp(from.height / 2f, 40.dp.toPx(), part(f, 0f, 0.4f)) * (1f - ease(part(f, 0.90f, 1f)))
        alpha = part(f, 0f, 0.07f)
        // The sides open first, so the words inside are never cut off by the edge.
        val wide = ease(part(f, 0f, 0.52f))
        shape = Window(Rect(lerp(from.left, 0f, wide), lerp(from.top, 0f, f), lerp(from.right, size.width, wide), lerp(from.bottom, size.height, wide)), round)
        clip = true
    }
}

/**
 * The cover, flying: from the turning circle in the bottom bar ([LocalGrow]) to its place here, and on to [dock] (its small
 * place above the lyrics) as [docked] goes 0 → 1. One picture all the way, never two that fade.
 */
@Composable
internal fun Modifier.flyingCover(corner: Dp, docked: () -> Float = { 0f }, dock: () -> Rect = { Rect.Zero }, dockCorner: Dp = 12.dp): Modifier {
    val grow = LocalGrow.current
    var home by remember { mutableStateOf(Rect.Zero) }
    return onGloballyPositioned { home = Rect(it.positionInRoot(), it.size.toSize()) }.graphicsLayer {
        val f = grow(); val d = docked().coerceIn(0f, 1f)
        val small = dock()
        if (home.isEmpty || (f >= 0.9995f && (d <= 0f || small.isEmpty))) {
            if (corner > 0.dp) { shape = Window(Rect(Offset.Zero, size), corner.toPx()); clip = true }
            return@graphicsLayer
        }
        var rect = home; var round = corner.toPx()
        if (d > 0f && !small.isEmpty) { rect = lerp(rect, small, d); round = lerp(round, dockCorner.toPx(), d) }
        val from = PlayerMorph.cover
        if (f < 1f && !from.isEmpty) {
            // It stays a disc until it has turned upright, and only then opens into its shape.
            rect = lerp(from, rect, f); round = lerp(minOf(rect.width, rect.height) / 2f, round, ease(part(f, 0.30f, 0.88f)))
        }
        val s = maxOf(rect.width / size.width, rect.height / size.height).coerceAtLeast(0.001f)
        scaleX = s; scaleY = s
        translationX = rect.center.x - home.center.x; translationY = rect.center.y - home.center.y
        rotationZ = PlayerMorph.spin.floatValue * (1f - ease(part(f, 0f, 0.46f)))
        val w = rect.width / s; val h = rect.height / s
        shape = Window(Rect(Offset((size.width - w) / 2f, (size.height - h) / 2f), Size(w, h)), round / s)
        clip = true
    }
}

/** Words and buttons rise into place one after another once the window is large enough for them. */
@Composable
internal fun Modifier.rise(order: Int): Modifier {
    val grow = LocalGrow.current
    return graphicsLayer {
        val a = ease(part(grow(), 0.50f + 0.045f * order, 0.80f + 0.035f * order))
        if (a >= 1f) return@graphicsLayer
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = a; translationY = (1f - a) * (26 + 6 * order).dp.toPx()
    }
}
