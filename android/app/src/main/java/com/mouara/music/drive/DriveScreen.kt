package com.mouara.music.drive

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Lang
import com.mouara.music.core.formatTime
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.island.Island
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Hosts driving mode above the app (before the dialog host, so its prompts appear on top). */
@Composable
fun DriveHost() {
    AnimatedVisibility(
        Drive.open,
        enter = fadeIn(tween(240)) + scaleIn(spring(dampingRatio = 0.85f, stiffness = 320f), initialScale = 0.94f),
        exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.96f),
    ) {
        // Larger: everything on the page at once, so nothing is squeezed.
        val d = androidx.compose.ui.platform.LocalDensity.current; val by = if (DrivePrefs.bigger.flow.collectAsState().value) 1.2f else 1f
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density * by, d.fontScale)) { DriveScreen { Drive.stop() } }
    }
}

private val White = Color.White
private val Dim = Color.White.copy(alpha = 0.66f)

/** Flat glass: a light fill and a rim that catches light at the top. No live blur, so the phone stays cool next to Maps. */
private fun Modifier.pane(shape: Shape, fill: Float = 0.09f): Modifier = this
    .clip(shape)
    .background(Brush.verticalGradient(listOf(White.copy(alpha = fill + 0.05f), White.copy(alpha = fill))))
    .border(0.8.dp, Brush.linearGradient(listOf(White.copy(alpha = 0.38f), White.copy(alpha = 0.05f), White.copy(alpha = 0.16f))), shape)

private class DriveActions(
    val navigate: (String) -> Unit,
    val openMaps: () -> Unit,
    val askPlace: () -> Unit,
    val speakPlace: () -> Unit,
    val speakSong: () -> Unit,
    val setPlace: (home: Boolean) -> Unit,
)

/**
 * The phone as a car head unit: clock, now playing with very large buttons, music picks and Google Maps.
 * One layout logic for every shape: landscape dashboard, full portrait, and either half of a split screen.
 */
