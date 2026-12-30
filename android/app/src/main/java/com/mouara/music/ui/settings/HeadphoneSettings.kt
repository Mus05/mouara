package com.mouara.music.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.playback.Devices
import com.mouara.music.playback.Ways
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.theme.M

/** What taps on headphones do, and what happens when a device connects. */
@Composable
internal fun HeadphoneSettings() {
    val ctx = LocalContext.current; val jump = Fx.jumpSecs.now()
    val acts = listOf("next" to tr("Lagu seterusnya", "Next song"), "prev" to tr("Lagu sebelum", "Previous song"), "like" to tr("Suka lagu ini", "Like this song"), "forward" to tr("Maju $jump saat", "Forward $jump seconds"), "back" to tr("Undur $jump saat", "Back $jump seconds"),
        "again" to tr("Ulang dari mula", "From the start again"), "shuffle" to tr("Rawak hidup atau mati", "Shuffle on or off"), "later" to tr("Dengar kemudian", "Listen later"), "none" to tr("Tiada apa-apa", "Nothing"))
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) devicesSheet(ctx) else { Ways.btPlay.value = false; Overlay.toast(tr("Tanpa kebenaran itu, Mouara tak tahu peranti mana yang disambung", "Without that permission Mouara cannot tell which device connects")) } }
    fun choose() { val p = Devices.permission; if (p != null && !Devices.mayAsk(ctx)) ask.launch(p) else devicesSheet(ctx) }
    SLabel(tr("Fon kepala dan peranti", "Headphones and devices"))
    SGroup {
        SChoice(R.drawable.ic_headphones, tr("Ketuk dua kali", "Two taps"), Ways.headNext, acts)
        SChoice(R.drawable.ic_headphones, tr("Ketuk tiga kali", "Three taps"), Ways.headPrev, acts)
        SToggle(R.drawable.ic_bluetooth, tr("Main bila Bluetooth disambung", "Play when Bluetooth connects"), Ways.btPlay, tr("Barisan terakhir disambung pada peranti yang kau pilih", "The last queue goes on with the devices you choose")) { if (it) choose() }
        if (Ways.btPlay.now()) SRow(null, tr("Peranti", "Devices"), Ways.btDevices.now().let { Devices.chosen().size }.let { n -> if (n == 0) tr("Belum dipilih", "None chosen yet") else tr("$n dipilih", "$n chosen") }) { choose() }
        SToggle(R.drawable.ic_volume_1, tr("Kelantangan setiap peranti", "Volume of each device"), Ways.deviceVolume, tr("Kelantangan terakhir bagi setiap fon kepala dan pembesar suara diingat", "The last volume of every headphone and speaker is remembered"), divider = false)
    }
}

private fun devicesSheet(ctx: android.content.Context) = Overlay.sheet { _ ->
    Ways.btDevices.now(); val chosen = Devices.chosen(); val all = Devices.paired(ctx)
    SheetTitle(tr("Main dengan peranti ini", "Play with these devices"))
    all.forEach { (a, n) -> val on = a in chosen; MenuItem(n, if (on) R.drawable.ic_check else null, tint = M.c.accent) { Haptic.tick(); Ways.btDevices.value = (if (on) chosen - a else chosen + a).joinToString(",") } }
    if (all.isEmpty()) Text(tr("Tiada peranti berpasangan. Pasangkan dahulu dalam tetapan Bluetooth telefon.", "No paired devices. Pair one in the phone's Bluetooth settings first."), style = M.t.subhead, color = M.c.text2, modifier = Modifier.padding(20.dp))
    Spacer(Modifier.height(6.dp))
}
