package com.mouara.music.ui.player

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Prefs
import com.mouara.music.core.formatTime
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.Loop
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.alive.breathing
import com.mouara.music.ui.alive.burst
import com.mouara.music.ui.alive.sheen
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.MenuDivider
import com.mouara.music.ui.components.MenuHeader
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Mouara 3.3: what was added to the player. The layouts are those of 3.2 (NowPlayingScreen.kt).
 */

/** The spectrum measured once for the whole player. */
val LocalLevels = compositionLocalOf<Levels?> { null }

// ---------------------------------------------------------------------------------------------- the cover

/** The cover goes along with a sideways swipe, leaves, and the next one comes in from the other side. */
class CoverSwipe(private val scope: CoroutineScope) {
    var x by mutableFloatStateOf(0f)
        private set
    private var width = 1000f
    private var told = false

    suspend fun listen(input: androidx.compose.ui.input.pointer.PointerInputScope) = with(input) {
        width = size.width.toFloat().coerceAtLeast(1f)
        val far = 74.dp.toPx()
        detectHorizontalDragGestures(
            onDragEnd = {
                val at = x; told = false
                if (at < -far) go(-1) { PlayerConn.next() } else if (at > far) go(1) { PlayerConn.prev() } else back()
            },
            onDragCancel = { told = false; back() },
        ) { _, d ->
            x += d
            if (!told && abs(x) > far) { told = true; Haptic.tick() } else if (told && abs(x) < far) told = false
        }
    }

    private fun back() { scope.launch { animate(x, 0f, animationSpec = spring(0.68f, 340f)) { v, _ -> x = v } } }

    private fun go(dir: Int, act: () -> Unit) = scope.launch {
        if (!Fx.live(Fx.artSwap)) { x = 0f; act(); return@launch }
        val old = NowPlaying.art.value; val song = NowPlaying.song.value?.id
        animate(x, dir * width * 0.9f, animationSpec = tween(170)) { v, _ -> x = v }
        act()
        // The old cover must not come back in: wait for the new one, but not for long.
        withTimeoutOrNull(300) { NowPlaying.song.first { it?.id != song } } ?: run { back(); return@launch } // the same song again, from its start
        withTimeoutOrNull(700) { NowPlaying.art.first { it !== old } }
        x = -dir * width * 0.5f
        animate(x, 0f, animationSpec = spring(0.8f, 260f)) { v, _ -> x = v }
    }
}

