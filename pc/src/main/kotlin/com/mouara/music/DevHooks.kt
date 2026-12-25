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
                    "player" -> Nav.playerOpen = true
                    "lyrics" -> { Nav.playerOpen = true; Nav.queueOpen = false; Nav.lyricsOpen = true }
                    "queue" -> { Nav.playerOpen = true; Nav.lyricsOpen = false; Nav.queueOpen = true }
                    "back" -> if (!com.mouara.music.ui.BackDispatcher.back()) Nav.pop()
                    "recv" -> File(dir, "recv-link.txt").writeText(com.mouara.music.backup.WifiReceive.start().orEmpty())
                    "mini" -> com.mouara.music.core.Prefs.miniPlayer.value = arg != "off"
                    // Real screen pixels of one of Mouara's own windows (needed for the embedded browser and the mini player).
                    "winshot" -> {
                        val w = java.awt.Window.getWindows().firstOrNull { it.isShowing && ((it as? java.awt.Frame)?.title ?: "").contains(arg.substringBefore('=')) } ?: window
                        w.toFront(); delay(500)
                        ImageIO.write(java.awt.Robot().createScreenCapture(w.bounds), "png", File(dir, arg.substringAfter('=') + ".png"))
                        println("DevHooks: saved ${arg.substringAfter('=')}.png (screen ${w.bounds})")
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
                        else {
                            window.toFront(); delay(350)
                            ImageIO.write(java.awt.Robot().createScreenCapture(window.bounds), "png", out)
                        }
                        println("DevHooks: saved $arg.png (${if (frame != null) "skia" else "screen"})")
                    }
                    "ico" -> IconFile.write(File(arg.replace('|', ':')))
                    "menu" -> com.mouara.music.playback.NowPlaying.song.value?.let { com.mouara.music.ui.components.Actions.songMenu(it) }
                    "pmenu" -> com.mouara.music.playback.NowPlaying.song.value?.let { com.mouara.music.ui.player.playerMenu(it, null) }
                    "sleep" -> com.mouara.music.ui.components.Actions.sleepTimer()
                    "pstyle" -> com.mouara.music.core.Prefs.playerStyle.value = arg
                    "theme" -> com.mouara.music.core.Prefs.theme.value = arg
                    "find" -> { com.mouara.music.ui.screens.SearchState.submit(arg.replace('_', ' ')); Nav.select(Tab.Search) }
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

    private fun skiaLayer(c: java.awt.Component): org.jetbrains.skiko.SkiaLayer? {
        if (c is org.jetbrains.skiko.SkiaLayer) return c
        if (c is java.awt.Container) for (child in c.components) skiaLayer(child)?.let { return it }
        return null
    }
}
