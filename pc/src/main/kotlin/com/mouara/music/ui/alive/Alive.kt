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
import androidx.compose.foundation.border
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
import com.mouara.music.ui.components.ScrollRow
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.mouara.music.ui.LocalConfiguration
import com.mouara.music.ui.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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
 * Soft aurora behind the top of Home: three colour blobs drifting slowly (tinted by what is playing, or by the
 * accent), light bubbles rising through it like air in water, all fading into the page. [fade] goes 0..1 as the
 * page scrolls so it melts away under the content.
 */
@Composable
fun LivingHeader(fade: () -> Float, height: Dp = 360.dp) {
    val c = M.c
    val song by NowPlaying.song.collectAsState()
    val palette by NowPlaying.palette.collectAsState()
    val hsv = remember(c.accent) { java.awt.Color.RGBtoHSB((c.accent.red * 255).toInt(), (c.accent.green * 255).toInt(), (c.accent.blue * 255).toInt(), null).also { it[0] *= 360f } }
    fun shifted(deg: Float) = Color.hsv((hsv[0] + deg + 360f) % 360f, hsv[1].coerceIn(0.45f, 1f), hsv[2].coerceIn(0.7f, 1f))
    val base = if (song != null && palette.size >= 3) palette.take(3).map { Color(it) } else listOf(c.accent, shifted(42f), shifted(-58f))
    val c1 by animateColorAsState(base[0], tween(1200), label = "a1")
    val c2 by animateColorAsState(base[1], tween(1200), label = "a2")
    val c3 by animateColorAsState(base[2], tween(1200), label = "a3")
    val phase by loop(0f, 1f, 26_000, rest = 0.2f)
    val strength = if (c.dark) 0.5f else 0.32f
    val bg = c.bg
    val bubbles = remember {
        val r = kotlin.random.Random(5)
        List(16) { floatArrayOf(r.nextFloat(), r.nextFloat(), 1.5f + r.nextFloat() * 4f, 0.5f + r.nextFloat() * 0.9f) } // x, offset, radius dp, speed
    }
    // Clipped: on a wide window the colour circles are taller than the header.
    Canvas(Modifier.fillMaxWidth().height(height).graphicsLayer { alpha = 1f - fade(); clip = true }) {
        val p = if (motionOn) phase else 0.2f
        val w = size.width; val h = size.height
        val a = 2f * PI.toFloat() * p
        fun blob(col: Color, cx: Float, cy: Float, r: Float) =
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = strength), col.copy(alpha = 0f)), Offset(cx, cy), r), r, Offset(cx, cy))
        blob(c1, w * (0.22f + 0.12f * sin(a)), h * (0.22f + 0.08f * cos(a * 2f)), w * 0.62f)
        blob(c2, w * (0.82f + 0.10f * cos(a + 1.3f)), h * (0.18f + 0.10f * sin(a + 0.7f)), w * 0.55f)
        blob(c3, w * (0.55f + 0.16f * sin(a * 1f + 2.4f)), h * (0.46f + 0.07f * cos(a + 2f)), w * 0.5f)
        // Bubbles rising.
        bubbles.forEach { b ->
            val prog = ((p * 6f * b[3] + b[1]) % 1f)
            val y = h * (1.05f - prog * 1.1f)
            val x = w * b[0] + sin((prog * 6f + b[1] * 10f)) * 10.dp.toPx()
            val r = b[2].dp.toPx()
            val alpha = (sin(prog * PI.toFloat()) * (if (c.dark) 0.28f else 0.4f))
            drawCircle(Color.White.copy(alpha = alpha * 0.35f), r, Offset(x, y))
            drawCircle(Color.White.copy(alpha = alpha), r, Offset(x, y), style = androidx.compose.ui.graphics.drawscope.Stroke(0.8.dp.toPx()))
            drawCircle(Color.White.copy(alpha = alpha), r * 0.28f, Offset(x - r * 0.35f, y - r * 0.35f))
        }
        // Melt into the page.
        drawRect(Brush.verticalGradient(0.45f to bg.copy(alpha = 0f), 1f to bg))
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

