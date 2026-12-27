package com.mouara.music.ui.alive

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.DarkStage
import com.mouara.music.ui.theme.Ink
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Pearl
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.Tone
import com.mouara.music.ui.theme.Tones
import com.mouara.music.yt.Song
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Opens the year recap ("Kilas Muzik") over everything, like the player. */
object Recap {
    var open by mutableStateOf(false)
}

private class RecapData(
    val year: Int,
    val totalMs: Long,
    val plays: Int,
    val songs: Int,
    val artists: Int,
    val topArtists: List<Pair<String, Long>>,
    val topArtistArt: String?,
    val topSongs: List<Pair<Song, Int>>,
    val first: Song?,
    val firstAt: Long,
    val part: DayPart?,
) {
    val empty get() = totalMs < 60_000 && topSongs.isEmpty()
}

private fun computeRecap(lib: LibraryData, year: Int): RecapData {
    val cal = Calendar.getInstance()
    val events = lib.history.filter { cal.timeInMillis = it.at; cal.get(Calendar.YEAR) == year }
    val start = Calendar.getInstance().apply { clear(); set(year, Calendar.JANUARY, 1) }.timeInMillis
    var total = events.sumOf { it.ms }
    // History keeps the latest 3000 plays; when every stat started this year the running total is complete.
    if (lib.stats.firstAt >= start && lib.stats.totalMs > total) total = lib.stats.totalMs
    fun artistOf(s: Song) = s.artists.firstOrNull()?.name ?: s.artistText
    val byArtist = events.groupBy { artistOf(it.song) }.filterKeys { it.isNotBlank() }
        .mapValues { e -> e.value.sumOf { it.ms } }.entries.sortedByDescending { it.value }
    val topArtists = byArtist.take(5).map { it.key to it.value }
    val topArtistArt = topArtists.firstOrNull()?.first?.let { a -> events.firstOrNull { artistOf(it.song) == a }?.song?.thumbnail }
    val topSongs = events.filter { it.ms > 20_000 }.groupBy { it.song.id }.values
        .map { it.first().song to it.size }.sortedByDescending { it.second }.take(5)
    val firstEv = events.minByOrNull { it.at }
    val part = events.groupBy { cal.timeInMillis = it.at; dayPart(cal.get(Calendar.HOUR_OF_DAY)) }
        .mapValues { e -> e.value.sumOf { it.ms } }.maxByOrNull { it.value }?.key
    return RecapData(
        year, total, events.count { it.ms > 30_000 }, events.distinctBy { it.song.id }.size, byArtist.size,
        topArtists, topArtistArt, topSongs, firstEv?.song, firstEv?.at ?: 0L, part,
    )
}

private enum class Page { Intro, Minutes, First, Artist, Songs, Persona, Empty, Outro }

private fun pageTone(p: Page): Tone = when (p) {
    Page.Intro -> Tones.indigo
    Page.Minutes -> Tones.slate
    Page.First -> Tones.rosewood
    Page.Artist -> Tones.garnet
    Page.Songs -> Tones.teal
    Page.Persona, Page.Empty -> Tones.graphite
    Page.Outro -> Tones.bronze
}

/** Hosts the recap above the app (call after the player host). */
@Composable
fun RecapHost() {
    AnimatedVisibility(
        Recap.open,
        enter = fadeIn(tween(260)) + scaleIn(spring(dampingRatio = 0.8f, stiffness = 300f), initialScale = 0.9f),
        exit = fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 0.94f),
    ) {
        DarkStage { RecapStories { Recap.open = false } }
    }
}

