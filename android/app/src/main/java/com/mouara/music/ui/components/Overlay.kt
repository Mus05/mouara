package com.mouara.music.ui.components

import androidx.compose.animation.animateContentSize
import com.mouara.music.ui.glass.iris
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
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
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import com.mouara.music.core.Fx
import com.mouara.music.core.now
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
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
import com.kyant.shapes.RoundedRectangle
import com.kyant.shapes.UnevenRoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.delay

/** Darkens the glass of menus and sheets enough to read on. */
private val PanelTint = Color(0xFF0B0D13).copy(alpha = 0.54f)

/** In-window overlays (sheets, popovers, dialogs, toasts) so glass can refract the app behind them. */
object Overlay {
    enum class Kind { Sheet, Popover, Dialog }

    class Entry(val id: Long, val kind: Kind, val anchor: Rect?, val content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit) {
        val state = MutableTransitionState(false).apply { targetState = true }
    }

    val entries = mutableStateListOf<Entry>()
    class Note(val id: Long, val text: String, val icon: Int?, val action: String?, val onAction: (() -> Unit)?)
    var toast by mutableStateOf<Note?>(null)
    private var seq = 0L

    fun sheet(content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit) { entries += Entry(++seq, Kind.Sheet, null, content) }
    fun popover(anchor: Rect?, content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit) { entries += Entry(++seq, Kind.Popover, anchor, content) }
    fun dialog(content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit) { entries += Entry(++seq, Kind.Dialog, null, content) }
    fun toast(msg: String, icon: Int? = null, action: String? = null, onAction: (() -> Unit)? = null) { toast = Note(++seq, msg, icon, action, onAction) }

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
        Box(Modifier.fillMaxWidth().clip(RoundedRectangle(20.dp)).background(M.c.chip).padding(horizontal = 14.dp, vertical = 12.dp)) {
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

    /** Asks for a longer text of several lines. It may be emptied. */
    fun write(title: String, hint: String, initial: String = "", confirm: String = tr("Simpan", "Save"), onDone: (String) -> Unit) = dialog { dismiss ->
        var text by remember { mutableStateOf(initial) }
        val fr = remember { FocusRequester() }
        LaunchedEffect(Unit) { delay(150); runCatching { fr.requestFocus() } }
        Text(title, style = M.t.headline, color = M.c.text, modifier = Modifier.padding(bottom = 12.dp))
        Box(Modifier.fillMaxWidth().heightIn(min = 110.dp, max = 260.dp).clip(RoundedRectangle(20.dp)).background(M.c.chip).padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (text.isEmpty()) Text(hint, style = M.t.body, color = M.c.text3)
            BasicTextField(text, { text = it }, textStyle = M.t.body.copy(color = M.c.text), cursorBrush = SolidColor(M.c.accent), modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).focusRequester(fr))
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AccentButton(tr("Batal", "Cancel"), null, { dismiss() }, Modifier.weight(1f), filled = false)
            AccentButton(confirm, null, { onDone(text.trim()); dismiss() }, Modifier.weight(1f))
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
            MenuItem(label, if (v == selected) R.drawable.ic_check else null, tint = M.c.accent) { onPick(v); dismiss() }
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
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (e.kind == Overlay.Kind.Popover) 0.34f else 0.48f))
                        .clickable(remember { MutableInteractionSource() }, null) { dismiss() },
                )
            }
            when (e.kind) {
                Overlay.Kind.Sheet -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    AnimatedVisibility(
                        e.state,
                        enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = 520f)) { it } + fadeIn(),
                        exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
                    ) {
                        val pull = remember(e.id) { SheetPull() }; val scope = androidx.compose.runtime.rememberCoroutineScope()
                        val draggable = Fx.sheetDrag.now(); val content = rememberScrollState()
                        Column(
                            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(8.dp).navigationBarsPadding()
                                .then(if (draggable) Modifier.graphicsLayer { translationY = pull.y }.nestedScroll(remember(e.id) { pull.connection(scope, dismiss) }) else Modifier)
                                .heightIn(max = 640.dp)
                                .glass(RoundedRectangle(42.dp), tint = PanelTint, blur = 14.dp, lens = 24.dp, lensAmount = 36.dp)
                                .clickable(remember { MutableInteractionSource() }, null) {}
                                .verticalScroll(content)
                                .padding(vertical = 10.dp),
                        ) {
                            Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp).size(36.dp, 5.dp).clip(CircleShape).background(c.text3.copy(alpha = 0.5f)))
                            CompositionLocalProvider(LocalArrivals provides rememberArrivals()) { e.content(this, dismiss) }
                        }
                    }
                }
                Overlay.Kind.Dialog -> Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    AnimatedVisibility(e.state, enter = scaleIn(spring(0.75f, 500f), initialScale = 0.9f) + fadeIn(), exit = scaleOut(targetScale = 0.94f) + fadeOut()) {
                        Column(
                            Modifier.widthIn(max = 420.dp).fillMaxWidth()
                                .glass(RoundedRectangle(36.dp), tint = PanelTint.copy(alpha = 0.66f), blur = 16.dp, lens = 22.dp, lensAmount = 34.dp)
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
                        // Grows out of the button it belongs to.
                        enter = scaleIn(spring(0.70f, 340f), initialScale = 0.14f, transformOrigin = origin) + fadeIn(tween(110)),
                        exit = scaleOut(tween(190), targetScale = 0.2f, transformOrigin = origin) + fadeOut(tween(150)),
                    ) {
                        Column(
                            Modifier.width(w).heightIn(max = maxMenu)
                                .glass(RoundedRectangle(34.dp), tint = PanelTint, blur = 12.dp, lens = 22.dp, lensAmount = 34.dp)
                                .clickable(remember { MutableInteractionSource() }, null) {}
                                .verticalScroll(rememberScrollState()),
                        ) { CompositionLocalProvider(LocalArrivals provides rememberArrivals()) { e.content(this, dismiss) } }
                    }
                }
            }
        }
        // Toast
        val toast = Overlay.toast
        // What it said stays readable while it leaves.
        var said by remember { mutableStateOf<Overlay.Note?>(null) }
        if (toast != null) {
            said = toast
            LaunchedEffect(toast.id) { delay(if (toast.action != null) 5000 else 2400); if (Overlay.toast?.id == toast.id) Overlay.toast = null }
        }
        val fancy = Fx.toastFx.now()
        AnimatedVisibility(
            toast != null,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp),
            enter = (if (fancy) slideInVertically(spring(0.62f, 380f)) { -it * 2 } + scaleIn(spring(0.62f, 380f), 0.7f) else slideInVertically { -it }) + fadeIn(), exit = slideOutVertically { -it } + fadeOut(),
        ) {
            var dx by remember(said?.id) { androidx.compose.runtime.mutableFloatStateOf(0f) }
            Row(
                Modifier.padding(horizontal = 24.dp)
                    .then(if (!fancy) Modifier else Modifier.graphicsLayer { translationX = dx; alpha = 1f - (kotlin.math.abs(dx) / 500f).coerceIn(0f, 0.8f) }.pointerInput(said?.id) {
                        detectDragGestures(onDragEnd = { if (kotlin.math.abs(dx) > 90.dp.toPx()) Overlay.toast = null else dx = 0f }) { ch, d -> ch.consume(); if (d.y < -12f) Overlay.toast = null; dx += d.x }
                    })
                    .glass(com.kyant.shapes.Capsule(), tint = PanelTint.copy(alpha = 0.6f), blur = 10.dp).iris(com.kyant.shapes.Capsule())
                    // First a drop with the icon in it, then as wide as its words.
                    .then(if (fancy) Modifier.animateContentSize(spring(0.62f, 330f)) else Modifier)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val icon = said?.icon
                if (fancy) {
                    if (icon == R.drawable.ic_check) com.mouara.music.ui.alive.CheckMark(c.text, 18.dp)
                    else Icon(painterResource(icon ?: R.drawable.ic_droplet), null, tint = c.text, modifier = Modifier.size(18.dp))
                }
                var wide by remember(said?.id) { mutableStateOf(!fancy || !Fx.moves) }
                LaunchedEffect(said?.id) { delay(150); wide = true }
                if (fancy && wide) Spacer(Modifier.width(10.dp))
                if (wide) Text(said?.text.orEmpty(), style = M.t.callout, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (wide) said?.action?.let { label ->
                    Spacer(Modifier.width(14.dp))
                    Text(label, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.accent, modifier = Modifier.pressable({ said?.onAction?.invoke(); Overlay.toast = null }))
                }
            }
        }
    }
}

