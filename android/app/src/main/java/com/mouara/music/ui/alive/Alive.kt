package com.mouara.music.ui.alive

import com.mouara.music.ui.components.PictureTile
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxHeight
import com.mouara.music.R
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.kyant.shapes.Capsule
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.Gap
import com.mouara.music.ui.theme.Gutter
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Pearl
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.Scene
import com.mouara.music.ui.theme.ScenePicture
import com.mouara.music.ui.theme.asLight
import com.mouara.music.ui.theme.card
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
 * A faint warmth behind the top of Home: three soft pools of colour (from what is playing, or the house tones) moving
 * very slowly, fading into the page. [fade] goes 0..1 as the page scrolls so it melts away under the content.
 */
@Composable
fun LivingHeader(fade: () -> Float, height: Dp = 420.dp) {
    val c = M.c
    val song by NowPlaying.song.collectAsState()
    val palette by NowPlaying.palette.collectAsState()
    val base = if (song != null && palette.size >= 3) palette.take(3).map { Color(it).asLight(c.dark) } else listOf(c.bg, c.bg, c.bg)
    val c1 by animateColorAsState(base[0], tween(1800), label = "a1")
    val c2 by animateColorAsState(base[1], tween(1800), label = "a2")
    val c3 by animateColorAsState(base[2], tween(1800), label = "a3")
    val phase by loop(0f, 1f, 64_000, rest = 0.2f)
    val strength = if (c.dark) 0.08f else 0.09f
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

/** The greeting for this hour, with the first name when it is known: Home's title. */
@Composable
fun greeting(name: String): String {
    val part = remember { dayPart() }
    return greetingFor(part) + if (name.isNotBlank()) ", ${name.substringBefore(' ')}" else ""
}

/** The greeting and one sentence that suits the hour, quietly under Home's title. */
@Composable
fun GreetingLine(name: String) {
    val part = remember { dayPart() }
    val seed = remember { Calendar.getInstance().get(Calendar.DAY_OF_YEAR) }
    Text("${greeting(name)}. ${lineFor(part, seed)}", style = M.t.subhead.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), color = M.c.text2, maxLines = 2, modifier = Modifier.padding(start = Gutter, end = Gutter, bottom = 14.dp).offset(y = (-9).dp))
}

// ---------------------------------------------------------------------------------------------- vibes

private data class Vibe(val title: String, val sub: String, val query: String, val scene: Scene)

private fun vibesFor(part: DayPart): List<Vibe> = when (part) {
    DayPart.Morning -> listOf(
        Vibe(tr("Kopi Pagi", "Morning Coffee"), tr("Akustik lembut", "Soft acoustic"), "acoustic morning coffee songs", Scene.Tea),
        Vibe(tr("Semangat Pagi", "Rise & Shine"), tr("Pop ceria", "Upbeat pop"), "upbeat feel good pop hits", Scene.Clouds),
        Vibe(tr("Fokus", "Focus"), "Lo-fi", "lofi focus study beats", Scene.Lamp),
        Vibe(tr("Senaman", "Workout"), tr("Tenaga penuh", "Full energy"), "workout gym hits", Scene.Road),
        Vibe(tr("Lagu Melayu", "Malay Hits"), tr("Terkini", "Latest"), "lagu melayu terkini", Scene.Knit),
    )
    DayPart.Noon -> listOf(
        Vibe(tr("Fokus Kerja", "Deep Work"), tr("Tanpa vokal", "No vocals"), "instrumental focus music", Scene.Window),
        Vibe(tr("Pop Malaysia", "Malaysian Pop"), tr("Paling hangat", "Hottest now"), "lagu melayu terkini viral", Scene.Clouds),
        Vibe(tr("Santai", "Chill"), tr("Rehat tengah hari", "Midday break"), "chill hits relax", Scene.Tea),
        Vibe(tr("Indie Lokal", "Local Indie"), tr("Suara baharu", "New voices"), "indie malaysia", Scene.Hills),
        Vibe(tr("Senaman", "Workout"), tr("Tenaga penuh", "Full energy"), "workout gym hits", Scene.Road),
    )
    DayPart.Evening -> listOf(
        Vibe(tr("Pulang Kerja", "Drive Home"), tr("Lagu memandu", "Road songs"), "drive home songs", Scene.Road),
        Vibe(tr("Senja", "Golden Hour"), tr("Santai & hangat", "Warm & easy"), "sunset chill songs", Scene.Sea),
        Vibe(tr("Nostalgia 90an", "90s Nostalgia"), tr("Lagu Melayu klasik", "Malay classics"), "lagu melayu 90an", Scene.Record),
        Vibe(tr("Indie Lokal", "Local Indie"), tr("Suara baharu", "New voices"), "indie malaysia", Scene.Hills),
        Vibe(tr("Senaman", "Workout"), tr("Tenaga penuh", "Full energy"), "workout gym hits", Scene.Road),
    )
    DayPart.Night -> listOf(
        Vibe(tr("Malam Tenang", "Late Night"), "R&B & soul", "late night chill rnb", Scene.Moon),
        Vibe(tr("Jiwang", "Heartfelt"), tr("Lagu cinta Melayu", "Malay love songs"), "lagu jiwang melayu", Scene.Silk),
        Vibe(tr("Hujan Malam", "Rainy Night"), tr("Akustik & hujan", "Acoustic & rain"), "rainy night acoustic songs", Scene.Rain),
        Vibe(tr("Lo-fi Tidur", "Sleep Lo-fi"), tr("Perlahan-lahan", "Slow down"), "lofi sleep music", Scene.Lamp),
        Vibe(tr("Piano", "Piano"), tr("Tenang", "Calm"), "calm piano music", Scene.Candle),
    )
}