@Composable
private fun RecapStories(onClose: () -> Unit) {
    val lib by Library.data.collectAsState()
    val year = remember { recapYear() }
    val data = remember(lib.history.size) { computeRecap(lib, year) }
    val pages = remember(data) {
        if (data.empty) listOf(Page.Intro, Page.Empty, Page.Outro)
        else buildList {
            add(Page.Intro); add(Page.Minutes)
            if (data.first != null) add(Page.First)
            if (data.topArtists.isNotEmpty()) add(Page.Artist)
            if (data.topSongs.isNotEmpty()) add(Page.Songs)
            if (data.part != null) add(Page.Persona)
            add(Page.Outro)
        }
    }
    var index by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val page = pages[index]
    BackHandler { onClose() }
    val shownIndex = remember { IntArray(1) { -1 } }
    LaunchedEffect(index, paused) {
        if (shownIndex[0] != index) { progress.snapTo(0f); shownIndex[0] = index }
        if (paused) return@LaunchedEffect
        val left = (1f - progress.value).coerceAtLeast(0f)
        progress.animateTo(1f, tween((6500 * left).toInt().coerceAtLeast(1), easing = LinearEasing))
        if (index < pages.size - 1) index++
    }
    fun go(d: Int) {
        val n = (index + d).coerceIn(0, pages.size - 1)
        if (n == index && d > 0) { onClose(); return }
        index = n
    }

    val tone = pageTone(page)
    val deep by animateColorAsState(tone.deep, tween(900), label = "deep")
    val mid by animateColorAsState(tone.r2, tween(900), label = "mid")
    val lit by animateColorAsState(tone.r3, tween(900), label = "lit")
    val ph by loop(0f, 1f, 24_000, rest = 0f)

    Box(
        Modifier.fillMaxSize()
            .background(deep)
            .pointerInput(pages.size) {
                detectTapGestures(
                    onPress = { paused = true; tryAwaitRelease(); paused = false },
                    onLongPress = {}, // a hold only pauses: without this, letting go also counted as a tap and changed page
                    onTap = { off -> if (off.x < size.width / 3f) go(-1) else go(1) },
                )
            },
    ) {
        // Wide, slow rings from one drop, high on the right.
        Canvas(Modifier.fillMaxSize()) {
            val ang = 2f * PI.toFloat() * ph
            val at = Offset(size.width * (0.86f + 0.03f * sin(ang)), size.height * (0.14f + 0.02f * cos(ang)))
            val r = size.maxDimension
            drawCircle(mid.copy(alpha = 0.45f), r * (0.74f + 0.02f * sin(ang * 2f)), at)
            drawCircle(mid, r * (0.50f + 0.02f * cos(ang * 2f)), at)
            drawCircle(lit.copy(alpha = 0.75f), r * (0.27f + 0.012f * sin(ang * 3f)), at)
            drawRect(Brush.verticalGradient(0.2f to Color.Transparent, 1f to deep.copy(alpha = 0.85f)))
        }
        if (page == Page.Intro || page == Page.Outro) Confetti(index)

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // Segment bars + close.
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    pages.indices.forEach { i ->
                        val f = when { i < index -> 1f; i > index -> 0f; else -> progress.value }
                        Box(Modifier.weight(1f).height(3.dp).clip(Capsule()).background(Pearl.copy(alpha = 0.3f))) {
                            Box(Modifier.fillMaxWidth(f).height(3.dp).clip(Capsule()).background(Pearl))
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(Pearl.copy(alpha = 0.2f)).border(0.8.dp, Pearl.copy(alpha = 0.5f), CircleShape)
                        .pressable(onClose),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.ic_x), null, tint = Pearl, modifier = Modifier.size(18.dp)) }
            }
            Text(
                "Mouara · " + tr("Kilas Muzik", "Music Recap") + " $year",
                style = M.t.caption, color = Pearl.copy(alpha = 0.8f),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 26.dp, vertical = 16.dp),
                ) {
                    androidx.compose.runtime.key(index) { PageContent(page, data, onClose) }
                }
            }
        }
    }
}