/** A sheet follows the finger down, and closes when it was pulled far or thrown. */
private class SheetPull {
    var y by androidx.compose.runtime.mutableFloatStateOf(0f)

    fun connection(scope: CoroutineScope, dismiss: () -> Unit) = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (y <= 0f || available.y >= 0f) return Offset.Zero
            val take = available.y.coerceAtLeast(-y); y += take
            return Offset(0f, take)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
            y += available.y
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (y <= 0f) return Velocity.Zero
            if (y > 420f || available.y > 1400f) dismiss()
            else scope.launch { animate(y, 0f, animationSpec = spring(0.75f, 420f)) { v, _ -> y = v } }
            return available
        }
    }
}

/** Items of a menu that opens come in one after another. */
class Arrivals { internal var n = 0; internal val since = android.os.SystemClock.uptimeMillis() }
val LocalArrivals = androidx.compose.runtime.compositionLocalOf<Arrivals?> { null }

@Composable
private fun rememberArrivals(): Arrivals? { val on = Fx.on(Fx.menuStagger); return remember(on) { if (on) Arrivals() else null } }

/** The place of this item in the row of arrivals; what comes later (a changed list) is there at once. */
@Composable
private fun Modifier.arrives(): Modifier {
    val all = LocalArrivals.current ?: return this
    val a = remember(all) { androidx.compose.animation.core.Animatable(if (android.os.SystemClock.uptimeMillis() - all.since < 400) 0f else 1f) }
    LaunchedEffect(all) { if (a.value < 1f) { delay(18L * (all.n++).coerceAtMost(14)); a.animateTo(1f, spring(0.8f, 380f)) } }
    return graphicsLayer { val v = a.value; alpha = v.coerceIn(0f, 1f); translationY = (1f - v) * 16.dp.toPx() }
}