/** Greeting with a gently moving sun / moon, and one line that suits the hour. */
@Composable
fun GreetingBlock(name: String) {
    val c = M.c
    val part = remember { dayPart() }
    val seed = remember { Calendar.getInstance().get(Calendar.DAY_OF_YEAR) }
    val icon = when (part) {
        DayPart.Morning -> R.drawable.ic_sunrise
        DayPart.Noon -> R.drawable.ic_sun
        DayPart.Evening -> R.drawable.ic_sunset
        DayPart.Night -> R.drawable.ic_moon_star
    }
    val bob by loop(-1f, 1f, 2600, rest = 0f, reverse = true)
    val spin by loop(0f, 360f, 24_000, rest = 0f)
    val enter = remember { Animatable(if (motionOn) 0f else 1f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 160f)) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
            .graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 18.dp.toPx() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.14f)).border(0.8.dp, c.accent.copy(alpha = 0.25f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon), null, tint = c.accent,
                modifier = Modifier.size(22.dp).graphicsLayer {
                    if (motionOn) {
                        translationY = bob * 2.dp.toPx()
                        rotationZ = if (part == DayPart.Noon) spin else bob * 6f
                    }
                },
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                greetingFor(part) + if (name.isNotBlank()) ", ${name.substringBefore(' ')}" else "",
                style = M.t.headline, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(lineFor(part, seed), style = M.t.footnote, color = c.text2, maxLines = 2)
        }
    }
}

// ---------------------------------------------------------------------------------------------- vibes

private data class Vibe(val title: String, val sub: String, val query: String, val icon: Int, val a: Long, val b: Long)