@Composable
fun DriveScreen(onClose: () -> Unit) {
    val activity = LocalActivity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val keepOn by DrivePrefs.keepOn.flow.collectAsState()
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }
    BackHandler { onClose() }

    var speakingSong by remember { mutableStateOf(false) }
    fun missing() {
        Overlay.confirm(tr("Google Maps tiada", "Google Maps isn't installed"), tr("Pasang Google Maps untuk guna navigasi.", "Install Google Maps to use navigation."), tr("Pasang", "Install")) {
            runCatching { activity?.startActivity(GoogleMaps.storeIntent()) }
        }
    }
    fun go(place: String) { activity?.let { if (GoogleMaps.navigate(it, place) == GoogleMaps.Result.Missing) missing() } }
    fun findSong(q: String) {
        scope.launch {
            Overlay.toast(tr("Mencari \"$q\"…", "Looking for \"$q\"…"))
            val found = runCatching { YouTube.search(q, SearchFilter.Songs).items.filterIsInstance<Song>() }.getOrDefault(emptyList())
            if (found.isEmpty()) Overlay.toast(tr("Tak jumpa. Cuba sebut semula.", "Nothing found. Try saying it again."))
            else PlayerConn.playRadio(found.first())
        }
    }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
        if (said.isNotEmpty()) { if (speakingSong) findSong(said) else go(said) }
    }
    fun listen(song: Boolean) {
        speakingSong = song
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (Lang.ms) "ms-MY" else Locale.getDefault().toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PROMPT, if (song) tr("Sebut nama lagu atau artis", "Say a song or artist") else tr("Sebut destinasi", "Say your destination"))
        runCatching { voice.launch(i) }.onFailure { Overlay.toast(tr("Telefon ini tiada input suara", "This phone has no voice input")) }
    }
    val actions = DriveActions(
        navigate = ::go,
        openMaps = { activity?.let { if (GoogleMaps.show(it) == GoogleMaps.Result.Missing) missing() } },
        askPlace = { Overlay.prompt(tr("Ke mana?", "Where to?"), tr("Alamat atau nama tempat", "Address or place name"), confirm = tr("Mula", "Start")) { go(it) } },
        speakPlace = { listen(false) },
        speakSong = { listen(true) },
        setPlace = { home ->
            val pref = if (home) DrivePrefs.home else DrivePrefs.work
            Overlay.prompt(if (home) tr("Alamat rumah", "Home address") else tr("Alamat kerja", "Work address"), tr("Alamat atau nama tempat", "Address or place name"), pref.value) { pref.value = it }
        },
    )

    val palette by NowPlaying.palette.collectAsState()
    val glowA by animateColorAsState(Color(palette.firstOrNull() ?: 0xFF6D5BD0.toInt()), tween(900), label = "glowA")
    val glowB by animateColorAsState(Color(palette.getOrNull(1) ?: 0xFF2B1B3D.toInt()), tween(900), label = "glowB")

    Box(
        Modifier.fillMaxSize()
            .background(Color(0xFF08080B))
            .drawBehind {
                drawRect(Brush.radialGradient(listOf(glowA.copy(alpha = 0.42f), Color.Transparent), Offset(size.width * 0.12f, 0f), size.maxDimension * 0.75f))
                drawRect(Brush.radialGradient(listOf(glowB.copy(alpha = 0.30f), Color.Transparent), Offset(size.width, size.height), size.maxDimension * 0.7f))
            }
            .clickable(remember { MutableInteractionSource() }, null) {} // nothing underneath reacts
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
            val wide = maxWidth >= 640.dp && maxWidth > maxHeight
            val tall = !wide && maxHeight >= 620.dp
            var tab by remember { mutableIntStateOf(if (NowPlaying.song.value == null) 1 else 0) }
            Column(Modifier.fillMaxSize()) {
                TopBar(actions, onClose, compactTab = if (wide || tall) null else tab, onTab = { tab = it })
                Spacer(Modifier.height(8.dp))
                when {
                    wide -> Row(Modifier.weight(1f)) {
                        NowPanel(Modifier.weight(1.25f).fillMaxHeight())
                        Spacer(Modifier.width(20.dp))
                        SidePanel(actions, Modifier.weight(1f).fillMaxHeight())
                    }
                    tall -> {
                        NowPanel(Modifier.weight(1f).fillMaxWidth())
                        Spacer(Modifier.height(14.dp))
                        SidePanel(actions, Modifier.fillMaxWidth().height(300.dp))
                    }
                    else -> Box(Modifier.weight(1f).fillMaxWidth()) {
                        when (tab) {
                            0 -> NowPanel(Modifier.fillMaxSize())
                            1 -> MusicPanel(actions, Modifier.fillMaxSize())
                            else -> MapPanel(actions, Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------------------------------------- top bar

@Composable
private fun TopBar(a: DriveActions, onClose: () -> Unit, compactTab: Int?, onTab: (Int) -> Unit) {
    val ctx = LocalContext.current
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(60_000 - value % 60_000 + 20) } }
    val clock = remember(now) { DateFormat.getTimeFormat(ctx).format(Date(now)) }
    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(clock, style = M.t.title1.copy(fontWeight = FontWeight.ExtraBold), color = White, maxLines = 1, softWrap = false)
        if (compactTab == null) {
            val date = remember(now / 60_000) { SimpleDateFormat("EEE, d MMM", if (Lang.ms) Locale("ms") else Locale.ENGLISH).format(Date(now)) }
            Spacer(Modifier.width(12.dp))
            Text(date, style = M.t.subhead, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            RoundButton(R.drawable.ic_mic, tr("Cari lagu dengan suara", "Find a song by voice"), 52.dp, 22.dp, onClick = a.speakSong)
        } else {
            Spacer(Modifier.weight(1f))
            Row(Modifier.pane(Capsule()).padding(3.dp)) {
                listOf(R.drawable.io_play, R.drawable.ic_list_music, R.drawable.ic_map).forEachIndexed { i, icon ->
                    Box(
                        Modifier.size(58.dp, 44.dp).clip(Capsule()).background(if (compactTab == i) White.copy(alpha = 0.9f) else Color.Transparent).pressable({ onTab(i) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(icon), listOf(tr("Lagu", "Now playing"), tr("Muzik", "Music"), tr("Peta", "Map"))[i],
                            tint = if (compactTab == i) Color.Black else White, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        RoundButton(R.drawable.ic_x, tr("Tamat mod memandu", "End driving mode"), 52.dp, 22.dp, onClick = onClose)
    }
}

@Composable
private fun RoundButton(icon: Int, label: String, size: Dp, iconSize: Dp, fill: Float = 0.10f, tint: Color = White, onClick: () -> Unit) {
    Box(Modifier.pressable(onClick).size(size).pane(CircleShape, fill), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, tint = tint, modifier = Modifier.size(iconSize))
    }
}

// -------------------------------------------------------------------------------------------- now playing

/** Now playing with huge controls. Sizes come from the space it gets, so it also fits half a screen. Swipe sideways to skip. */
@Composable
private fun NowPanel(modifier: Modifier) {
    val song by NowPlaying.song.collectAsState()
    val swipe = with(LocalDensity.current) { 64.dp.toPx() }
    BoxWithConstraints(
        modifier.pointerInput(Unit) {
            var dx = 0f
            detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = { if (dx < -swipe) PlayerConn.next() else if (dx > swipe) PlayerConn.prev() }) { _, d -> dx += d }
        },
    ) {
        val s = song
        if (s == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.io_musical_notes), null, tint = Dim, modifier = Modifier.size(52.dp))
                Spacer(Modifier.height(12.dp))
                Text(tr("Pilih muzik untuk mula", "Pick some music to start"), style = M.t.title2, color = Dim)
            }
            return@BoxWithConstraints
        }
        val play = min(maxWidth * 0.25f, maxHeight * 0.36f).coerceIn(60.dp, 112.dp)
        val rest = maxHeight - play - 58.dp                       // what is left for artwork and words
        val stackedArt = min(maxWidth * 0.78f, rest - 136.dp)
        val stacked = stackedArt >= 170.dp
        val rowArt = min(maxWidth * 0.36f, rest - 12.dp).coerceIn(48.dp, 190.dp)
        val roomForLyric = rest >= (if (stacked) stackedArt + 190.dp else rowArt + 84.dp)

        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                if (stacked) {
                    Artwork(s.thumbnail, Modifier.size(stackedArt).align(Alignment.CenterHorizontally), RoundedRectangle(28.dp), hdSize = 544)
                    Spacer(Modifier.height(18.dp))
                    Titles(s, 2)
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(s.thumbnail, Modifier.size(rowArt), RoundedRectangle(if (rowArt > 100.dp) 24.dp else 16.dp), hdSize = 544)
                    Spacer(Modifier.width(18.dp))
                    Box(Modifier.weight(1f)) { Titles(s, if (rowArt >= 100.dp) 2 else 1) }
                }
                if (roomForLyric) { Spacer(Modifier.height(16.dp)); LyricLine() }
            }
            Timeline(Modifier.fillMaxWidth().height(46.dp))
            Spacer(Modifier.height(8.dp))
            Controls(s, play)
        }
    }
}

@Composable
private fun Titles(s: Song, lines: Int) {
    AnimatedContent(s, contentKey = { it.id }, transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(120)) }, label = "drive-title") { song ->
        Column {
            Text(song.title, style = (if (lines > 1) M.t.title1 else M.t.title2).copy(fontWeight = FontWeight.ExtraBold), color = White, maxLines = lines, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(song.artistText, style = M.t.title3.copy(fontWeight = FontWeight.Medium), color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LyricLine() {
    val line by NowPlaying.line.collectAsState()
    val lyrics by NowPlaying.lyrics.collectAsState()
    val text = remember(line, lyrics) { NowPlaying.currentLineText() }
    AnimatedContent(text, transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(140)) }, label = "drive-line") {
        Text(it, style = M.t.title2.copy(fontWeight = FontWeight.Bold), color = White.copy(alpha = 0.92f), maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Timeline(modifier: Modifier) {
    val pos by NowPlaying.position.collectAsState()
    val dur by NowPlaying.duration.collectAsState()
    Column(modifier, verticalArrangement = Arrangement.Center) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(Capsule()).background(White.copy(alpha = 0.18f))) {
            if (dur > 0) Box(Modifier.fillMaxWidth((pos.toFloat() / dur).coerceIn(0f, 1f)).fillMaxHeight().clip(Capsule()).background(White))
        }
        Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
            Text(formatTime(pos), style = M.t.footnote, color = Dim, modifier = Modifier.weight(1f))
            Text(if (dur > 0) formatTime(dur) else "", style = M.t.footnote, color = Dim)
        }
    }
}

@Composable
private fun Controls(s: Song, play: Dp) {
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    val shuffle by PlayerConn.shuffle.collectAsState()
    val lib by Library.data.collectAsState()
    val liked = lib.likedAt.containsKey(s.id)
    val accent by NowPlaying.accent.collectAsState()
    val side = play * 0.78f
    val small = (play * 0.52f).coerceAtLeast(48.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        RoundButton(if (liked) R.drawable.io_heart else R.drawable.io_heart_outline, tr("Suka", "Like"), small, small * 0.46f, tint = if (liked) Color(accent) else White) { PlayerConn.toggleLike() }
        RoundButton(R.drawable.io_play_skip_back, tr("Sebelum", "Previous"), side, side * 0.46f, fill = 0.14f) { PlayerConn.prev() }
        Box(Modifier.pressable({ PlayerConn.toggle() }).size(play).clip(CircleShape).background(White), contentAlignment = Alignment.Center) {
            if (buffering && !playing) com.mouara.music.ui.alive.Spinner(Color.Black, play * 0.36f, 3.dp)
            else Icon(painterResource(if (playing) R.drawable.io_pause else R.drawable.io_play), tr("Main / jeda", "Play / pause"), tint = Color.Black, modifier = Modifier.size(play * 0.48f))
        }
        RoundButton(R.drawable.io_play_skip_forward, tr("Seterusnya", "Next"), side, side * 0.46f, fill = 0.14f) { PlayerConn.next() }
        RoundButton(R.drawable.ic_shuffle, tr("Rawak", "Shuffle"), small, small * 0.42f, tint = if (shuffle) Color(accent) else White) { PlayerConn.toggleShuffle() }
    }
}

// -------------------------------------------------------------------------------------------- music and map

@Composable
private fun SidePanel(a: DriveActions, modifier: Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(50.dp).pane(Capsule()).padding(3.dp)) {
            listOf(Drive.Panel.Map to tr("Peta", "Map"), Drive.Panel.Music to tr("Muzik", "Music")).forEach { (p, label) ->
                val on = Drive.panel == p
                Row(
                    Modifier.weight(1f).fillMaxHeight().clip(Capsule()).background(if (on) White.copy(alpha = 0.92f) else Color.Transparent).pressable({ Drive.panel = p }),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(if (p == Drive.Panel.Map) R.drawable.ic_map else R.drawable.ic_list_music), null, tint = if (on) Color.Black else White, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(label, style = M.t.headline, color = if (on) Color.Black else White)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (Drive.panel == Drive.Panel.Map) MapPanel(a, Modifier.weight(1f).fillMaxWidth()) else MusicPanel(a, Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable
private fun Tile(icon: Int, title: String, subtitle: String?, modifier: Modifier = Modifier, art: String? = null, fill: Float = 0.09f, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        modifier.pressable(onClick, onLongClick).height(72.dp).pane(RoundedRectangle(22.dp), fill).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (art != null) Artwork(art, Modifier.size(46.dp), RoundedRectangle(12.dp), hdSize = 226)
        else Icon(painterResource(icon), null, tint = White, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = M.t.headline.copy(fontWeight = FontWeight.Bold), color = White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = M.t.footnote, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private class Pick(val key: String, val icon: Int, val title: String, val sub: String, val art: String?, val songs: () -> List<Song>)

@Composable
private fun MusicPanel(a: DriveActions, modifier: Modifier) {
    val lib by Library.data.collectAsState()
    val picks = remember(lib) {
        fun count(n: Int) = tr("$n lagu", if (n == 1) "1 song" else "$n songs")
        buildList {
            if (lib.liked.isNotEmpty()) add(Pick("liked", R.drawable.io_heart, tr("Lagu disukai", "Liked songs"), count(lib.liked.size), lib.liked.first().thumbnail) { lib.liked })
            val recent = Library.recentSongs(60)
            if (recent.isNotEmpty()) add(Pick("recent", R.drawable.ic_clock, tr("Baru didengar", "Recently played"), count(recent.size), recent.first().thumbnail) { recent })
            if (lib.downloads.isNotEmpty()) add(Pick("down", R.drawable.ic_download, tr("Muat turun", "Downloads"), tr("Tanpa internet", "No internet needed"), lib.downloads.first().thumbnail) { lib.downloads })
            lib.playlists.filter { it.songs.isNotEmpty() }.take(12).forEach { p -> add(Pick(p.id, R.drawable.ic_list_music, p.name, count(p.songs.size), p.cover) { p.songs }) }
        }
    }
    LazyVerticalGrid(GridCells.Adaptive(168.dp), modifier, contentPadding = PaddingValues(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "voice") { Tile(R.drawable.ic_mic, tr("Sebut lagu", "Say a song"), tr("Cari dengan suara", "Search by voice"), fill = 0.16f, onClick = a.speakSong) }
        items(picks, key = { it.key }) { p -> Tile(p.icon, p.title, p.sub, art = p.art) { PlayerConn.play(p.songs(), shuffle = true, from = p.title) } }
    }
}

@Composable
private fun MapPanel(a: DriveActions, modifier: Modifier) {
    val ctx = LocalContext.current
    val home by DrivePrefs.home.flow.collectAsState()
    val work by DrivePrefs.work.flow.collectAsState()
    val recentRaw by DrivePrefs.recent.flow.collectAsState()
    val recents = remember(recentRaw) { DrivePrefs.recents() }
    val faveRaw by DrivePrefs.places.flow.collectAsState(); val faves = remember(faveRaw) { DrivePrefs.favourites() }
    val bar by DrivePrefs.bar.flow.collectAsState()
    var canDraw by remember { mutableStateOf(Island.canDraw(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { canDraw = Island.canDraw(ctx) }
    val set = tr("Tetapkan", "Set address")
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "go") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile(R.drawable.ic_search, tr("Ke mana?", "Where to?"), tr("Taip destinasi", "Type a destination"), Modifier.weight(1f), fill = 0.16f, onClick = a.askPlace)
                Box(Modifier.pressable(a.speakPlace).size(72.dp).pane(RoundedRectangle(22.dp), 0.16f), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_mic), tr("Sebut destinasi", "Say your destination"), tint = White, modifier = Modifier.size(26.dp))
                }
            }
        }
        item(key = "places") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile(R.drawable.ic_house, tr("Rumah", "Home"), home.ifBlank { set }, Modifier.weight(1f), onLongClick = { a.setPlace(true) }) { if (home.isBlank()) a.setPlace(true) else a.navigate(home) }
                Tile(R.drawable.ic_briefcase, tr("Kerja", "Work"), work.ifBlank { set }, Modifier.weight(1f), onLongClick = { a.setPlace(false) }) { if (work.isBlank()) a.setPlace(false) else a.navigate(work) }
            }
        }
        items(faves, key = { "f:${it.first}" }) { (n, p) -> Tile(R.drawable.ic_star, n, p, Modifier.fillMaxWidth(), onLongClick = { favouriteSheet(n, p) }) { a.navigate(p) } }
        item(key = "maps") { Tile(R.drawable.ic_columns_2, tr("Buka Google Maps", "Open Google Maps"), tr("Di sebelah Mouara jika telefon menyokong", "Beside Mouara if the phone supports it"), Modifier.fillMaxWidth(), onClick = a.openMaps) }
        if (bar && !canDraw) item(key = "perm") {
            Tile(R.drawable.ic_app_window, tr("Benarkan butang terapung", "Allow the floating buttons"), tr("Kawal lagu di atas Google Maps", "Control music on top of Google Maps"), Modifier.fillMaxWidth()) {
                runCatching { ctx.startActivity(Island.permissionIntent(ctx)) }
            }
        }
        items(recents, key = { "r:$it" }) { p -> Tile(R.drawable.ic_map_pin, p, null, Modifier.fillMaxWidth(), onLongClick = { recentSheet(p) }) { a.navigate(p) } }
    }
}

private fun recentSheet(p: String) = Overlay.sheet { dismiss ->
    com.mouara.music.ui.components.SheetTitle(p)
    com.mouara.music.ui.components.MenuItem(tr("Jadikan kegemaran", "Make it a favourite"), R.drawable.ic_star) { dismiss(); Overlay.prompt(tr("Nama tempat ini", "Name of this place"), tr("Contoh: Kampung", "For example: Parents"), "") { DrivePrefs.favourite(it, p); DrivePrefs.forget(p) } }
    com.mouara.music.ui.components.MenuItem(tr("Buang", "Remove"), R.drawable.ic_trash, danger = true) { dismiss(); DrivePrefs.forget(p) }
}

internal fun favouriteSheet(n: String, p: String) = Overlay.sheet { dismiss ->
    com.mouara.music.ui.components.SheetTitle(n, p)
    com.mouara.music.ui.components.MenuItem(tr("Tukar alamat", "Change the address"), R.drawable.ic_pencil) { dismiss(); Overlay.prompt(n, tr("Alamat atau nama tempat", "Address or place name"), p) { DrivePrefs.favourite(n, it) } }
    com.mouara.music.ui.components.MenuItem(tr("Buang", "Remove"), R.drawable.ic_trash, danger = true) { dismiss(); DrivePrefs.favourite(n, null) }
}
