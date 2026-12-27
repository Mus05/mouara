package com.mouara.music.ui.settings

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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mouara.music.R
import com.mouara.music.core.Pref
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.LocalBackdrop
import com.mouara.music.ui.glass.kit.LiquidSlider
import com.mouara.music.ui.glass.kit.LiquidToggle
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.card
import com.mouara.music.ui.theme.figures

/** One stone panel holding rows. */
@Composable
fun SGroup(content: @Composable () -> Unit) {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().card(),
    ) { content() }
}

@Composable
fun SLabel(text: String) {
    Text(text, style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = M.c.text2, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 6.dp))
}

@Composable
fun SDivider() = Box(Modifier.padding(start = 56.dp).fillMaxWidth().height(0.6.dp).background(M.c.line))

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
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(painterResource(icon), null, tint = if (danger) c.danger else c.text2, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = M.t.body, color = if (danger) c.danger else c.text)
                if (subtitle != null) Text(subtitle, style = M.t.footnote, color = c.text2, modifier = Modifier.padding(top = 1.dp))
            }
            if (trailing != null) trailing()
            else if (chevron && onClick != null) Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.size(17.dp))
        }
        if (divider) SDivider()
    }
}

@Composable
fun SToggle(icon: Int?, title: String, pref: Pref<Boolean>, subtitle: String? = null, divider: Boolean = true, onChange: (Boolean) -> Unit = {}) {
    val v by pref.flow.collectAsState()
    SRow(icon, title, subtitle, chevron = false, divider = divider, trailing = {
        LiquidToggle(
            selected = { v }, onSelect = { pref.value = it; onChange(it) }, backdrop = LocalBackdrop.current,
            accent = M.c.accent, light = !M.c.dark, thumb = M.c.onAccent,
        )
    }, onClick = { pref.value = !v; onChange(!v) })
}

@Composable
fun SSlider(
    icon: Int?, title: String, value: Float, range: ClosedFloatingPointRange<Float>, label: (Float) -> String,
    divider: Boolean = true, onChange: (Float) -> Unit,
) {
    var cur by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp), verticalAlignment = Alignment.Top) {
            if (icon != null) {
                Icon(painterResource(icon), null, tint = M.c.text2, modifier = Modifier.padding(top = 2.dp).size(20.dp))
                Spacer(Modifier.width(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = M.t.body, color = M.c.text, modifier = Modifier.weight(1f))
                    if (label(cur).length <= 12) Text(label(cur), style = M.t.subhead.figures(), color = M.c.text2, modifier = Modifier.padding(start = 12.dp))
                }
                if (label(cur).length > 12) Text(label(cur), style = M.t.footnote, color = M.c.text2, modifier = Modifier.padding(top = 1.dp))
                LiquidSlider(
                    value = { cur }, onValueChange = { cur = it; onChange(it) }, valueRange = range, visibilityThreshold = 0.001f,
                    backdrop = LocalBackdrop.current, modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp),
                    accent = M.c.accent, light = !M.c.dark,
                )
            }
        }
        if (divider) SDivider()
    }
}

@Composable
fun SIntSlider(icon: Int?, title: String, pref: Pref<Int>, range: IntRange, unit: String = "", labelOf: ((Int) -> String)? = null, divider: Boolean = true, onChange: (Int) -> Unit = {}) {
    val v by pref.flow.collectAsState()
    SSlider(icon, title, v.toFloat(), range.first.toFloat()..range.last.toFloat(), { f -> labelOf?.invoke(f.toInt()) ?: "${f.toInt()}$unit" }, divider) {
        val i = it.toInt(); if (i != pref.value) { pref.value = i; onChange(i) }
    }
}

@Composable
fun <T> SChoice(icon: Int?, title: String, pref: Pref<T>, options: List<Pair<T, String>>, divider: Boolean = true, onChange: (T) -> Unit = {}) {
    val v by pref.flow.collectAsState()
    SRow(icon, title, options.firstOrNull { it.first == v }?.second ?: v.toString(), divider = divider) {
        Overlay.choose(title, options, v) { pref.value = it; onChange(it) }
    }
}

fun LazyListScope.sItem(key: String, content: @Composable () -> Unit) = item(key = key) { content() }
