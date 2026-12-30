package com.mouara.music.ui.glass

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.material3.Icon
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.ui.glass.kit.InteractiveHighlight
import com.mouara.music.ui.theme.M

/** The backdrop the floating chrome (tab bar, mini player, menus) refracts: the screen content. */
val LocalBackdrop = staticCompositionLocalOf<Backdrop> { emptyBackdrop() }

enum class GlassLevel { Full, Blur, Frosted }

/** Full = lens refraction (Android 13+), Blur = frosted blur (12+), Frosted = translucent fill (older or chosen). */
@Composable
fun glassLevel(): GlassLevel {
    val pref by Prefs.glassLevel.flow.collectAsState()
    val api = Build.VERSION.SDK_INT
    return when (pref) {
        "full" -> if (api >= 33) GlassLevel.Full else if (api >= 31) GlassLevel.Blur else GlassLevel.Frosted
        "blur" -> if (api >= 31) GlassLevel.Blur else GlassLevel.Frosted
        "frosted" -> GlassLevel.Frosted
        else -> when {
            api >= 33 -> GlassLevel.Full
            api >= 31 -> GlassLevel.Blur
            else -> GlassLevel.Frosted
        }
    }
}

/**
 * Liquid glass surface: content behind is blurred, colour-boosted and (on Full) bent at the rim like a
 * thick lens, then tinted. Falls back to a frosted fill where RenderEffect is unavailable.
 */
@Composable
fun Modifier.glass(
    shape: Shape = Capsule(),
    backdrop: Backdrop = LocalBackdrop.current,
    tint: Color = Color.Unspecified,
    blur: Dp = 10.dp,
    lens: Dp = 18.dp,
    lensAmount: Dp = 26.dp,
    shadow: Boolean = true,
    highlight: Boolean = true,
    pressProgress: () -> Float = { 0f },
): Modifier {
    val level = glassLevel()
    val c = M.c
    val fill = if (tint.isSpecified) tint else c.glassTint
    val amount = Fx.glassAmount.now() / 100f
    val milky = frostedChoice()
    val edge = remember { OutlineCache() }
    val tilt = LocalTiltLight.current
    if (level == GlassLevel.Frosted) {
        val solid = Color(0xFF17191F).copy(alpha = 0.93f)
        return this
            .then(if (shadow) Modifier.drawBackdrop(emptyBackdrop(), { shape }, effects = {}, highlight = null, shadow = { Shadow(radius = 18.dp, color = Color.Black.copy(alpha = if (c.dark) 0.35f else 0.12f)) }) else Modifier)
            .clip(shape)
            .background(solid)
            .then(if (tint.isSpecified) Modifier.background(tint.copy(alpha = tint.alpha * 0.6f)) else Modifier)
            .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.12f), 0.48f to Color.White.copy(alpha = 0.015f), 1f to Color.White.copy(alpha = 0.05f)))
            .then(if (highlight) Modifier.glassEdge(shape, 0.9f) else Modifier)
    }
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(blur.toPx() * amount * if (milky) 2.6f else 1f)
            if (level == GlassLevel.Full) {
                val p = pressProgress()
                lens(lens.toPx() * (1f + 0.3f * p) * amount.coerceAtMost(1.5f), lensAmount.toPx() * (1f + 0.3f * p) * amount.coerceAtMost(1.5f), depthEffect = true, chromaticAberration = true)
            }
        },
        highlight = if (highlight) ({ Highlight.Default.copy(alpha = 0.55f) }) else null,
        shadow = if (shadow) ({ Shadow(radius = 24.dp, color = Color.Black.copy(alpha = 0.42f)) }) else null,
        onDrawSurface = {
            drawRect(if (milky) fill.copy(alpha = (fill.alpha + 0.22f).coerceAtMost(0.9f)) else fill)
            // Sheen across the upper half, a little light from below, and the bright edge: the "wet" look of liquid glass.
            drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.13f), 0.46f to Color.White.copy(alpha = 0.015f), 1f to Color.White.copy(alpha = 0.05f)))
            if (highlight) rim(edge.of(shape, size, layoutDirection, this), rimBrush(size, 1f, tilt.value))
        },
    )
}

/** Round glass button with the liquid "press and wobble" response from the Kyant catalog. */
@Composable
fun GlassIconButton(
    icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    tint: Color = M.c.text,
    surface: Color = Color.Unspecified,
    contentDescription: String? = null,
) {
    val scope = rememberCoroutineScope()
    val hl = remember(scope) { InteractiveHighlight(scope) }
    // Without real glass a button with its own surface (white icons over artwork) stays see-through instead of turning
    // into an opaque white disc in the light theme.
    val plain = surface.isSpecified && glassLevel() == GlassLevel.Frosted
    Box(
        modifier
            .size(size)
            .then(if (plain) Modifier.clip(Capsule()).background(surface.copy(alpha = maxOf(surface.alpha, 0.16f))).border(0.8.dp, tint.copy(alpha = 0.22f), Capsule())
                else Modifier.glass(Capsule(), tint = surface, lens = 10.dp, lensAmount = 16.dp, pressProgress = { hl.pressProgress }))
            .then(hl.modifier)
            .then(hl.gestureModifier)
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** Capsule glass button for text + icon actions (Play, Shuffle, Follow...). */
@Composable
fun GlassPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
    surface: Color = Color.Unspecified,
    content: @Composable RowScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val hl = remember(scope) { InteractiveHighlight(scope) }
    Row(
        modifier
            .height(height)
            .glass(Capsule(), tint = surface, lens = 12.dp, lensAmount = 20.dp, pressProgress = { hl.pressProgress })
            .then(hl.modifier)
            .then(hl.gestureModifier)
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Static glass panel (menus, cards over artwork). */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = com.kyant.shapes.RoundedRectangle(28.dp),
    tint: Color = Color.Unspecified,
    blur: Dp = 18.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.glass(shape, tint = tint, blur = blur, lens = 14.dp, lensAmount = 22.dp), content = content)
}

fun pressScale(p: Float) = lerp(1f, 0.96f, p)
