package com.mouara.music.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.shapes.UnevenRoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Round
import kotlinx.coroutines.delay

/** In-window overlays (sheets, popovers, dialogs, toasts) so glass can refract the app behind them. */
object Overlay {
    enum class Kind { Sheet, Popover, Dialog }

    class Entry(val id: Long, val kind: Kind, val anchor: Rect?, val content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit) {
        val state = MutableTransitionState(false).apply { targetState = true }
    }

    val entries = mutableStateListOf<Entry>()
    var toast by mutableStateOf<Pair<Long, String>?>(null)
    private var seq = 0L

    fun sheet(content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit) { entries += Entry(++seq, Kind.Sheet, null, content) }
    fun popover(anchor: Rect?, content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit) { entries += Entry(++seq, Kind.Popover, anchor, content) }
    fun dialog(content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit) { entries += Entry(++seq, Kind.Dialog, null, content) }
    fun toast(msg: String) { toast = (++seq) to msg }

    fun dismiss(e: Entry) { e.state.targetState = false }
    fun dismissTop(): Boolean {
        val e = entries.lastOrNull { it.state.targetState } ?: return false
        dismiss(e); return true
    }

    /** Asks for a line of text (playlist name, link...). */
    fun prompt(title: String, hint: String, initial: String = "", confirm: String = tr("Simpan", "Save"), onDone: (String) -> Unit) = dialog { dismiss ->
        var text by remember { mutableStateOf(initial) }
        val fr = remember { FocusRequester() }
        LaunchedEffect(Unit) { delay(150); runCatching { fr.requestFocus() } }
        Text(title, style = M.t.headline, color = M.c.text, modifier = Modifier.padding(bottom = 12.dp))
        Box(Modifier.fillMaxWidth().clip(Round.s).background(M.c.chip).padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (text.isEmpty()) Text(hint, style = M.t.body, color = M.c.text3)
            BasicTextField(
                text, { text = it }, singleLine = true, textStyle = M.t.body.copy(color = M.c.text),
                cursorBrush = SolidColor(M.c.accent), modifier = Modifier.fillMaxWidth().focusRequester(fr),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AccentButton(tr("Batal", "Cancel"), null, { dismiss() }, Modifier.weight(1f), filled = false)
            AccentButton(confirm, null, { if (text.isNotBlank()) { onDone(text.trim()); dismiss() } }, Modifier.weight(1f))
        }
    }

    fun confirm(title: String, message: String, yes: String, onYes: () -> Unit) = dialog { dismiss ->
        Text(title, style = M.t.headline, color = M.c.text)
        Spacer(Modifier.height(8.dp))
        Text(message, style = M.t.subhead, color = M.c.text2)
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AccentButton(tr("Batal", "Cancel"), null, { dismiss() }, Modifier.weight(1f), filled = false)
            AccentButton(yes, null, { onYes(); dismiss() }, Modifier.weight(1f))
        }
    }

    /** Single choice list with a tick, used by settings. */
    fun <T> choose(title: String, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) = sheet { dismiss ->
        SheetTitle(title)
        options.forEach { (v, label) ->
            MenuItem(label, if (v == selected) R.drawable.ic_check else null, tint = M.c.accent, strong = v == selected) { onPick(v); dismiss() }
        }
    }
}

