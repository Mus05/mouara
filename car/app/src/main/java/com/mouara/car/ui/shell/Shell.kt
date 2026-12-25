package com.mouara.car.ui.shell

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.mouara.car.R
import com.mouara.car.core.Prefs
import com.mouara.car.core.tr
import com.mouara.car.data.Library
import com.mouara.car.playback.NowPlaying
import com.mouara.car.playback.PlayerConn
import com.mouara.car.ui.car.DriveMode
import com.mouara.car.ui.components.Artwork
import com.mouara.car.ui.components.OverlayHost
import com.mouara.car.ui.components.pressable
import com.mouara.car.ui.glass.glass
import com.mouara.car.ui.nav.Nav
import com.mouara.car.ui.nav.Route
import com.mouara.car.ui.nav.Tab
import com.mouara.car.ui.player.NowPlayingScreen
import com.mouara.car.ui.screens.RouteContent
import com.mouara.car.ui.theme.M
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.Date

/**
 * Mouara Car shell.
 *
 * Landscape (every head unit): a navigation rail on one side, the screen in the middle and a fixed player
 * dock along the bottom. Nothing floats over the content, so nothing has to be blurred and the screens
 * never need to leave room for chrome. Portrait units get the dock above a bottom tab row.
 * Touch targets are at least 64 dp; text is scaled up by Prefs.carTextScale.
 */

/** Space screens must leave at the bottom. The dock no longer covers content, so only a margin. */
val LocalChromePadding = compositionLocalOf { 20.dp }

/** True in landscape / wide windows. Always true on a landscape head unit. */
val LocalWide = compositionLocalOf { true }

/** Kept for screens written for the phone app; the car chrome never collapses. */
object Chrome {
    var collapsed by mutableStateOf(false)
}

private val tabs = listOf(Tab.Home, Tab.Explore, Tab.Radio, Tab.Library, Tab.Search)

fun tabIcon(t: Tab, selected: Boolean) = when (t) {
    Tab.Home -> if (selected) R.drawable.io_home else R.drawable.io_home_outline
    Tab.Explore -> if (selected) R.drawable.io_grid else R.drawable.io_grid_outline
    Tab.Radio -> if (selected) R.drawable.io_radio else R.drawable.io_radio_outline
    Tab.Library -> if (selected) R.drawable.io_library else R.drawable.io_library_outline
    Tab.Search -> if (selected) R.drawable.io_search else R.drawable.io_search_outline
}

fun tabLabel(t: Tab) = when (t) {
    Tab.Home -> tr("Utama", "Home")
    Tab.Explore -> tr("Teroka", "Explore")
    Tab.Radio -> "Radio"
    Tab.Library -> tr("Pustaka", "Library")
    Tab.Search -> tr("Cari", "Search")
}

/** Opens the big-button driving view. */
object Drive {
    var open by mutableStateOf(false)
}

@Composable
fun MainShell() {
    val c = M.c
    val conf = LocalConfiguration.current
    val wide = conf.screenWidthDp >= conf.screenHeightDp || conf.screenWidthDp >= 720
    val scale by Prefs.carTextScale.flow.collectAsState()
    val railRight by Prefs.carRail.flow.collectAsState()
    val base = LocalDensity.current

    // "Start in drive mode": open it once the restored queue has a song (restoring is asynchronous).
    LaunchedEffect(Unit) {
        if (Prefs.carDriveMode.value) { NowPlaying.song.first { it != null }; Drive.open = true }
    }
    BackHandler(enabled = Drive.open || Nav.depth > 1 || Nav.playerOpen || Nav.tab != Tab.Home) {
        if (Drive.open) Drive.open = false else Nav.pop()
    }

    CompositionLocalProvider(
        LocalDensity provides Density(base.density, base.fontScale * scale.coerceIn(0.9f, 1.4f)),
        LocalWide provides wide,
    ) {
        Box(Modifier.fillMaxSize().background(c.bg)) {
            if (wide) {
                // Screens pad themselves below the status bar (as on the phone), so only the rail and the
                // dock take the system bar insets here.
                Row(Modifier.fillMaxSize()) {
                    if (railRight != "right") Rail()
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Box(Modifier.weight(1f).fillMaxWidth()) { ScreenHost() }
                        Dock(Modifier.navigationBarsPadding().padding(start = if (railRight == "right") 12.dp else 4.dp, end = if (railRight == "right") 4.dp else 12.dp, bottom = 10.dp, top = 6.dp))
                    }
                    if (railRight == "right") Rail()
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { ScreenHost() }
                    Dock(Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    BottomTabs()
                }
            }
            PlayerHost()
            AnimatedVisibility(Drive.open, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
                DriveMode(onClose = { Drive.open = false })
            }
            OverlayHost()
        }
    }
}

