package com.mouara.music.ui.geng

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Lang
import com.mouara.music.core.tr
import com.mouara.music.geng.Door
import com.mouara.music.geng.Friend
import com.mouara.music.geng.Geng
import com.mouara.music.geng.Jams
import com.mouara.music.geng.Live
import com.mouara.music.geng.Person
import com.mouara.music.geng.now
import com.mouara.music.ui.alive.Spinner
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EqBars
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Two colours each, for people and gangs without a picture. */
internal val tones = listOf(
    0xFFFF375F to 0xFFFF9F0A, 0xFF5E5CE6 to 0xFFBF5AF2, 0xFF0A84FF to 0xFF64D2FF, 0xFF30D158 to 0xFF40C8E0,
    0xFFFF9F0A to 0xFFFFD60A, 0xFFBF5AF2 to 0xFFFF6482, 0xFF00B3A6 to 0xFF0A84FF, 0xFF8E8E93 to 0xFF3A3A3C,
).map { (a, b) -> Color(a) to Color(b) }

internal fun tone(i: Int) = tones[Math.floorMod(i, tones.size)]
internal fun toneBrush(i: Int) = tone(i).let { Brush.linearGradient(listOf(it.first, it.second)) }

internal val Online = Color(0xFF30D158)

private val photos = object : LruCache<String, ImageBitmap>(60) {}
/** A small picture that came as text. */
internal fun picture(base64: String): ImageBitmap? = if (base64.isEmpty()) null else photos.get(base64) ?: runCatching {
    val b = Base64.decode(base64, Base64.DEFAULT); BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap()
}.getOrNull()?.also { photos.put(base64, it) }

/** Somebody's picture or first letter. With [live] a dot says they are here, and a ring that they are listening. */
@Composable
internal fun Avatar(p: Person, size: Dp, modifier: Modifier = Modifier, live: Live? = null, edge: Color = M.c.bg) {
    val pic = remember(p.photo) { picture(p.photo) }
    val (a, b) = tone(p.tone)
    val rings = live?.listening == true
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (rings) Canvas(Modifier.fillMaxSize()) { val w = (size * 0.055f).toPx(); drawCircle(Brush.linearGradient(listOf(a, b)), this.size.minDimension / 2 - w / 2, style = Stroke(w)) }
        Box(Modifier.size(if (rings) size * 0.82f else size).clip(CircleShape).background(Brush.linearGradient(listOf(a, b))), contentAlignment = Alignment.Center) {
            if (pic != null) Image(pic, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(p.name.trim().take(1).uppercase(), style = M.t.headline.copy(fontSize = (size.value * 0.36f).sp, fontWeight = FontWeight.SemiBold), color = Color.White)
        }
        if (live != null && live.on) Box(Modifier.align(Alignment.BottomEnd).size(size * 0.29f).clip(CircleShape).background(edge).padding(size * 0.05f).clip(CircleShape).background(Online))
    }
}

/** People next to each other, each a little over the one before. */
@Composable
internal fun Avatars(people: List<Person>, size: Dp, edge: Color, modifier: Modifier = Modifier, most: Int = 4) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(-size * 0.32f), verticalAlignment = Alignment.CenterVertically) {
        people.take(most).forEach { Box(Modifier.clip(CircleShape).background(edge).padding(2.dp)) { Avatar(it, size) } }
        if (people.size > most) Box(Modifier.clip(CircleShape).background(edge).padding(2.dp)) {
            Box(Modifier.size(size).clip(CircleShape).background(M.c.chip), contentAlignment = Alignment.Center) { Text("+${people.size - most}", style = M.t.caption2.copy(fontWeight = FontWeight.SemiBold), color = M.c.text) }
        }
    }
}

/** Keeps the line to the gangs open while this is shown outside their own screens. */
@Composable
internal fun HoldLine() = LaunchedEffect(Unit) { runCatching { com.mouara.music.geng.Line.hold { kotlinx.coroutines.awaitCancellation() } } }

/** Ticks while something is shown that moves with the clock. */
@Composable
internal fun rememberNow(every: Long = 1000): Long {
    var t by remember { mutableLongStateOf(Geng.client?.cloud?.now() ?: System.currentTimeMillis()) }
    LaunchedEffect(every) { while (true) { delay(every); t = Geng.client?.cloud?.now() ?: System.currentTimeMillis() } }
    return t
}

internal fun Live.part(now: Long): Float {
    val d = (song?.durationSec ?: return 0f) * 1000f
    return if (d <= 0) 0f else ((pos + if (playing) (now - stamp).coerceAtLeast(0) else 0) / d).coerceIn(0f, 1f)
}

internal fun ago(at: Long, now: Long): String {
    val m = (now - at) / 60_000
    return when {
        at <= 0 -> ""
        m < 1 -> tr("baru tadi", "just now")
        m < 60 -> tr("$m min lalu", "$m min ago")
        m < 24 * 60 -> tr("${m / 60} jam lalu", "${m / 60} h ago")
        m < 7 * 24 * 60 -> tr("${m / 1440} hari lalu", "${m / 1440} d ago")
        else -> SimpleDateFormat("d MMM", if (Lang.ms) Locale("ms") else Locale.ENGLISH).format(Date(at))
    }
}

internal fun clockOf(at: Long): String = SimpleDateFormat("HH:mm", Locale.US).format(Date(at))

