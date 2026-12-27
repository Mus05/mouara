package com.mouara.music.ui.alive

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Pearl
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.Tones
import com.mouara.music.ui.theme.asLight
import com.mouara.music.ui.theme.edge
import com.mouara.music.ui.theme.ripples
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Mouara 1.8 — "alive" pieces: things that move gently and react, so the app never looks empty.
 */

internal val motionOn: Boolean get() = Prefs.motion.value != "reduced"

/** A looping decorative value. With "Animations: Reduced" it holds still at [rest] and costs nothing. */
@Composable
internal fun loop(from: Float, to: Float, ms: Int, rest: Float, reverse: Boolean = false): androidx.compose.runtime.State<Float> {
    val motion by Prefs.motion.flow.collectAsState()
    if (motion == "reduced") return remember(rest) { androidx.compose.runtime.mutableFloatStateOf(rest) }
    return rememberInfiniteTransition(label = "loop").animateFloat(
        from, to, infiniteRepeatable(if (reverse) tween(ms) else tween(ms, easing = LinearEasing), if (reverse) RepeatMode.Reverse else RepeatMode.Restart), label = "loop",
    )
}

// ---------------------------------------------------------------------------------------------- time of day

enum class DayPart { Morning, Noon, Evening, Night }

fun dayPart(hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): DayPart = when (hour) {
    in 5..11 -> DayPart.Morning
    in 12..15 -> DayPart.Noon
    in 16..18 -> DayPart.Evening
    else -> DayPart.Night
}

// ---------------------------------------------------------------------------------------------- living header

/**
 * Deep light behind the top of Home: three soft pools of colour (from what is playing, or the house tones) moving
 * very slowly, fading into the page. [fade] goes 0..1 as the page scrolls so it melts away under the content.
 */
@Composable
fun LivingHeader(fade: () -> Float, height: Dp = 420.dp) {
    val c = M.c
    val song by NowPlaying.song.collectAsState()
    val palette by NowPlaying.palette.collectAsState()
    val base = if (song != null && palette.size >= 3) palette.take(3).map { Color(it).asLight(c.dark) } else listOf(Tones.rosewood.r3, Tones.indigo.r3, Tones.slate.r3)
    val c1 by animateColorAsState(base[0], tween(1800), label = "a1")
    val c2 by animateColorAsState(base[1], tween(1800), label = "a2")
    val c3 by animateColorAsState(base[2], tween(1800), label = "a3")
    val phase by loop(0f, 1f, 64_000, rest = 0.2f)
    val strength = if (c.dark) 0.34f else 0.16f
    val bg = c.bg
    // Clipped: in landscape the colour circles are taller than the header.
    Canvas(Modifier.fillMaxWidth().height(height).graphicsLayer { alpha = 1f - fade(); clip = true }) {
        val w = size.width; val h = size.height; val u = minOf(w, h * 1.1f) // landscape is not lit any brighter
        val a = 2f * PI.toFloat() * phase
        fun pool(col: Color, cx: Float, cy: Float, r: Float) =
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = strength), col.copy(alpha = 0f)), Offset(cx, cy), r), r, Offset(cx, cy))
        pool(c1, w * (0.14f + 0.08f * sin(a)), h * (0.10f + 0.05f * cos(a * 2f)), u * 0.72f)
        pool(c2, w * (0.90f + 0.07f * cos(a + 1.3f)), h * (0.06f + 0.06f * sin(a + 0.7f)), u * 0.60f)
        pool(c3, w * (0.58f + 0.10f * sin(a + 2.4f)), h * (0.34f + 0.05f * cos(a + 2f)), u * 0.52f)
        drawRect(Brush.verticalGradient(0.35f to bg.copy(alpha = 0f), 1f to bg)) // melt into the page
    }
}

// ---------------------------------------------------------------------------------------------- greeting

private fun greetingFor(part: DayPart) = when (part) {
    DayPart.Morning -> tr("Selamat pagi", "Good morning")
    DayPart.Noon -> tr("Selamat tengah hari", "Good afternoon")
    DayPart.Evening -> tr("Selamat petang", "Good evening")
    DayPart.Night -> tr("Selamat malam", "Good night")
}

private fun lineFor(part: DayPart, seed: Int): String {
    val lines = when (part) {
        DayPart.Morning -> listOf(
            tr("Mulakan hari dengan lagu yang buat kau senyum.", "Start the day with a song that makes you smile."),
            tr("Kopi dah siap? Muzik pun dah sedia.", "Coffee ready? So is the music."),
        )
        DayPart.Noon -> listOf(
            tr("Rehat sekejap, biar muzik yang bekerja.", "Take a break, let the music do the work."),
            tr("Tengah hari yang panjang perlukan rentak yang baik.", "A long afternoon needs a good beat."),
        )
        DayPart.Evening -> listOf(
            tr("Senja dah tiba. Masa untuk sesuatu yang santai.", "The sun is setting. Time for something easy."),
            tr("Perjalanan pulang lebih indah dengan lagu kegemaran.", "The ride home is better with a favourite song."),
        )
        DayPart.Night -> listOf(
            tr("Malam yang sesuai untuk lagu jiwang.", "A good night for heartfelt songs."),
            tr("Perlahankan rentak, biar malam berbisik.", "Slow it down and let the night whisper."),
        )
    }
    return lines[seed % lines.size]
}

