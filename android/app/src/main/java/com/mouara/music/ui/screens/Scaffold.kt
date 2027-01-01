package com.mouara.music.ui.screens

import com.mouara.music.ui.glass.pane
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.mouara.music.ui.shell.restOnChrome
import com.mouara.music.ui.alive.rememberPull
import com.mouara.music.ui.alive.ToTop
import com.mouara.music.ui.alive.PullDrop
import com.mouara.music.core.now
import com.mouara.music.core.Fx
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.glass.GlassLevel
import com.mouara.music.ui.glass.glassLevel
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.shell.LocalChromePadding
import com.mouara.music.ui.shell.LocalDesk
import com.mouara.music.ui.shell.TopHeight
import com.mouara.music.ui.theme.poster
import com.mouara.music.ui.theme.M

/**
 * iOS-style page: a large title that scrolls away, then a compact title floats in over a
 * progressive blur band at the top (the look in the Settings reference).
 */
@Composable
fun LargeTitleScreen(
    title: String,
    state: LazyListState = rememberLazyListState(),
    showBack: Boolean = Nav.depth > 1,
    actions: @Composable RowScope.() -> Unit = { ProfileButton() },
    header: (@Composable () -> Unit)? = null,
    onRefresh: (suspend () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val c = M.c
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val backdrop = rememberLayerBackdrop()
    val scrolled by remember { derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 60 } }
    val fade = animateFloatAsState(if (scrolled) 1f else 0f, label = "bar")
    val reselect = Nav.reselect
    // Up only when the tab is tapped again while this page is on screen. (It used to run whenever a page came back
    // after any such tap, which threw away the place you were at.)
    val before = remember { reselect }
    LaunchedEffect(reselect) { if (reselect != before) state.animateScrollToItem(0) }
    val pull = if (onRefresh != null && Fx.pull.now()) rememberPull(onRefresh) else null
    val depth = Fx.on(Fx.titleDepth); val desk = LocalDesk.current
    Box(Modifier.fillMaxSize()) {
        if (pull != null) PullDrop(pull, c.accent, Modifier.align(Alignment.TopCenter).padding(top = top))
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().then(if (pull != null) Modifier.nestedScroll(pull.connection).graphicsLayer { translationY = pull.y } else Modifier).layerBackdrop(backdrop),
            contentPadding = PaddingValues(end = if (desk) 12.dp else 0.dp, top = if (desk) TopHeight + 4.dp else top + if (showBack) 52.dp else 8.dp, bottom = LocalChromePadding.current + 12.dp),
        ) {
            item(key = "large-title") {
                if (header != null) header()
                else Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 16.dp, top = if (desk) 2.dp else 8.dp, bottom = if (desk) 14.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, style = poster(if (desk) (if (title.length > 24) 38f else 50f) else if (title.length > 20) 28f else if (title.length > 13) 34f else 42f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).then(if (!depth) Modifier else Modifier.graphicsLayer {
                        // Goes up more slowly than the page and gets smaller on its way.
                        val y = if (state.firstVisibleItemIndex == 0) state.firstVisibleItemScrollOffset.toFloat() else size.height * 2f; val p = (y / (size.height * 1.7f)).coerceIn(0f, 1f)
                        translationY = y * 0.38f; scaleX = 1f - 0.22f * p; scaleY = scaleX; alpha = 1f - p; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    }))
                    // With a back button the bar above carries them all the time.
                    if (desk || !showBack) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
                }
            }
            content()
        }
        if (desk) TopShade { fade.value } else TopBlurBar(backdrop, { fade.value }, title, showBack, actions = actions)
        ToTop(state, Modifier.align(Alignment.BottomCenter).padding(bottom = LocalChromePadding.current + 6.dp).restOnChrome())
    }
}

/** Under the strip at the top a page that scrolls fades into the dark. */
@Composable
fun TopShade(fade: () -> Float) {
    val base = Color(0xFF07090C)
    Box(Modifier.fillMaxWidth().height(TopHeight + 22.dp).graphicsLayer { alpha = fade() }.background(Brush.verticalGradient(0f to base.copy(alpha = 0.94f), 0.62f to base.copy(alpha = 0.80f), 1f to Color.Transparent)))
}

@Composable
fun TopBlurBar(backdrop: com.kyant.backdrop.backdrops.LayerBackdrop, fade: () -> Float, title: String, showBack: Boolean, back: Boolean = showBack, actions: @Composable RowScope.() -> Unit = {}) {
    val c = M.c
    val level = glassLevel()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxWidth().height(top + 64.dp)) {
        Box(
            Modifier.fillMaxSize()
                .drawWithContent { if (fade() > 0f) drawContent() }
                .graphicsLayer { alpha = fade(); compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0f to Color.Black, 0.62f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                }
                .drawBackdrop(
                    backdrop, { RectangleShape },
                    effects = { if (level != GlassLevel.Frosted) blur(18.dp.toPx()) },
                    highlight = null, shadow = null,
                    onDrawSurface = { drawRect(c.bg.copy(alpha = if (level == GlassLevel.Frosted) 0.92f else 0.55f)) },
                ),
        )
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().height(52.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (back) GlassIconButton(R.drawable.ic_chevron_left, { Nav.pop() }, size = 40.dp, iconSize = 22.dp, contentDescription = com.mouara.music.core.tr("Balik", "Back"))
            else Spacer(Modifier.width(40.dp))
            Text(
                title, style = M.t.headline, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = fade() }.weight(1f).padding(horizontal = 10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Row(Modifier.widthIn(min = 40.dp).graphicsLayer { alpha = if (showBack) 1f else fade() }, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

/** Avatar in the top-right: opens Settings, like Apple Music's account button. */
@Composable
fun ProfileButton() {
    if (LocalDesk.current) return // there the strip at the top has it on every page
    val c = M.c
    val avatar by Prefs.ytAvatar.flow.collectAsState()
    val name by Prefs.ytName.flow.collectAsState()
    Box(
        Modifier.size(44.dp).pane(CircleShape, strength = 1.2f).pressable({ Nav.push(Route.Settings) }),
        contentAlignment = Alignment.Center,
    ) {
        if (avatar.isNotBlank()) AsyncImage(avatar, null, Modifier.size(34.dp).clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else if (name.isNotBlank()) Text(name.take(1).uppercase(), style = M.t.headline, color = Color.White)
        else Icon(painterResource(R.drawable.ic_user_round), null, tint = Color.White, modifier = Modifier.size(19.dp))
    }
}

@Composable
fun BackButton() = GlassIconButton(R.drawable.ic_chevron_left, { Nav.pop() }, size = 40.dp, iconSize = 22.dp)

/** Simple padded column used by settings-like pages inside LazyColumn items. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.padding(horizontal = 16.dp).fillMaxWidth().card(com.kyant.shapes.RoundedRectangle(28.dp))) { content() }
}

@Composable
fun GroupLabel(text: String) {
    Text(text, style = M.t.footnote, color = M.c.text2, modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 22.dp, bottom = 8.dp))
}