@Composable
fun OverlayHost() {
    val c = M.c
    val entries = Overlay.entries
    if (entries.isNotEmpty()) BackHandler { Overlay.dismissTop() }
    Box(Modifier.fillMaxSize()) {
        entries.forEach { e ->
            // Remove once the exit animation is done.
            if (!e.state.targetState && e.state.isIdle) LaunchedEffect(e.id) { entries.remove(e) }
            val dismiss = { Overlay.dismiss(e) }
            AnimatedVisibility(e.state, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (e.kind == Overlay.Kind.Popover) 0.22f else 0.5f))
                        .clickable(remember { MutableInteractionSource() }, null) { dismiss() },
                )
            }
            when (e.kind) {
                Overlay.Kind.Sheet -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    AnimatedVisibility(
                        e.state,
                        enter = slideInVertically(spring(dampingRatio = 0.95f, stiffness = 340f)) { it } + fadeIn(),
                        exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
                    ) {
                        Column(
                            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(8.dp).navigationBarsPadding()
                                .heightIn(max = 640.dp)
                                .glass(Round.xl, tint = if (c.dark) Color(0xFF161418).copy(0.80f) else Color(0xFFFBFAFC).copy(0.80f), blur = 28.dp)
                                .clickable(remember { MutableInteractionSource() }, null) {}
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 10.dp),
                        ) {
                            Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp).size(34.dp, 3.dp).clip(CircleShape).background(c.text3.copy(alpha = 0.6f)))
                            e.content(this, dismiss)
                        }
                    }
                }
                Overlay.Kind.Dialog -> Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    AnimatedVisibility(e.state, enter = scaleIn(spring(0.95f, 380f), initialScale = 0.95f) + fadeIn(), exit = scaleOut(targetScale = 0.94f) + fadeOut()) {
                        Column(
                            Modifier.widthIn(max = 420.dp).fillMaxWidth()
                                .glass(Round.xl, tint = if (c.dark) Color(0xFF161418).copy(0.86f) else Color(0xFFFBFAFC).copy(0.86f), blur = 28.dp)
                                .clickable(remember { MutableInteractionSource() }, null) {}
                                .padding(20.dp),
                        ) { e.content(this, dismiss) }
                    }
                }
                Overlay.Kind.Popover -> BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                    val d = LocalDensity.current
                    val w = 300.dp
                    val a = e.anchor
                    val maxW = constraints.maxWidth
                    val x = if (a == null) ((maxW - with(d) { w.roundToPx() }) / 2) else (a.right.toInt() - with(d) { w.roundToPx() }).coerceIn(with(d) { 8.dp.roundToPx() }, maxW - with(d) { (w + 8.dp).roundToPx() })
                    val y0 = if (a == null) with(d) { 120.dp.roundToPx() } else a.bottom.toInt() + with(d) { 4.dp.roundToPx() }
                    // Keep at least 360dp on screen, and never let the menu run past the bottom edge: whatever does not
                    // fit scrolls inside the menu instead of being cut off.
                    val y = y0.coerceAtMost(constraints.maxHeight - with(d) { 360.dp.roundToPx() }).coerceAtLeast(0)
                    val maxMenu = with(d) { (constraints.maxHeight - y).toDp() - 12.dp }.coerceIn(160.dp, 620.dp)
                    val origin = TransformOrigin(1f, 0f)
                    AnimatedVisibility(
                        e.state,
                        modifier = Modifier.offset { IntOffset(x, y) },
                        enter = scaleIn(spring(0.88f, 480f), initialScale = 0.72f, transformOrigin = origin) + fadeIn(tween(120)),
                        exit = scaleOut(tween(160), targetScale = 0.6f, transformOrigin = origin) + fadeOut(tween(140)),
                    ) {
                        Column(
                            Modifier.width(w).heightIn(max = maxMenu)
                                .glass(Round.l, tint = if (c.dark) Color(0xFF1A181C).copy(0.74f) else Color(0xFFFBFAFC).copy(0.72f), blur = 26.dp)
                                .clickable(remember { MutableInteractionSource() }, null) {}
                                .verticalScroll(rememberScrollState()),
                        ) { e.content(this, dismiss) }
                    }
                }
            }
        }
        // Toast
        val toast = Overlay.toast
        if (toast != null) {
            LaunchedEffect(toast.first) { delay(2400); if (Overlay.toast?.first == toast.first) Overlay.toast = null }
        }
        AnimatedVisibility(
            toast != null,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp),
            enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut(),
        ) {
            Row(
                Modifier.padding(horizontal = 24.dp).glass(com.kyant.shapes.Capsule(), tint = if (c.dark) Color(0xFF1A181C).copy(0.8f) else Color(0xFFFBFAFC).copy(0.8f))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(toast?.second.orEmpty(), style = M.t.callout, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ---------------------------------------------------------------- menu building blocks

@Composable
fun SheetTitle(text: String, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 12.dp)) {
        Text(text, style = M.t.title2, color = M.c.text)
        if (subtitle != null) Text(subtitle, style = M.t.subhead, color = M.c.text2)
    }
}

@Composable
fun MenuSection(title: String) {
    Column(Modifier.fillMaxWidth()) {
        MenuDivider()
        Text(title, style = M.t.footnote, color = M.c.text3, modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 2.dp))
    }
}

@Composable
fun MenuDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp).height(0.7.dp).background(M.c.line))
}

@Composable
fun MenuItem(label: String, icon: Int?, value: String? = null, tint: Color = M.c.text, danger: Boolean = false, strong: Boolean = false, onClick: () -> Unit) {
    val c = M.c
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = if (strong) M.t.headline else M.t.body, color = if (danger) c.danger else c.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (value != null) Text(value, style = M.t.subhead, color = c.text2, modifier = Modifier.padding(end = 10.dp))
        if (icon != null) Icon(painterResource(icon), null, tint = if (danger) c.danger else tint.copy(alpha = 0.82f), modifier = Modifier.size(19.dp))
    }
}

data class QuickAction(val icon: Int, val label: String, val onClick: () -> Unit)

@Composable
fun MenuQuickActions(actions: List<QuickAction>) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        actions.forEach { a ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp)) {
                GlassIconButton(a.icon, a.onClick, size = 50.dp, iconSize = 20.dp, surface = M.c.text.copy(alpha = 0.05f))
                Spacer(Modifier.height(6.dp))
                Text(a.label, style = M.t.caption, color = M.c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun MenuHeader(title: String, subtitle: String, art: String?, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(art, Modifier.size(50.dp), Round.s, hdSize = 226)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = M.t.headline.copy(fontWeight = FontWeight.Medium), color = M.c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = M.t.subhead, color = M.c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** Shape for sheets that hug the bottom edge. */
val SheetShape = UnevenRoundedRectangle(30.dp, 30.dp, 0.dp, 0.dp)
