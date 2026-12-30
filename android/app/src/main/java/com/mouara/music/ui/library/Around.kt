package com.mouara.music.ui.library

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Opt
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.playback.ControlReceiver
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.settings.SChoice
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SLabel
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.settings.SToggle
import com.mouara.music.ui.theme.M

private val buttonNames get() = listOf("like" to tr("Suka", "Like"), "shuffle" to tr("Rawak", "Shuffle"), "repeat" to tr("Ulang", "Repeat"), "back" to tr("Undur 10 saat", "Back 10 seconds"), "forward" to tr("Maju 10 saat", "Forward 10 seconds"), "later" to tr("Dengar kemudian", "Listen later"), "sleep" to tr("Pemasa tidur", "Sleep timer"))

/** What Mouara does outside its own pages: notification, links, screen saver, automation, car. */
@Composable
fun AroundRows() {
    val on = Opt.notifButtons.now().split(',').filter { k -> buttonNames.any { it.first == k } }
    SLabel(tr("Notifikasi dan pautan", "Notification and links"))
    SGroup {
        SRow(R.drawable.ic_bell, tr("Butang dalam notifikasi", "Buttons in the notification"), on.mapNotNull { k -> buttonNames.firstOrNull { it.first == k }?.second }.joinToString(", ").ifEmpty { tr("Tiada", "None") }) { buttonsSheet() }
        SChoice(R.drawable.ic_link, tr("Pautan dari app lain", "Links from other apps"), Opt.shareTo, listOf("play" to tr("Main terus", "Play right away"), "next" to tr("Main seterusnya", "Play next"), "queue" to tr("Hujung barisan", "End of the queue"), "ask" to tr("Tanya aku", "Ask me")))
        SToggle(R.drawable.ic_download, tr("Beritahu bila muat turun siap", "Tell me when downloads are done"), Opt.downloadNote, divider = false)
    }
    SLabel(tr("Telefon dan kereta", "Phone and car"))
    SGroup {
        SRow(R.drawable.ic_clock, tr("Penyelamat skrin", "Screen saver"), tr("Jam dan cover semasa mengecas. Pilih \"Jam Mouara\" dalam tetapan telefon.", "Clock and cover while charging. Choose \"Mouara clock\" in the phone's settings.")) { runCatching { App.startActivity(Intent(Settings.ACTION_DREAM_SETTINGS)) }.onFailure { Overlay.toast(tr("Telefon ini tiada penyelamat skrin", "This phone has no screen saver")) } }
        SRow(R.drawable.ic_car, "Android Auto", tr("Cara menunjukkan Mouara di skrin kereta", "How to show Mouara on the car's screen")) { autoSheet() }
        SToggle(R.drawable.ic_zap, tr("Benarkan Tasker mengawal", "Let Tasker take control"), Opt.tasker, tr("App automasi boleh memainkan dan menjeda Mouara", "Automation apps may play and pause Mouara"), divider = Opt.tasker.now())
        if (Opt.tasker.now()) SRow(R.drawable.ic_info, tr("Arahan yang tersedia", "Available commands"), divider = false) { taskerSheet() }
    }
}

private fun buttonsSheet() = Overlay.sheet { _ ->
    val on = Opt.notifButtons.now().split(',').filter { it.isNotBlank() }
    SheetTitle(tr("Butang dalam notifikasi", "Buttons in the notification"), tr("Paling banyak dua, di sebelah butang main", "At most two, beside the play button"))
    buttonNames.forEach { (k, n) -> MenuItem(n, if (k in on) R.drawable.ic_check else null, tint = M.c.accent) { Haptic.tick(); Opt.notifButtons.value = (if (k in on) on - k else (on + k).takeLast(2)).joinToString(",") } }
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun Say(t: String) = Text(t, style = M.t.body, color = M.c.text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))

private fun autoSheet() = Overlay.sheet { _ ->
    SheetTitle("Android Auto")
    Say(tr("Android Auto hanya menunjukkan app dari Play Store, melainkan kau benarkan sendiri:", "Android Auto only shows apps from the Play Store unless you allow others yourself:"))
    Say(tr("1. Buka Android Auto dalam tetapan telefon.\n2. Ketik \"Versi\" sepuluh kali sampai ditanya tentang tetapan pembangun, kemudian terima.\n3. Dalam menu tiga titik, buka \"Tetapan pembangun\".\n4. Hidupkan \"Sumber tidak diketahui\".\n5. Sambung semula telefon ke kereta.", "1. Open Android Auto in the phone's settings.\n2. Tap \"Version\" ten times until it asks about developer settings, then accept.\n3. In the three-dot menu, open \"Developer settings\".\n4. Turn on \"Unknown sources\".\n5. Connect the phone to the car again."))
    Say(tr("Ciri ini belum diuji di kereta sebenar.", "This has not been tried in a real car yet."))
    Spacer(Modifier.height(8.dp))
}

private fun taskerSheet() = Overlay.sheet { _ ->
    SheetTitle(tr("Arahan untuk Tasker", "Commands for Tasker"), "Send Intent · Broadcast Receiver")
    Say("Package: ${App.ctx.packageName}\nAction: ${ControlReceiver.HEAD}…")
    ControlReceiver.actions.forEach { a -> MenuItem(a, R.drawable.ic_copy, value = when (a) { "PLAYLIST" -> "Extra name:…"; "SLEEP" -> "Extra minutes:30"; else -> null }) { (App.ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Mouara", ControlReceiver.HEAD + a)); Overlay.toast(tr("Disalin", "Copied"), R.drawable.ic_check) } }
    Say(tr("Android mungkin tak membenarkan muzik dimulakan bila Mouara ditutup sepenuhnya. Menjeda dan melangkau sentiasa berfungsi semasa muzik hidup.", "Android may not allow music to start while Mouara is fully closed. Pausing and skipping always work while music is on."))
    Spacer(Modifier.height(8.dp))
}