/** 0 → 1 once when a page appears; children stagger off it. */
@Composable
private fun enterAnim(): Animatable<Float, *> {
    val a = remember { Animatable(if (motionOn) 0f else 1f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    return a
}

private fun Modifier.stagger(a: Animatable<Float, *>, i: Int) = graphicsLayer {
    val f = ((a.value - i * 0.12f) / 0.6f).coerceIn(0f, 1f)
    alpha = f
    translationY = (1f - f) * 30.dp.toPx()
}

@Composable
private fun Big(text: String, size: Int = 54) =
    Text(text, style = M.t.largeTitle.copy(fontSize = size.sp, lineHeight = (size * 1.05f).sp, letterSpacing = (-1.4).sp), color = Pearl)

@Composable
private fun Small(text: String, alpha: Float = 0.88f) =
    Text(text, style = M.t.title3.copy(fontWeight = FontWeight.Normal), color = Pearl.copy(alpha = alpha))

@Composable
private fun PageContent(page: Page, d: RecapData, onClose: () -> Unit) {
    val a = enterAnim()
    when (page) {
        Page.Intro -> Column {
            Box(Modifier.stagger(a, 0)) { Small(tr("Inilah dia…", "Here it is…")) }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.stagger(a, 1)) { Big(tr("Kilas Muzik", "Music Recap"), 48) }
            Box(Modifier.stagger(a, 2).graphicsLayer { val s = 0.8f + 0.2f * a.value; scaleX = s; scaleY = s; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }) {
                Big("${d.year}", 96)
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.stagger(a, 3)) { Small(tr("Jom imbas kembali setahun lagu, artis dan detik kau.", "Let's look back at a year of your songs, artists and moments.")) }
        }
        Page.Minutes -> Column {
            val minutes = d.totalMs / 60_000
            val count = remember { Animatable(0f) }
            LaunchedEffect(Unit) { delay(250); count.animateTo(minutes.toFloat(), tween(1800, easing = FastOutSlowInEasing)) }
            Box(Modifier.stagger(a, 0)) { Small(tr("Tahun ini kau mendengar", "This year you listened to")) }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.stagger(a, 1)) { Big("%,d".format(count.value.toLong()), 84) }
            Box(Modifier.stagger(a, 1)) { Small(tr("minit muzik", "minutes of music")) }
            Spacer(Modifier.height(22.dp))
            Row(Modifier.stagger(a, 2), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("${d.plays}", tr("kali main", "plays"), Modifier.weight(1f))
                Chip("${d.songs}", tr("lagu", "songs"), Modifier.weight(1f))
                Chip("${d.artists}", tr("artis", "artists"), Modifier.weight(1f))
            }
            Spacer(Modifier.height(18.dp))
            val hours = minutes / 60f
            Box(Modifier.stagger(a, 3)) {
                Small(
                    if (hours >= 24) tr("Itu lebih kurang %.1f hari tanpa henti!".format(hours / 24f), "That's about %.1f days non-stop!".format(hours / 24f))
                    else if (hours >= 1) tr("Itu lebih kurang %.1f jam bersama Mouara.".format(hours), "That's about %.1f hours with Mouara.".format(hours))
                    else tr("Permulaan yang manis.", "A sweet start."),
                    0.8f,
                )
            }
        }
        Page.First -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            val s = d.first!!
            Box(Modifier.stagger(a, 0)) { Small(tr("Semuanya bermula dengan…", "It all started with…")) }
            Spacer(Modifier.height(20.dp))
            val spin by loop(0f, 360f, 9000, rest = 0f)
            Box(Modifier.stagger(a, 1).size(220.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = spin }) {
                    drawCircle(Color.Black.copy(alpha = 0.85f))
                    for (k in 1..6) drawCircle(Pearl.copy(alpha = 0.06f), size.minDimension / 2f * (0.55f + k * 0.07f), style = Stroke(1.dp.toPx()))
                }
                Artwork(s.thumbnail, Modifier.size(150.dp).graphicsLayer { rotationZ = spin }, CircleShape, hdSize = 600)
                Box(Modifier.size(14.dp).clip(CircleShape).background(Pearl.copy(alpha = 0.9f)))
            }
            Spacer(Modifier.height(20.dp))
            Box(Modifier.stagger(a, 2)) {
                Text(s.title, style = M.t.title1, color = Pearl, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.stagger(a, 2)) { Small(s.artistText, 0.8f) }
            Spacer(Modifier.height(8.dp))
            val date = remember(d.firstAt) { SimpleDateFormat("d MMMM", if (com.mouara.music.core.Lang.ms) Locale("ms") else Locale.ENGLISH).format(Date(d.firstAt)) }
            Box(Modifier.stagger(a, 3)) { Small(tr("Lagu pertama kau tahun ini, pada $date.", "Your first song this year, on $date."), 0.75f) }
        }
        Page.Artist -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            val (name, ms) = d.topArtists.first()
            Box(Modifier.stagger(a, 0)) { Small(tr("Artis nombor satu kau", "Your number one artist")) }
            Spacer(Modifier.height(22.dp))
            val ring by loop(0f, 1f, 2400, rest = 0f)
            Box(Modifier.stagger(a, 1).size(210.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    for (k in 0 until 3) {
                        val f = (ring + k / 3f) % 1f
                        drawCircle(Pearl.copy(alpha = 0.4f * (1f - f)), size.minDimension * (0.36f + 0.14f * f), style = Stroke(1.5.dp.toPx()))
                    }
                }
                Artwork(d.topArtistArt, Modifier.size(150.dp), CircleShape, hdSize = 600)
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.stagger(a, 2)) { Text(name, style = M.t.largeTitle.copy(fontSize = 38.sp, letterSpacing = (-1.4).sp), color = Pearl, textAlign = TextAlign.Center, maxLines = 2) }
            Box(Modifier.stagger(a, 2)) { Small(tr("${ms / 60_000} minit bersama", "${ms / 60_000} minutes together"), 0.8f) }
            Spacer(Modifier.height(18.dp))
            d.topArtists.drop(1).forEachIndexed { i, (n, m) ->
                Row(Modifier.stagger(a, 3 + i).fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 2}", style = M.t.title3.copy(fontWeight = FontWeight.Medium), color = Pearl.copy(alpha = 0.7f), modifier = Modifier.width(30.dp))
                    Text(n, style = M.t.headline, color = Pearl, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${m / 60_000} min", style = M.t.subhead, color = Pearl.copy(alpha = 0.75f))
                }
            }
        }
        Page.Songs -> Column {
            Box(Modifier.stagger(a, 0)) { Small(tr("Lagu yang paling kerap kau ulang", "The songs you played most")) }
            Spacer(Modifier.height(18.dp))
            d.topSongs.forEachIndexed { i, (s, n) ->
                Row(
                    Modifier.stagger(a, 1 + i).fillMaxWidth().padding(vertical = 6.dp).clip(Round.m)
                        .background(Pearl.copy(alpha = if (i == 0) 0.22f else 0.12f)).border(0.6.dp, Pearl.copy(alpha = 0.25f), Round.m)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", style = M.t.title1, color = Pearl, modifier = Modifier.width(34.dp))
                    Artwork(s.thumbnail, Modifier.size(52.dp), Round.s, hdSize = 226)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = M.t.headline, color = Pearl, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.artistText, style = M.t.subhead, color = Pearl.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(tr("$n×", "$n×"), style = M.t.headline.copy(fontWeight = FontWeight.Medium), color = Pearl)
                }
            }
        }
        Page.Persona -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            val (icon, title, desc) = when (d.part!!) {
                DayPart.Morning -> Triple(R.drawable.ic_sunrise, tr("Si Awal Pagi", "The Early Bird"), tr("Muzik kau bangun bersama matahari. Lagu pertama hari kau selalu yang terbaik.", "Your music wakes up with the sun. The first song of your day is always the best."))
                DayPart.Noon -> Triple(R.drawable.ic_sun, tr("Teman Siang", "The Daytime Companion"), tr("Kerja, belajar, rehat — muzik sentiasa ada di sisi kau sepanjang hari.", "Work, study, rest — music keeps you company all day."))
                DayPart.Evening -> Triple(R.drawable.ic_sunset, tr("Penikmat Senja", "The Sunset Chaser"), tr("Waktu terbaik kau ialah ketika langit bertukar jingga.", "Your best hour is when the sky turns orange."))
                DayPart.Night -> Triple(R.drawable.ic_moon_star, tr("Burung Hantu Malam", "The Night Owl"), tr("Bila semua orang tidur, playlist kau baru bermula.", "When everyone sleeps, your playlist is just getting started."))
            }
            Box(Modifier.stagger(a, 0)) { Small(tr("Kau seorang…", "You are…")) }
            Spacer(Modifier.height(22.dp))
            val glow by loop(0.85f, 1.1f, 1600, rest = 1f, reverse = true)
            Box(
                Modifier.stagger(a, 1).size(150.dp).graphicsLayer { scaleX = glow; scaleY = glow }.clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Pearl.copy(alpha = 0.35f), Pearl.copy(alpha = 0.05f))))
                    .border(1.dp, Pearl.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(icon), null, tint = Pearl, modifier = Modifier.size(64.dp)) }
            Spacer(Modifier.height(22.dp))
            Box(Modifier.stagger(a, 2)) { Text(title, style = M.t.largeTitle.copy(fontSize = 38.sp, letterSpacing = (-1.4).sp), color = Pearl, textAlign = TextAlign.Center) }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.stagger(a, 3)) { Text(desc, style = M.t.title3, color = Pearl.copy(alpha = 0.85f), textAlign = TextAlign.Center) }
        }
        Page.Empty -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.stagger(a, 0)) { FloatingIcon(R.drawable.ic_headphones, Pearl, Pearl) }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.stagger(a, 1)) { Text(tr("Kilas kau masih kosong", "Your recap is still empty"), style = M.t.title1, color = Pearl, textAlign = TextAlign.Center) }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.stagger(a, 2)) { Text(tr("Dengar lebih banyak lagu, dan kisah muzik kau akan muncul di sini.", "Listen to more music and your story will appear here."), style = M.t.title3, color = Pearl.copy(alpha = 0.85f), textAlign = TextAlign.Center) }
        }
        Page.Outro -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.stagger(a, 0)) { Text(tr("Terima kasih kerana mendengar", "Thanks for listening"), style = M.t.largeTitle.copy(fontSize = 36.sp, letterSpacing = (-1.4).sp), color = Pearl, textAlign = TextAlign.Center) }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.stagger(a, 1)) { Text(tr("Jumpa lagi tahun depan, dengan lebih banyak lagu.", "See you next year, with even more music."), style = M.t.title3, color = Pearl.copy(alpha = 0.85f), textAlign = TextAlign.Center) }
            Spacer(Modifier.height(28.dp))
            if (d.topSongs.isNotEmpty()) Row(
                Modifier.stagger(a, 2).height(52.dp).clip(Capsule()).background(Pearl).pressable({
                    PlayerConn.play(d.topSongs.map { it.first }, 0, from = tr("Kilas Muzik ${d.year}", "Music Recap ${d.year}"))
                    onClose()
                }).padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.io_play), null, tint = Ink, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Main lagu teratas kau", "Play your top songs"), style = M.t.headline, color = Ink)
            }
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.stagger(a, 3).height(46.dp).clip(Capsule()).background(Pearl.copy(alpha = 0.2f)).border(0.8.dp, Pearl.copy(alpha = 0.5f), Capsule())
                    .pressable(onClose).padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) { Text(tr("Tutup", "Close"), style = M.t.headline, color = Pearl) }
        }
    }
}

