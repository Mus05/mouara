package com.mouara.music.ui.glass.kit

// Adapted from Kyant0/AndroidLiquidGlass catalog (Apache License 2.0).

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

@Composable
fun LiquidBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    backdrop: Backdrop,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    accent: Color = Color.Unspecified,
    light: Boolean? = null,
    barHeight: androidx.compose.ui.unit.Dp = 64f.dp,
    /** 0 = the whole bar, 1 = gathered into one round button of [foldedSize] at its start (Mouara 3.2, follows the scroll). */
    fold: () -> Float = { 0f },
    foldedSize: androidx.compose.ui.unit.Dp = 60f.dp,
    /** Fill of the bar; unspecified = clear glass. */
    surface: Color = Color.Unspecified,
    /** The chosen tab was tapped again, or held. The bead lies over it, so the tab itself never feels it (Mouara 3.3). */
    onReselect: () -> Unit = {},
    onHold: (index: Int) -> Unit = {},
    /** Light behind the bead while it is dragged. */
    trail: Boolean = false,
    /** Lies inside another pane of glass, so it is only a hollow in it, not glass of its own (Mouara 5.0). */
    hollow: Boolean = false,
    /** Colours of the chosen tab from top to bottom; unspecified = all of it in [accent]. */
    glow: List<Color> = emptyList(),
    /** Light lying under the bead. */
    under: Color = Color.Unspecified,
    /** False while something outside the bar is open: no tab is marked then. */
    chosen: () -> Boolean = { true },
    content: @Composable RowScope.() -> Unit
) {
    val isLightTheme = light ?: !isSystemInDarkTheme()
    val accentColor = if (accent != Color.Unspecified) accent else
        if (isLightTheme) Color(0xFF0088FF)
        else Color(0xFF0091FF)
    val containerColor =
        if (surface != Color.Unspecified) surface
        else if (isLightTheme) Color(0xFFFAFAFA).copy(0.4f)
        else Color(0xFF121212).copy(0.4f)

    val tabsBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(
        modifier,
        contentAlignment = Alignment.CenterStart
    ) {
        val density = LocalDensity.current
        val tabWidth = with(density) {
            (constraints.maxWidth.toFloat() - 8f.dp.toPx()) / tabsCount
        }

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / constraints.maxWidth).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val animationScope = rememberCoroutineScope()
        var currentIndex by remember(selectedTabIndex) {
            mutableIntStateOf(selectedTabIndex())
        }
        val touch = remember { BeadTouch() }
        val again by androidx.compose.runtime.rememberUpdatedState(onReselect); val held by androidx.compose.runtime.rememberUpdatedState(onHold)
        val still = with(density) { 7f.dp.toPx() }
        val dampedDragAnimation = remember(animationScope) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 78f / 56f,
                onDragStarted = {
                    touch.moved = 0f; touch.used = false; touch.job?.cancel()
                    touch.job = animationScope.launch { kotlinx.coroutines.delay(480); if (touch.moved < still) { touch.used = true; held(currentIndex) } }
                },
                onDragStopped = {
                    touch.job?.cancel()
                    if (!touch.used && touch.moved < still) again()
                    val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    currentIndex = targetIndex
                    animateToValue(targetIndex.toFloat())
                    animationScope.launch {
                        offsetAnimation.animateTo(
                            0f,
                            spring(1f, 300f, 0.5f)
                        )
                    }
                },
                onDrag = { _, dragAmount ->
                    touch.moved += abs(dragAmount.x) + abs(dragAmount.y)
                    updateValue(
                        (targetValue + dragAmount.x / tabWidth * if (isLtr) 1f else -1f)
                            .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    )
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                }
            )
        }
        LaunchedEffect(selectedTabIndex) {
            snapshotFlow { selectedTabIndex() }
                .collectLatest { index ->
                    currentIndex = index
                }
        }
        LaunchedEffect(dampedDragAnimation) {
            var last = currentIndex
            snapshotFlow { currentIndex }
                .drop(1)
                .collectLatest { index ->
                    // The whole bar leans a little toward the new tab and springs back (Mouara 1.7.2).
                    val dir = (index - last).sign.toFloat() * (if (isLtr) 1f else -1f)
                    last = index
                    animationScope.launch {
                        offsetAnimation.snapTo(dir * constraints.maxWidth * 0.45f)
                        offsetAnimation.animateTo(0f, spring(0.42f, 260f, 0.5f))
                    }
                    dampedDragAnimation.animateToValue(index.toFloat())
                    // Only what was chosen here, by dragging. A change that came from outside (a tap) is already known;
                    // reporting it back counted as a second tap on the same tab, which closes its open page.
                    if (index != selectedTabIndex()) onTabSelected(index)
                }
        }

        val interactiveHighlight = remember(animationScope) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, offset ->
                    Offset(
                        if (isLtr) (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset,
                        size.height / 2f
                    )
                }
            )
        }

        Row(
            Modifier
                .graphicsLayer {
                    translationX = panelOffset
                }
                .drawBackdrop(
                    backdrop = if (hollow) com.kyant.backdrop.backdrops.emptyBackdrop() else backdrop,
                    shape = { Capsule() },
                    effects = {
                        if (hollow) return@drawBackdrop
                        vibrancy()
                        blur(8f.dp.toPx())
                        lens(24f.dp.toPx(), 24f.dp.toPx())
                    },
                    highlight = if (hollow) null else ({ Highlight.Default }),
                    shadow = if (hollow) null else ({ Shadow.Default }),
                    layerBlock = {
                        val progress = dampedDragAnimation.pressProgress
                        val scale = lerp(1f, 1f + 16f.dp.toPx() / size.width, progress)
                        scaleX = scale
                        scaleY = scale
                    },
                    onDrawSurface = { drawRect(if (hollow) Color.White.copy(alpha = 0.055f) else containerColor) }
                )
                .then(interactiveHighlight.modifier)
                .layout { tabs, room ->
                    // Only the glass changes its size; the tabs inside keep theirs and are moved by whoever draws them.
                    val f = fold().fastCoerceIn(0f, 1f)
                    val full = tabs.measure(Constraints.fixed(room.maxWidth, barHeight.roundToPx()))
                    val height = lerp(barHeight.toPx(), foldedSize.toPx(), f).fastRoundToInt()
                    layout(lerp(room.maxWidth.toFloat(), foldedSize.toPx(), f).fastRoundToInt(), height) {
                        full.place(0, (height - full.height) / 2)
                    }
                }
                .padding(4f.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )

        CompositionLocalProvider(
            LocalLiquidBottomTabScale provides {
                lerp(1f, 1.2f, dampedDragAnimation.pressProgress)
            }
        ) {
            Row(
                Modifier
                    .clearAndSetSemantics {}
                    .whileOpen(fold, chosen)
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer {
                        translationX = panelOffset
                    }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { Capsule() },
                        effects = {
                            val progress = dampedDragAnimation.pressProgress
                            vibrancy()
                            blur(8f.dp.toPx())
                            lens(
                                24f.dp.toPx() * progress,
                                24f.dp.toPx() * progress
                            )
                        },
                        highlight = {
                            val progress = dampedDragAnimation.pressProgress
                            Highlight.Default.copy(alpha = progress)
                        },
                        onDrawSurface = { drawRect(containerColor) }
                    )
                    .then(interactiveHighlight.modifier)
                    .height(barHeight - 8f.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 4f.dp)
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        if (glow.size > 1) drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(glow, size.height * 0.12f, size.height * 0.66f), blendMode = androidx.compose.ui.graphics.BlendMode.SrcIn)
                        else drawRect(accentColor, blendMode = androidx.compose.ui.graphics.BlendMode.SrcIn)
                    },
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }

        // Inside a pane the bead looks at the pane, never past it at the bare page.
        val behind = if (hollow) com.kyant.backdrop.backdrops.rememberCanvasBackdrop { drawRect(Color(0xFF191B22)) } else backdrop
        Box(
            Modifier
                .padding(horizontal = 4f.dp)
                .whileOpen(fold, chosen)
                .graphicsLayer {
                    val f = fold().fastCoerceIn(0f, 1f)
                    val open =
                        if (isLtr) dampedDragAnimation.value * tabWidth
                        else size.width - (dampedDragAnimation.value + 1f) * tabWidth
                    // The bead goes along with its tab and melts into the round button.
                    translationX = lerp(open, foldedSize.toPx() / 2f - 4f.dp.toPx() - tabWidth / 2f, f) + panelOffset
                }
                .graphicsLayer { alpha = (1f - fold() * 2f).fastCoerceIn(0f, 1f) }
                .then(if (under == Color.Unspecified) Modifier else Modifier.drawBehind {
                    // Light of its own under the bead.
                    val r = size.width * 0.62f; val at = Offset(size.width / 2, size.height * 0.72f)
                    drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(under.copy(alpha = 0.55f), under.copy(alpha = 0f)), at, r), r, at)
                })
                .then(if (!trail) Modifier else Modifier.drawBehind {
                    // Longer and brighter the faster it goes, on the side it comes from.
                    val v = (dampedDragAnimation.velocity / 6f).fastCoerceIn(-1f, 1f); val p = abs(v) * (0.4f + 0.6f * dampedDragAnimation.pressProgress)
                    if (p > 0.02f) {
                        val len = size.width * (0.5f + 1.1f * abs(v)); val dir = if (v > 0) -1f else 1f; val x = size.width / 2
                        val h = size.height * 0.62f
                        drawRoundRect(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(accentColor.copy(alpha = 0.45f * p), accentColor.copy(alpha = 0f)), startX = x, endX = x + dir * len),
                            topLeft = Offset(if (dir < 0) x - len else x, (size.height - h) / 2), size = androidx.compose.ui.geometry.Size(len, h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2),
                        )
                    }
                })
                .then(interactiveHighlight.gestureModifier)
                .then(dampedDragAnimation.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(behind, tabsBackdrop),
                    shape = { Capsule() },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        lens(
                            10f.dp.toPx() * progress,
                            14f.dp.toPx() * progress,
                            chromaticAberration = true
                        )
                    },
                    highlight = {
                        val progress = dampedDragAnimation.pressProgress
                        Highlight.Default.copy(alpha = progress)
                    },
                    shadow = {
                        val progress = dampedDragAnimation.pressProgress
                        Shadow(alpha = progress)
                    },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(
                            radius = 8f.dp * progress,
                            alpha = progress
                        )
                    },
                    layerBlock = {
                        scaleX = dampedDragAnimation.scaleX
                        scaleY = dampedDragAnimation.scaleY
                        val velocity = dampedDragAnimation.velocity / 10f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(
                            if (isLightTheme) Color.Black.copy(0.1f)
                            else Color.White.copy(0.1f),
                            alpha = 1f - progress
                        )
                        drawRect(Color.Black.copy(alpha = 0.03f * progress))
                    }
                )
                .height(barHeight - 8f.dp)
                .fillMaxWidth(1f / tabsCount)
        )
    }
}

private class BeadTouch { var moved = 0f; var used = false; var job: kotlinx.coroutines.Job? = null }

/** Not drawn at all once the bar is half folded: the bead and its tinted copy of the tabs cost a blur each. */
private fun Modifier.whileOpen(fold: () -> Float, chosen: () -> Boolean): Modifier = drawWithContent { if (fold() < 0.5f && chosen()) drawContent() }
