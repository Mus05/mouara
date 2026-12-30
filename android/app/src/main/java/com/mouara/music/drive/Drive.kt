package com.mouara.music.drive

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mouara.music.core.Pref
import com.mouara.music.core.bool
import com.mouara.music.core.int
import com.mouara.music.core.str

/** Driving mode settings. Addresses and the bar's position stay on this phone: they are never put in a backup or QR. */
object DrivePrefs {
    val split = bool("drive_split", true)            // ask Android to open Google Maps beside Mouara
    val bar = bool("drive_bar", true)                // floating music bar over Google Maps
    val keepOn = bool("drive_keep_on", true)         // screen stays on in driving mode
    val vehicle = str("drive_vehicle", "d")          // d = car, l = motorbike (Google Maps' own letters)
    val avoidTolls = bool("drive_avoid_tolls", false)

    val home = str("drive_home", "")
    val work = str("drive_work", "")
    val recent = str("drive_recent", "")             // latest destinations, one per line
    val barX = int("drive_bar_x", -1)                // 0..1000 of the free width, -1 = default place
    val barY = int("drive_bar_y", -1)

    // 4.2
    val places = str("drive_places", "")             // other favourite places, one a line: name, tab, address
    val autoOn = str("drive_auto", "")               // Bluetooth devices (addresses) that open driving mode
    val speakSongs = str("drive_speak", "off")       // off | drive | always
    val readChat = bool("drive_read_chat", false)    // messages of the gang are read out while driving
    val bigger = bool("drive_bigger", false)

    val shared: List<Pref<*>> = listOf(split, bar, keepOn, vehicle, avoidTolls, speakSongs, readChat, bigger)
    val privateToPhone: List<Pref<*>> = listOf(home, work, recent, barX, barY, places, autoOn)

    fun favourites(): List<Pair<String, String>> = places.value.split('\n').mapNotNull { l -> val n = l.substringBefore('\t'); val a = l.substringAfter('\t', ""); if (n.isBlank() || a.isBlank()) null else n to a }
    fun favourite(name: String, address: String?) {
        fun flat(s: String) = s.replace(Regex("[\\n\\t]"), " ").trim()
        val rest = favourites().filterNot { it.first.equals(flat(name), true) }
        places.value = (if (address.isNullOrBlank()) rest else rest + (flat(name) to flat(address))).take(12).joinToString("\n") { it.first + "\t" + it.second }
    }

    fun recents(): List<String> = recent.value.split('\n').filter { it.isNotBlank() }
    fun remember(place: String) {
        val p = place.replace('\n', ' ').trim()
        if (p.isBlank() || p == home.value || p == work.value) return
        recent.value = (listOf(p) + recents().filterNot { it.equals(p, ignoreCase = true) }).take(6).joinToString("\n")
    }
    fun forget(place: String) { recent.value = recents().filterNot { it == place }.joinToString("\n") }
}

/** Driving mode: a full-screen, big-button view, plus the floating bar that keeps the music controls on Google Maps. */
object Drive {
    enum class Panel { Music, Map }

    var open by mutableStateOf(false)
        private set
    var panel by mutableStateOf(Panel.Map)

    fun start() {
        if (com.mouara.music.playback.NowPlaying.song.value == null) panel = Panel.Music // nothing playing yet: show what to play
        open = true
        DriveBar.refresh()
    }
    fun stop() { open = false; DriveBar.refresh() }
}

/** Opens Google Maps through its public links (no key, no account, nothing read from Maps). */
object GoogleMaps {
    const val PACKAGE = "com.google.android.apps.maps"

    enum class Result { Opened, Missing }

    /** google.navigation:q=…&mode=…&avoid=… : https://developers.google.com/maps/documentation/urls/android-intents */
    fun navigationUri(place: String, vehicle: String = "d", avoidTolls: Boolean = false): String =
        "google.navigation:q=" + Uri.encode(place) + "&mode=" + (if (vehicle == "l") "l" else "d") + (if (avoidTolls) "&avoid=t" else "")

    /** Starts turn-by-turn navigation to [place]. */
    fun navigate(activity: Activity, place: String): Result {
        DrivePrefs.remember(place)
        return launch(activity, Intent(Intent.ACTION_VIEW, Uri.parse(navigationUri(place, DrivePrefs.vehicle.value, DrivePrefs.avoidTolls.value))).setPackage(PACKAGE))
    }

    /** Brings Maps forward as it is, so a trip that is already running is not disturbed. */
    fun show(activity: Activity): Result {
        val i = activity.packageManager.getLaunchIntentForPackage(PACKAGE)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/@?api=1&map_action=map")).setPackage(PACKAGE)
        return launch(activity, i)
    }

    private fun launch(activity: Activity, i: Intent): Result {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // A request, not a guarantee: phones that ignore it open Maps full screen, and the floating bar takes over.
        if (DrivePrefs.split.value) i.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        return try { activity.startActivity(i); Result.Opened } catch (_: android.content.ActivityNotFoundException) { Result.Missing }
    }

    fun storeIntent(): Intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$PACKAGE")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun installed(ctx: Context) = ctx.packageManager.getLaunchIntentForPackage(PACKAGE) != null
}