/** Moves a cover with the swipe. */
fun Modifier.follows(s: CoverSwipe, card: Boolean = true): Modifier = graphicsLayer {
    if (s.x == 0f || !Fx.live(Fx.artSwap)) return@graphicsLayer
    val p = (abs(s.x) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
    translationX = s.x * 0.8f; alpha = 1f - p * 0.95f
    // A card leans; the full-width picture would only show its corners.
    if (card) { rotationZ = s.x / size.width.coerceAtLeast(1f) * 5f; scaleX = 1f - 0.10f * p; scaleY = scaleX }
}

/** The playing song's cover. A new one melts in with a slow zoom. */
@Composable
fun PlayingCover(s: Song, modifier: Modifier, shape: Shape) {
    val bmp by NowPlaying.art.collectAsState()
    val draw: @Composable (Bitmap?) -> Unit = { b ->
        if (b != null) Image(remember(b) { b.asImageBitmap() }, null, modifier.clip(shape), contentScale = ContentScale.Crop)
        else Artwork(s.thumbnail, modifier, shape, hdSize = 1200)
    }
    if (!Fx.on(Fx.artSwap)) { draw(bmp); return }
    AnimatedContent(bmp, contentAlignment = Alignment.Center, label = "cover", transitionSpec = {
        (fadeIn(tween(520)) + scaleIn(tween(700), 1.08f)) togetherWith (fadeOut(tween(460)) + scaleOut(tween(620), 0.97f))
    }) { draw(it) }
}

/** The cover of the card player: a square, a circle or a record, with light, glow and breath. */
@Composable
fun CardCover(s: Song, corner: Dp, scale: () -> Float, modifier: Modifier) {
    val shapeKey = Fx.coverShape.now()
    val ambient = Prefs.ambientMode.now(); val glow = Fx.artGlow.now() || ambient
    val accent = Color(NowPlaying.accent.collectAsState().value)
    val playing by NowPlaying.playing.collectAsState()
    val shape: Shape = if (shapeKey == "square") RoundedRectangle(corner) else CircleShape
    val tone = if (glow) accent else Color.Black
    var turn by remember { mutableFloatStateOf(0f) }
    val spins = shapeKey == "vinyl" && playing && Fx.moves()
    LaunchedEffect(spins) { if (spins) { var last = 0L; while (true) withFrameNanos { t -> if (last != 0L) turn = (turn + (t - last) / 1e9f * 60f) % 360f; last = t } } }
    Box(
        modifier.graphicsLayer { scaleX = scale(); scaleY = scale() }.breathing(Fx.on(Fx.artBreath) && playing)
            .shadow(if (glow) 60.dp else 30.dp, shape, ambientColor = tone, spotColor = tone).clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        if (shapeKey == "vinyl") {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Color(0xFF101014)); val r = size.minDimension / 2
                for (i in 0..13) drawCircle(Color.White.copy(alpha = if (i % 4 == 0) 0.09f else 0.045f), r * (0.52f + i * 0.034f), style = Stroke(1f))
                drawCircle(Brush.sweepGradient(0f to Color.Transparent, 0.08f to Color.White.copy(alpha = 0.14f), 0.16f to Color.Transparent, 0.5f to Color.Transparent, 0.58f to Color.White.copy(alpha = 0.14f), 0.66f to Color.Transparent, 1f to Color.Transparent))
            }
            Box(Modifier.fillMaxSize(0.48f).graphicsLayer { rotationZ = turn }) { PlayingCover(s, Modifier.fillMaxSize(), CircleShape) }
            Box(Modifier.size(12.dp).clip(CircleShape).background(Color(0xFF101014)))
        } else PlayingCover(s, Modifier.fillMaxSize(), shape)
        Box(Modifier.matchParentSize().sheen(s.id, Fx.on(Fx.artSheen)))
    }
}

/** Touches on the cover: double tap likes, long press opens it large, one tap wakes sleeping controls. */
class CoverTaps {
    class Heart(val at: Offset) { val t = Animatable(0f) }
    val hearts = mutableStateListOf<Heart>()
}

fun Modifier.coverTaps(taps: CoverTaps, s: Song, open: () -> Unit): Modifier = pointerInput(s.id) {
    detectTapGestures(
        onDoubleTap = { o ->
            if (!Fx.doubleTapLike.value) return@detectTapGestures
            if (!Library.isLiked(s.id)) Library.toggleLike(s)
            Haptic.thump()
            if (Fx.moves) taps.hearts += CoverTaps.Heart(o)
        },
        onLongPress = { Haptic.thump(); open() },
    )
}

@Composable
fun BigHearts(taps: CoverTaps) {
    taps.hearts.toList().forEach { h -> key(h) {
        LaunchedEffect(h) { h.t.animateTo(1f, tween(900, easing = LinearEasing)); taps.hearts.remove(h) }
        val d = LocalDensity.current; val s = 92.dp; val px = with(d) { s.toPx() }
        Box(Modifier.offset { IntOffset((h.at.x - px / 2).roundToInt(), (h.at.y - px / 2).roundToInt()) }.size(s), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { val p = (h.t.value / 0.75f).coerceAtMost(1f); burst(center, size.minDimension * 0.46f, p, Color(0xFFFF375F)) }
            Icon(painterResource(R.drawable.io_heart), null, tint = Color(0xFFFF375F), modifier = Modifier.fillMaxSize().graphicsLayer {
                val p = h.t.value
                val pop = if (p < 0.22f) p / 0.22f * 1.2f else if (p < 0.36f) 1.2f - (p - 0.22f) / 0.14f * 0.2f else 1f
                scaleX = pop; scaleY = pop; alpha = if (p > 0.6f) 1f - (p - 0.6f) / 0.4f else 1f
                translationY = if (p > 0.6f) -(p - 0.6f) * 90.dp.toPx() else 0f; rotationZ = (if (h.at.x.toInt() % 2 == 0) -9f else 9f)
            })
        }
    } }
}

