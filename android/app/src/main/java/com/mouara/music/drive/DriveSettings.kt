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
                SToggle(R.drawable.ic_sun, tr("Skrin sentiasa menyala", "Keep the screen on"), DrivePrefs.keepOn, tr("Hanya semasa mod memandu dibuka", "Only while driving mode is open"), divider = false)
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
                SRow(R.drawable.ic_trash, tr("Padam semua destinasi", "Delete all places"), chevron = false, danger = true, divider = false) {
                    if (home.isBlank() && work.isBlank() && recent.isBlank()) Overlay.toast(tr("Tiada destinasi disimpan", "No places saved"))
                    else Overlay.confirm(tr("Padam semua destinasi?", "Delete all places?"), tr("Rumah, kerja dan destinasi terkini akan dipadam dari telefon ini.", "Home, work and recent places will be removed from this phone."), tr("Padam", "Delete")) {
                        DrivePrefs.home.reset(); DrivePrefs.work.reset(); DrivePrefs.recent.reset()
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
