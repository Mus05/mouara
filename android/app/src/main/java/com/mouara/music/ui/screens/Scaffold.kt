package com.mouara.music.ui.screens

import com.mouara.music.core.tr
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
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.card

/**
 * iOS-style page: a large title that scrolls away, then a compact title floats in over a
 * progressive blur band at the top (the look in the Settings reference).
 */
@Composable
fun LargeTitleScreen(
    title: String,
    /** What the small bar says once the large title has scrolled away. */
    barTitle: String = title,
    state: LazyListState = rememberLazyListState(),
    showBack: Boolean = Nav.depth > 1,
    /** A quiet line above the title. */
    kicker: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = { ProfileButton() },
    /** What of the actions the small bar keeps. */
    barActions: @Composable RowScope.() -> Unit = actions,
    header: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val c = M.c
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val backdrop = rememberLayerBackdrop()
    val scrolled by remember { derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 60 } }
    val fade by animateFloatAsState(if (scrolled) 1f else 0f, label = "bar")
    val reselect = Nav.reselect
    // Up only when the tab is tapped again while this page is on screen. (It used to run whenever a page came back
    // after any such tap, which threw away the place you were at.)
    val before = remember { reselect }
    LaunchedEffect(reselect) { if (reselect != before) state.animateScrollToItem(0) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
            contentPadding = PaddingValues(top = top + if (showBack) 60.dp else 18.dp, bottom = LocalChromePadding.current + 12.dp),
        ) {
            item(key = "large-title") {
                if (header != null) header()
                else Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        kicker?.invoke()
                        // Long names shrink a little before they are cut.
                        Text(title, style = if (title.length > 16) M.t.title1 else M.t.largeTitle, color = c.text, maxLines = if (title.length > 16) 2 else 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
                }
            }
            content()
        }
        TopBlurBar(backdrop, fade, barTitle, showBack, barActions)
    }
}

@Composable
fun TopBlurBar(backdrop: com.kyant.backdrop.backdrops.LayerBackdrop, fade: Float, title: String, showBack: Boolean, actions: @Composable RowScope.() -> Unit = {}) {
    val c = M.c
    val level = glassLevel()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxWidth().height(top + 64.dp)) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = fade; compositingStrategy = CompositingStrategy.Offscreen }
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
            Modifier.fillMaxWidth().statusBarsPadding().height(58.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) GlassIconButton(R.drawable.ic_chevron_left, { Nav.pop() }, size = 44.dp, iconSize = 21.dp, surface = c.card.copy(alpha = 0.92f))
            else Spacer(Modifier.width(44.dp))
            Text(
                title, style = M.t.headline, color = c.text.copy(alpha = fade), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Row(Modifier.widthIn(min = 44.dp).graphicsLayer { alpha = if (showBack) 1f else fade }, horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

/** Avatar in the top-right: opens Settings, like Apple Music's account button. */
@Composable
fun ProfileButton() {
    val c = M.c
    val avatar by Prefs.ytAvatar.flow.collectAsState()
    val name by Prefs.ytName.flow.collectAsState()
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(c.accent).pressable({ Nav.push(Route.Settings) }),
        contentAlignment = Alignment.Center,
    ) {
        if (avatar.isNotBlank()) AsyncImage(avatar, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else if (name.isNotBlank()) Text(name.take(1).uppercase(), style = M.t.headline, color = c.onAccent)
        else Icon(painterResource(R.drawable.ic_user_round), tr("Profil dan tetapan", "Profile and settings"), tint = c.onAccent, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun BackButton() = GlassIconButton(R.drawable.ic_chevron_left, { Nav.pop() }, size = 44.dp, iconSize = 21.dp, surface = M.c.card.copy(alpha = 0.92f))

/** Simple padded column used by settings-like pages inside LazyColumn items. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.padding(horizontal = 20.dp).fillMaxWidth().card()) { content() }
}

@Composable
fun GroupLabel(text: String) {
    Text(text, style = M.t.callout, color = M.c.text2, modifier = Modifier.padding(start = 38.dp, end = 24.dp, top = 24.dp, bottom = 8.dp))
}