/** The cover alone, as large as the screen: pinch to zoom, save it to the gallery. */
@Composable
fun CoverView(s: Song, open: Boolean, onClose: () -> Unit) {
    AnimatedVisibility(open, enter = fadeIn(tween(220)) + scaleIn(spring(0.8f, 320f), 0.86f), exit = fadeOut(tween(180)) + scaleOut(tween(180), 0.92f)) {
        BackHandler { onClose() }
        var zoom by remember { mutableFloatStateOf(1f) }; var pan by remember { mutableStateOf(Offset.Zero) }
        val art by NowPlaying.art.collectAsState()
        val scope = rememberCoroutineScope()
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.94f))
                .pointerInput(Unit) { detectTransformGestures { _, p, z, _ -> zoom = (zoom * z).coerceIn(1f, 6f); pan = if (zoom <= 1.01f) Offset.Zero else (pan + p).let { val m = size.width * (zoom - 1f) / 2f; Offset(it.x.coerceIn(-m, m), it.y.coerceIn(-m, m)) } } }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (zoom > 1.2f) { zoom = 1f; pan = Offset.Zero } else zoom = 2.6f }, onTap = { if (zoom <= 1.01f) onClose() }) },
            contentAlignment = Alignment.Center,
        ) {
            val m = Modifier.fillMaxWidth().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y }
            val b = art
            if (b != null) Image(remember(b) { b.asImageBitmap() }, s.title, m, contentScale = ContentScale.FillWidth) else Artwork(s.thumbnail, m, RoundedRectangle(0.dp), hdSize = 1440)
            Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 26.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip(R.drawable.ic_download, tr("Simpan ke galeri", "Save to gallery"), Color.White) { scope.launch { saveCover(s, b) } }
                Chip(R.drawable.ic_x, tr("Tutup", "Close"), Color.White, onClick = onClose)
            }
        }
    }
}

/** Android 10+ lets an app add a picture to the gallery without any permission. Before that the picture is shared instead. */
private suspend fun saveCover(s: Song, b: Bitmap?) {
    if (b == null) { Overlay.toast(tr("Cover belum dimuat", "The cover isn't loaded yet"), R.drawable.ic_image); return }
    val name = (s.title + " - " + s.artistText).replace(Regex("[\\\\/:*?\"<>|]"), " ").take(80).trim()
    if (Build.VERSION.SDK_INT < 29) { Actions.shareImage(b, "cover.png"); return }
    val ok = withContext(Dispatchers.IO) {
        runCatching {
            val r = App.ctx.contentResolver
            val v = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Mouara"); put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
            r.openOutputStream(uri)!!.use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            r.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        }.isSuccess
    }
    Overlay.toast(if (ok) tr("Disimpan dalam Pictures/Mouara", "Saved in Pictures/Mouara") else tr("Tak dapat simpan cover", "Couldn't save the cover"), if (ok) R.drawable.ic_check else R.drawable.ic_octagon_exclamation_point)
}

// ---------------------------------------------------------------------------------------------- small live things

