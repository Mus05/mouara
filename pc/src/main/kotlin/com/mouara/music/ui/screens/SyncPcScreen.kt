package com.mouara.music.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.backup.Backup
import com.mouara.music.backup.WifiReceive
import com.mouara.music.backup.WifiShare
import com.mouara.music.core.FileDialogs
import com.mouara.music.core.tr
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.painterResource
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Moves a backup between this PC and the phone over the local Wi-Fi, with a QR code each way.
 * PC → phone: this PC serves the backup behind a one-time link that Mouara on the phone scans.
 * Phone → PC: the code opens an upload page in the phone's browser (see [WifiReceive]); a backup file
 * copied over some other way can be opened directly too.
 */
@Composable
fun SyncPcScreen() {
    val c = M.c
    val scope = rememberCoroutineScope()
    val link by WifiShare.state.collectAsState()
    val served by WifiShare.served.collectAsState()
    var receiving by remember { mutableStateOf(false) }
    val qr = remember(link) { link?.let { runCatching { Backup.qr(it) }.getOrNull() } }
    val inLink by WifiReceive.state.collectAsState()
    val inResult by WifiReceive.result.collectAsState()
    val inQr = remember(inLink) { inLink?.let { runCatching { Backup.qr(it) }.getOrNull() } }
    DisposableEffect(Unit) { onDispose { WifiShare.stop(); WifiReceive.stop() } }
    androidx.compose.runtime.LaunchedEffect(inResult) {
        inResult?.onSuccess { n -> Overlay.toast(tr("Diterima · $n item dipulihkan", "Received · $n items restored")) }
            ?.onFailure { Overlay.toast(it.message ?: tr("Fail itu bukan sandaran Mouara", "That file isn't a Mouara backup")) }
    }

    fun openFile() = scope.launch {
        val f = withContext(Dispatchers.IO) { FileDialogs.open(tr("Pilih fail sandaran Mouara", "Choose a Mouara backup file"), "json") } ?: return@launch
        Backup.readFrom(f).onSuccess { n -> Overlay.toast(tr("Dipulihkan · $n item", "Restored · $n items")) }.onFailure { Overlay.toast(it.message ?: "Error") }
    }

    LargeTitleScreen(tr("Segerak dengan telefon", "Sync with your phone"), actions = {}) {
        item(key = "hero") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(84.dp).clip(CircleShape).background(Brush.linearGradient(listOf(c.accent, Color(0xFF8E7CF0)))),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.ic_monitor_smartphone), null, tint = Color.White, modifier = Modifier.size(40.dp)) }
                Spacer(Modifier.height(14.dp))
                Text(
                    tr("Lagu disukai, playlist, sejarah dan tetapan dihantar terus antara PC dan telefon dalam Wi-Fi yang sama. Tiada awan, tiada akaun.",
                        "Liked songs, playlists, history and settings go straight between this PC and your phone on the same Wi-Fi. No cloud, no account."),
                    style = M.t.subhead, color = c.text2, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 560.dp),
                )
            }
        }
        item(key = "cards") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.Top,
            ) {
                Column(
                    Modifier.weight(1f).widthIn(max = 460.dp).clip(RoundedRectangle(28.dp)).background(c.card).padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(tr("Hantar ke telefon", "Send to your phone"), style = M.t.headline, color = c.text)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (link == null) tr("Mulakan, kemudian dalam Mouara di telefon: Tetapan → Segerak dengan Mouara PC → Imbas kod QR.",
                            "Start, then in Mouara on the phone: Settings → Sync with Mouara PC → Scan QR code.")
                        else tr("Biarkan skrin ini terbuka. Kod sah selama 10 minit.", "Keep this screen open. The code works for 10 minutes."),
                        style = M.t.footnote, color = c.text2, textAlign = TextAlign.Center,
                    )
                    if (qr != null) {
                        Spacer(Modifier.height(16.dp))
                        Box(Modifier.clip(RoundedRectangle(22.dp)).background(Color.White).padding(12.dp)) {
                            Image(qr, tr("Kod QR", "QR code"), Modifier.size(232.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(if (served > 0) Color(0xFF30D158) else c.accent))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (served > 0) tr("Dihantar $served kali", "Sent $served times") else tr("Menunggu telefon…", "Waiting for the phone…"),
                                style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    AccentButton(
                        if (link == null) tr("Tunjuk kod QR", "Show QR code") else tr("Henti kongsi", "Stop sharing"),
                        if (link == null) R.drawable.ic_qr_code else R.drawable.ic_x,
                        {
                            if (link != null) WifiShare.stop()
                            else if (WifiShare.start() == null) Overlay.toast(tr("Sambung ke Wi-Fi dahulu", "Connect to Wi-Fi first"))
                        },
                        Modifier.fillMaxWidth(),
                        filled = link == null,
                    )
                }
                Column(
                    Modifier.weight(1f).widthIn(max = 460.dp).clip(RoundedRectangle(28.dp)).background(c.card).padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(tr("Terima dari telefon", "Receive from your phone"), style = M.t.headline, color = c.text)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (inLink == null) tr("Tunjuk kod QR, kemudian imbas dengan Mouara di telefon. Data di PC ini akan diganti.",
                            "Show the QR code, then scan it with Mouara on the phone. Data on this PC will be replaced.")
                        else tr("Di telefon (Mouara 1.4 ke atas): Tetapan → Segerak dengan Mouara PC → Imbas kod QR, kemudian sahkan Hantar.\n\n" +
                            "Mouara lama: Tetapan → Data → Eksport ke fail, imbas kod ini dengan kamera telefon, dan pilih fail itu pada halaman yang terbuka.",
                            "On the phone (Mouara 1.4 or newer): Settings → Sync with Mouara PC → Scan QR code, then confirm Send.\n\n" +
                            "Older Mouara: Settings → Data → Export to file, scan this code with the phone's camera, and pick that file on the page that opens."),
                        style = M.t.footnote, color = c.text2, textAlign = if (inLink == null) TextAlign.Center else TextAlign.Start,
                    )
                    if (inQr != null) {
                        Spacer(Modifier.height(16.dp))
                        Box(Modifier.clip(RoundedRectangle(22.dp)).background(Color.White).padding(12.dp)) {
                            Image(inQr, tr("Kod QR", "QR code"), Modifier.size(232.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(c.accent))
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Menunggu telefon…", "Waiting for the phone…"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text)
                        }
                    } else if (inResult?.isSuccess == true) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF30D158)))
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Diterima dan dipulihkan", "Received and restored"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    if (receiving) CircularProgressIndicator(color = c.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                    else {
                        AccentButton(
                            if (inLink == null) tr("Tunjuk kod QR", "Show QR code") else tr("Henti menunggu", "Stop waiting"),
                            if (inLink == null) R.drawable.ic_qr_code else R.drawable.ic_x,
                            {
                                if (inLink != null) WifiReceive.stop()
                                else if (WifiReceive.start() == null) Overlay.toast(tr("Sambung ke Wi-Fi dahulu", "Connect to Wi-Fi first"))
                            },
                            Modifier.fillMaxWidth(),
                            filled = inLink == null,
                        )
                        Spacer(Modifier.height(10.dp))
                        AccentButton(tr("Buka fail sandaran", "Open backup file"), R.drawable.ic_file_down, { openFile() }, Modifier.fillMaxWidth(), filled = false)
                    }
                }
            }
        }
        item(key = "note") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                Icon(painterResource(R.drawable.ic_shield), null, tint = c.text3, modifier = Modifier.size(18.dp))
                Text(
                    tr("Akaun YouTube Music dan kata laluan tidak pernah dihantar.", "Your YouTube Music account and passwords are never sent."),
                    style = M.t.footnote, color = c.text3,
                )
            }
        }
    }
}