/** The line above "Home": a small sun or moon that rocks gently, and the greeting for this hour. */
@Composable
fun GreetingKicker(name: String) {
    val c = M.c
    val part = remember { dayPart() }
    val icon = when (part) {
        DayPart.Morning -> R.drawable.ic_sunrise
        DayPart.Noon -> R.drawable.ic_sun
        DayPart.Evening -> R.drawable.ic_sunset
        DayPart.Night -> R.drawable.ic_moon_star
    }
    val rock by loop(-1f, 1f, 4200, rest = 0f, reverse = true)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, tint = c.text2, modifier = Modifier.size(15.dp).graphicsLayer { rotationZ = rock * 7f })
        Spacer(Modifier.width(7.dp))
        Text(
            greetingFor(part) + if (name.isNotBlank()) ", ${name.substringBefore(' ')}" else "",
            style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One sentence that suits the hour, under the title. */
@Composable
fun GreetingLine() {
    val part = remember { dayPart() }
    val seed = remember { Calendar.getInstance().get(Calendar.DAY_OF_YEAR) }
    Text(lineFor(part, seed), style = M.t.subhead, color = M.c.text2, modifier = Modifier.padding(start = 16.dp, end = 72.dp, bottom = 18.dp))
}

// ---------------------------------------------------------------------------------------------- vibes

private data class Vibe(val title: String, val sub: String, val query: String, val icon: Int)

private fun vibesFor(part: DayPart): List<Vibe> = when (part) {
    DayPart.Morning -> listOf(
        Vibe(tr("Kopi Pagi", "Morning Coffee"), tr("Akustik lembut", "Soft acoustic"), "acoustic morning coffee songs", R.drawable.ic_coffee),
        Vibe(tr("Semangat Pagi", "Rise & Shine"), tr("Pop ceria", "Upbeat pop"), "upbeat feel good pop hits", R.drawable.ic_sunrise),
        Vibe(tr("Fokus", "Focus"), "Lo-fi", "lofi focus study beats", R.drawable.ic_brain),
        Vibe(tr("Senaman", "Workout"), tr("Tenaga penuh", "Full energy"), "workout gym hits", R.drawable.ic_dumbbell),
        Vibe(tr("Lagu Melayu", "Malay Hits"), tr("Terkini", "Latest"), "lagu melayu terkini", R.drawable.ic_trending_up),
    )
    DayPart.Noon -> listOf(
        Vibe(tr("Fokus Kerja", "Deep Work"), tr("Tanpa vokal", "No vocals"), "instrumental focus music", R.drawable.ic_brain),
        Vibe(tr("Pop Malaysia", "Malaysian Pop"), tr("Paling hangat", "Hottest now"), "lagu melayu terkini viral", R.drawable.ic_flame),
        Vibe(tr("Santai", "Chill"), tr("Rehat tengah hari", "Midday break"), "chill hits relax", R.drawable.ic_leaf),
        Vibe(tr("Indie Lokal", "Local Indie"), tr("Suara baharu", "New voices"), "indie malaysia", R.drawable.ic_guitar),
        Vibe(tr("Senaman", "Workout"), tr("Tenaga penuh", "Full energy"), "workout gym hits", R.drawable.ic_dumbbell),
    )
    DayPart.Evening -> listOf(
        Vibe(tr("Pulang Kerja", "Drive Home"), tr("Lagu memandu", "Road songs"), "drive home songs", R.drawable.ic_car),
        Vibe(tr("Senja", "Golden Hour"), tr("Santai & hangat", "Warm & easy"), "sunset chill songs", R.drawable.ic_sunset),
        Vibe(tr("Nostalgia 90an", "90s Nostalgia"), tr("Lagu Melayu klasik", "Malay classics"), "lagu melayu 90an", R.drawable.ic_disc_3),
        Vibe(tr("Indie Lokal", "Local Indie"), tr("Suara baharu", "New voices"), "indie malaysia", R.drawable.ic_guitar),
        Vibe(tr("Senaman", "Workout"), tr("Tenaga penuh", "Full energy"), "workout gym hits", R.drawable.ic_dumbbell),
    )
    DayPart.Night -> listOf(
        Vibe(tr("Malam Tenang", "Late Night"), "R&B & soul", "late night chill rnb", R.drawable.ic_cloud_moon),
        Vibe(tr("Jiwang", "Heartfelt"), tr("Lagu cinta Melayu", "Malay love songs"), "lagu jiwang melayu", R.drawable.ic_heart),
        Vibe(tr("Hujan Malam", "Rainy Night"), tr("Akustik & hujan", "Acoustic & rain"), "rainy night acoustic songs", R.drawable.ic_cloud_rain),
        Vibe(tr("Lo-fi Tidur", "Sleep Lo-fi"), tr("Perlahan-lahan", "Slow down"), "lofi sleep music", R.drawable.ic_bed),
        Vibe(tr("Piano", "Piano"), tr("Tenang", "Calm"), "calm piano music", R.drawable.ic_piano),
    )
}

/** "Today's vibe": cards for the hour of the day; a tap searches and plays a fitting mix right away. */
@Composable
fun VibeRow() {
    val part = remember { dayPart() }
    val vibes = remember(part) { vibesFor(part) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    Column {
        SectionHeader(tr("Rasa hari ini", "Today's vibe"), subtitle = tr("Dipilih untuk waktu ini", "Picked for this hour"))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(vibes, key = { _, v -> v.query + v.title }) { i, v ->
                VibeCard(v, i, busy == v.query, if (wide) 172.dp else 148.dp) {
                    if (busy != null) return@VibeCard
                    busy = v.query
                    scope.launch {
                        runCatching {
                            val r = YouTube.search(v.query, SearchFilter.Songs)
                            (r.items + r.shelves.flatMap { it.items }).filterIsInstance<Song>().distinctBy { it.id }
                        }.onSuccess { songs ->
                            if (songs.isNotEmpty()) PlayerConn.play(songs.take(40), 0, from = v.title)
                            else Overlay.toast(tr("Tiada lagu ditemui", "No songs found"))
                        }.onFailure { Overlay.toast(tr("Tak dapat sambung", "Can't connect")) }
                        busy = null
                    }
                }
            }
        }
    }
}

@Composable
private fun VibeCard(v: Vibe, index: Int, loading: Boolean, width: Dp, onClick: () -> Unit) {
    val breath by loop(-1f, 1f, 5200 + index * 600, rest = 0f, reverse = true)
    val pulse by loop(0.9f, 1.08f, 620, rest = 1f, reverse = true)
    val part = remember { dayPart() }
    Box(
        Modifier.width(width).height(width * 1.24f).reveal("vibe-${v.query}-${v.title}", delayMs = index * 60L)
            .clip(Round.l).ripples(Tones.at(index + part.ordinal * 2 + 1), index) { breath }.edge(Round.l).pressable(onClick),
    ) {
        Icon(painterResource(v.icon), null, tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.padding(16.dp).size(20.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 12.dp, bottom = 15.dp)) {
            Text(v.title, style = M.t.headline, color = Pearl, maxLines = 2)
            Text(v.sub, style = M.t.caption.copy(fontWeight = FontWeight.Normal), color = Pearl.copy(alpha = 0.72f), maxLines = 1)
        }
        if (loading) Box(Modifier.align(Alignment.TopEnd).padding(16.dp).size(10.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }.clip(CircleShape).background(Pearl))
    }
}

// ---------------------------------------------------------------------------------------------- year recap banner

fun recapSeason(): Boolean {
    val cal = Calendar.getInstance()
    val m = cal.get(Calendar.MONTH)
    return m == Calendar.DECEMBER || (m == Calendar.JANUARY && cal.get(Calendar.DAY_OF_MONTH) <= 10)
}

fun recapYear(): Int {
    val cal = Calendar.getInstance()
    return if (cal.get(Calendar.MONTH) == Calendar.JANUARY) cal.get(Calendar.YEAR) - 1 else cal.get(Calendar.YEAR)
}

/** Opens the year recap stories: the year in large thin figures over slow rings of light. */
@Composable
fun RecapBanner(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val year = remember { recapYear() }
    val breath by loop(-1f, 1f, 6000, rest = 0f, reverse = true)
    Box(
        modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth().height(148.dp).clip(Round.l)
            .ripples(Tones.indigo, 0, words = false) { breath }.edge(Round.l).pressable(onClick),
    ) {
        Column(Modifier.align(Alignment.CenterStart).padding(start = 20.dp, end = 20.dp).fillMaxWidth(0.66f)) {
            Text(tr("Kilas Muzik", "Music Recap"), style = M.t.subhead, color = Pearl.copy(alpha = 0.8f))
            Text("$year", style = M.t.largeTitle.copy(fontSize = 46.sp, lineHeight = 52.sp, letterSpacing = (-1.8).sp), color = Pearl)
            Text(tr("Lagu, artis dan detik kau tahun ini", "Your songs, artists and moments this year"), style = M.t.footnote, color = Pearl.copy(alpha = 0.8f), maxLines = 2)
        }
        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = Pearl.copy(alpha = 0.8f), modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp).size(18.dp))
    }
}

