package com.mouara.music.ui.screens

import com.mouara.music.core.now
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.shell.LocalChromePadding
import com.mouara.music.ui.shell.restOnChrome
import com.mouara.music.yt.YouTube

/** Home (HomeStage.kt), held upright or lying on its side. */
@Composable
fun HomeScreen() {
    if (com.mouara.music.ui.shell.LocalDesk.current) { HomeDesk(); return }
    Box(Modifier.fillMaxSize()) { HomeStage(); HomeFabs() }
}

/** Floating glass actions (recognise music, shuffle), for those who switched them on. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.HomeFabs() {
        if (com.mouara.music.core.Fx.homeFab.now()) Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = LocalChromePadding.current + 6.dp).restOnChrome(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassIconButton(R.drawable.ic_steering_wheel, { com.mouara.music.drive.Drive.start() }, Modifier.popsIn(0), size = 54.dp, iconSize = 24.dp, contentDescription = tr("Mod memandu", "Driving mode"))
            GlassIconButton(R.drawable.ic_mic, { Nav.push(Route.Identify) }, Modifier.popsIn(1), size = 54.dp, iconSize = 22.dp, contentDescription = tr("Kenal lagu", "Identify a song"))
            GlassIconButton(R.drawable.ic_shuffle, {
                val liked = Library.data.value.liked
                val pool = liked.ifEmpty { Library.recentSongs(40) }
                if (pool.isNotEmpty()) PlayerConn.play(pool.shuffled(), 0, from = tr("Rawak", "Shuffle"))
            }, Modifier.popsIn(2), size = 54.dp, iconSize = 22.dp, contentDescription = tr("Main rawak", "Shuffle play"))
        }
}

/** The floating buttons rise one after another, once each time the app is opened. */
@Composable
private fun Modifier.popsIn(i: Int): Modifier {
    if (!com.mouara.music.core.Fx.on(com.mouara.music.core.Fx.fabIn)) return this
    val first = remember { com.mouara.music.ui.alive.Reveal.seen.add("fab$i") }
    val a = remember { androidx.compose.animation.core.Animatable(if (first) 0f else 1f) }
    LaunchedEffect(Unit) { if (a.value < 1f) { kotlinx.coroutines.delay(350L + 110L * (2 - i)); a.animateTo(1f, androidx.compose.animation.core.spring(0.55f, 320f)) } }
    return graphicsLayer { val v = a.value; scaleX = v.coerceAtLeast(0.01f); scaleY = scaleX; alpha = v.coerceIn(0f, 1f); translationY = (1f - v) * 30.dp.toPx() }
}

/** The parts of Home that can be left out (Settings, Appearance). */
val homeParts get() = listOf(
    "greet" to tr("Sapaan", "Greeting"), "quick" to tr("Pilihan pantas", "Quick picks"), "mixes" to tr("Dicipta untuk kau", "Made for you"),
    "vibes" to tr("Rasa hari ini", "Today's vibe"), "chips" to tr("Cip penapis", "Filter chips"), "keep" to tr("Teruskan", "Keep going"),
    "pins" to tr("Disemat", "Pinned"), "shelves" to tr("Cadangan YouTube Music", "From YouTube Music"),
)

private val homeUsual = listOf("greet", "keep", "pins", "quick", "mixes", "vibes", "chips", "shelves")
/** The parts of Home as arranged; what the arrangement does not know yet stands where it always did. */
fun homeOrder(s: String): List<String> {
    val out = s.split(',').filter { it in homeUsual }.distinct().toMutableList(); if (out.isEmpty()) return homeUsual
    homeUsual.forEachIndexed { i, k -> if (k !in out) out.add(i.coerceAtMost(out.size), k) }
    return out
}