@Composable
private fun ScreenHost() {
    val holder = rememberSaveableStateHolder()
    // Short cross-fades only: sliding whole screens costs frames on slow head units.
    AnimatedContent(
        targetState = Triple(Nav.tab, Nav.current, Nav.depth),
        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(90)) },
        label = "screens",
    ) { (tab, route, depth) ->
        holder.SaveableStateProvider("${tab.name}/$depth/${route.hashCode()}") {
            Box(Modifier.fillMaxSize().background(M.c.bg)) { RouteContent(route) }
        }
    }
}

// ---------------------------------------------------------------- Rail

private fun inSettings() = Nav.current is Route.Settings || Nav.current is Route.SettingsPage

@Composable
private fun Rail() {
    val c = M.c
    Column(
        Modifier.width(104.dp).fillMaxHeight().systemBarsPadding().padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Clock()
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEach { t ->
                val sel = Nav.tab == t && !inSettings()
                RailItem(tabIcon(t, sel), tabLabel(t), sel) { Nav.select(t) }
            }
        }
        RailItem(R.drawable.ic_steering_wheel, tr("Memandu", "Drive"), false) { Drive.open = true }
        RailItem(R.drawable.ic_settings, tr("Tetapan", "Settings"), inSettings()) { if (!inSettings()) Nav.push(Route.Settings) }
    }
}

@Composable
private fun RailItem(icon: Int, label: String, selected: Boolean, onClick: () -> Unit) {
    val c = M.c
    val bg by animateColorAsState(if (selected) c.accent.copy(alpha = 0.16f) else Color.Transparent, tween(160), label = "rail")
    Column(
        Modifier.width(88.dp).height(70.dp).clip(RoundedRectangle(20.dp)).background(bg).pressable(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), label, tint = if (selected) c.accent else c.text2, modifier = Modifier.size(27.dp))
        Spacer(Modifier.height(4.dp))
        Text(
            label, style = M.t.caption2.copy(fontSize = 11.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold),
            color = if (selected) c.accent else c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Clock() {
    val ctx = LocalContext.current
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(10_000L - now % 10_000L) } }
    val fmt = remember { DateFormat.getTimeFormat(ctx) }
    Text(
        fmt.format(Date(now)).replace(" AM", "").replace(" PM", "").replace(" am", "").replace(" pm", ""),
        style = M.t.title3.copy(fontWeight = FontWeight.Bold), color = M.c.text, textAlign = TextAlign.Center,
    )
}

@Composable
private fun BottomTabs() {
    val c = M.c
    Row(Modifier.fillMaxWidth().navigationBarsPadding().height(72.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        (tabs + null).forEach { t ->
            val sel = if (t == null) inSettings() else Nav.tab == t && !inSettings()
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedRectangle(18.dp)).pressable({
                    if (t == null) { if (!inSettings()) Nav.push(Route.Settings) } else Nav.select(t)
                }),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painterResource(if (t == null) R.drawable.ic_settings else tabIcon(t, sel)), null,
                    tint = if (sel) c.accent else c.text2, modifier = Modifier.size(25.dp),
                )
                Text(if (t == null) tr("Tetapan", "Settings") else tabLabel(t), style = M.t.caption2, color = if (sel) c.accent else c.text2, maxLines = 1)
            }
        }
    }
}

// ---------------------------------------------------------------- Dock

/**
 * The fixed player dock: artwork, title, the three big transport buttons, like, lyrics and queue.
 * Swipe sideways to skip; tap the artwork/title to open the full player.
 */