/** "Today's vibe": pictures for the hour of the day; a tap searches and plays a fitting mix right away. */
@Composable
fun VibeRow() {
    val part = remember { dayPart() }
    val vibes = remember(part) { vibesFor(part) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    Column {
        SectionHeader(tr("Rasa hari ini", "Today's vibe"), subtitle = tr("Dipilih untuk waktu ini", "Picked for this hour"))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(vibes, key = { _, v -> v.query + v.title }) { i, v ->
                VibeCard(v, i, busy == v.query, if (wide) 172.dp else 150.dp) {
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
    val drift by loop(0f, 1f, 9000 + index * 900, rest = 0f, reverse = true)
    Box(Modifier.reveal("vibe-${v.query}-${v.title}", delayMs = index * 60L)) {
        PictureTile(v.title, Modifier.size(width, width * 1.2f), sub = v.sub, onClick = onClick) {
            ScenePicture(v.scene, it.graphicsLayer { val z = 1.02f + 0.06f * drift; scaleX = z; scaleY = z }, androidx.compose.ui.graphics.RectangleShape)
            if (loading) Box(Modifier.fillMaxSize().background(Color(0xFF0A0A0E).copy(alpha = 0.42f)), contentAlignment = Alignment.Center) { DropsLoading(Pearl) }
        }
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

/** Opens the year recap stories: a picture of the year running out of the dark, with its name on it. */
@Composable
fun RecapBanner(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val year = remember { recapYear() }
    val drift by loop(0f, 1f, 14_000, rest = 0f, reverse = true)
    val deep = Color(0xFF14121F)
    Box(modifier.padding(horizontal = Gutter).fillMaxWidth().height(128.dp).pressable(onClick).clip(Round.l).background(deep)) {
        // The picture keeps its own shape on wide screens instead of becoming a strip of water.
        Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().then(if (LocalConfiguration.current.screenWidthDp >= 600) Modifier.width(320.dp) else Modifier.fillMaxWidth(0.82f))) {
            ScenePicture(Scene.Sea, Modifier.fillMaxSize().graphicsLayer { val z = 1.06f + 0.08f * drift; scaleX = z; scaleY = z; translationX = size.width * 0.04f }, androidx.compose.ui.graphics.RectangleShape)
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to deep, 0.42f to deep.copy(alpha = 0.55f), 0.80f to deep.copy(alpha = 0f))))
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 20.dp)) {
            Text(tr("Kilas Muzik $year", "Music Recap $year"), style = M.t.title2.copy(fontSize = 22.sp, lineHeight = 28.sp), color = Color.White, maxLines = 1)
            Text(tr("Lagu dan artis kau tahun ini", "Your songs and artists this year"), style = M.t.subhead, color = Color.White.copy(alpha = 0.86f), maxLines = 1, modifier = Modifier.padding(top = 1.dp))
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Imbas kembali", "Look back"), style = M.t.callout, color = Color.White)
                Icon(painterResource(R.drawable.ic_chevron_right), null, tint = Color.White, modifier = Modifier.padding(start = 3.dp).size(16.dp))
            }
        }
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
            Box(Modifier.padding(start = 20.dp, top = 14.dp, bottom = 12.dp).size(140.dp, 18.dp).clip(Capsule()).background(brush))
            repeat(3) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(if (wide) 3 else 2) { Box(Modifier.weight(1f).height(68.dp).clip(Round.m).background(brush)) }
                }
            }
        }
        repeat(2) {
            Box(Modifier.padding(start = 20.dp, top = 26.dp, bottom = 12.dp).size(170.dp, 18.dp).clip(Capsule()).background(brush))
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(if (wide) 5 else 3) {
                    Column {
                        Box(Modifier.size(158.dp).clip(Round.m).background(brush))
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
