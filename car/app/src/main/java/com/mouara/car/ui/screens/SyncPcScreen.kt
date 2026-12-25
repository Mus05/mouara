package com.mouara.car.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.kyant.shapes.RoundedRectangle
import com.mouara.car.R
import com.mouara.car.backup.Backup
import com.mouara.car.backup.WifiShare
import com.mouara.car.core.tr
import com.mouara.car.ui.components.AccentButton
import com.mouara.car.ui.components.Overlay
import com.mouara.car.ui.theme.M
import kotlinx.coroutines.launch

/**
 * Moves a backup between devices over the local Wi-Fi: this phone serves it behind a one-time QR link, and
 * another phone (or Mouara PC) scans the code to pull it. The other way round, this phone scans their code.
 */
@Composable
fun SyncPcScreen() {
    val c = M.c
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val link by WifiShare.state.collectAsState()
    val served by WifiShare.served.collectAsState()
    var receiving by remember { mutableStateOf(false) }
    val qr = remember(link) { link?.let { runCatching { Backup.qr(it) }.getOrNull()?.asImageBitmap() } }
    val inLink by com.mouara.car.backup.WifiReceive.state.collectAsState()
    val gotItems by com.mouara.car.backup.WifiReceive.received.collectAsState()
    val inQr = remember(inLink) { inLink?.let { runCatching { Backup.qr(it) }.getOrNull()?.asImageBitmap() } }
    // Most head units have no camera: the scan card only shows when there is one.
    val hasCamera = remember { ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY) }
    DisposableEffect(Unit) { onDispose { WifiShare.stop(); com.mouara.car.backup.WifiReceive.stop() } }
    androidx.compose.runtime.LaunchedEffect(gotItems) {
        gotItems?.let { Overlay.toast(tr("Diterima dari telefon · $it item", "Received from your phone · $it items")) }
    }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { r ->
        val text = r.contents ?: return@rememberLauncherForActivityResult
        if (Backup.isSendLink(text)) {
            // Mouara PC is waiting to receive: this phone sends, nothing here is replaced.
            Overlay.confirm(
                tr("Hantar ke Mouara PC?", "Send to Mouara PC?"),
                tr("Lagu disukai, playlist, sejarah dan tetapan telefon ini akan menggantikan data di PC.", "This phone's liked songs, playlists, history and settings will replace the data on the PC."),
                tr("Hantar", "Send"),
            ) {
                receiving = true
                scope.launch {
                    Backup.sendTo(text)
                        .onSuccess { n -> Overlay.toast(tr("Dihantar ke PC · $n item", "Sent to the PC · $n items")) }
                        .onFailure { Overlay.toast(it.message ?: tr("Gagal menghantar", "Couldn't send")) }
                    receiving = false
                }
            }
            return@rememberLauncherForActivityResult
        }
        receiving = true
        scope.launch {
            Backup.receive(text)
                .onSuccess { n -> Overlay.toast(tr("Diterima · $n item dipulihkan", "Received · $n items restored")) }
                .onFailure { Overlay.toast(it.message ?: tr("Gagal menerima", "Couldn't receive")) }
            receiving = false
        }
    }
    fun scan() = scanner.launch(
        ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt(tr("Imbas kod QR Mouara", "Scan a Mouara QR code"))
            .setBeepEnabled(false).setOrientationLocked(true),
    )

    LargeTitleScreen(tr("Pindah & segerak", "Transfer & sync"), actions = {}) {
        item(key = "hero") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(84.dp).clip(CircleShape).background(Brush.linearGradient(listOf(c.accent, Color(0xFF8E7CF0)))),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.ic_monitor_smartphone), null, tint = Color.White, modifier = Modifier.size(40.dp)) }
                Spacer(Modifier.height(14.dp))
                Text(
                    tr("Lagu disukai, playlist, sejarah dan tetapan dihantar terus antara peranti dalam Wi-Fi yang sama. Tiada awan, tiada akaun.",
                        "Liked songs, playlists, history and settings go straight between devices on the same Wi-Fi. No cloud, no account."),
                    style = M.t.subhead, color = c.text2, textAlign = TextAlign.Center,
                )
            }
        }
        item(key = "car-receive") {
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().clip(RoundedRectangle(28.dp)).background(c.card).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(tr("Terima dari telefon", "Receive from your phone"), style = M.t.headline, color = c.text)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (inLink == null) tr("Sambungkan head unit ke Wi-Fi atau hotspot telefon, mulakan, kemudian di telefon buka Mouara → Tetapan → Segerak dengan Mouara PC → Imbas kod QR.",
                        "Put the head unit on Wi-Fi or your phone's hotspot, start, then on the phone open Mouara → Settings → Sync with Mouara PC → Scan QR code.")
                    else tr("Imbas kod ini dengan Mouara di telefon. Data di sini akan diganti. Kod sah 10 minit.", "Scan this code with Mouara on your phone. The data here will be replaced. The code works for 10 minutes."),
                    style = M.t.footnote, color = c.text2, textAlign = TextAlign.Center,
                )
                if (inQr != null) {
                    Spacer(Modifier.height(16.dp))
                    Box(Modifier.clip(RoundedRectangle(22.dp)).background(Color.White).padding(12.dp)) {
                        Image(inQr, tr("Kod QR", "QR code"), Modifier.size(232.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (gotItems != null) Color(0xFF30D158) else c.accent))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            gotItems?.let { tr("Diterima · $it item", "Received · $it items") } ?: tr("Menunggu telefon…", "Waiting for the phone…"),
                            style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                AccentButton(
                    if (inLink == null) tr("Mula terima", "Start receiving") else tr("Henti", "Stop"),
                    if (inLink == null) R.drawable.ic_qr_code else R.drawable.ic_x,
                    {
                        if (inLink != null) com.mouara.car.backup.WifiReceive.stop()
                        else if (com.mouara.car.backup.WifiReceive.start(ctx) == null) Overlay.toast(tr("Sambung ke Wi-Fi atau hotspot dahulu", "Connect to Wi-Fi or a hotspot first"))
                    },
                    Modifier.fillMaxWidth(),
                    filled = inLink == null,
                )
            }
        }
        item(key = "share") {
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().clip(RoundedRectangle(28.dp)).background(c.card).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(tr("Hantar dari head unit ini", "Send from this head unit"), style = M.t.headline, color = c.text)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (link == null) tr("Mulakan, kemudian imbas kod dengan Mouara di peranti lain atau Mouara PC.", "Start, then scan the code with Mouara on another device or Mouara PC.")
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
                            if (served > 0) tr("Dihantar $served kali", "Sent $served times") else tr("Menunggu peranti lain…", "Waiting for the other device…"),
                            style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                AccentButton(
                    if (link == null) tr("Mula kongsi", "Start sharing") else tr("Henti kongsi", "Stop sharing"),
                    if (link == null) R.drawable.ic_qr_code else R.drawable.ic_x,
                    {
                        if (link != null) WifiShare.stop()
                        else if (WifiShare.start(ctx) == null) Overlay.toast(tr("Sambung ke Wi-Fi dahulu", "Connect to Wi-Fi first"))
                    },
                    Modifier.fillMaxWidth(),
                    filled = link == null,
                )
            }
        }
        if (hasCamera) item(key = "receive") {
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().clip(RoundedRectangle(28.dp)).background(c.card).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(tr("Imbas kod dari peranti lain", "Scan the other device's code"), style = M.t.headline, color = c.text)
                Spacer(Modifier.height(4.dp))
                Text(
                    tr("Kod \"Hantar\" dari peranti lain: data di sini akan diganti. Kod \"Terima dari telefon\" pada Mouara PC: telefon ini menghantar datanya ke PC.",
                        "A \"Send\" code from the other device replaces the data here. The \"Receive from your phone\" code on Mouara PC makes this phone send its data to the PC."),
                    style = M.t.footnote, color = c.text2, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                if (receiving) CircularProgressIndicator(color = c.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                else AccentButton(tr("Imbas kod QR", "Scan QR code"), R.drawable.ic_scan, { scan() }, Modifier.fillMaxWidth(), filled = false)
            }
        }
        item(key = "note") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(painterResource(R.drawable.ic_shield), null, tint = c.text3, modifier = Modifier.size(18.dp))
                Text(
                    tr("Akaun YouTube Music dan kata laluan tidak pernah dihantar.", "Your YouTube Music account and passwords are never sent."),
                    style = M.t.footnote, color = c.text3, modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
