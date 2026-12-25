package com.mouara.car.ui.glass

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
import com.mouara.car.core.Prefs
import com.mouara.car.ui.glass.kit.InteractiveHighlight
import com.mouara.car.ui.theme.M

/** The backdrop the floating chrome (tab bar, mini player, menus) refracts: the screen content. */
val LocalBackdrop = staticCompositionLocalOf<Backdrop> { emptyBackdrop() }

enum class GlassLevel { Full, Blur, Frosted }

/**
 * Car build: "auto" and "frosted" use the light glass (no blur, no shader, nothing captured — see
 * com.kyant.backdrop.BackdropLite), which suits slow head units. "full" (13+) and "blur" (12+) still give the
 * real liquid glass on head units that can afford it.
 */
@Composable
fun glassLevel(): GlassLevel {
    val pref by Prefs.glassLevel.flow.collectAsState()
    val api = Build.VERSION.SDK_INT
    val level = when (pref) {
        "full" -> if (api >= 33) GlassLevel.Full else if (api >= 31) GlassLevel.Blur else GlassLevel.Frosted
        "blur" -> if (api >= 31) GlassLevel.Blur else GlassLevel.Frosted
        else -> GlassLevel.Frosted
    }
    com.kyant.backdrop.BackdropLite.enabled = level == GlassLevel.Frosted
    return level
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
    if (level == GlassLevel.Frosted) {
        // Light glass: frosted base + the caller's tint (only when one was asked for), sheen, rim, outline shadow.
        return this.drawBackdrop(
            backdrop = emptyBackdrop(),
            shape = { shape },
            effects = {},
            highlight = if (highlight) ({ Highlight.Default }) else null,
            shadow = if (shadow) ({ Shadow(radius = 18.dp, color = Color.Black.copy(alpha = if (c.dark) 0.45f else 0.16f)) }) else null,
            onDrawSurface = if (tint.isSpecified) ({ drawRect(tint.copy(alpha = tint.alpha * 0.6f)) }) else null,
        )
    }
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(blur.toPx())
            if (level == GlassLevel.Full) {
                val p = pressProgress()
                lens(lens.toPx() * (1f + 0.3f * p), lensAmount.toPx() * (1f + 0.3f * p))
            }
        },
        highlight = if (highlight) ({ Highlight.Default.copy(alpha = if (c.dark) 0.7f else 1f) }) else null,
        shadow = if (shadow) ({ Shadow(radius = 20.dp, color = Color.Black.copy(alpha = if (c.dark) 0.30f else 0.10f)) }) else null,
        onDrawSurface = { drawRect(fill) },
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
    Box(
        modifier
            .size(size)
            .glass(Capsule(), tint = surface, lens = 10.dp, lensAmount = 16.dp, pressProgress = { hl.pressProgress })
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
    shape: Shape = com.kyant.shapes.RoundedRectangle(26.dp),
    tint: Color = Color.Unspecified,
    blur: Dp = 18.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.glass(shape, tint = tint, blur = blur, lens = 14.dp, lensAmount = 22.dp), content = content)
}

fun pressScale(p: Float) = lerp(1f, 0.96f, p)