@Composable
private fun Chip(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(Round.m).background(Pearl.copy(alpha = 0.16f)).border(0.6.dp, Pearl.copy(alpha = 0.3f), Round.m).padding(12.dp),
    ) {
        Text(value, style = M.t.title2, color = Pearl, maxLines = 1)
        Text(label, style = M.t.footnote, color = Pearl.copy(alpha = 0.8f), maxLines = 1)
    }
}

private val confettiColours = listOf(Pearl, Tones.bronze.core, Tones.garnet.core, Tones.indigo.core, Tones.slate.core, Tones.teal.core)

/** A burst of falling paper confetti (restarts with [key]). */
@Composable
private fun Confetti(key: Int) {
    if (Prefs.motion.value == "reduced") return
    val t = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { t.animateTo(1f, tween(5200, easing = LinearEasing)) }
    val pieces = remember {
        val r = kotlin.random.Random(41)
        List(44) { floatArrayOf(r.nextFloat(), r.nextFloat() * 0.35f, 0.6f + r.nextFloat() * 0.8f, r.nextFloat() * 360f, r.nextInt(confettiColours.size).toFloat(), r.nextFloat()) }
    }
    Canvas(Modifier.fillMaxSize()) {
        val p = t.value
        pieces.forEach { c ->
            val life = ((p - c[1]) / (1f - c[1])).coerceIn(0f, 1f)
            if (life <= 0f || life >= 1f) return@forEach
            val y = -20f + life * size.height * 1.1f * c[2]
            val x = c[0] * size.width + sin(life * 10f + c[5] * 6f) * 24.dp.toPx()
            val col = confettiColours[c[4].toInt()].copy(alpha = (1f - life) * 0.95f)
            rotate(c[3] + life * 540f * (if (c[5] > 0.5f) 1 else -1), Offset(x, y)) {
                drawRect(col, Offset(x - 4.dp.toPx(), y - 2.dp.toPx()), Size(8.dp.toPx(), 4.dp.toPx() * (0.4f + 0.6f * kotlin.math.abs(cos(life * 12f + c[5] * 3f)))))
            }
        }
    }
}