@Composable
private fun Chip(icon: Int?, text: String, fg: Color, onClick: () -> Unit) {
    Row(
        Modifier.clip(Capsule()).background(fg.copy(alpha = 0.13f)).border(0.8.dp, fg.copy(alpha = 0.22f), Capsule()).pressable(onClick).padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(painterResource(icon), null, tint = fg.copy(alpha = 0.9f), modifier = Modifier.size(14.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = fg.copy(alpha = 0.9f), maxLines = 1)
    }
}

/** Only while they apply: the sleep timer's countdown, a changed tempo, a repeated part, a private session. */
@Composable
fun LiveChips(fg: Color, modifier: Modifier = Modifier) {
    val at by NowPlaying.sleepAt.collectAsState(); val songs by NowPlaying.sleepSongs.collectAsState()
    val speed = Prefs.speed.now(); val pitch = Prefs.pitch.now()
    val a by Loop.a.collectAsState(); val b by Loop.b.collectAsState()
    val hidden = Fx.privateSession.now()
    val times by NowPlaying.again.collectAsState(); val sampling by NowPlaying.sampling.collectAsState()
    if (at <= 0 && songs <= 0 && speed == 1f && pitch == 1f && a == null && !hidden && times == 0 && !sampling) return
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        if (songs > 0) Chip(R.drawable.ic_moon, tr("$songs lagu lagi", "$songs more"), fg) { Actions.sleepTimer() }
        else if (at > 0) {
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(at) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
            Chip(R.drawable.ic_moon, formatTime((at - now).coerceAtLeast(0)), fg) { Actions.sleepTimer() }
        }
        if (sampling) Chip(R.drawable.ic_fast_forward, tr("Mod cuba 30 saat", "Trying out, 30 s"), fg) { NowPlaying.sampling.value = false }
        if (times > 0) Chip(R.drawable.ic_repeat_1, tr("$times kali lagi", "$times more times"), fg) { timesSheet() }
        if (speed != 1f || pitch != 1f) Chip(R.drawable.ic_gauge, "%.2f×".format(speed).replace("0×", "×"), fg) { Prefs.speed.value = 1f; Prefs.pitch.value = 1f; Overlay.toast(tr("Tempo dan pic asal", "Normal tempo and pitch"), R.drawable.ic_gauge) }
        a?.let { from -> Chip(R.drawable.ic_repeat, "A " + formatTime(from) + " · B " + (b?.let(::formatTime) ?: "…"), fg) { if (b == null) Loop.mark() else Loop.clear() } }
        if (hidden) Chip(R.drawable.ic_eye_off, tr("Peribadi", "Private"), fg) { Fx.privateSession.value = false; Overlay.toast(tr("Sejarah disimpan semula", "History is kept again"), R.drawable.ic_clock) }
    }
}

/** In the last seconds: what comes next. A tap goes there. */
@Composable
fun NextHint(fg: Color, modifier: Modifier = Modifier) {
    if (!Fx.nextHint.now()) return
    val pos by NowPlaying.position.collectAsState(); val dur by NowPlaying.duration.collectAsState()
    val queue by PlayerConn.queue.collectAsState(); val index by PlayerConn.index.collectAsState()
    val near = dur > 45_000 && dur - pos in 0..15_000
    val next = remember(near, queue, index) { if (near) PlayerConn.upNext() else null }
    var shown by remember { mutableStateOf<Song?>(null) }
    if (next != null) shown = next
    AnimatedVisibility(near && next != null, modifier, enter = slideInVertically(spring(0.75f, 300f)) { it } + fadeIn(), exit = slideOutVertically(tween(200)) { it / 2 } + fadeOut(tween(180))) {
        val s = shown ?: return@AnimatedVisibility
        Row(
            Modifier.widthIn(max = 320.dp).clip(Capsule()).background(Color.Black.copy(alpha = 0.42f)).border(0.8.dp, Color.White.copy(alpha = 0.22f), Capsule()).pressable({ PlayerConn.next() }).padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(s.thumbnail, Modifier.size(34.dp), CircleShape, hdSize = 226)
            Spacer(Modifier.width(9.dp))
            Text(tr("Seterusnya: ", "Next: ") + s.title, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "Focus": the buttons fade when nobody touches the player for a while; the first touch only brings them back. */
class Rest { var asleep by mutableStateOf(false); internal var at by mutableLongStateOf(0L) }

@Composable
fun rememberRest(on: Boolean): Rest {
    val r = remember { Rest() }
    // Watched here and not read by the player itself, which would be composed anew with every movement of the finger.
    LaunchedEffect(on) { r.asleep = false; if (on) snapshotFlow { r.at }.collectLatest { r.asleep = false; delay(6500); r.asleep = true } }
    return r
}

fun Modifier.wakes(r: Rest): Modifier = pointerInput(r) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (r.asleep) e.changes.forEach { it.consume() }
            if (e.changes.any { it.pressed && !it.previousPressed } || !r.asleep) { if (e.changes.any { it.pressed }) r.at = System.nanoTime() }
        }
    }
}

// ---------------------------------------------------------------------------------------------- sheets

/** Moments of this song worth returning to. */
fun marksSheet(s: Song) = Overlay.sheet { dismiss ->
    val lib by Library.data.collectAsState()
    val marks = lib.marks[s.id].orEmpty().sorted()
    val pos by NowPlaying.position.collectAsState()
    SheetTitle(tr("Penanda masa", "Moments"), s.title)
    MenuItem(tr("Tanda saat ini", "Mark this moment"), R.drawable.ic_plus, value = formatTime(pos), tint = M.c.accent) { Library.mark(s.id, NowPlaying.position.value); Haptic.tap() }
    marks.forEach { m ->
        Row(Modifier.fillMaxWidth().pressable({ PlayerConn.seek(m); dismiss() }).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_map_pin), null, tint = M.c.text2, modifier = Modifier.size(19.dp)); Spacer(Modifier.width(14.dp))
            Text(formatTime(m), style = M.t.body, color = M.c.text, modifier = Modifier.weight(1f))
            Icon(painterResource(R.drawable.ic_x), tr("Buang", "Remove"), tint = M.c.text3, modifier = Modifier.size(20.dp).pressable({ Library.unmark(s.id, m) }))
        }
    }
    if (lib.marks.size > 1 || (lib.marks.isNotEmpty() && marks.isEmpty())) MenuItem(tr("Semua penanda", "Every moment"), R.drawable.ic_list, value = "${lib.marks.size} " + tr("lagu", "songs")) { dismiss(); com.mouara.music.ui.nav.Nav.playerOpen = false; com.mouara.music.ui.nav.Nav.push(com.mouara.music.ui.nav.Route.Moments) }
    if (marks.isEmpty()) Text(tr("Tandakan bahagian kegemaran, kemudian sentuh untuk terus ke situ.", "Mark a favourite part, then tap it to go straight there."), style = M.t.subhead, color = M.c.text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
    Spacer(Modifier.size(6.dp))
}

