package com.mouara.music.drive

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mouara.music.R
import com.mouara.music.core.Pref
import com.mouara.music.core.tr
import com.mouara.music.island.Island
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.settings.SChoice
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SLabel
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.settings.SToggle
import com.mouara.music.ui.theme.M

@Composable
fun DriveSettingsScreen() {
    val ctx = LocalContext.current
    var allowed by remember { mutableStateOf(Island.canDraw(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = Island.canDraw(ctx) }
    val home by DrivePrefs.home.flow.collectAsState()
    val work by DrivePrefs.work.flow.collectAsState()
    val recent by DrivePrefs.recent.flow.collectAsState()
    val unset = tr("Belum ditetapkan", "Not set")
    fun ask(title: String, pref: Pref<String>) = Overlay.prompt(title, tr("Alamat atau nama tempat", "Address or place name"), pref.value) { pref.value = it }

    LargeTitleScreen(tr("Mod memandu", "Driving mode"), actions = {}) {
        item(key = "main") {
            SGroup {
                SRow(R.drawable.ic_steering_wheel, tr("Buka mod memandu", "Open driving mode"), tr("Juga ada di Utama dan menu pemain", "Also on Home and in the player menu")) { Drive.start() }
                SToggle(R.drawable.ic_sun, tr("Skrin sentiasa menyala", "Keep the screen on"), DrivePrefs.keepOn, tr("Hanya semasa mod memandu dibuka", "Only while driving mode is open"))
                SToggle(R.drawable.ic_maximize, tr("Butang lebih besar", "Larger buttons"), DrivePrefs.bigger)
                AutoRow()
                SChoice(R.drawable.ic_volume_2, tr("Sebut nama lagu", "Say the song's name"), DrivePrefs.speakSongs, listOf("off" to tr("Mati", "Off"), "drive" to tr("Dalam mod memandu", "In driving mode"), "always" to tr("Sentiasa", "Always")))
                SToggle(R.drawable.ic_message_circle, tr("Bacakan mesej geng", "Read gang messages aloud"), DrivePrefs.readChat, tr("Hanya dalam mod memandu. Orang dalam kereta akan dengar.", "Only in driving mode. Everybody in the car will hear."), divider = false)
            }
        }
        item(key = "maps") {
            SLabel("Google Maps")
            SGroup {
                SToggle(R.drawable.ic_columns_2, tr("Buka di sebelah Mouara", "Open beside Mouara"), DrivePrefs.split, tr("Skrin dibahagi dua, jika telefon menyokong", "Split screen, if the phone supports it"))
                SToggle(R.drawable.ic_app_window, tr("Butang muzik terapung", "Floating music buttons"), DrivePrefs.bar, tr("Muncul bila Google Maps memenuhi skrin", "Appear when Google Maps fills the screen"))
                SRow(R.drawable.ic_shield, tr("Papar atas app lain", "Display over other apps"), if (allowed) tr("Dibenarkan", "Allowed") else tr("Perlu untuk butang terapung · tekan untuk benarkan", "Needed for the floating buttons · tap to allow")) {
                    runCatching { ctx.startActivity(Island.permissionIntent(ctx)) }
                }
                SChoice(R.drawable.ic_car, tr("Kenderaan", "Vehicle"), DrivePrefs.vehicle, listOf("d" to tr("Kereta", "Car"), "l" to tr("Motosikal", "Motorbike")))
                SToggle(R.drawable.ic_route, tr("Elak tol", "Avoid tolls"), DrivePrefs.avoidTolls, divider = false)
            }
        }
        item(key = "places") {
            SLabel(tr("Destinasi", "Places"))
            SGroup {
                SRow(R.drawable.ic_house, tr("Rumah", "Home"), home.ifBlank { unset }) { ask(tr("Alamat rumah", "Home address"), DrivePrefs.home) }
                SRow(R.drawable.ic_briefcase, tr("Kerja", "Work"), work.ifBlank { unset }) { ask(tr("Alamat kerja", "Work address"), DrivePrefs.work) }
                val faves = DrivePrefs.places.flow.collectAsState().value.let { DrivePrefs.favourites() }
                faves.forEach { (n, p) -> SRow(R.drawable.ic_star, n, p) { favouriteSheet(n, p) } }
                SRow(R.drawable.ic_plus, tr("Tambah tempat kegemaran", "Add a favourite place"), chevron = false) { Overlay.prompt(tr("Nama tempat", "Name of the place"), tr("Contoh: Kampung", "For example: Parents")) { n -> Overlay.prompt(n, tr("Alamat atau nama tempat", "Address or place name")) { DrivePrefs.favourite(n, it) } } }
                SRow(R.drawable.ic_trash, tr("Padam semua destinasi", "Delete all places"), chevron = false, danger = true, divider = false) {
                    if (home.isBlank() && work.isBlank() && recent.isBlank() && faves.isEmpty()) Overlay.toast(tr("Tiada destinasi disimpan", "No places saved"))
                    else Overlay.confirm(tr("Padam semua destinasi?", "Delete all places?"), tr("Rumah, kerja dan destinasi terkini akan dipadam dari telefon ini.", "Home, work and recent places will be removed from this phone."), tr("Padam", "Delete")) {
                        DrivePrefs.home.reset(); DrivePrefs.work.reset(); DrivePrefs.recent.reset(); DrivePrefs.places.reset()
                    }
                }
            }
            Text(
                tr("Destinasi disimpan di telefon ini sahaja, tidak masuk sandaran atau kod QR. Bila kau mula navigasi, nama tempat dihantar ke app Google Maps.", "Places are kept on this phone only, never in a backup or QR code. When you start navigation, the place name is passed to the Google Maps app."),
                style = M.t.footnote, color = M.c.text3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 12.dp),
            )
        }
    }
}

/** The car's Bluetooth: which of the paired devices is it? */
@androidx.compose.runtime.Composable
private fun AutoRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current; val n = DrivePrefs.autoOn.flow.collectAsState().value.split(',').count { it.isNotBlank() }
    fun choose() { val p = com.mouara.music.playback.Devices.permission; if (p != null && !com.mouara.music.playback.Devices.mayAsk(ctx)) com.mouara.music.ui.shell.Ask.permission(p) { ok -> if (ok) carSheet(ctx) else Overlay.toast(tr("Tanpa kebenaran itu, Mouara tak tahu peranti mana yang disambung", "Without that permission Mouara cannot tell which device connects")) } else carSheet(ctx) }
    SRow(R.drawable.ic_bluetooth, tr("Buka sendiri di dalam kereta", "Open by itself in the car"), if (n == 0) tr("Bila Bluetooth kereta disambung", "When the car's Bluetooth connects") else tr("$n peranti dipilih", "$n devices chosen")) { choose() }
}

private fun carSheet(ctx: android.content.Context) = Overlay.sheet { _ ->
    DrivePrefs.autoOn.flow.collectAsState().value; val on = AutoDrive.chosen(); val all = com.mouara.music.playback.Devices.paired(ctx)
    com.mouara.music.ui.components.SheetTitle(tr("Bluetooth kereta", "The car's Bluetooth"), tr("Tanpa kebenaran \"Papar atas app lain\", Mouara menunjukkan notifikasi untuk diketik.", "Without \"Display over other apps\" Mouara shows a notification to tap."))
    all.forEach { (a, name) -> com.mouara.music.ui.components.MenuItem(name, if (a in on) R.drawable.ic_check else null, tint = com.mouara.music.ui.theme.M.c.accent) { com.mouara.music.core.Haptic.tick(); DrivePrefs.autoOn.value = (if (a in on) on - a else on + a).joinToString(",") } }
    if (all.isEmpty()) com.mouara.music.ui.components.EmptyState(R.drawable.ic_bluetooth, tr("Tiada peranti berpasangan", "No paired devices"), tr("Pasangkan telefon dengan kereta dahulu.", "Pair the phone with the car first."))
}
