package com.mouara.music.ui.screens

import com.mouara.music.ui.glass.pane
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.backup.Backup
import com.mouara.music.core.Net
import com.mouara.music.core.formatTime
import com.mouara.music.core.tr
import com.mouara.music.remote.RemoteServer
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SLabel
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.arr
import com.mouara.music.yt.get
import com.mouara.music.yt.long
import com.mouara.music.yt.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

/** True for a link made by [RemoteServer] (http://ip:port/?k=key). */
fun isRemoteLink(text: String): Boolean {
    val u = text.trim().toHttpUrlOrNull() ?: return false
    return u.scheme == "http" && u.queryParameter("k")?.length in 6..32 && (u.encodedPath == "/" || u.encodedPath.isEmpty())
}

/** Pairing: let this phone be controlled (QR), or scan another device's QR to control it. */
@Composable
fun RemoteScreen() {
    val c = M.c
    val ctx = LocalContext.current
    val link by RemoteServer.link.collectAsState()
    val clients by RemoteServer.clients.collectAsState()
    val qr = remember(link) { link?.let { runCatching { Backup.qr(it) }.getOrNull()?.asImageBitmap() } }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { r ->
        val text = r.contents?.trim() ?: return@rememberLauncherForActivityResult
        if (isRemoteLink(text)) Nav.push(Route.RemoteControl(text))
        else Overlay.toast(tr("Ini bukan kod pasangan Mouara", "That isn't a Mouara pairing code"))
    }

    LargeTitleScreen(tr("Kawal dari peranti lain", "Control from another device"), actions = {}) {
        item(key = "hero") {
            Text(
                tr("Pasangkan telefon lain (dengan Mouara) atau mana-mana pelayar dalam Wi-Fi yang sama untuk main, jeda, langkau, laras bunyi dan tukar lagu.",
                    "Pair another phone (with Mouara) or any browser on the same Wi-Fi to play, pause, skip, change the volume and switch songs."),
                style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            )
        }
        item(key = "host") {
            SLabel(tr("Telefon ini", "This phone"))
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().pane(RoundedRectangle(28.dp)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(if (link == null) tr("Benarkan dikawal", "Allow remote control") else tr("Imbas untuk mengawal telefon ini", "Scan to control this phone"), style = M.t.headline, color = c.text)
                if (qr != null) {
                    Spacer(Modifier.height(14.dp))
                    Box(Modifier.clip(RoundedRectangle(22.dp)).background(Color.White).padding(12.dp)) { Image(qr, null, Modifier.size(220.dp)) }
                    Spacer(Modifier.height(8.dp))
                    Text(link.orEmpty(), style = M.t.caption, color = c.text3, textAlign = TextAlign.Center)
                    Text(
                        tr("Dengan Mouara: Tetapan → Kawal dari peranti lain → Imbas. Dengan pelayar: imbas dengan kamera atau taip alamat di atas.",
                            "With Mouara: Settings → Control from another device → Scan. In a browser: scan with the camera or type the address above."),
                        style = M.t.footnote, color = c.text2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (clients.isNotEmpty()) Color(0xFF30D158) else c.accent))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (clients.isEmpty()) tr("Menunggu peranti…", "Waiting for a device…")
                            else tr("Disambung: ", "Connected: ") + clients.joinToString { it.name },
                            style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                if (link == null) AccentButton(tr("Mula", "Start"), R.drawable.ic_qr_code, {
                    if (RemoteServer.start(ctx) == null) Overlay.toast(tr("Sambung ke Wi-Fi dahulu", "Connect to Wi-Fi first"))
                }, Modifier.fillMaxWidth())
                else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccentButton(tr("Kod baharu", "New code"), R.drawable.ic_refresh_cw, {
                        RemoteServer.start(ctx, freshKey = true); Overlay.toast(tr("Semua peranti diputuskan", "All devices unpaired"))
                    }, Modifier.weight(1f), filled = false)
                    AccentButton(tr("Henti", "Stop"), R.drawable.ic_x, { RemoteServer.stop() }, Modifier.weight(1f), filled = false)
                }
            }
        }
        item(key = "control") {
            SLabel(tr("Kawal peranti lain", "Control another device"))
            SGroup {
                SRow(R.drawable.ic_scan, tr("Imbas kod QR", "Scan QR code"), tr("Kod dari Mouara pada peranti lain", "The code shown by Mouara on the other device")) {
                    scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt(tr("Imbas kod pasangan Mouara", "Scan a Mouara pairing code")).setBeepEnabled(false).setOrientationLocked(true))
                }
                SRow(R.drawable.ic_link, tr("Masukkan alamat", "Enter the address"), "http://192.168.…/?k=…", divider = false) {
                    Overlay.prompt(tr("Alamat pasangan", "Pairing address"), "http://192.168.1.5:8790/?k=…", confirm = tr("Sambung", "Connect")) { t ->
                        if (isRemoteLink(t)) Nav.push(Route.RemoteControl(t.trim())) else Overlay.toast(tr("Alamat tidak sah", "That address isn't valid"))
                    }
                }
            }
        }
    }
}

