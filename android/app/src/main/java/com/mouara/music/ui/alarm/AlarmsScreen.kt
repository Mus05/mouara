package com.mouara.music.ui.alarm

import com.mouara.music.ui.screens.card
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.Alarm
import com.mouara.music.playback.Alarms
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.LocalBackdrop
import com.mouara.music.ui.glass.kit.LiquidToggle
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.theme.M
import java.util.Calendar

internal fun sourceName(k: String): String = when { k == "downloads" -> tr("Lagu dimuat turun", "Downloaded songs"); k == "queue" -> tr("Barisan terakhir", "The last queue"); k.startsWith("list:") -> Library.playlist(k.removePrefix("list:"))?.name ?: tr("Playlist yang dah dipadam", "A deleted playlist"); else -> tr("Lagu disukai", "Liked songs") }

private fun until(a: Alarm): String { val m = ((Alarms.next(a) - System.currentTimeMillis()) / 60_000).coerceAtLeast(0) + 1; return if (m < 60) tr("dalam $m minit", "in $m min") else tr("dalam ${m / 60} jam ${m % 60} minit", "in ${m / 60} h ${m % 60} min") }

private fun saved(ctx: Context, a: Alarm) { Alarms.put(ctx, a); if (a.on) Overlay.toast("%02d:%02d · ".format(a.hour, a.minute) + until(a), R.drawable.ic_clock) }

private fun ask(ctx: Context, h: Int, m: Int, done: (Int, Int) -> Unit) = TimePickerDialog(ctx, { _, a, b -> done(a, b) }, h, m, android.text.format.DateFormat.is24HourFormat(ctx)).show()

@Composable
fun AlarmsScreen() {
    val ctx = LocalContext.current; val c = M.c; Alarms.pref.now()
    val all = Alarms.all
    var exact by remember { mutableStateOf(true) }; var full by remember { mutableStateOf(true) }; var notes by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        val m = ctx.getSystemService(NotificationManager::class.java)
        exact = Alarms.allowed(ctx); full = Build.VERSION.SDK_INT < 34 || m?.canUseFullScreenIntent() != false; notes = m?.areNotificationsEnabled() != false
        if (exact) Alarms.schedule(ctx)
        onPauseOrDispose { }
    }
    LargeTitleScreen(tr("Penggera", "Alarm"), actions = {}) {
        if (!exact || !full || !notes) item(key = "may") {
            SGroup {
                if (!notes) SRow(R.drawable.ic_bell_off, tr("Notifikasi dimatikan", "Notifications are off"), tr("Penggera tak dapat dipapar. Ketik untuk benarkan.", "The alarm cannot be shown. Tap to allow."), divider = !exact || !full) { runCatching { App.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) } }
                if (!exact) SRow(R.drawable.ic_clock, tr("Penggera belum dibenarkan", "Alarms are not allowed yet"), tr("Ketik, kemudian hidupkan untuk Mouara.", "Tap, then turn it on for Mouara."), divider = !full) { if (Build.VERSION.SDK_INT >= 31) runCatching { App.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))) } }
                if (!full) SRow(R.drawable.ic_maximize, tr("Tak boleh muncul atas skrin kunci", "Cannot show over the lock screen"), tr("Penggera tetap berbunyi. Ketik untuk benarkan skrin penuh.", "The alarm still sounds. Tap to allow the full screen."), divider = false) { if (Build.VERSION.SDK_INT >= 34) runCatching { App.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}"))) } }
            }
        }
        item(key = "new") { Box(Modifier.padding(16.dp)) { AccentButton(tr("Penggera baharu", "New alarm"), R.drawable.ic_plus, { val k = Calendar.getInstance(); ask(ctx, 7, 0) { h, m -> val a = Alarm(Alarms.newId(), h, m); saved(ctx, a); editSheet(ctx, a) }; k.time }, Modifier.fillMaxWidth()) } }
        if (all.isEmpty()) item { EmptyState(R.drawable.ic_clock, tr("Belum ada penggera", "No alarms yet"), tr("Bangun dengan lagu kau. Tanpa internet, lagu dalam telefon dimainkan, atau bunyi penggera telefon.", "Wake up with your songs. Without internet, songs on the phone play, or the phone's own alarm sound.")) }
        items(all, key = { it.id }) { a ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().card(RoundedRectangle(24.dp)).pressable({ editSheet(ctx, a) }).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("%02d:%02d".format(a.hour, a.minute), style = M.t.largeTitle.copy(fontWeight = FontWeight.SemiBold), color = if (a.on) c.text else c.text3)
                    Text(Alarms.days(a) + " · " + sourceName(a.source), style = M.t.subhead, color = c.text2); if (a.on) Text(until(a), style = M.t.footnote, color = c.accent)
                }
                LiquidToggle(selected = { a.on }, onSelect = { v -> if (v != a.on) { Haptic.tick(); saved(ctx, a.copy(on = v)) } }, backdrop = LocalBackdrop.current, accent = if (c.dark) Color(0xFF30D158) else Color(0xFF1C1C1E), light = !c.dark)
            }
        }
        item(key = "note") { Text(tr("Guna kelantangan penggera telefon. Jika telefon dimatikan, penggera tidak berbunyi.", "Uses the phone's alarm volume. It does not ring while the phone is switched off."), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp)) }
    }
}

private fun editSheet(ctx: Context, first: Alarm) = Overlay.sheet { dismiss ->
    Alarms.pref.now()
    val a = Alarms.all.firstOrNull { it.id == first.id } ?: first; val c = M.c
    SheetTitle("%02d:%02d".format(a.hour, a.minute), Alarms.days(a))
    MenuItem(tr("Tukar masa", "Change the time"), R.drawable.ic_clock) { ask(ctx, a.hour, a.minute) { h, m -> saved(ctx, a.copy(hour = h, minute = m, on = true)) } }
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(tr("I", "M"), tr("S", "T"), tr("R", "W"), tr("K", "T"), tr("J", "F"), "S", tr("A", "S")).forEachIndexed { i, n ->
            val d = i + 1; val on = d in a.days
            Box(Modifier.size(42.dp).clip(CircleShape).background(if (on) c.accent else c.chip).pressable({ Haptic.tick(); Alarms.put(ctx, a.copy(days = if (on) a.days - d else a.days + d)) }), contentAlignment = Alignment.Center) { Text(n, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = if (on) Color.White else c.text) }
        }
    }
    MenuItem(tr("Lagu", "Songs"), R.drawable.io_musical_note, value = sourceName(a.source)) {
        val lists = Library.data.value.playlists.filter { it.songs.isNotEmpty() }.map { "list:${it.id}" to it.name }
        Overlay.choose(tr("Lagu", "Songs"), listOf("liked", "downloads", "queue").map { it to sourceName(it) } + lists, a.source) { Alarms.put(ctx, a.copy(source = it)) }
    }
    MenuItem(tr("Naik perlahan", "Rise slowly"), if (a.rise) R.drawable.ic_check else null, value = tr("Kira-kira seminit", "About a minute"), tint = c.accent) { Haptic.tick(); Alarms.put(ctx, a.copy(rise = !a.rise)) }
    MenuItem(tr("Padam penggera", "Delete alarm"), R.drawable.ic_trash, danger = true) { dismiss(); Alarms.remove(ctx, a) }
    Spacer(Modifier.height(6.dp))
}
