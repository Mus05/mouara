package com.mouara.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.playback.AudioFx
import com.mouara.music.playback.HdLink
import com.mouara.music.playback.MediaCache
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.Quality
import com.mouara.music.playback.VideoMode
import com.mouara.music.ui.components.MenuDivider
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.YouTube

object QualityText {
    val keys = listOf("max", "best", "balanced", "auto", "saver")

    fun name(k: String) = when (k) {
        "max" -> tr("Maksimum", "Maximum"); "best" -> tr("Terbaik", "Best"); "balanced" -> tr("Seimbang", "Balanced")
        "auto" -> tr("Automatik", "Automatic"); else -> tr("Jimat data", "Data saver")
    }

    fun detail(k: String) = when (k) {
        "max" -> tr("Sampai 256 kbps, akaun YouTube Premium sahaja", "Up to 256 kbps, YouTube Premium accounts only")
        "best" -> tr("Opus ~160 kbps · ~70 MB sejam", "Opus ~160 kbps · ~70 MB an hour")
        "balanced" -> tr("AAC ~128 kbps · ~58 MB sejam", "AAC ~128 kbps · ~58 MB an hour")
        "auto" -> tr("Terbaik bila talian laju, jimat bila perlahan", "Best on a fast connection, saver on a slow one")
        else -> tr("~50 kbps · ~22 MB sejam", "~50 kbps · ~22 MB an hour")
    }

    /** One line each, for the settings page. */
    fun options() = keys.map { k -> k to when (k) { "max" -> name(k) + " (256 kbps, Premium)"; "best" -> name(k) + " (~160 kbps)"; "balanced" -> name(k) + " (~128 kbps)"; "saver" -> name(k) + " (~50 kbps)"; else -> name(k) } }
}

/** The best Mouara can do, in one tap: highest stream, 32-bit output, even volume and the "Superb" sound. */
fun superbOn(): Boolean = Quality.pref().value in listOf("max", "best") && Prefs.hiFi.value && Prefs.soundStyle.value == "Superb" && Prefs.fxOn.value

private fun setSuperb(on: Boolean) {
    if (on) {
        Quality.pref().value = if (YouTube.signedIn) "max" else "best"
        Prefs.hiFi.value = true; Prefs.normalize.value = true
        AudioFx.setStyle("Superb")
    } else { AudioFx.setStyle("Normal"); if (Quality.pref().value == "max") Quality.pref().value = "best" }
    PlaybackService.instance?.reloadStream()
}