/** Snapshot of the other device, from /api/state. */
private data class RemoteState(
    val device: String, val title: String, val artist: String, val art: String, val liked: Boolean, val playing: Boolean,
    val pos: Long, val dur: Long, val volume: Float, val shuffle: Boolean, val repeat: Int, val lyric: String, val index: Int,
    val queue: List<Triple<String, String, String>>, val at: Long = System.currentTimeMillis(),
)

private fun parseState(j: JsonElement): RemoteState = RemoteState(
    device = j["device"].str.orEmpty(), title = j["title"].str.orEmpty(), artist = j["artist"].str.orEmpty(), art = j["art"].str.orEmpty(),
    liked = j["liked"].str == "true", playing = j["playing"].str == "true", pos = j["pos"].long ?: 0, dur = j["dur"].long ?: 0,
    volume = j["volume"].str?.toFloatOrNull() ?: 0.5f, shuffle = j["shuffle"].str == "true", repeat = j["repeat"].str?.toIntOrNull() ?: 0,
    lyric = j["lyric"].str.orEmpty(), index = j["index"].str?.toIntOrNull() ?: 0,
    queue = j["queue"].arr.map { Triple(it["title"].str.orEmpty(), it["artist"].str.orEmpty(), it["art"].str.orEmpty()) },
)

