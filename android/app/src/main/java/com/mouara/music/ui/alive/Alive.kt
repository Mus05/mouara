package com.mouara.music.ui.alive

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.tr
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SectionHeader
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.sin

/*
 * Mouara 1.8 — "alive" pieces: things that move gently and react, so the app never looks empty.
 */

internal val motionOn: Boolean get() = Fx.moves

/**
 * A looping decorative value. With "Animations: Reduced" it holds still at [rest] and costs nothing. Slow ones share one
 * unhurried clock ([Drift]); only quick ones run at the rate of the display.
 */
@Composable
internal fun loop(from: Float, to: Float, ms: Int, rest: Float, reverse: Boolean = false): androidx.compose.runtime.State<Float> {
    if (!Fx.moves()) return remember(rest) { androidx.compose.runtime.mutableFloatStateOf(rest) }
    if (ms >= 2000) return drifting(from, to, ms, reverse)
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

// ---------------------------------------------------------------------------------------------- greeting

internal fun greetingFor(part: DayPart) = when (part) {
    DayPart.Morning -> tr("Selamat pagi", "Good morning")
    DayPart.Noon -> tr("Selamat tengah hari", "Good afternoon")
    DayPart.Evening -> tr("Selamat petang", "Good evening")
    DayPart.Night -> tr("Selamat malam", "Good night")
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
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(vibes, key = { _, v -> v.query + v.title }) { i, v ->
                com.mouara.music.ui.components.GlassBall(Color(v.a), v.icon, v.title, Modifier.reveal("vibe-${v.query}-${v.title}", delayMs = i * 60L), if (wide) 100.dp else 88.dp, busy == v.query) {
                    if (busy != null) return@GlassBall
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
    val x = loop(-1f, 2f, 1300, rest = -1f)
    val base = c.text.copy(alpha = if (c.dark) 0.07f else 0.06f)
    val hi = c.text.copy(alpha = if (c.dark) 0.14f else 0.11f)
    val colors = remember(base, hi) { listOf(base, hi, base) }
    // The light is moved while drawing, so the page being waited for is not composed again on every frame.
    val shimmer = Modifier.drawBehind { val at = x.value * 900f; drawRect(Brush.linearGradient(colors, start = Offset(at - 300f, 0f), end = Offset(at + 300f, 300f))) }
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        if (quickPicks) {
            Box(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 12.dp).size(140.dp, 18.dp).clip(Capsule()).then(shimmer))
            repeat(3) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(if (wide) 3 else 2) { Box(Modifier.weight(1f).height(64.dp).clip(RoundedRectangle(16.dp)).then(shimmer)) }
                }
            }
        }
        repeat(2) {
            Box(Modifier.padding(start = 16.dp, top = 26.dp, bottom = 12.dp).size(170.dp, 18.dp).clip(Capsule()).then(shimmer))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(if (wide) 5 else 3) {
                    Column {
                        Box(Modifier.size(140.dp).clip(RoundedRectangle(14.dp)).then(shimmer))
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.size(110.dp, 12.dp).clip(Capsule()).then(shimmer))
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.size(70.dp, 10.dp).clip(Capsule()).then(shimmer))
                    }
                }
            }
        }
    }
}

/** Three water drops bouncing in turn: Mouara's small loading indicator. */
@Composable
fun DropsLoading(color: Color = M.c.accent, modifier: Modifier = Modifier, width: Dp = 54.dp) {
    val p by loop(0f, 1f, 1100, rest = 0.55f)
    Canvas(modifier.size(width, width * 26f / 54f)) {
        val r = 4.5.dp.toPx() * (width / 54.dp)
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
