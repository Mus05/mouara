package com.mouara.music.ui.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Safe
import com.mouara.music.core.SettingsDiary
import com.mouara.music.core.Stops
import com.mouara.music.core.tr
import com.mouara.music.playback.AudioFx
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.theme.M
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** At the top of Settings after a visit to safe mode, for as long as something is switched off. */
@Composable
internal fun SwitchedOffRow() {
    val off = remember { Safe.switchedOff }
    if (off.isEmpty()) return
    SGroup {
        SRow(R.drawable.ic_shield, tr("Dimatikan selepas ranap", "Switched off after a crash"), off.joinToString { Safe.name(it) } + ". " + tr("Ketik untuk hidupkan semula.", "Tap to switch back on."), divider = false) {
            Overlay.confirm(tr("Hidupkan semua semula?", "Switch everything back on?"), tr("Mouara akan dibuka semula. Jika ia ranap lagi, mod selamat kembali.", "Mouara opens again. If it crashes again, safe mode comes back."), tr("Hidupkan", "Switch on")) { Safe.switchOn(); restartApp() }
        }
    }
}

private fun restartApp() {
    val i = Intent(App.ctx, com.mouara.music.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    com.mouara.music.data.Library.saveNow(); com.mouara.music.core.Prefs.sp.edit().commit()
    App.startActivity(i); Runtime.getRuntime().exit(0)
}

internal fun settingsDiarySheet() = Overlay.sheet { dismiss ->
    val days = remember { SettingsDiary.days().map { it to SettingsDiary.changes(it) }.filter { it.second > 0 } }
    SheetTitle(tr("Tetapan hari sebelumnya", "Settings of an earlier day"), tr("Seperti semasa app mula-mula dibuka pada hari itu. Lagu dan akaun tidak disentuh.", "As they were when the app was first opened that day. Songs and accounts are not touched."))
    days.forEach { (f, n) -> MenuItem(SettingsDiary.label(f), R.drawable.ic_rotate_ccw, value = tr("$n berbeza", "$n different")) {
        dismiss(); if (SettingsDiary.restore(f)) { AudioFx.reload(); App.instance.applyLocale(); Haptic.thump(); Overlay.toast(tr("Tetapan ${SettingsDiary.label(f)} digunakan", "Settings of ${SettingsDiary.label(f)} in use"), R.drawable.ic_check) }
    } }
    if (days.isEmpty()) Text(tr("Tiada tetapan yang berubah sejak hari-hari sebelumnya.", "No setting has changed since the earlier days."), style = M.t.subhead, color = M.c.text2, modifier = Modifier.padding(20.dp))
    Spacer(Modifier.height(6.dp))
}

/** What each maker calls its limits, and where they are. */
internal object Limits {
    class Guide(val phone: String, val steps: List<String>)

    fun of(maker: String = Build.MANUFACTURER): Guide = when (maker.lowercase()) {
        "xiaomi", "redmi", "poco" -> Guide("HyperOS / MIUI", listOf(
            tr("Info app, Penjimat bateri: pilih \"Tiada sekatan\"", "App info, Battery saver: choose \"No restrictions\""), tr("Hidupkan \"Automula\" untuk Mouara", "Turn on \"Autostart\" for Mouara"),
            tr("Senarai app terkini: tekan lama Mouara, kemudian ketik kunci", "Recent apps: hold Mouara, then tap the lock")))
        "samsung" -> Guide("One UI", listOf(
            tr("Info app, Bateri: pilih \"Tidak terhad\"", "App info, Battery: choose \"Unrestricted\""), tr("Tetapan, Bateri, Had penggunaan latar belakang: tambah Mouara dalam \"App tak pernah tidur\"", "Settings, Battery, Background usage limits: add Mouara to \"Never sleeping apps\"")))
        "oppo", "realme", "oneplus" -> Guide("ColorOS / OxygenOS", listOf(
            tr("Info app, Penggunaan bateri: benarkan aktiviti latar belakang", "App info, Battery usage: allow background activity"), tr("Benarkan \"Lancar automatik\"", "Allow \"Auto launch\""), tr("Senarai app terkini: buka menu Mouara, kemudian pilih Kunci", "Recent apps: open Mouara's menu, then choose Lock")))
        "vivo", "iqoo" -> Guide("Funtouch / OriginOS", listOf(
            tr("Tetapan, Bateri, Penggunaan kuasa latar belakang: benarkan Mouara", "Settings, Battery, Background power use: allow Mouara"), tr("Pengurus kebenaran: hidupkan \"Automula\"", "Permission manager: turn on \"Autostart\"")))
        "huawei", "honor" -> Guide("EMUI / MagicOS", listOf(
            tr("Tetapan, Bateri, Pelancaran app: tukar Mouara kepada \"Urus secara manual\"", "Settings, Battery, App launch: set Mouara to \"Manage manually\""), tr("Hidupkan ketiga-tiga suis di situ", "Turn on all three switches there")))
        else -> Guide("Android", listOf(tr("Info app, Bateri: pilih \"Tidak terhad\"", "App info, Battery: choose \"Unrestricted\"")))
    }

    private val autostart = listOf(
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity", "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.oplus.safecenter" to "com.oplus.safecenter.permission.startup.StartupAppListActivity", "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
    )
    /** Many makers hide this page or move it: false when none of the known ones opens. */
    fun openAutostart(ctx: Context): Boolean = autostart.any { (p, c) -> runCatching { ctx.startActivity(Intent().setComponent(ComponentName(p, c)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    val hasAutostart: Boolean get() = Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco", "oppo", "realme", "oneplus", "vivo", "iqoo", "huawei", "honor")
}

/** Why music stopped by itself, and how to keep the phone from doing it. */
@Composable
internal fun BackgroundScreen() {
    val ctx = LocalContext.current; val c = M.c
    var free by remember { mutableStateOf(true) }; var seen by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { free = ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true; onPauseOrDispose { } }
    val stops = remember(seen) { Stops.all }; val guide = remember { Limits.of() }; val fmt = remember { SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()) }
    LargeTitleScreen(tr("Muzik terhenti sendiri", "Music stops by itself"), actions = {}) {
        item(key = "now") {
            SGroup {
                SRow(if (free) R.drawable.ic_badge_check else R.drawable.ic_octagon_exclamation_point, if (free) tr("Android tidak mengehadkan Mouara", "Android does not limit Mouara") else tr("Android boleh mengehadkan Mouara", "Android may limit Mouara"),
                    if (free) tr("Pengeluar telefon mungkin ada had sendiri, lihat di bawah", "The phone's maker may have limits of its own, see below") else tr("Ikut langkah di bawah jika muzik kerap berhenti", "Follow the steps below if music often stops"), divider = false)
            }
        }
        item(key = "steps") {
            SLabel(tr("Langkah untuk ${guide.phone}", "Steps for ${guide.phone}"))
            SGroup {
                guide.steps.forEachIndexed { i, s -> SRow(null, "${i + 1}. $s", divider = i < guide.steps.lastIndex) }
            }
            SGroup {
                SRow(R.drawable.ic_settings, tr("Buka info app", "Open app info"), divider = Limits.hasAutostart) { runCatching { App.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) } }
                if (Limits.hasAutostart) SRow(R.drawable.ic_refresh_cw, tr("Buka halaman automula", "Open the autostart page"), divider = false) { if (!Limits.openAutostart(ctx)) Overlay.toast(tr("Halaman itu tak dapat dibuka dari sini", "That page cannot be opened from here")) }
            }
        }
        item(key = "stops") {
            SLabel(tr("Kali muzik terhenti", "When music stopped"))
            SGroup {
                if (stops.isEmpty()) SRow(R.drawable.ic_check, tr("Tiada direkod", "None recorded"), tr("Jika telefon menutup Mouara di tengah lagu, sebabnya muncul di sini", "If the phone closes Mouara in the middle of a song, the reason shows up here"), divider = false)
                else {
                    stops.forEach { s -> SRow(R.drawable.ic_circle_pause, fmt.format(Date(s.at)), Stops.explain(s.why)) }
                    SRow(R.drawable.ic_trash, tr("Kosongkan", "Clear"), chevron = false, divider = false) { Stops.forget(); seen++ }
                }
            }
            if (Build.VERSION.SDK_INT < 30) Text(tr("Sebab hanya diberi oleh Android 11 ke atas.", "Only Android 11 and later give the reason."), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp))
        }
    }
}