/** Mouara as the remote: shows what the paired device plays and drives it. */
@Composable
fun RemoteControlScreen(link: String) {
    val c = M.c
    val scope = rememberCoroutineScope()
    val base = link.trim().substringBefore("/?").trimEnd('/')
    val key = remember(link) { link.toHttpUrlOrNull()?.queryParameter("k").orEmpty() }
    var st by remember { mutableStateOf<RemoteState?>(null) }
    var lost by remember { mutableStateOf(false) }
    var seeking by remember { mutableStateOf<Float?>(null) }
    var vol by remember { mutableStateOf<Float?>(null) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Pair<String, Triple<String, String, String>>>>(emptyList()) }
    var tick by remember { mutableLongStateOf(0L) }
    val me = remember { (Build.MODEL ?: "Mouara").take(30) }

    suspend fun get(path: String, params: Map<String, String> = emptyMap()): JsonElement? = withContext(Dispatchers.IO) {
        val url = (base + path).toHttpUrlOrNull()?.newBuilder()?.apply {
            addQueryParameter("k", key); addQueryParameter("n", "Mouara · $me")
            params.forEach { (a, b) -> addQueryParameter(a, b) }
        }?.build() ?: return@withContext null
        runCatching {
            Net.okHttp.newCall(Request.Builder().url(url).header("User-Agent", "Mouara Remote").build()).execute().use { r ->
                if (r.code == 403) { lost = true; null } else if (r.isSuccessful) Net.json.parseToJsonElement(r.body.string()) else null
            }
        }.getOrNull()
    }
    fun cmd(c: String, params: Map<String, String> = emptyMap()) = scope.launch {
        get("/api/cmd", mapOf("c" to c) + params)?.let { st = parseState(it); lost = false }
    }

    LaunchedEffect(link) {
        while (true) {
            val j = get("/api/state")
            if (j != null) { st = parseState(j); lost = false } else lost = true
            delay(1000)
        }
    }
    LaunchedEffect(Unit) { while (true) { tick = System.currentTimeMillis(); delay(250) } }
    LaunchedEffect(query) {
        delay(400)
        if (query.isBlank()) { results = emptyList(); return@LaunchedEffect }
        val j = get("/api/search", mapOf("q" to query)) ?: return@LaunchedEffect
        results = j["results"].arr.map { it["id"].str.orEmpty() to Triple(it["title"].str.orEmpty(), it["artist"].str.orEmpty(), it["art"].str.orEmpty()) }
    }

    val s = st
    LargeTitleScreen(tr("Alat kawalan jauh", "Remote"), actions = {}) {
        item(key = "status") {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (lost) c.danger else Color(0xFF30D158)))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (lost) tr("Terputus · pastikan Wi-Fi sama, atau imbas semula", "Disconnected · check the Wi-Fi, or scan again")
                    else tr("Mengawal ", "Controlling ") + (s?.device ?: "…"),
                    style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text2,
                )
            }
        }
        if (s != null) item(key = "now") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Artwork(s.art.ifBlank { null }, Modifier.widthIn(max = 320.dp).fillMaxWidth().aspectRatio(1f), RoundedRectangle(18.dp), hdSize = 544)
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.title.ifBlank { "—" }, style = M.t.title2, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.artist, style = M.t.callout, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(
                        painterResource(if (s.liked) R.drawable.io_heart else R.drawable.ic_heart), null, tint = if (s.liked) c.accent else c.text,
                        modifier = Modifier.size(40.dp).clip(CircleShape).pressable({ cmd("like") }).padding(8.dp),
                    )
                }
                if (s.lyric.isNotBlank()) Text(s.lyric, style = M.t.headline, color = c.text, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                val live = if (s.playing) s.pos + (tick - s.at).coerceAtLeast(0) else s.pos
                val frac = seeking ?: if (s.dur > 0) (live.toFloat() / s.dur).coerceIn(0f, 1f) else 0f
                Slider(
                    frac, { seeking = it }, onValueChangeFinished = { seeking?.let { cmd("seek", mapOf("ms" to (it * s.dur).toLong().toString())) }; seeking = null },
                    colors = SliderDefaults.colors(thumbColor = c.text, activeTrackColor = c.text, inactiveTrackColor = c.text.copy(alpha = 0.2f)),
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(formatTime((frac * s.dur).toLong()), style = M.t.caption, color = c.text2, modifier = Modifier.weight(1f))
                    Text(formatTime(s.dur), style = M.t.caption, color = c.text2)
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    RemoteBtn(R.drawable.ic_shuffle, 22, if (s.shuffle) c.accent else c.text) { cmd("shuffle") }
                    RemoteBtn(R.drawable.io_play_skip_back, 30, c.text) { cmd("prev") }
                    Box(
                        Modifier.size(76.dp).clip(CircleShape).background(c.text).pressable({ cmd("toggle") }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(if (s.playing) R.drawable.io_pause else R.drawable.io_play), null, tint = c.bg,
                            modifier = Modifier.size(32.dp).graphicsLayer { translationX = if (s.playing) 0f else 3f })
                    }
                    RemoteBtn(R.drawable.io_play_skip_forward, 30, c.text) { cmd("next") }
                    RemoteBtn(R.drawable.ic_repeat, 22, if (s.repeat > 0) c.accent else c.text) { cmd("repeat") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_volume), null, tint = c.text2, modifier = Modifier.size(18.dp))
                    Slider(
                        vol ?: s.volume, { vol = it }, onValueChangeFinished = { vol?.let { cmd("volume", mapOf("v" to it.toString())) }; vol = null },
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        colors = SliderDefaults.colors(thumbColor = c.text, activeTrackColor = c.text2, inactiveTrackColor = c.text.copy(alpha = 0.15f)),
                    )
                    Icon(painterResource(R.drawable.ic_volume_2), null, tint = c.text2, modifier = Modifier.size(20.dp))
                }
            }
        }
        item(key = "search") {
            SLabel(tr("Tukar lagu", "Change the song"))
            Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().pane(RoundedRectangle(23.dp)).padding(horizontal = 14.dp, vertical = 12.dp)) {
                if (query.isEmpty()) Text(tr("Cari lagu untuk dimainkan di sana", "Search a song to play there"), style = M.t.body, color = c.text3)
                BasicTextField(query, { query = it }, singleLine = true, textStyle = M.t.body.copy(color = c.text), cursorBrush = SolidColor(c.accent), modifier = Modifier.fillMaxWidth())
            }
        }
        itemsIndexed(results, key = { _, r -> "r-" + r.first }) { _, r ->
            RemoteRow(r.second, current = false) { cmd("play", mapOf("id" to r.first)); query = ""; Overlay.toast(tr("Dimainkan di peranti itu", "Playing on that device")) }
        }
        if (s != null && s.queue.isNotEmpty() && query.isBlank()) {
            item(key = "qh") { SLabel(tr("Barisan", "Queue")) }
            itemsIndexed(s.queue, key = { i, _ -> "q-$i" }) { i, q -> RemoteRow(q, current = i == s.index) { cmd("jump", mapOf("i" to i.toString())) } }
        }
    }
}

@Composable
private fun RemoteBtn(icon: Int, size: Int, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size((size + 22).dp).clip(CircleShape).pressable(onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(size.dp))
    }
}

@Composable
private fun RemoteRow(t: Triple<String, String, String>, current: Boolean, onClick: () -> Unit) {
    val c = M.c
    Row(Modifier.fillMaxWidth().pressable(onClick).padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(t.third.ifBlank { null }, Modifier.size(48.dp), androidx.compose.foundation.shape.CircleShape, hdSize = 226)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.first, style = M.t.body.copy(fontWeight = FontWeight.Medium), color = if (current) c.accent else c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.second, style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