/** Everything Mouara knows about the song that is playing. */
fun songInfoSheet(s: Song) = Overlay.sheet { _ ->
    val stream by NowPlaying.stream.collectAsState(); val dur by NowPlaying.duration.collectAsState()
    val lib by Library.data.collectAsState(); val lyrics by NowPlaying.lyrics.collectAsState()
    val here = NowPlaying.song.collectAsState().value?.id == s.id
    MenuHeader(s.title, s.artistText, s.thumbnail)
    MenuDivider()
    @Composable fun line(k: String, v: String?) { if (!v.isNullOrBlank()) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp)) {
        Text(k, style = M.t.subhead, color = M.c.text2, modifier = Modifier.width(128.dp)); Text(v, style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = M.c.text, modifier = Modifier.weight(1f))
    } }
    line("Album", s.album?.title); line(tr("Tahun", "Year"), s.year)
    line(tr("Tempoh", "Length"), if (here && dur > 0) formatTime(dur) else s.durationSec?.let { formatTime(it * 1000L) })
    if (here) { line(tr("Bunyi", "Sound"), NowPlaying.badge.value); line("itag", stream?.itag?.toString()); line(tr("Kelantangan asal", "Loudness"), stream?.loudnessDb?.let { "%+.1f dB".format(it) }); line(tr("Lirik", "Lyrics"), lyrics?.source) }
    line(tr("Didengar", "Played"), (lib.stats.songPlays[s.id] ?: 0).let { tr("$it kali", "$it times") })
    line(tr("Kali pertama", "First"), Library.firsts(lib)[s.id]?.let { java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(it)) })
    line(tr("Terakhir", "Last"), lib.history.firstOrNull { it.song.id == s.id }?.let { java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(it.at)) })
    line(tr("Dalam telefon", "On this phone"), if (s.isLocal || Library.isDownloaded(s.id)) tr("Ya", "Yes") else tr("Tidak", "No"))
    Spacer(Modifier.size(10.dp))
}
