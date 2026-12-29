package com.mouara.music

import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.delay
import java.io.File
import javax.imageio.ImageIO

/**
 * Developer script read from `-Dmouara.script=step,step,…`, used to drive the app without a mouse while
 * testing. Steps: a screen name (home, explore, radio, library, search, settings, eq, sync, login, player,
 * lyrics, queue, back), `page:<settings page>`, `play:<search words with _>`, `wait:<ms>`,
 * `shot:<name>` (saves a PNG of the window into `-Dmouara.shotDir`), `size:<w>x<h>` and `exit`.
 */
object DevHooks {
    var onStep: (String) -> Boolean = { false }

    suspend fun start(window: java.awt.Window) {
        val script = System.getProperty("mouara.script") ?: return
        val dir = File(System.getProperty("mouara.shotDir") ?: ".")
        delay(1500)
        for (step in script.split(',')) {
            val arg = step.substringAfter(':', "")
            runCatching {
                when (step.substringBefore(':')) {
                    "home" -> Nav.select(Tab.Home)
                    "explore" -> Nav.select(Tab.Explore)
                    "radio" -> Nav.select(Tab.Radio)
                    "library" -> Nav.select(Tab.Library)
                    "search" -> Nav.select(Tab.Search)
                    "settings" -> Nav.push(Route.Settings)
                    "page" -> Nav.push(Route.SettingsPage(arg))
                    "list" -> Nav.push(Route.LibraryList(arg))
                    "eq" -> Nav.push(Route.Equalizer)
                    "sync" -> Nav.push(Route.SyncPc)
                    "login" -> Nav.push(Route.Login)
                    "spotify" -> Nav.push(Route.SpotifyLogin)
                    "identify" -> Nav.push(Route.Identify)
                    "stats" -> Nav.push(Route.Stats)
                    "intro" -> {}
                    "remote" -> Nav.push(Route.Remote)
                    "control" -> Nav.push(Route.RemoteControl(com.mouara.music.remote.RemoteServer.link.value.orEmpty()))
                    "serve" -> File(dir, "remote-link.txt").writeText(com.mouara.music.remote.RemoteServer.start().orEmpty())
                    "desk" -> { com.mouara.music.core.Prefs.deskFace.value = arg.toIntOrNull() ?: 0; com.mouara.music.ui.desk.Desk.open = true }
                    "level" -> com.mouara.music.core.Fx.apply(arg)
                    "pref" -> (com.mouara.music.core.Prefs.exportable.firstOrNull { it.key == arg.substringBefore('=') } ?: error("no setting ${arg.substringBefore('=')}")).setRaw(arg.substringAfter('='))
                    "tempo" -> com.mouara.music.core.Prefs.speed.value = arg.toFloat()
                    "pitch" -> com.mouara.music.core.Prefs.pitch.value = arg.toFloat()
                    "mark" -> com.mouara.music.playback.Loop.mark()
                    "moment" -> com.mouara.music.playback.NowPlaying.song.value?.let { com.mouara.music.data.Library.mark(it.id, com.mouara.music.playback.NowPlaying.position.value) }
                    "moments" -> com.mouara.music.playback.NowPlaying.song.value?.let { com.mouara.music.ui.player.marksSheet(it) }
                    "info" -> com.mouara.music.playback.NowPlaying.song.value?.let { com.mouara.music.ui.player.songInfoSheet(it) }
                    "news" -> com.mouara.music.ui.settings.newsSheet()
                    "tab" -> com.mouara.music.ui.shell.tabShortcuts(Nav.tab)
                    "hearts" -> { val l = com.mouara.music.data.Library; PlayerConn.queue.value.forEach { l.setLiked(it, true) } }
                    "sleepsongs" -> PlayerConn.sleepAfterSongs(arg.toInt())
                    // How long an animation of 1000 ms really takes: the pace of Settings must reach it.
                    "pace" -> { val t = System.nanoTime(); androidx.compose.animation.core.Animatable(0f).animateTo(1f, androidx.compose.animation.core.tween(1000)); println("DevHooks: here=${kotlinx.coroutines.currentCoroutineContext()[androidx.compose.ui.MotionDurationScale]} running=${androidx.compose.runtime.Recomposer.runningRecomposers.value.size} pace at ${com.mouara.music.core.Fx.motionSpeed.value}% = ${(System.nanoTime() - t) / 1_000_000} ms") }
                    "offline" -> com.mouara.music.core.Phone.online.value = arg == "off"
                    "refresh" -> com.mouara.music.ui.alive.Refresh.now()
                    "pick" -> com.mouara.music.ui.components.Pick.start(PlayerConn.current)
                    "toast" -> com.mouara.music.ui.components.Overlay.toast(arg.replace('_', ' '), R.drawable.ic_check, "Batal") {}
                    "close" -> com.mouara.music.ui.components.Overlay.dismissTop()
                    "like" -> PlayerConn.toggleLike()
                    "download" -> com.mouara.music.playback.Downloads.start(PlayerConn.queue.value.take(arg.toIntOrNull() ?: 1))
                    "video" -> com.mouara.music.playback.VideoMode.toggle()
                    "say" -> println("DevHooks: $arg video=${com.mouara.music.playback.VideoMode.state.value} clip=${com.mouara.music.playback.VideoMode.match.value?.videoId} ${com.mouara.music.playback.VideoMode.height.value}p engine=${PlayerConn.engine.positionMs} picture=${com.mouara.music.playback.VideoMode.pictureMs} silent=${PlayerConn.engine.silent} heard=${PlayerConn.engine.isPlaying} pace=${PlayerConn.engine.pace} at=${System.currentTimeMillis() % 1000000} playing=${com.mouara.music.playback.NowPlaying.playing.value} song=${com.mouara.music.playback.NowPlaying.song.value?.title}")
                    "toggle" -> PlayerConn.toggle()
                    "next" -> PlayerConn.next()
                    "touch" -> com.mouara.music.ui.alive.TapFx.touched(androidx.compose.ui.geometry.Offset(arg.substringBefore('x').toFloat(), arg.substringAfter('x').toFloat()))
                    "cut" -> com.mouara.music.playback.HttpChunkSource.cutsForTest = arg.toIntOrNull() ?: 1
                    "nocache" -> com.mouara.music.playback.AudioCache.clear()
                    "toend" -> PlayerConn.seek(com.mouara.music.playback.NowPlaying.duration.value - (arg.toLongOrNull() ?: 8000))
                    "scene" -> com.mouara.music.playback.AudioFx.setStyle(arg)
                    "quality" -> com.mouara.music.ui.player.qualitySheet()
                    "lang" -> { com.mouara.music.core.Lang.set(arg); App.applyLocale(); Nav.languageTick++ }
                    "update" -> com.mouara.music.core.Updater.check()
                    "player" -> Nav.playerOpen = true
                    "lyrics" -> { Nav.playerOpen = true; Nav.queueOpen = false; Nav.lyricsOpen = true }
                    "queue" -> { Nav.playerOpen = true; Nav.lyricsOpen = false; Nav.queueOpen = true }
                    "back" -> if (!com.mouara.music.ui.BackDispatcher.back()) Nav.pop()
                    "recv" -> File(dir, "recv-link.txt").writeText(com.mouara.music.backup.WifiReceive.start().orEmpty())
                    "mini" -> com.mouara.music.core.Prefs.miniPlayer.value = arg != "off"
                    // One of Mouara's own windows, drawn by Windows into a picture (needed for the embedded browser and the mini
                    // player). Never a copy of the screen: that would also catch whatever else the user has open there.
                    "winshot" -> {
                        val w = java.awt.Window.getWindows().firstOrNull { it.isShowing && ((it as? java.awt.Frame)?.title ?: "").contains(arg.substringBefore('=')) }
                        if (w == null) println("DevHooks: no such window") else {
                            ImageIO.write(ownPixels(w), "png", File(dir, arg.substringAfter('=') + ".png"))
                            println("DevHooks: saved ${arg.substringAfter('=')}.png (own window ${w.size})")
                        }
                    }
                    "wait" -> delay(arg.toLongOrNull() ?: 1000)
                    "play" -> {
                        val songs = YouTube.search(arg.replace('_', ' '), SearchFilter.Songs).items.filterIsInstance<Song>()
                        if (songs.isNotEmpty()) PlayerConn.play(songs.take(8), 0, from = "Dev")
                    }
                    "album" -> {
                        val a = YouTube.search(arg.replace('_', ' '), SearchFilter.Albums).items.filterIsInstance<com.mouara.music.yt.Album>().first()
                        Nav.push(Route.AlbumPage(a.browseId, a))
                    }
                    "artist" -> {
                        val a = YouTube.search(arg.replace('_', ' '), SearchFilter.Artists).items.filterIsInstance<com.mouara.music.yt.Artist>().first()
                        Nav.push(Route.ArtistPage(a.id, a))
                    }
                    "seek" -> PlayerConn.seek(arg.toLong())
                    "pause" -> PlayerConn.pause()
                    "size" -> window.setSize(arg.substringBefore('x').toInt(), arg.substringAfter('x').toInt())
                    "shot" -> {
                        val out = File(dir, "$arg.png").apply { parentFile?.mkdirs() }
                        // Ask Skia for the frame it drew, so the window does not have to be brought to the front.
                        val frame = skiaLayer(window)?.screenshot()?.let { org.jetbrains.skia.Image.makeFromBitmap(it).encodeToData()?.bytes }
                        if (frame != null) out.writeBytes(frame)
                        else ImageIO.write(ownPixels(window), "png", out)
                        println("DevHooks: saved $arg.png (${if (frame != null) "skia" else "window"})")
                    }
                    "ico" -> IconFile.write(File(arg.replace('|', ':')))
                    "menu" -> com.mouara.music.playback.NowPlaying.song.value?.let { com.mouara.music.ui.components.Actions.songMenu(it) }
                    "pmenu" -> com.mouara.music.playback.NowPlaying.song.value?.let { com.mouara.music.ui.player.playerMenu(it, null) }
                    "sleep" -> com.mouara.music.ui.components.Actions.sleepTimer()
                    "pstyle" -> com.mouara.music.core.Prefs.playerStyle.value = arg
                    "theme" -> com.mouara.music.core.Prefs.theme.value = arg
                    "find" -> { com.mouara.music.ui.screens.SearchState.submit(arg.replace('_', ' ')); Nav.select(Tab.Search) }
                    // The mouse and the keyboard, sent to Mouara's own window only: the real pointer does not move. Places in dp.
                    "hover", "click", "rclick", "dclick", "wheel", "zoom", "drag", "hold" -> mouse(window, step.substringBefore(':'), arg.split('x').map { it.toInt() })
                    "key" -> press(window, arg)
                    "exit" -> {
                        PlayerConn.shutdown()
                        Thread { Thread.sleep(2000); Runtime.getRuntime().halt(0) }.apply { isDaemon = true }.start()
                        kotlin.system.exitProcess(0)
                    }
                    else -> if (!onStep(step)) println("DevHooks: unknown step $step")
                }
            }.onFailure { println("DevHooks: step $step failed: $it"); it.printStackTrace() }
            delay(450)
        }
    }