/** Opened from the player: pick the quality of what is playing and hear it at once. */
fun qualitySheet() = Overlay.sheet { dismiss ->
    val c = M.c
    val wifi by Prefs.quality.flow.collectAsState()
    val mobile by Prefs.qualityMobile.flow.collectAsState()
    val hifi by Prefs.hiFi.flow.collectAsState()
    val style by Prefs.soundStyle.flow.collectAsState()
    val fxOn by Prefs.fxOn.flow.collectAsState()
    val stream by NowPlaying.stream.collectAsState()
    val song by NowPlaying.song.collectAsState()
    val video by VideoMode.state.collectAsState()
    val metered = Quality.metered()
    val cur = if (metered) mobile else wifi
    val downloaded = song?.let { it.isLocal || MediaCache.isDownloaded(it.id) } == true
    val superb = cur in listOf("max", "best") && hifi && style == "Superb" && fxOn

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        Text(tr("Kualiti", "Quality"), style = M.t.title3, color = c.text)
        val now = buildList {
            stream?.let { s ->
                add(s.badge)
                s.sampleRate?.takeIf { it > 0 }?.let { add("%.1f kHz".format(it / 1000f)) }
            }
            add(if (hifi) "32-bit" else "16-bit")
            add(deviceName(LocalContext.current))
        }
        Text(tr("Sekarang: ", "Now: ") + now.joinToString(" · "), style = M.t.subhead, color = c.text2)
    }

    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedRectangle(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF7A5CFF).copy(alpha = if (superb) 0.95f else 0.30f), Color(0xFFFF5C8A).copy(alpha = if (superb) 0.95f else 0.26f), Color(0xFFFFB25C).copy(alpha = if (superb) 0.95f else 0.22f))))
            .pressable({ setSuperb(!superb) }).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (superb) Color.White else c.text
        Icon(painterResource(R.drawable.ic_gem), null, tint = fg, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Superb", style = M.t.headline.copy(fontWeight = FontWeight.SemiBold), color = fg)
            Text(tr("Kualiti tertinggi, output 32-bit dan bunyi yang lebih terbuka", "Highest quality, 32-bit output and a more open sound"), style = M.t.footnote, color = fg.copy(alpha = 0.85f))
        }
        Text(if (superb) tr("Hidup", "On") else tr("Hidupkan", "Turn on"), style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold), color = fg)
    }

    Text(
        if (downloaded) tr("Lagu ini dimainkan dari telefon. Pilihan di bawah untuk lagu lain.", "This song plays from the phone. The choices below are for other songs.")
        else if (metered) tr("Data mudah alih", "Mobile data") else "Wi-Fi",
        style = M.t.footnote, color = c.text2, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp),
    )
    QualityText.keys.forEach { k ->
        Choice(QualityText.name(k), QualityText.detail(k), k == cur) {
            if (k == cur) return@Choice
            Quality.pref().value = k
            PlaybackService.instance?.reloadStream()
            if (k == "max" && !YouTube.signedIn) Overlay.toast(tr("Log masuk akaun YouTube Premium untuk 256 kbps. Sementara itu ~160 kbps.", "Sign in with a YouTube Premium account for 256 kbps. Until then ~160 kbps."))
        }
    }
    val kbps = (stream?.bitrate ?: 0) / 1000
    if (cur == "max" && YouTube.signedIn && kbps in 1..199 && !downloaded) Text(
        tr("Akaun ini tak diberi 256 kbps oleh YouTube, jadi yang terbaik ($kbps kbps) digunakan.", "YouTube does not give this account 256 kbps, so the best available ($kbps kbps) is used."),
        style = M.t.footnote, color = c.text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
    )
    MenuDivider()
    MenuItem(tr("Output Hi-Fi 32-bit", "Hi-Fi 32-bit output"), if (hifi) R.drawable.ic_check else null, value = if (hifi) tr("Hidup", "On") else tr("Mati", "Off"), tint = c.accent) {
        Prefs.hiFi.value = !hifi; PlaybackService.instance?.reloadStream()
    }
    if (video == VideoMode.State.On) MenuItem(tr("Kualiti video", "Video quality"), R.drawable.ic_tv, value = HdLink.height.collectAsState().value.let { if (HdLink.on && it > 0) "${it}p" else if (HdLink.on) "HD" else "360p" }) { dismiss(); videoQualitySheet() }
    MenuItem(tr("Studio bunyi", "Sound studio"), R.drawable.ic_sliders_horizontal, value = AudioFx.styleLabel(style)) { dismiss(); Nav.playerOpen = false; Nav.push(Route.Equalizer) }
    Spacer(Modifier.height(6.dp))
}

@Composable
internal fun Choice(name: String, detail: String, on: Boolean, onClick: () -> Unit) {
    val c = M.c
    Row(Modifier.fillMaxWidth().pressable(onClick).padding(horizontal = 20.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = M.t.body.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), color = c.text)
            Text(detail, style = M.t.footnote, color = c.text2)
        }
        Box(Modifier.size(22.dp).clip(Capsule()).background(if (on) c.accent else Color.Transparent).border(1.5.dp, if (on) c.accent else c.text3, Capsule()), contentAlignment = Alignment.Center) {
            if (on) Icon(painterResource(R.drawable.ic_check), null, tint = c.onAccent, modifier = Modifier.size(14.dp))
        }
    }
}
