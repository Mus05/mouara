package com.mouara.music

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mouara.music.core.MediaKeys
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.components.rememberAppIconPainter
import com.mouara.music.ui.shell.MiniPlayerWindow
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.mouara.music.core.AppDirs
import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.BackDispatcher
import com.mouara.music.ui.Configuration
import com.mouara.music.ui.LocalConfiguration
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import kotlinx.coroutines.flow.debounce
import okio.Path.Companion.toOkioPath

/** Raised with every version that has something to tell ("What's new"). */
private const val NEWS = 33

fun main() {
    App.init()
    SingletonImageLoader.setSafe { ctx ->
        ImageLoader.Builder(ctx)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { Net.okHttp })) }
            .crossfade(true)
            .memoryCache { MemoryCache.Builder().maxSizeBytes(160L * 1024 * 1024).build() }
            .diskCache { DiskCache.Builder().directory(AppDirs.cache.resolve("images").toOkioPath()).maxSizeBytes(300L * 1024 * 1024).build() }
            .build()
    }
    PlayerConn.init()
    Nav.startAt(when (Prefs.startTab.value) { "explore" -> Tab.Explore; "radio" -> Tab.Radio; "library" -> Tab.Library; else -> Tab.Home })

    application {
        var mainVisible by remember { mutableStateOf(true) }
        var quietFrom by remember { mutableStateOf(0.35f) }
        val mediaKeys by Prefs.mediaKeys.flow.collectAsState()
        val playing by NowPlaying.playing.collectAsState()
        val song by NowPlaying.song.collectAsState()
        val mini by Prefs.miniPlayer.flow.collectAsState()
        val icon = rememberAppIconPainter()

        fun quit() {
            MediaKeys.stop(); com.mouara.music.remote.RemoteServer.stop(); PlayerConn.shutdown()
            // A native browser window can keep the JVM alive; make sure Mouara really goes away.
            Thread { Thread.sleep(2500); Runtime.getRuntime().halt(0) }.apply { isDaemon = true }.start()
            exitApplication()
        }

        LaunchedEffect(Unit) { com.mouara.music.core.Updater.quit = { quit() } }
        LaunchedEffect(mediaKeys) {
            if (mediaKeys) MediaKeys.start({ PlayerConn.toggle() }, { PlayerConn.next() }, { PlayerConn.prev() }, { PlayerConn.pause() })
            else MediaKeys.stop()
        }

        // Tray icon: the way back when the window was closed with music still playing.
        Tray(
            icon = icon,
            state = com.mouara.music.core.Notes.tray,
            tooltip = song?.let { "${it.title} — ${it.artistText}" } ?: "Mouara",
            onAction = { mainVisible = true },
            menu = {
                Item(tr("Buka Mouara", "Open Mouara")) { mainVisible = true }
                Separator()
                Item(if (playing) tr("Jeda", "Pause") else tr("Main", "Play"), enabled = song != null) { PlayerConn.toggle() }
                Item(tr("Seterusnya", "Next"), enabled = song != null) { PlayerConn.next() }
                Item(tr("Sebelumnya", "Previous"), enabled = song != null) { PlayerConn.prev() }
                Separator()
                // What a long press on the phone's app icon offers.
                Item(tr("Cari", "Search")) { mainVisible = true; Nav.playerOpen = false; Nav.select(Tab.Search) }
                Item(tr("Kenal lagu", "Identify a song")) { mainVisible = true; Nav.playerOpen = false; if (Nav.current != com.mouara.music.ui.nav.Route.Identify) Nav.push(com.mouara.music.ui.nav.Route.Identify) }
                Item(tr("Rawak lagu disukai", "Shuffle liked songs")) {
                    val l = com.mouara.music.data.Library.data.value.liked
                    if (l.isEmpty()) { mainVisible = true; com.mouara.music.ui.components.Overlay.toast(tr("Belum ada lagu disukai", "No liked songs yet"), R.drawable.ic_heart) }
                    else PlayerConn.play(l, 0, shuffle = true, from = tr("Lagu disukai", "Liked songs"))
                }
                Separator()
                CheckboxItem(tr("Pemain mini", "Mini player"), mini) { Prefs.miniPlayer.value = it }
                Separator()
                Item(tr("Keluar", "Quit")) { quit() }
            },
        )

        MiniPlayerWindow(onShowMain = { mainVisible = true })
        com.mouara.music.ui.player.VideoWindowHost()

        val state = rememberWindowState(
            placement = if (Prefs.winMax.value) WindowPlacement.Maximized else WindowPlacement.Floating,
            position = WindowPosition.PlatformDefault,
            size = run {
                // Never open larger than the usable screen (taskbar excluded).
                val usable = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
                DpSize(Prefs.winW.value.coerceIn(480, maxOf(480, usable.width)).dp, Prefs.winH.value.coerceIn(560, maxOf(560, usable.height)).dp)
            },
        )
        LaunchedEffect(state) {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            snapshotFlow { Triple(state.size, state.placement, 0) }.debounce(500).collect { (size, placement) ->
                Prefs.winMax.value = placement == WindowPlacement.Maximized
                if (placement == WindowPlacement.Floating) { Prefs.winW.value = size.width.value.toInt(); Prefs.winH.value = size.height.value.toInt() }
            }
        }
        Window(
            // Closing keeps the music going in the tray (when chosen in Settings and something is playing).
            onCloseRequest = { if (Prefs.closeToTray.value && NowPlaying.playing.value) mainVisible = false else quit() },
            state = state,
            visible = mainVisible,
            title = "Mouara",
            icon = icon,
            // These reach the window only when no text field took them, so typing a search is never interrupted.
            onKeyEvent = { e ->
                if (e.type != KeyEventType.KeyDown || NowPlaying.song.value == null) false
                else when {
                    e.key == Key.Spacebar -> { PlayerConn.toggle(); true }
                    e.isShiftPressed && e.key == Key.DirectionRight -> { PlayerConn.seekBy(com.mouara.music.core.Fx.jumpSecs.value * 1000L); true }
                    e.isShiftPressed && e.key == Key.DirectionLeft -> { PlayerConn.seekBy(-com.mouara.music.core.Fx.jumpSecs.value * 1000L); true }
                    else -> false
                }
            },
            onPreviewKeyEvent = { e ->
                if (e.type != KeyEventType.KeyDown) false
                else when {
                    e.key == Key.Escape -> BackDispatcher.back()
                    e.isAltPressed && e.key == Key.DirectionLeft -> BackDispatcher.back()
                    e.isCtrlPressed && e.key == Key.DirectionRight -> { PlayerConn.next(); true }
                    e.isCtrlPressed && e.key == Key.DirectionLeft -> { PlayerConn.prev(); true }
                    e.isCtrlPressed && e.key == Key.DirectionUp -> { PlayerConn.setVolume(Prefs.volume.value + 0.05f); true }
                    e.isCtrlPressed && e.key == Key.DirectionDown -> { PlayerConn.setVolume(Prefs.volume.value - 0.05f); true }
                    e.isCtrlPressed && e.key == Key.F -> { Nav.playerOpen = false; Nav.select(Tab.Search); true }
                    e.isCtrlPressed && e.key == Key.M -> { if (Prefs.volume.value > 0.001f) { quietFrom = Prefs.volume.value; PlayerConn.setVolume(0f) } else PlayerConn.setVolume(quietFrom); true }
                    e.isCtrlPressed && e.key == Key.L -> { PlayerConn.toggleLike(); true }
                    e.key == Key.F5 -> com.mouara.music.ui.alive.Refresh.now()
                    e.key == Key.MediaPlayPause -> { PlayerConn.toggle(); true }
                    e.key == Key.MediaNext -> { PlayerConn.next(); true }
                    e.key == Key.MediaPrevious -> { PlayerConn.prev(); true }
                    else -> false
                }
            },
        ) {
            window.minimumSize = if (System.getProperty("mouara.script") != null) java.awt.Dimension(320, 300) else java.awt.Dimension(480, 560)
            // Before anything is drawn, so the very first animation already runs at the chosen pace.
            com.mouara.music.core.Pace.Here()
            LaunchedEffect(Unit) { DevHooks.start(window) }
            androidx.compose.runtime.DisposableEffect(window) {
                val l = object : java.awt.event.WindowAdapter() { override fun windowActivated(e: java.awt.event.WindowEvent?) { Thread { com.mouara.music.core.Phone.read() }.apply { isDaemon = true }.start() } }
                window.addWindowListener(l); onDispose { window.removeWindowListener(l) }
            }
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(20_000); com.mouara.music.backup.Backup.weekly() }
            LaunchedEffect(Unit) {
                // Once after the update; somebody who has just installed Mouara has no "before" to compare with.
                if (com.mouara.music.core.Fx.newsSeen.value >= NEWS || System.getProperty("mouara.script") != null) return@LaunchedEffect
                kotlinx.coroutines.delay(3500)
                val d = com.mouara.music.data.Library.data.value
                val overlay = com.mouara.music.ui.components.Overlay
                if (d.history.isNotEmpty() || d.liked.isNotEmpty()) { if (Nav.playerOpen || overlay.entries.isNotEmpty()) return@LaunchedEffect; com.mouara.music.ui.settings.newsSheet() }
                com.mouara.music.core.Fx.newsSeen.value = NEWS
            }
            LaunchedEffect(Unit) {
                if (System.getProperty("mouara.script") != null) return@LaunchedEffect
                kotlinx.coroutines.delay(6000)
                val r = com.mouara.music.core.Updater.autoCheck() ?: return@LaunchedEffect
                // Never a sheet over the player or something the user is in the middle of.
                val overlay = com.mouara.music.ui.components.Overlay
                if (Nav.playerOpen || com.mouara.music.ui.desk.Desk.open || overlay.entries.isNotEmpty()) overlay.toast(tr("Mouara ${r.version} tersedia dalam Tetapan → Tentang", "Mouara ${r.version} is available in Settings → About"))
                else com.mouara.music.ui.settings.updateSheet()
            }
            LaunchedEffect(mainVisible) { if (mainVisible) { window.toFront(); window.requestFocus() } }
            val lang by remember { androidx.compose.runtime.derivedStateOf { Nav.languageTick } }
            MouaraTheme {
                key(lang) {
                    BoxWithConstraints(
                        Modifier.fillMaxSize().onPointerEvent(PointerEventType.Press) { ev ->
                            // The mouse "back" side button behaves like the phone's back gesture.
                            if (ev.button?.index == 3) BackDispatcher.back()
                        }.onPointerEvent(PointerEventType.Move) { ev ->
                            val at = ev.changes.firstOrNull()?.position
                            if (at != null && size.width > 0 && size.height > 0) com.mouara.music.ui.player.Mouse.at = androidx.compose.ui.geometry.Offset((at.x / size.width * 2f - 1f).coerceIn(-1f, 1f), (at.y / size.height * 2f - 1f).coerceIn(-1f, 1f))
                        },
                    ) {
                        CompositionLocalProvider(LocalConfiguration provides Configuration(maxWidth.value.toInt(), maxHeight.value.toInt())) {
                            MainShell()
                            // Test scripts drive the app straight away, without the opening.
                            var opening by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Prefs.introAnim.value && Nav.languageTick == 0 && (System.getProperty("mouara.script")?.startsWith("intro") ?: true)) }
                            androidx.compose.animation.AnimatedVisibility(opening, enter = androidx.compose.animation.EnterTransition.None, exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(420))) {
                                com.mouara.music.ui.MouaraSplash { opening = false }
                            }
                        }
                    }
                }
            }
        }
    }
}
