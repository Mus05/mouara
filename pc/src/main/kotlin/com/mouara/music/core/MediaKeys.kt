package com.mouara.music.core

import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinUser
import kotlin.concurrent.thread

/**
 * Keyboard media keys (play/pause, next, previous, stop) that work while another app has focus.
 * They are registered as Windows hot keys on a small message-loop thread; if another program already
 * owns a key, that key is simply left alone.
 */
object MediaKeys {
    private const val VK_MEDIA_NEXT = 0xB0
    private const val VK_MEDIA_PREV = 0xB1
    private const val VK_MEDIA_STOP = 0xB2
    private const val VK_MEDIA_PLAY_PAUSE = 0xB3
    private const val WM_HOTKEY = 0x0312
    private const val WM_QUIT = 0x0012

    @Volatile private var threadId = 0
    @Volatile private var running = false

    fun start(onPlayPause: () -> Unit, onNext: () -> Unit, onPrev: () -> Unit, onStop: () -> Unit) {
        if (running || !System.getProperty("os.name").startsWith("Windows")) return
        running = true
        thread(isDaemon = true, name = "mouara-media-keys") {
            runCatching {
                val u = User32.INSTANCE
                threadId = com.sun.jna.platform.win32.Kernel32.INSTANCE.GetCurrentThreadId()
                val keys = listOf(VK_MEDIA_PLAY_PAUSE, VK_MEDIA_NEXT, VK_MEDIA_PREV, VK_MEDIA_STOP)
                keys.forEachIndexed { i, vk -> u.RegisterHotKey(null, i + 1, 0, vk) }
                val msg = WinUser.MSG()
                while (running && u.GetMessage(msg, null, 0, 0) > 0) {
                    if (msg.message == WM_HOTKEY) when (msg.wParam.toInt()) {
                        1 -> onPlayPause(); 2 -> onNext(); 3 -> onPrev(); 4 -> onStop()
                    }
                }
                keys.indices.forEach { u.UnregisterHotKey(null, it + 1) }
            }
            running = false
        }
    }

    fun stop() {
        if (!running) return
        running = false
        runCatching { User32.INSTANCE.PostThreadMessage(threadId, WM_QUIT, null, null) }
    }
}
