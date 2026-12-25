package com.mouara.music.island

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.settings.SChoice
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SIntSlider
import com.mouara.music.ui.settings.SLabel
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.settings.SToggle
import com.mouara.music.ui.theme.M

/** Dynamic Island settings. */
@Composable
fun IslandSettingsScreen() {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(Island.canDraw(ctx)) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { allowed = Island.canDraw(ctx); Island.refresh() } }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val status by Island.status.collectAsState()
    val changed: (Any?) -> Unit = { Island.settingsChanged() }
    LargeTitleScreen("Dynamic Island", actions = {}) {
        item(key = "main") {
            SGroup {
                SToggle(R.drawable.ic_smartphone, "Dynamic Island", IslandPrefs.on, tr("Pil muzik di atas skrin bila anda keluar dari Mouara", "A music pill at the top of the screen when you leave Mouara"), onChange = changed)
                SRow(R.drawable.ic_app_window, tr("Papar atas app lain", "Display over other apps"), if (allowed) tr("Dibenarkan", "Allowed") else tr("Tidak dibenarkan · tekan untuk benarkan", "Not allowed · tap to allow")) {
                    runCatching { ctx.startActivity(Island.permissionIntent(ctx)) }
                }
                SRow(R.drawable.ic_activity, tr("Uji island", "Test the island"), status.ifBlank { tr("Papar island selama 8 saat", "Show the island for 8 seconds") }, divider = false) {
                    Island.refresh()
                    when {
                        !Island.canDraw(ctx) -> Overlay.toast(tr("Benarkan \"Papar atas app lain\" dahulu", "Allow \"Display over other apps\" first"))
                        !Island.test() -> Overlay.toast(tr("Mainkan sebarang lagu dahulu, kemudian uji", "Play any song first, then test"))
                    }
                }
            }
        }
        item(key = "look") {
            SLabel(tr("Rupa dan kedudukan", "Look and position"))
            SGroup {
                SChoice(R.drawable.ic_smartphone, tr("Kedudukan", "Position"), IslandPrefs.position, listOf(
                    "auto" to tr("Automatik (ikut skrin telefon)", "Automatic (follows the screen)"),
                    "edge" to tr("Melekat di tepi atas (tanpa punch hole)", "Attached to the top edge (no punch hole)"),
                    "below" to tr("Bawah bar status (disyorkan untuk HyperOS)", "Below the status bar (best on HyperOS)"),
                    "camera" to tr("Pada kamera depan", "On the front camera"),
                ), onChange = changed)
                SIntSlider(R.drawable.ic_sliders_horizontal, tr("Jarak dari bar status", "Distance from the status bar"), IslandPrefs.yOffset, -20..80, " dp", onChange = changed)
                SIntSlider(R.drawable.ic_maximize_2, tr("Saiz", "Size"), IslandPrefs.size, 80..130, labelOf = { if (it == 100) tr("Biasa", "Normal") else "$it%" }, onChange = changed)
                SToggle(R.drawable.ic_palette, tr("Warna dari artwork", "Colour from the artwork"), IslandPrefs.colourful, tr("Gaya Material You", "Material You style"), divider = false, onChange = changed)
            }
        }
        item(key = "behaviour") {
            SLabel(tr("Kelakuan", "Behaviour"))
            SGroup {
                SChoice(R.drawable.ic_hand, tr("Sentuh pil", "Tap the pill"), IslandPrefs.tapAction, listOf(
                    "expand" to tr("Buka kad", "Open the card"), "open" to tr("Buka Mouara", "Open Mouara"), "toggle" to tr("Main / jeda", "Play / pause"),
                ), onChange = changed)
                SIntSlider(R.drawable.ic_timer, tr("Tutup kad selepas", "Close the card after"), IslandPrefs.collapseAfter, 0..15, labelOf = { if (it == 0) tr("Tidak", "Never") else "$it s" }, onChange = changed)
                SToggle(R.drawable.ic_app_window, tr("Tunjuk juga dalam Mouara", "Also show inside Mouara"), IslandPrefs.showInApp, onChange = changed)
                SToggle(R.drawable.ic_activity, tr("Getaran", "Haptics"), IslandPrefs.haptics, divider = false, onChange = changed)
            }
            Text(
                tr("Leret kad ke atas untuk tutup (kad ikut jari). Leret pil ke bawah untuk buka, ke atas untuk sorok sampai lagu seterusnya. Tekan lama untuk buka Mouara. Berfungsi dalam potret dan landskap.", "Slide the card up to close it (it follows your finger). Swipe the pill down to open it, up to hide it until the next song. Long-press to open Mouara. Works in portrait and landscape."),
                style = M.t.footnote, color = M.c.text3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 12.dp),
            )
        }
    }
}