private fun vibesFor(part: DayPart): List<Vibe> = when (part) {
    DayPart.Morning -> listOf(
        Vibe(tr("Kopi Pagi", "Morning Coffee"), tr("Akustik lembut", "Soft acoustic"), "acoustic morning coffee songs", R.drawable.ic_coffee, 0xFFB9785A, 0xFF5B3A2E),
        Vibe(tr("Semangat Pagi", "Rise & Shine"), tr("Pop ceria", "Upbeat pop"), "upbeat feel good pop hits", R.drawable.ic_sunrise, 0xFFFFB347, 0xFFFF5E62),
        Vibe(tr("Fokus", "Focus"), "Lo-fi", "lofi focus study beats", R.drawable.ic_brain, 0xFF5B86E5, 0xFF36D1DC),
        Vibe(tr("Senaman", "Workout"), tr("Tenaga penuh", "Full energy"), "workout gym hits", R.drawable.ic_dumbbell, 0xFFFF416C, 0xFFFF4B2B),
        Vibe(tr("Lagu Melayu", "Malay Hits"), tr("Terkini", "Latest"), "lagu melayu terkini", R.drawable.ic_trending_up, 0xFF11998E, 0xFF38EF7D),
    )
    DayPart.Noon -> listOf(
        Vibe(tr("Fokus Kerja", "Deep Work"), tr("Tanpa vokal", "No vocals"), "instrumental focus music", R.drawable.ic_brain, 0xFF4776E6, 0xFF8E54E9),
        Vibe(tr("Pop Malaysia", "Malaysian Pop"), tr("Paling hangat", "Hottest now"), "lagu melayu terkini viral", R.drawable.ic_flame, 0xFFF7971E, 0xFFFF4E50),
        Vibe(tr("Santai", "Chill"), tr("Rehat tengah hari", "Midday break"), "chill hits relax", R.drawable.ic_leaf, 0xFF56AB2F, 0xFF1D976C),
        Vibe(tr("Indie Lokal", "Local Indie"), tr("Suara baharu", "New voices"), "indie malaysia", R.drawable.ic_guitar, 0xFFDA4453, 0xFF89216B),
        Vibe(tr("Senaman", "Workout"), tr("Tenaga penuh", "Full energy"), "workout gym hits", R.drawable.ic_dumbbell, 0xFFFF416C, 0xFFFF4B2B),
    )
    DayPart.Evening -> listOf(
        Vibe(tr("Pulang Kerja", "Drive Home"), tr("Lagu memandu", "Road songs"), "drive home songs", R.drawable.ic_car, 0xFFEE0979, 0xFFFF6A00),
        Vibe(tr("Senja", "Golden Hour"), tr("Santai & hangat", "Warm & easy"), "sunset chill songs", R.drawable.ic_sunset, 0xFFFF9966, 0xFFFF5E62),
        Vibe(tr("Nostalgia 90an", "90s Nostalgia"), tr("Lagu Melayu klasik", "Malay classics"), "lagu melayu 90an", R.drawable.ic_disc_3, 0xFF8E2DE2, 0xFF4A00E0),
        Vibe(tr("Indie Lokal", "Local Indie"), tr("Suara baharu", "New voices"), "indie malaysia", R.drawable.ic_guitar, 0xFFDA4453, 0xFF89216B),
        Vibe(tr("Senaman", "Workout"), tr("Tenaga penuh", "Full energy"), "workout gym hits", R.drawable.ic_dumbbell, 0xFFFF416C, 0xFFFF4B2B),
    )
    DayPart.Night -> listOf(
        Vibe(tr("Malam Tenang", "Late Night"), "R&B & soul", "late night chill rnb", R.drawable.ic_cloud_moon, 0xFF283C86, 0xFF45A247),
        Vibe(tr("Jiwang", "Heartfelt"), tr("Lagu cinta Melayu", "Malay love songs"), "lagu jiwang melayu", R.drawable.ic_heart, 0xFFEC008C, 0xFFFC6767),
        Vibe(tr("Hujan Malam", "Rainy Night"), tr("Akustik & hujan", "Acoustic & rain"), "rainy night acoustic songs", R.drawable.ic_cloud_rain, 0xFF2C3E50, 0xFF4CA1AF),
        Vibe(tr("Lo-fi Tidur", "Sleep Lo-fi"), tr("Perlahan-lahan", "Slow down"), "lofi sleep music", R.drawable.ic_bed, 0xFF141E30, 0xFF6A5ACD),
        Vibe(tr("Piano", "Piano"), tr("Tenang", "Calm"), "calm piano music", R.drawable.ic_piano, 0xFF373B44, 0xFF4286F4),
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
        ScrollRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
    val a = Color(v.a); val b = Color(v.b)
    val sweep by loop(-1f, 2f, 4200 + index * 450, rest = -1f)
    val pulse by loop(0.85f, 1.1f, 520, rest = 1f, reverse = true)
    Box(
        Modifier.width(width).height(width * 1.22f).reveal("vibe-${v.query}-${v.title}", delayMs = index * 60L)
            .clip(RoundedRectangle(24.dp))
            .background(Brush.linearGradient(listOf(a, b)))
            .drawWithContent {
                drawContent()
                // Slow diagonal light sweep, like light passing over glass.
                if (motionOn) {
                    val x = size.width * sweep
                    drawRect(Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0f)),
                        start = Offset(x - size.width * 0.5f, 0f), end = Offset(x + size.width * 0.1f, size.height),
                    ))
                }
                drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.14f), 0.4f to Color.Transparent))
            }
            .border(0.8.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.25f))), RoundedRectangle(24.dp))
            .pressable(onClick),
    ) {
        Box(
            Modifier.padding(12.dp).size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))
                .border(0.8.dp, Color.White.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(v.icon), null, tint = Color.White, modifier = Modifier.size(20.dp)) }
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Text(v.title, style = M.t.headline.copy(fontWeight = FontWeight.ExtraBold), color = Color.White, maxLines = 2)
            Text(v.sub, style = M.t.footnote, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(12.dp).size(30.dp).clip(CircleShape).background(Color.White)
                .graphicsLayer { if (loading) { scaleX = pulse; scaleY = pulse } },
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.io_play), null, tint = b, modifier = Modifier.size(14.dp)) }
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