@Composable
fun Dock(modifier: Modifier = Modifier) {
    val c = M.c
    val song by NowPlaying.song.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    val pos by NowPlaying.position.collectAsState()
    val dur by NowPlaying.duration.collectAsState()
    val lib by Library.data.collectAsState()
    val s = song
    var drag by remember { mutableStateOf(0f) }
    Box(
        modifier.fillMaxWidth().height(88.dp)
            .glass(RoundedRectangle(26.dp), tint = c.accent.copy(alpha = 0.10f))
            .pointerInput(s?.id) {
                detectHorizontalDragGestures(onDragEnd = {
                    if (drag < -140) PlayerConn.next() else if (drag > 140) PlayerConn.prev()
                    drag = 0f
                }) { _, d -> drag += d }
            },
    ) {
        if (s != null && dur > 0) Box(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 24.dp, vertical = 5.dp)
                .fillMaxWidth((pos.toFloat() / dur).coerceIn(0f, 1f)).height(3.dp).clip(CircleShape).background(c.accent),
        )
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedRectangle(18.dp)).pressable({ if (s != null) Nav.playerOpen = true }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (s != null) Artwork(s.thumbnail, Modifier.size(64.dp), RoundedRectangle(14.dp), hdSize = 226)
                else Box(Modifier.size(64.dp).clip(RoundedRectangle(14.dp)).background(c.chip), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.io_musical_notes), null, tint = c.text3, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        s?.title ?: tr("Tiada lagu dimainkan", "Nothing playing"),
                        style = M.t.headline.copy(fontWeight = FontWeight.Bold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        s?.artistText ?: tr("Pilih lagu, album atau radio", "Pick a song, album or radio"),
                        style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            if (s != null) {
                val liked = lib.likedAt.containsKey(s.id)
                DockButton(if (liked) R.drawable.io_heart else R.drawable.ic_heart, if (liked) c.accent else c.text, 56.dp, 26.dp) { Library.toggleLike(s) }
            }
            DockButton(R.drawable.io_play_skip_back, c.text, 64.dp, 30.dp) { PlayerConn.prev() }
            Box(
                Modifier.padding(horizontal = 4.dp).size(68.dp).clip(CircleShape).background(c.accent).pressable({ PlayerConn.toggle() }),
                contentAlignment = Alignment.Center,
            ) {
                if (buffering && !playing && s != null) CircularProgressIndicator(color = c.onAccent, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
                else Icon(
                    painterResource(if (playing && s != null) R.drawable.io_pause else R.drawable.io_play), tr("Main / jeda", "Play / pause"), tint = c.onAccent,
                    modifier = Modifier.size(30.dp).graphicsLayer { translationX = if (playing && s != null) 0f else 2f },
                )
            }
            DockButton(R.drawable.io_play_skip_forward, c.text, 64.dp, 30.dp) { PlayerConn.next() }
            if (s != null) {
                DockButton(R.drawable.ic_mic_vocal, c.text, 56.dp, 24.dp) { Nav.queueOpen = false; Nav.lyricsOpen = true; Nav.playerOpen = true }
                DockButton(R.drawable.ic_list_music, c.text, 56.dp, 24.dp) { Nav.lyricsOpen = false; Nav.queueOpen = true; Nav.playerOpen = true }
            } else {
                DockButton(R.drawable.ic_audio_lines, c.text, 56.dp, 24.dp) { Nav.push(Route.Identify) }
            }
        }
    }
}

@Composable
private fun DockButton(icon: Int, tint: Color, size: Dp, iconSize: Dp, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).pressable(onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** Old name kept for any screen that still shows the compact player. */
@Composable
fun MiniPlayer(modifier: Modifier = Modifier, compact: Boolean = false) = Dock(modifier)

@Composable
private fun PlayerHost() {
    AnimatedVisibility(
        Nav.playerOpen,
        enter = slideInVertically(tween(240)) { it / 6 } + fadeIn(tween(180)),
        exit = slideOutVertically(tween(200)) { it / 6 } + fadeOut(tween(160)),
    ) {
        NowPlayingScreen(onClose = { Nav.playerOpen = false })
    }
}

/** Bottom padding every scrolling screen should add. */
@Composable
fun bottomPad(extra: Dp = 0.dp): PaddingValues = PaddingValues(bottom = LocalChromePadding.current + extra)