// ---------------------------------------------------------------------------------------------- reveal on scroll

/** Keys already revealed this session, so scrolling back does not replay the entrance. */
object Reveal { val seen = HashSet<String>() }

/** First time an element appears, it rises and fades in with a soft spring (optionally a little later). */
fun Modifier.reveal(key: String, delayMs: Long = 0L): Modifier = composed {
    if (!motionOn) return@composed this
    val first = remember(key) { Reveal.seen.add(key) }
    val a = remember(key) { Animatable(if (first) 0f else 1f) }
    LaunchedEffect(key) {
        if (a.value < 1f) {
            if (delayMs > 0) delay(delayMs)
            a.animateTo(1f, spring(dampingRatio = 1f, stiffness = 120f))
        }
    }
    graphicsLayer {
        alpha = a.value.coerceIn(0f, 1f)
        translationY = (1f - a.value) * 18.dp.toPx()
        val s = 0.985f + 0.015f * a.value
        scaleX = s; scaleY = s
    }
}

// ---------------------------------------------------------------------------------------------- loading

/** Shimmering placeholder of a page of shelves (quick picks, then carousels) while the first page loads. */
@Composable
fun SkeletonShelves(quickPicks: Boolean = true) {
    val c = M.c
    val x by loop(-1f, 2f, 1300, rest = -1f)
    val base = c.text.copy(alpha = if (c.dark) 0.07f else 0.06f)
    val hi = c.text.copy(alpha = if (c.dark) 0.14f else 0.11f)
    val brush = Brush.linearGradient(listOf(base, hi, base), start = Offset(x * 900f - 300f, 0f), end = Offset(x * 900f + 300f, 300f))
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        if (quickPicks) {
            Box(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 12.dp).size(140.dp, 18.dp).clip(Capsule()).background(brush))
            repeat(3) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(if (wide) 3 else 2) { Box(Modifier.weight(1f).height(60.dp).clip(Round.m).background(brush)) }
                }
            }
        }
        repeat(2) {
            Box(Modifier.padding(start = 16.dp, top = 26.dp, bottom = 12.dp).size(170.dp, 18.dp).clip(Capsule()).background(brush))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(if (wide) 5 else 3) {
                    Column {
                        Box(Modifier.size(140.dp).clip(Round.m).background(brush))
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.size(110.dp, 12.dp).clip(Capsule()).background(brush))
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.size(70.dp, 10.dp).clip(Capsule()).background(brush))
                    }
                }
            }
        }
    }
}

