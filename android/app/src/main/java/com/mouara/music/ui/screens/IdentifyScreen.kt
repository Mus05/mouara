package com.mouara.music.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.data.Identified
import com.mouara.music.data.Library
import com.mouara.music.identify.IdOutcome
import com.mouara.music.identify.Recognizer
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EqBars
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private enum class IdState { Idle, Listening, Found, NotFound, Failed }

/** "What's playing?": listens through the mic, names the song, and plays it from YouTube Music. */
@Composable
fun IdentifyScreen() {
    val c = M.c
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val lib by Library.data.collectAsState()
    var state by remember { mutableStateOf(IdState.Idle) }
    var level by remember { mutableFloatStateOf(0f) }
    var stage by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<IdOutcome.Found?>(null) }
    var error by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) { onDispose { job?.cancel() } }

    fun start() {
        job?.cancel()
        state = IdState.Listening; result = null; stage = 0; error = ""
        job = scope.launch {
            when (val r = Recognizer.listen({ level = it }, { stage = it })) {
                is IdOutcome.Found -> {
                    result = r; state = IdState.Found
                    com.mouara.music.core.Haptic.thump()
                    Library.addIdentified(Identified(r.title, r.artist, r.art))
                }
                IdOutcome.NotFound -> state = IdState.NotFound
                is IdOutcome.Failed -> { error = r.message; state = IdState.Failed }
            }
            level = 0f
        }
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) start() else Overlay.toast(tr("Mouara perlu mikrofon untuk mendengar lagu", "Mouara needs the microphone to hear the song"))
    }
    fun hasMic() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    fun tap() {
        if (state == IdState.Listening) { job?.cancel(); level = 0f; state = IdState.Idle; return }
        if (hasMic()) start() else perm.launch(Manifest.permission.RECORD_AUDIO)
    }
    // Opening the screen is the request to listen, like the recogniser on iOS.
    LaunchedEffect(Unit) { if (state == IdState.Idle) tap() }

    fun playMatch(title: String, artist: String) {
        scope.launch {
            val song = runCatching { YouTube.search("$title $artist", SearchFilter.Songs) }.getOrNull()?.let { r ->
                (listOfNotNull(r.top) + r.items + r.shelves.flatMap { it.items }).filterIsInstance<Song>().firstOrNull()
            }
            if (song == null) { Overlay.toast(tr("Tidak dijumpai di YouTube Music", "Not found on YouTube Music")); return@launch }
            PlayerConn.play(listOf(song), from = tr("Dikenal pasti", "Identified"))
            Nav.playerOpen = true
        }
    }
    fun like(title: String, artist: String) {
        scope.launch {
            val song = runCatching { YouTube.search("$title $artist", SearchFilter.Songs) }.getOrNull()?.let { r -> (listOfNotNull(r.top) + r.items + r.shelves.flatMap { it.items }).filterIsInstance<Song>().firstOrNull() }
            if (song == null) { Overlay.toast(tr("Tidak dijumpai di YouTube Music", "Not found on YouTube Music")); return@launch }
            if (!Library.isLiked(song.id)) Library.toggleLike(song)
            com.mouara.music.core.Haptic.thump(); Overlay.toast(tr("Ditambah ke Lagu disukai", "Added to Liked songs"), R.drawable.ic_heart)
        }
    }
    fun searchFor(title: String, artist: String) {
        SearchState.submit("$title $artist")
        Nav.select(Tab.Search)
    }

    LargeTitleScreen(tr("Kenal lagu", "Identify"), actions = {}) {
        item(key = "orb") {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                ListenOrb(state == IdState.Listening, level) { tap() }
                AnimatedContent(
                    state to stage,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                    label = "status",
                ) { (s, st) ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            when (s) {
                                IdState.Idle -> tr("Sentuh untuk mendengar", "Tap to listen")
                                IdState.Listening -> when (st) {
                                    0, 1 -> tr("Sedang mendengar…", "Listening…")
                                    2 -> tr("Masih mencari…", "Still searching…")
                                    else -> tr("Hampir siap…", "Almost there…")
                                }
                                IdState.Found -> tr("Jumpa!", "Got it!")
                                IdState.NotFound -> tr("Tak dapat dikenal pasti", "Couldn't identify it")
                                IdState.Failed -> tr("Ada masalah", "Something went wrong")
                            },
                            style = M.t.title3, color = c.text, textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            when (s) {
                                IdState.Idle -> tr("Dekatkan telefon pada sumber muzik", "Hold your phone near the music")
                                IdState.Listening -> if (st >= 2) tr("Dekatkan telefon pada pembesar suara", "Bring the phone closer to the speaker") else tr("Sentuh untuk berhenti", "Tap to stop")
                                IdState.Found -> tr("Disimpan dalam senarai di bawah", "Saved to the list below")
                                IdState.NotFound -> tr("Cuba lagi di tempat yang lebih senyap", "Try again somewhere quieter")
                                IdState.Failed -> error
                            },
                            style = M.t.subhead, color = c.text2, textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        result?.let { r ->
            item(key = "result-${r.title}-${r.artist}") {
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 18.dp).fillMaxWidth().clip(RoundedRectangle(28.dp)).background(c.card).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Artwork(r.art, Modifier.size(200.dp), RoundedRectangle(18.dp), hdSize = 544)
                    Spacer(Modifier.height(16.dp))
                    Text(r.title, style = M.t.title2, color = c.text, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(r.artist, style = M.t.callout, color = c.accent, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!r.album.isNullOrBlank()) Text(r.album, style = M.t.footnote, color = c.text2, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccentButton(tr("Main", "Play"), R.drawable.io_play, { playMatch(r.title, r.artist) }, Modifier.weight(1f))
                        AccentButton(tr("Cari", "Search"), R.drawable.ic_search, { searchFor(r.title, r.artist) }, Modifier.weight(1f), filled = false)
                    }
                    Spacer(Modifier.height(10.dp))
                    AccentButton(tr("Suka lagu ini", "Like this song"), R.drawable.ic_heart, { like(r.title, r.artist) }, Modifier.fillMaxWidth(), filled = false)
                }
            }
        }
        if (lib.identified.isNotEmpty()) {
            item(key = "history-title") { SectionHeader(tr("Pernah dikenal pasti", "Recently identified")) }
            items(lib.identified.take(60), key = { "id-${it.at}-${it.title}" }) { i ->
                Row(
                    Modifier.fillMaxWidth().pressable({ playMatch(i.title, i.artist) }, { searchFor(i.title, i.artist) })
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(i.art, Modifier.size(50.dp), RoundedRectangle(8.dp), hdSize = 226)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(i.title, style = M.t.body.copy(fontWeight = FontWeight.Medium), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(i.artist, style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(painterResource(R.drawable.io_play), null, tint = c.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(16.dp))
                    Icon(painterResource(R.drawable.ic_x), tr("Buang", "Remove"), tint = c.text3, modifier = Modifier.size(20.dp).pressable({ Library.removeIdentified(i) }))
                }
            }
        }
    }
}

/**
 * A liquid-glass lens over drifting colour and ripples. The ripples quicken and the lens swells with the
 * loudness of what the microphone hears.
 */
@Composable
private fun ListenOrb(active: Boolean, level: Float, onClick: () -> Unit) {
    val c = M.c
    val backdrop = rememberLayerBackdrop()
    val t = rememberInfiniteTransition(label = "orb")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "phase")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(11000, easing = LinearEasing)), label = "spin")
    val lv by animateFloatAsState(level, tween(110), label = "level")
    val swell by animateFloatAsState(if (active) 1f + 0.16f * lv else 1f, spring(dampingRatio = 0.55f, stiffness = 320f), label = "swell")
    val second = Color(0xFF8E7CF0)
    Box(Modifier.fillMaxWidth().height(310.dp), contentAlignment = Alignment.Center) {
        // Everything the glass lens bends.
        Canvas(Modifier.size(310.dp).layerBackdrop(backdrop)) {
            val ctr = center
            val maxR = size.minDimension / 2
            rotate(spin, ctr) {
                val a = ctr + Offset(-maxR * 0.2f, -maxR * 0.12f)
                val b = ctr + Offset(maxR * 0.22f, maxR * 0.16f)
                drawCircle(Brush.radialGradient(listOf(c.accent.copy(alpha = 0.85f), Color.Transparent), a, maxR * 0.52f), maxR * 0.52f, a)
                drawCircle(Brush.radialGradient(listOf(second.copy(alpha = 0.75f), Color.Transparent), b, maxR * 0.5f), maxR * 0.5f, b)
            }
            val rings = if (active) 4 else 3
            for (i in 0 until rings) {
                val f = (phase + i.toFloat() / rings) % 1f
                val r = maxR * (0.36f + f * (0.52f + 0.12f * lv))
                val alpha = (1f - f) * (if (active) 0.5f + 0.3f * lv else 0.16f)
                drawCircle(c.accent.copy(alpha = alpha), r, ctr, style = Stroke((1.5f + 3.5f * (1f - f)) * density))
            }
        }
        Box(
            Modifier.size(156.dp)
                .graphicsLayer { scaleX = swell; scaleY = swell }
                .glass(CircleShape, backdrop = backdrop, tint = c.accent.copy(alpha = if (c.dark) 0.28f else 0.22f), blur = 6.dp, lens = 26.dp, lensAmount = 44.dp)
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (active) EqBars(true, Color.White, Modifier.size(46.dp, 40.dp), bars = 5)
            else Icon(painterResource(R.drawable.ic_mic), tr("Dengar", "Listen"), tint = Color.White, modifier = Modifier.size(52.dp))
        }
    }
}