/** What somebody is doing, in one line. */
internal fun statusOf(f: Friend, now: Long): String = when {
    f.live.listening -> "${f.live.song!!.title} · ${f.live.song.artistText}"
    f.live.on -> tr("Online", "Online")
    f.live.seen > 0 -> tr("Online ", "Online ") + ago(f.live.seen, now)
    f.person.bio.isNotBlank() -> f.person.bio
    else -> tr("Belum pernah online", "Not online yet")
}

/** A friend and the song they hear, with the way in. */
@Composable
internal fun ListeningCard(gang: String, f: Friend, together: List<Person>, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val s = f.live.song ?: return
    val now = rememberNow()
    val white = Color.White
    Box(modifier.width(284.dp).height(178.dp).clip(RoundedRectangle(26.dp)).pressable(onOpen)) {
        Artwork(s.thumbnail, Modifier.fillMaxSize(), RoundedRectangle(0.dp), hdSize = 544)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.50f), 0.42f to Color.Black.copy(alpha = 0.16f), 1f to Color.Black.copy(alpha = 0.80f))))
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(f.person, 34.dp, live = f.live, edge = Color.Black)
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(f.person.name, style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold), color = white, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (together.isEmpty()) tr("Tengah dengar", "Listening now") else tr("Bersama ${together.size} orang", "With ${together.size} more"), style = M.t.caption, color = white.copy(alpha = 0.82f), maxLines = 1)
            }
            if (together.isNotEmpty()) Avatars(together, 24.dp, Color.Black.copy(alpha = 0.6f), most = 3) else EqBars(true, white, Modifier.size(18.dp, 15.dp))
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 14.dp, end = 12.dp, bottom = 16.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(s.title, style = M.t.headline.copy(fontWeight = FontWeight.SemiBold), color = white, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.artistText, style = M.t.footnote, color = white.copy(alpha = 0.82f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            JoinButton(gang, f)
        }
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).drawBehind { drawRect(white.copy(alpha = 0.22f)); drawRect(white, size = Size(size.width * f.live.part(now), size.height)) })
    }
}

@Composable
internal fun JoinButton(gang: String, f: Friend, modifier: Modifier = Modifier) {
    val session by Jams.session.collectAsState(); val joining by Jams.joining.collectAsState()
    val host = f.live.with.ifBlank { f.id }
    val inside = session?.host == host && session?.gang == gang; val busy = joining == host
    val white = Color.White
    val shut = f.live.door == Door.SHUT && !inside
    Row(
        modifier.height(36.dp).clip(Capsule()).background(if (inside) white.copy(alpha = 0.24f) else if (shut) white.copy(alpha = 0.16f) else white)
            .then(if (shut) Modifier else Modifier.pressable({ if (busy) Jams.giveUp() else if (inside) Jams.leave() else Jams.join(gang, f) })).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (inside || shut) white else Color(0xFF121214)
        if (busy) Spinner(ink, 15.dp, 2.dp)
        else Icon(painterResource(if (inside) R.drawable.ic_check else if (shut || f.live.door == Door.ASK) R.drawable.ic_lock else R.drawable.ic_headphones), null, tint = ink, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (busy) tr("Batal", "Cancel") else if (inside) tr("Keluar", "Leave") else if (shut) tr("Sendiri", "Alone") else "Join", style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = ink)
    }
}

/** A number (or just a dot) for what has not been read. */
@Composable
internal fun Dot(on: Boolean, modifier: Modifier = Modifier) {
    val p by animateFloatAsState(if (on) 1f else 0f, spring(0.5f, 420f), label = "dot")
    if (p > 0.01f) Box(modifier.size(10.dp).graphicsLayer { scaleX = p; scaleY = p }.clip(CircleShape).background(M.c.accent))
}

/** One line of a list on a card. */
@Composable
internal fun Line(lead: @Composable () -> Unit, title: String, sub: String?, bold: Boolean = false, onLong: (() -> Unit)? = null, onClick: () -> Unit, trail: @Composable RowScope.() -> Unit = {}) {
    val c = M.c
    Row(Modifier.fillMaxWidth().pressable(onClick, onLong).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        lead(); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = M.t.body.copy(fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!sub.isNullOrBlank()) Text(sub, style = M.t.footnote, color = if (bold) c.text else c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp)); trail()
    }
}

/** A sign on a soft square, for rows. */
@Composable
internal fun Sign(icon: Int, tint: Color = M.c.text, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(RoundedRectangle(size * 0.3f)).background(M.c.chip), contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(size * 0.48f)) }
}

/** The colours to choose from. */
@Composable
internal fun ToneRow(selected: Int, onPick: (Int) -> Unit) {
    val ring = M.c.text
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        tones.indices.forEach { i ->
            val p by animateFloatAsState(if (i == selected) 1f else 0f, spring(0.6f, 500f), label = "tone")
            Box(Modifier.size(34.dp).pressable({ onPick(i) }).drawWithContent { drawContent(); if (p > 0.01f) drawCircle(ring, size.minDimension / 2 - 1.dp.toPx(), alpha = p.coerceIn(0f, 1f), style = Stroke(2.dp.toPx())) }.padding((4 * p.coerceAtLeast(0f)).dp).clip(CircleShape).background(toneBrush(i)))
        }
    }
}

/** Loudness of a voice note as little bars, filled up to [part]. */
@Composable
internal fun Wave(wave: String, part: () -> Float, on: Color, off: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val n = wave.length.coerceAtLeast(1); val step = size.width / n; val w = step * 0.56f; val p = part()
        wave.forEachIndexed { i, ch ->
            val h = size.height * (0.16f + 0.84f * (ch.digitToIntOrNull() ?: 0) / 9f)
            drawRoundRect(if ((i + 0.5f) / n <= p) on else off, Offset(i * step, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}
