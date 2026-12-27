package com.mouara.music.ui.screens

import android.app.Activity
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.nfc.NfcTags
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.DeepLinks
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SLabel
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.theme.M

/** NFC tool: write a song / playlist / album link on a tag, read what a tag holds, and play it. */
@Composable
fun NfcScreen() {
    val c = M.c
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val scope = rememberCoroutineScope()
    val owner = LocalLifecycleOwner.current
    val job by NfcTags.pending.collectAsState()
    val last by NfcTags.last.collectAsState()
    val song by NowPlaying.song.collectAsState()
    var enabled by remember { mutableStateOf(NfcTags.enabled(ctx)) }
    val available = remember { NfcTags.available(ctx) }

    // Reader mode only while this screen is in front.
    DisposableEffect(owner, activity) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> { enabled = NfcTags.enabled(ctx); activity?.let { NfcTags.startListening(it) } }
                Lifecycle.Event.ON_PAUSE -> activity?.let { NfcTags.stopListening(it) }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(obs)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) activity?.let { NfcTags.startListening(it) }
        onDispose { owner.lifecycle.removeObserver(obs); activity?.let { NfcTags.stopListening(it) }; NfcTags.last.value = null }
    }

    LargeTitleScreen(tr("Alat NFC", "NFC tool"), actions = {}) {
        item(key = "hero") {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                NfcPulse(active = available && enabled)
                Spacer(Modifier.height(14.dp))
                Text(
                    when {
                        !available -> tr("Telefon ini tiada NFC", "This phone has no NFC")
                        !enabled -> tr("NFC dimatikan", "NFC is off")
                        job != null -> tr("Dekatkan tag untuk menulis", "Hold a tag near to write")
                        else -> tr("Dekatkan tag untuk membaca", "Hold a tag near to read it")
                    },
                    style = M.t.title3, color = c.text, textAlign = TextAlign.Center,
                )
                Text(
                    tr("Letak tag pada belakang telefon, dekat kamera", "Place the tag on the back of the phone, near the camera"),
                    style = M.t.subhead, color = c.text2, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp),
                )
                if (available && !enabled) {
                    Spacer(Modifier.height(12.dp))
                    AccentButton(tr("Hidupkan NFC", "Turn on NFC"), R.drawable.ic_nfc, { runCatching { ctx.startActivity(NfcTags.settingsIntent()) } })
                }
            }
        }
        last?.let { ev ->
            item(key = "result") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedRectangle(24.dp)).background(c.card).padding(18.dp)) {
                    when (ev) {
                        is NfcTags.Event.Written -> {
                            Text(tr("Ditulis ✓", "Written ✓"), style = M.t.headline, color = Color(0xFF30C48D))
                            Text("${ev.title} · ${ev.bytes} B" + if (ev.locked) tr(" · dikunci", " · locked") else "", style = M.t.subhead, color = c.text2)
                        }
                        is NfcTags.Event.Failed -> Text(ev.message, style = M.t.subhead, color = c.danger)
                        is NfcTags.Event.Read -> {
                            Text(tr("Isi tag", "Tag contents"), style = M.t.headline, color = c.text)
                            Text("${ev.type} · ${ev.size} B · " + if (ev.writable) tr("boleh ditulis", "writable") else tr("dikunci", "locked"), style = M.t.footnote, color = c.text2)
                            if (ev.links.isEmpty() && ev.texts.isEmpty()) Text(tr("Kosong", "Empty"), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(top = 6.dp))
                            (ev.links + ev.texts).forEach { t -> Text(t, style = M.t.subhead, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
                            ev.links.firstOrNull { "youtube.com" in it || "youtu.be" in it }?.let { link ->
                                Spacer(Modifier.height(12.dp))
                                AccentButton(tr("Main", "Play"), R.drawable.io_play, { DeepLinks.open(link, scope) }, Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }
        item(key = "write") {
            SLabel(tr("Tulis ke tag", "Write to a tag"))
            val j = job
            if (j != null) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedRectangle(24.dp)).background(c.card).padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(RoundedRectangle(12.dp)).background(Brush.linearGradient(listOf(c.accent, Color(0xFF8E7CF0)))), contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_tag), null, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(j.title, style = M.t.headline, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(j.subtitle, style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(j.link, style = M.t.caption, color = c.text3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccentButton(
                            if (j.lock) tr("Kunci: hidup", "Lock: on") else tr("Kunci: mati", "Lock: off"),
                            if (j.lock) R.drawable.ic_lock else R.drawable.ic_lock_open,
                            { NfcTags.pending.value = j.copy(lock = !j.lock) }, Modifier.weight(1f), filled = false,
                        )
                        AccentButton(tr("Batal", "Cancel"), R.drawable.ic_x, { NfcTags.pending.value = null }, Modifier.weight(1f), filled = false)
                    }
                    if (j.lock) Text(
                        tr("Tag yang dikunci tidak boleh ditulis semula selama-lamanya.", "A locked tag can never be written again."),
                        style = M.t.footnote, color = c.danger, modifier = Modifier.padding(top = 8.dp),
                    )
                }
            } else SGroup {
                val s = song
                SRow(R.drawable.io_musical_note, tr("Lagu sedang dimainkan", "The song playing now"), s?.let { "${it.title} · ${it.artistText}" } ?: tr("Tiada lagu dimainkan", "Nothing is playing")) {
                    if (s != null && !s.isLocal) NfcTags.pending.value = NfcTags.WriteJob(s.title, s.artistText, NfcTags.songLink(s.id))
                }
                SRow(R.drawable.ic_smartphone_nfc, tr("Lagu, album atau playlist lain", "Another song, album or playlist"), tr("Menu ⋯ → \"Tulis ke tag NFC\"", "Menu ⋯ → \"Write to NFC tag\""), chevron = false, divider = false)
            }
        }
        item(key = "about") {
            Text(
                tr("Tag menyimpan pautan YouTube Music. Telefon dengan Mouara akan terus memainkannya; telefon lain membukanya dalam YouTube Music atau pelayar. Hanya NDEF standard digunakan.",
                    "The tag stores a YouTube Music link. Phones with Mouara play it straight away; other phones open it in YouTube Music or the browser. Only standard NDEF is used."),
                style = M.t.footnote, color = c.text3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
            )
        }
    }
}

@Composable
private fun NfcPulse(active: Boolean) {
    val c = M.c
    val t = rememberInfiniteTransition(label = "nfc")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2000, easing = LinearEasing)), label = "p")
    Box(Modifier.size(170.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(170.dp)) {
            val maxR = size.minDimension / 2
            if (active) for (i in 0 until 3) {
                val f = (p + i / 3f) % 1f
                drawCircle(c.accent.copy(alpha = (1f - f) * 0.45f), maxR * (0.45f + 0.55f * f), style = Stroke(2.dp.toPx()))
            }
        }
        Box(
            Modifier.size(92.dp).clip(CircleShape).background(Brush.linearGradient(listOf(c.accent, Color(0xFF8E7CF0)))).pressable({}),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_nfc), null, tint = Color.White, modifier = Modifier.size(44.dp)) }
    }
}