// ---------------------------------------------------------------- menu building blocks

@Composable
fun SheetTitle(text: String, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(text, style = M.t.title3, color = M.c.text)
        if (subtitle != null) Text(subtitle, style = M.t.subhead, color = M.c.text2)
    }
}

@Composable
fun MenuSection(title: String) {
    Text(title, style = M.t.footnote, color = M.c.text2, modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 4.dp))
}

@Composable
fun MenuDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp).height(0.8.dp).background(M.c.line))
}

@Composable
fun MenuItem(label: String, icon: Int?, value: String? = null, tint: Color = M.c.text, danger: Boolean = false, onClick: () -> Unit) {
    val c = M.c
    Row(
        Modifier.fillMaxWidth().arrives().clickable(onClick = { com.mouara.music.core.TouchSound.play(); onClick() }).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // What it does stands in front, whether it is chosen behind.
        if (icon != null && icon != R.drawable.ic_check) { Icon(painterResource(icon), null, tint = if (danger) c.danger else tint, modifier = Modifier.size(21.dp)); Spacer(Modifier.width(15.dp)) }
        Text(label, style = M.t.body.copy(fontWeight = FontWeight.Medium), color = if (danger) c.danger else c.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (value != null) Text(value, style = M.t.subhead, color = c.text2, modifier = Modifier.padding(start = 10.dp))
        if (icon == R.drawable.ic_check) com.mouara.music.ui.alive.CheckMark(tint, 21.dp)
    }
}

data class QuickAction(val icon: Int, val label: String, val onClick: () -> Unit)

@Composable
fun MenuQuickActions(actions: List<QuickAction>) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        actions.forEach { a ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp)) {
                com.mouara.music.ui.glass.Gem(a.icon, Modifier.pressable(a.onClick), size = 54.dp, contentDescription = a.label)
                Spacer(Modifier.height(6.dp))
                Text(a.label, style = M.t.caption, color = M.c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun MenuHeader(title: String, subtitle: String, art: String?, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(art, Modifier.size(50.dp), CircleShape, hdSize = 226)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = M.t.headline.copy(fontWeight = FontWeight.SemiBold), color = M.c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = M.t.subhead, color = M.c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** Shape for sheets that hug the bottom edge. */
val SheetShape = UnevenRoundedRectangle(30.dp, 30.dp, 0.dp, 0.dp)
