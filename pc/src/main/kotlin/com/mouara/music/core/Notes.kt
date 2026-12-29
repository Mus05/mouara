package com.mouara.music.core

import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.TrayState

/** Notifications from the icon beside the clock. */
object Notes {
    val tray = TrayState()
    fun show(title: String, text: String) { if (System.getProperty("mouara.mute") != "true") tray.sendNotification(Notification(title, text, Notification.Type.None)) }
}