/** Three water drops bouncing in turn: Mouara's small loading indicator. */
@Composable
fun DropsLoading(color: Color = M.c.accent, modifier: Modifier = Modifier) {
    val p by loop(0f, 1f, 1100, rest = 0.55f)
    Canvas(modifier.size(54.dp, 26.dp)) {
        val r = 4.5.dp.toPx()
        for (i in 0 until 3) {
            val local = ((p - i * 0.15f) % 1f + 1f) % 1f
            val jump = if (local < 0.5f) sin(local * 2f * PI.toFloat()) else 0f
            val cx = size.width / 2f + (i - 1) * r * 3.4f
            val cy = size.height - r - jump * size.height * 0.45f
            val squash = if (local in 0.5f..0.62f) 0.75f else 1f
            drawOval(
                lerp(color, Color.White, 0.15f * jump).copy(alpha = 0.55f + 0.45f * jump),
                topLeft = Offset(cx - r / squash, cy - r * squash), size = androidx.compose.ui.geometry.Size(2 * r / squash, 2 * r * squash),
            )
        }
    }
}

/** Ambient "floating" for empty-state icons: a soft glow with slow ripples around it. */
@Composable
fun FloatingIcon(icon: Int, tint: Color, glow: Color) {
    val bob by loop(-1f, 1f, 2400, rest = 0f, reverse = true)
    val ring by loop(0f, 1f, 2600, rest = 0f)
    Box(Modifier.size(110.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val base = size.minDimension * 0.28f
            drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.22f), Color.Transparent)), size.minDimension / 2f)
            if (motionOn) for (k in 0 until 2) {
                val f = (ring + k * 0.5f) % 1f
                drawCircle(glow.copy(alpha = 0.35f * (1f - f)), base + f * size.minDimension * 0.24f, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
            }
            drawCircle(glow.copy(alpha = 0.12f), base)
        }
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(32.dp).graphicsLayer { if (motionOn) translationY = bob * 3.dp.toPx() })
    }
}
