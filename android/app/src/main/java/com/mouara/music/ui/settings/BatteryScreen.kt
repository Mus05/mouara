package com.mouara.music.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Eco
import com.mouara.music.core.EcoMeter
import com.mouara.music.core.Fx
import com.mouara.music.core.Phone
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.theme.M

/** How things stand, in one line, for the Settings page. */
@Composable
internal fun batteryLine(): String {
    val on by Eco.on.collectAsState(); val mode = Eco.mode.now(); val below = Eco.below.now()
    return when { on -> tr("Sedang menjimatkan bateri", "Saving battery now"); mode == "off" -> tr("Mod jimat dimatikan", "Saving is off"); else -> tr("Automatik di bawah $below%", "Automatic below $below%") }
}

@Composable
internal fun BatteryScreen() {
    val c = M.c; val ctx = LocalContext.current
    val on by Eco.on.collectAsState(); val level by Phone.battery.collectAsState(); val charging by Phone.charging.collectAsState(); val saver by Phone.saver.collectAsState()
    val mode = Eco.mode.now(); val below = Eco.below.now()
    var free by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) { free = ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true; onPauseOrDispose { } }
    LargeTitleScreen(tr("Bateri", "Battery"), actions = {}) {
        item(key = "mode") {
            SGroup {
                SRow(R.drawable.ic_leaf, if (on) tr("Sedang menjimatkan bateri", "Saving battery now") else tr("Mod jimat bateri berehat", "Not saving right now"), when {
                    on && mode == "on" -> tr("Sentiasa hidup", "Always on"); on && saver -> tr("Penjimat bateri telefon hidup", "Your phone's battery saver is on"); on -> tr("Bateri $level%", "Battery at $level%")
                    charging -> tr("Sedang dicas", "Charging"); mode == "off" -> tr("Dimatikan", "Turned off"); else -> tr("Bateri $level%, bermula pada $below%", "Battery at $level%, starts at $below%")
                })
                SChoice(R.drawable.ic_sliders_horizontal, tr("Mod jimat bateri", "Battery saving"), Eco.mode, listOf("off" to tr("Mati", "Off"), "auto" to tr("Automatik", "Automatic"), "on" to tr("Sentiasa", "Always")), divider = mode == "auto")
                if (mode == "auto") SIntSlider(R.drawable.ic_zap, tr("Bermula pada", "Starts at"), Eco.below, 5..80, "%", divider = false)
            }
            Text(tr("Automatik juga hidup bila penjimat bateri telefon dihidupkan, dan berhenti semasa dicas.", "Automatic also starts with your phone's own battery saver, and stops while charging."), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp))
        }
        item(key = "what") {
            SLabel(tr("Yang berehat", "What rests"))
            SGroup {
                SToggle(R.drawable.ic_sparkles, tr("Kesan dan animasi", "Effects and animation"), Fx.ecoBattery, tr("Aurora, visualiser, cover 3D dan latar bergerak", "Aurora, visualiser, 3D covers and moving backgrounds"))
                SToggle(R.drawable.ic_smartphone, tr("Skrin 60 Hz", "60 Hz screen"), Eco.screen, tr("Skrol kurang licin, skrin guna kurang kuasa", "Scrolling is less smooth, the screen uses less power"))
                SToggle(R.drawable.ic_wifi, tr("Talian internet", "Internet use"), Eco.net, tr("Lagu seterusnya diambil sekali gus. Kawan nampak lagu kau hanya semasa tab Geng dibuka atau dengar bersama.", "The next song is fetched in one go. Friends see your song only while the Geng tab is open or you listen together."))
                SToggle(R.drawable.ic_app_window, "Dynamic Island", Eco.island)
                SToggle(R.drawable.ic_vibrate, tr("Goncang dan terbalikkan", "Shake and turn over"), Eco.sensors, tr("Sensor gerakan dimatikan", "The motion sensor is off"))
                SToggle(R.drawable.ic_audio_waveform, tr("Cip bunyi telefon (cubaan)", "Phone's sound chip (trial)"), Eco.chip, tr("Skrin tutup dan tiada kesan bunyi: cip telefon memainkan lagu. Matikan jika lagu tersangkut.", "Screen off and no sound effects: the phone's chip plays the song. Turn it off if music gets stuck."), divider = false)
            }
        }
        item(key = "meter") {
            val save = EcoMeter.rate(true); val full = EcoMeter.rate(false)
            fun say(r: Float?) = if (r == null) tr("Belum cukup data (sejam mendengar)", "Not enough yet (an hour of listening)") else tr("%.1f%% sejam", "%.1f%% an hour").format(r)
            SLabel(tr("Diukur di telefon ini semasa muzik dimainkan", "Measured on this phone while music plays"))
            SGroup {
                SRow(R.drawable.ic_leaf, tr("Dengan mod jimat", "With saving"), say(save)); SRow(R.drawable.ic_gauge, tr("Tanpa mod jimat", "Without saving"), say(full))
                SRow(R.drawable.ic_rotate_ccw, tr("Ukur semula", "Measure again"), divider = false) { EcoMeter.forget(); Overlay.toast(tr("Ukuran dikosongkan", "Measurements cleared")) }
            }
            Text(tr("Termasuk skrin dan app lain yang berjalan pada masa sama.", "Includes the screen and other apps running at the same time."), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp))
        }
        item(key = "phone") {
            SGroup {
                SRow(R.drawable.ic_shield, tr("Had bateri telefon", "Your phone's battery limits"), if (free) tr("Mouara dibenarkan berjalan di latar", "Mouara may run in the background") else tr("Jika muzik berhenti sendiri, pilih \"Tiada sekatan\" untuk Mouara", "If music stops by itself, choose \"No restrictions\" for Mouara"), divider = false) {
                    runCatching { App.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }
                }
            }
        }
    }
}
