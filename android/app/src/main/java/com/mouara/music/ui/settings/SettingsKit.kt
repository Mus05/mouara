package com.mouara.music.ui.settings

import com.mouara.music.ui.glass.pane
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Pref
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.LocalBackdrop
import com.mouara.music.ui.glass.kit.LiquidSlider
import com.mouara.music.ui.glass.kit.LiquidToggle
import com.mouara.music.ui.theme.M

/** A white rounded card holding rows, like the iOS-styled reference. */
@Composable
fun SGroup(content: @Composable () -> Unit) {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().pane(RoundedRectangle(28.dp)),
    ) { content() }
}

@Composable
fun SLabel(text: String) {
    Text(text, style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = M.c.text2, modifier = Modifier.padding(start = 32.dp, top = 18.dp, bottom = 4.dp))
}

@Composable
fun SDivider() = Box(Modifier.padding(start = 66.dp).fillMaxWidth().height(0.6.dp).background(M.c.line))

@Composable
fun SRow(
    icon: Int?,
    title: String,
    subtitle: String? = null,
    chevron: Boolean = true,
    danger: Boolean = false,
    divider: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = M.c
    Column(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.pressable(onClick) else Modifier)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                com.mouara.music.ui.glass.Gem(icon, color = if (danger) c.danger else androidx.compose.ui.graphics.Color.Unspecified)
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = M.t.headline.copy(fontWeight = FontWeight.Medium), color = if (danger) c.danger else c.text)
                if (subtitle != null) Text(subtitle, style = M.t.subhead, color = c.text2)
            }
            if (trailing != null) { Spacer(Modifier.width(12.dp)); trailing() }
            else if (chevron && onClick != null) Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.size(20.dp))
        }
        if (divider) SDivider()
    }
}

@Composable
fun SToggle(icon: Int?, title: String, pref: Pref<Boolean>, subtitle: String? = null, divider: Boolean = true, onChange: (Boolean) -> Unit = {}) {
    com.mouara.music.core.Changes.names[pref.key] = title
    val v by pref.flow.collectAsState()
    SRow(icon, title, subtitle, chevron = false, divider = divider, trailing = {
        LiquidToggle(
            selected = { v }, onSelect = { if (it != pref.value) com.mouara.music.core.Haptic.tick(); pref.value = it; onChange(it) }, backdrop = LocalBackdrop.current,
            accent = if (M.c.dark) androidx.compose.ui.graphics.Color(0xFF30D158) else androidx.compose.ui.graphics.Color(0xFF1C1C1E),
            light = !M.c.dark,
        )
    }, onClick = { com.mouara.music.core.Haptic.tick(); pref.value = !v; onChange(!v) })
}

@Composable
fun SSlider(
    icon: Int?, title: String, value: Float, range: ClosedFloatingPointRange<Float>, label: (Float) -> String,
    divider: Boolean = true, onChange: (Float) -> Unit,
) {
    var cur by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.Top) {
            if (icon != null) {
                com.mouara.music.ui.glass.Gem(icon, Modifier.padding(top = 2.dp))
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = M.t.headline.copy(fontWeight = FontWeight.Medium), color = M.c.text)
                Text(label(cur), style = M.t.subhead, color = M.c.text2)
                LiquidSlider(
                    value = { cur }, onValueChange = { cur = it; onChange(it) }, valueRange = range, visibilityThreshold = 0.001f,
                    backdrop = LocalBackdrop.current, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    accent = if (M.c.dark) M.c.text else androidx.compose.ui.graphics.Color(0xFF1C1C1E), light = !M.c.dark,
                )
            }
        }
        if (divider) SDivider()
    }
}

@Composable
fun SIntSlider(icon: Int?, title: String, pref: Pref<Int>, range: IntRange, unit: String = "", labelOf: ((Int) -> String)? = null, divider: Boolean = true, onChange: (Int) -> Unit = {}) {
    com.mouara.music.core.Changes.names[pref.key] = title
    val v by pref.flow.collectAsState()
    SSlider(icon, title, v.toFloat(), range.first.toFloat()..range.last.toFloat(), { f -> labelOf?.invoke(f.toInt()) ?: "${f.toInt()}$unit" }, divider) {
        val i = it.toInt(); if (i != pref.value) { pref.value = i; onChange(i) }
    }
}

@Composable
fun <T> SChoice(icon: Int?, title: String, pref: Pref<T>, options: List<Pair<T, String>>, divider: Boolean = true, onChange: (T) -> Unit = {}) {
    com.mouara.music.core.Changes.names[pref.key] = title; options.forEach { (v, n) -> com.mouara.music.core.Changes.values[pref.key to v.toString()] = n }
    val v by pref.flow.collectAsState()
    SRow(icon, title, options.firstOrNull { it.first == v }?.second ?: v.toString(), divider = divider) {
        Overlay.choose(title, options, v) { pref.value = it; onChange(it) }
    }
}

fun LazyListScope.sItem(key: String, content: @Composable () -> Unit) = item(key = key) { content() }
