package com.mouara.music.core

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.mouara.music.R

/**
 * Launcher icon choices. Each one is an <activity-alias> named `IconXxx` in the manifest, and exactly one
 * of them is enabled at a time.
 */
object IconSwitcher {
    data class AppIcon(val key: String, val bg: Int, val fg: Int) {
        val label: String get() = when (key) {
            "Default" -> "Mouara"
            "Midnight" -> tr("Tengah Malam", "Midnight")
            "Pearl" -> tr("Mutiara", "Pearl")
            "Sunset" -> tr("Senja", "Sunset")
            "Ocean" -> tr("Lautan", "Ocean")
            else -> key
        }
    }

    val icons = listOf(
        AppIcon("Default", R.drawable.icon5_default_bg, R.drawable.icon5_default_fg),
        AppIcon("Midnight", R.drawable.icon5_midnight_bg, R.drawable.icon5_midnight_fg),
        AppIcon("Pearl", R.drawable.icon5_pearl_bg, R.drawable.icon5_pearl_fg),
        AppIcon("Sunset", R.drawable.icon5_sunset_bg, R.drawable.icon5_sunset_fg),
        AppIcon("Ocean", R.drawable.icon5_ocean_bg, R.drawable.icon5_ocean_fg),
        AppIcon("Aurora", R.drawable.icon5_aurora_bg, R.drawable.icon5_aurora_fg),
    )

    /** Choices of 3.0 and 3.1. Their entries stay in the manifest with the original icon: whoever had chosen one keeps an app in the launcher. */
    private val retired = listOf("Cocoa", "Drop")

    val options: List<String> get() = icons.map { it.key }

    fun labelOf(key: String): String = icons.firstOrNull { it.key == key }?.label ?: key

    fun current(): AppIcon = icons.firstOrNull { it.key == Prefs.appIcon.value } ?: icons.first()

    fun apply(ctx: Context, key: String) {
        val target = icons.firstOrNull { it.key == key } ?: icons.first()
        val pm = ctx.packageManager
        fun set(key: String, on: Boolean) = runCatching {
            pm.setComponentEnabledSetting(
                ComponentName(ctx.packageName, "com.mouara.music.Icon$key"),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        // Enable the new one first so the launcher never sees the app without an entry.
        set(target.key, true)
        (icons.map { it.key } + retired).filter { it != target.key }.forEach { set(it, false) }
        Prefs.appIcon.value = target.key
    }
}
