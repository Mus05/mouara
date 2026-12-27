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
            "Cocoa" -> tr("Koko", "Cocoa")
            "Drop" -> tr("Titisan (asal)", "Drop (original)")
            "Midnight" -> tr("Tengah Malam", "Midnight")
            "Pearl" -> tr("Mutiara", "Pearl")
            "Sunset" -> tr("Senja", "Sunset")
            "Ocean" -> tr("Lautan", "Ocean")
            else -> key
        }
    }

    val icons = listOf(
        AppIcon("Default", R.drawable.icon_bg_cozy, R.drawable.icon_fg_pearl),
        AppIcon("Cocoa", R.drawable.icon_bg_cocoa, R.drawable.icon_fg_pearl),
        AppIcon("Drop", R.drawable.icon_bg_mouara, R.drawable.icon_fg_drop),
        AppIcon("Midnight", R.drawable.icon_bg_midnight, R.drawable.icon_fg_drop),
        AppIcon("Pearl", R.drawable.icon_bg_pearl, R.drawable.icon_fg_drop_color),
        AppIcon("Sunset", R.drawable.icon_bg_sunset, R.drawable.icon_fg_drop),
        AppIcon("Ocean", R.drawable.icon_bg_ocean, R.drawable.icon_fg_drop),
        AppIcon("Aurora", R.drawable.icon_bg_aurora, R.drawable.icon_fg_drop),
    )

    val options: List<String> get() = icons.map { it.key }

    fun labelOf(key: String): String = icons.firstOrNull { it.key == key }?.label ?: key

    fun current(): AppIcon = icons.firstOrNull { it.key == Prefs.appIcon.value } ?: icons.first()

    fun apply(ctx: Context, key: String) {
        val target = icons.firstOrNull { it.key == key } ?: icons.first()
        val pm = ctx.packageManager
        fun set(icon: AppIcon, on: Boolean) = runCatching {
            pm.setComponentEnabledSetting(
                ComponentName(ctx.packageName, "com.mouara.music.Icon${icon.key}"),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        // Enable the new one first so the launcher never sees the app without an entry.
        set(target, true)
        icons.filter { it != target }.forEach { set(it, false) }
        Prefs.appIcon.value = target.key
    }
}