    /** Through the queue like a real one: handed over from inside a frame it would run the frame within itself. */
    private fun post(e: java.awt.AWTEvent) = java.awt.Toolkit.getDefaultToolkit().systemEventQueue.postEvent(e)

    private suspend fun mouse(w: java.awt.Window, kind: String, a: List<Int>) {
        val c = javax.swing.SwingUtilities.getDeepestComponentAt((w as javax.swing.JFrame).contentPane, a[0], a[1]) ?: return println("DevHooks: nothing at $a")
        val main = java.awt.event.InputEvent.BUTTON1_DOWN_MASK; val other = java.awt.event.InputEvent.BUTTON3_DOWN_MASK
        fun send(id: Int, x: Int, y: Int, mods: Int = 0, button: Int = 0, clicks: Int = 0) {
            val p = javax.swing.SwingUtilities.convertPoint(w.contentPane, x, y, c)
            post(java.awt.event.MouseEvent(c, id, System.currentTimeMillis(), mods, p.x, p.y, clicks, false, button))
        }
        val e = java.awt.event.MouseEvent.MOUSE_MOVED; val down = java.awt.event.MouseEvent.MOUSE_PRESSED; val up = java.awt.event.MouseEvent.MOUSE_RELEASED
        send(java.awt.event.MouseEvent.MOUSE_ENTERED, a[0], a[1]); send(e, a[0], a[1]); delay(60)
        when (kind) {
            "click" -> { send(down, a[0], a[1], main, 1, 1); delay(50); send(up, a[0], a[1], 0, 1, 1) }
            "hold" -> { send(down, a[0], a[1], main, 1, 1); delay(a.getOrElse(2) { 1500 }.toLong()); send(up, a[0], a[1], 0, 1, 1) }
            "dclick" -> repeat(2) { send(down, a[0], a[1], main, 1, it + 1); delay(40); send(up, a[0], a[1], 0, 1, it + 1); delay(60) }
            "rclick" -> { send(down, a[0], a[1], other, 3, 1); delay(50); send(up, a[0], a[1], 0, 3, 1) }
            "wheel", "zoom" -> repeat(kotlin.math.abs(a[2])) {
                val p = javax.swing.SwingUtilities.convertPoint(w.contentPane, a[0], a[1], c)
                post(java.awt.event.MouseWheelEvent(c, java.awt.event.MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), if (kind == "zoom") java.awt.event.InputEvent.CTRL_DOWN_MASK else 0, p.x, p.y, 0, false, java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, if (a[2] > 0) 1 else -1)); delay(30)
            }
            "drag" -> { send(down, a[0], a[1], main, 1, 1); for (i in 1..12) { delay(20); send(java.awt.event.MouseEvent.MOUSE_DRAGGED, a[0] + (a[2] - a[0]) * i / 12, a[1] + (a[3] - a[1]) * i / 12, main) }; if (a.size > 4) { delay(300); return }; delay(40); send(up, a[2], a[3], 0, 1, 1) }
        }
    }

    private fun press(w: java.awt.Window, what: String) {
        val code = java.awt.event.KeyEvent::class.java.getField("VK_" + what.substringAfterLast('+').uppercase()).getInt(null)
        val mods = (if ("ctrl+" in what) java.awt.event.InputEvent.CTRL_DOWN_MASK else 0) or (if ("shift+" in what) java.awt.event.InputEvent.SHIFT_DOWN_MASK else 0)
        val c = skiaLayer(w)?.canvas ?: w
        for (id in listOf(java.awt.event.KeyEvent.KEY_PRESSED, java.awt.event.KeyEvent.KEY_RELEASED)) post(java.awt.event.KeyEvent(c, id, System.currentTimeMillis(), mods, code, java.awt.event.KeyEvent.CHAR_UNDEFINED))
    }

    /** PrintWindow with PW_RENDERFULLCONTENT: only this window's own pixels, even when it is covered. */
    private fun ownPixels(w: java.awt.Window): java.awt.image.BufferedImage {
        val hwnd = com.sun.jna.platform.win32.WinDef.HWND(com.sun.jna.Native.getWindowPointer(w))
        val u = com.sun.jna.platform.win32.User32.INSTANCE; val g = com.sun.jna.platform.win32.GDI32.INSTANCE
        val r = com.sun.jna.platform.win32.WinDef.RECT(); u.GetWindowRect(hwnd, r)
        val width = r.right - r.left; val height = r.bottom - r.top
        val screen = u.GetDC(null); val dc = g.CreateCompatibleDC(screen); val bmp = g.CreateCompatibleBitmap(screen, width, height)
        val old = g.SelectObject(dc, bmp)
        try {
            u.PrintWindow(hwnd, dc, 2)
            val info = com.sun.jna.platform.win32.WinGDI.BITMAPINFO().apply { bmiHeader.biWidth = width; bmiHeader.biHeight = -height; bmiHeader.biPlanes = 1; bmiHeader.biBitCount = 32 }
            val mem = com.sun.jna.Memory(width * height * 4L)
            g.GetDIBits(dc, bmp, 0, height, mem, info, 0)
            return java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB).also { it.setRGB(0, 0, width, height, mem.getIntArray(0, width * height), 0, width) }
        } finally { g.SelectObject(dc, old); g.DeleteObject(bmp); g.DeleteDC(dc); u.ReleaseDC(null, screen) }
    }

    private fun skiaLayer(c: java.awt.Component): org.jetbrains.skiko.SkiaLayer? {
        if (c is org.jetbrains.skiko.SkiaLayer) return c
        if (c is java.awt.Container) for (child in c.components) skiaLayer(child)?.let { return it }
        return null
    }
}