/** Festive card that opens the year recap stories. Sparkles twinkle over a moving gradient. */
@Composable
fun RecapBanner(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val year = remember { recapYear() }
    val ph by loop(0f, 1f, 9000, rest = 0f)
    val sparks = remember {
        val r = kotlin.random.Random(23)
        List(22) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat(), 1f + r.nextFloat() * 2.4f) }
    }
    Box(
        modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(150.dp).clip(RoundedRectangle(26.dp))
            .drawWithContent {
                val a = 2f * PI.toFloat() * (if (motionOn) ph else 0f)
                drawRect(Brush.linearGradient(
                    listOf(Color(0xFF6A11CB), Color(0xFFFF2E7E), Color(0xFFFF9A3C)),
                    start = Offset(size.width * (0.5f + 0.5f * cos(a)), 0f), end = Offset(size.width * (0.5f - 0.5f * cos(a)), size.height),
                ))
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.25f), Color.Transparent), Offset(size.width * 0.85f, size.height * 0.1f), size.width * 0.4f), size.width * 0.4f, Offset(size.width * 0.85f, size.height * 0.1f))
                sparks.forEach { s ->
                    val tw = ((sin((ph * 6f + s[2]) * 2f * PI.toFloat()) + 1f) / 2f)
                    val r = s[3].dp.toPx() * (0.5f + tw)
                    val cx = s[0] * size.width; val cy = s[1] * size.height
                    drawCircle(Color.White.copy(alpha = 0.25f + 0.6f * tw), r, Offset(cx, cy))
                }
                drawContent()
            }
            .border(0.8.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.08f))), RoundedRectangle(26.dp))
            .pressable(onClick),
    ) {
        Column(Modifier.align(Alignment.CenterStart).padding(20.dp).fillMaxWidth(0.72f)) {
            Text(tr("KILAS MUZIK", "MUSIC RECAP"), style = M.t.caption2.copy(letterSpacing = 2.sp, fontWeight = FontWeight.Bold), color = Color.White.copy(alpha = 0.85f))
            Text("$year", style = M.t.largeTitle.copy(fontSize = 44.sp, fontWeight = FontWeight.ExtraBold), color = Color.White)
            Text(tr("Lagu, artis dan detik kau tahun ini", "Your songs, artists and moments this year"), style = M.t.footnote, color = Color.White.copy(alpha = 0.9f), maxLines = 2)
        }
        Box(
            Modifier.align(Alignment.CenterEnd).padding(end = 20.dp).size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f))
                .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_party_popper), null, tint = Color.White, modifier = Modifier.size(26.dp)) }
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
            a.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 190f))
        }
    }
    graphicsLayer {
        alpha = a.value.coerceIn(0f, 1f)
        translationY = (1f - a.value) * 26.dp.toPx()
        val s = 0.96f + 0.04f * a.value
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
                    repeat(if (wide) 3 else 2) { Box(Modifier.weight(1f).height(64.dp).clip(RoundedRectangle(16.dp)).background(brush)) }
                }
            }
        }
        repeat(2) {
            Box(Modifier.padding(start = 16.dp, top = 26.dp, bottom = 12.dp).size(170.dp, 18.dp).clip(Capsule()).background(brush))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(if (wide) 5 else 3) {
                    Column {
                        Box(Modifier.size(140.dp).clip(RoundedRectangle(14.dp)).background(brush))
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
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(40.dp).graphicsLayer { if (motionOn) translationY = bob * 4.dp.toPx() })
    }
}
