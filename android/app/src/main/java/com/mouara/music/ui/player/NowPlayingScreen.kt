package com.mouara.music.ui.player

import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import com.kyant.shapes.Capsule
import com.mouara.music.ui.player.PlayerMorph.hold
import com.mouara.music.ui.theme.Night
import com.mouara.music.ui.theme.darkColors
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.lyrics.Lyrics
import com.mouara.music.lyrics.LyricsRepo
import com.mouara.music.lyrics.allLyricsProviders
import com.mouara.music.playback.AudioFx
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.VideoMode
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.MenuDivider
import com.mouara.music.ui.components.MenuHeader
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.MenuQuickActions
import com.mouara.music.ui.components.MenuSection
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.QuickAction
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.LocalBackdrop
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.theme.DarkBars
import com.mouara.music.ui.theme.Ink
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.MouaraColors
import com.mouara.music.ui.theme.Pearl
import com.mouara.music.ui.theme.Room
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.lift
import com.mouara.music.ui.theme.onAccent
import com.mouara.music.ui.theme.roomColors
import com.mouara.music.yt.Song
import kotlin.math.roundToInt
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

private enum class Mode { Main, Lyrics, Queue }

@Composable
fun NowPlayingScreen(onClose: () -> Unit) {
    val song by NowPlaying.song.collectAsState()
    val s = song ?: run { onClose(); return }
    val style by Prefs.playerStyle.flow.collectAsState()
    val bgMode by Prefs.playerBackground.flow.collectAsState()
    val motion by Prefs.motion.flow.collectAsState()
    val animatedBg by Prefs.animatedBackground.flow.collectAsState()
    val palette by NowPlaying.palette.collectAsState()
    val surface by NowPlaying.surface.collectAsState()
    val lightArt by NowPlaying.lightArt.collectAsState()
    val art by NowPlaying.art.collectAsState()
    val ambient by Prefs.ambientMode.flow.collectAsState()
    val accentKey by Prefs.accent.flow.collectAsState()
    val conf = LocalConfiguration.current
    val wide = conf.screenWidthDp > conf.screenHeightDp && conf.screenWidthDp >= 560
    val mode = when { Nav.queueOpen -> Mode.Queue; Nav.lyricsOpen -> Mode.Lyrics; else -> Mode.Main }
    val immersiveStyle = style == "immersive"
    val immersive = immersiveStyle && !wide
    val blurred = bgMode == "blur" && art != null && android.os.Build.VERSION.SDK_INT >= 31
    // The player is a dim room in the cover's own colour, by day too: white words, and the cover as the light in it.
    val day = M.c
    val ownAccent = accentKey != "pearl" && accentKey != "artwork"
    val target = remember(palette, day, ownAccent, blurred, bgMode, surface, lightArt) {
        val night = darkColors(if (ownAccent) day.accent else Night, pureBlack = false)
        when {
            blurred -> overPicture(night, true, ownAccent)
            bgMode == "solid" -> overPicture(night, !lightArt, ownAccent).copy(bg = Color(surface))
            else -> roomColors(palette, night, ownAccent).let { r ->
                r.copy(card = Color.White.copy(alpha = 0.12f), chip = Color.White.copy(alpha = 0.20f), text = Color.White, text2 = Color.White.copy(alpha = 0.78f), text3 = Color.White.copy(alpha = 0.66f),
                    accent = if (ownAccent) r.accent else Color.White, onAccent = if (ownAccent) r.onAccent else Ink, love = Color(0xFFFF7F93))
            }
        }
    }
    val bg by animateColorAsState(target.bg, tween(800), label = "room")
    val room = target.copy(bg = bg)
    val view = LocalView.current
    val videoState by VideoMode.state.collectAsState()
    val videoReady by VideoMode.ready.collectAsState()
    val video = videoState == VideoMode.State.On
    val playing by NowPlaying.playing.collectAsState()
    val awake = ambient || (video && playing)
    DisposableEffect(awake) { view.keepScreenOn = awake; onDispose { view.keepScreenOn = false } }
    val visual by Prefs.visualizer.flow.collectAsState()
    val levels = rememberLevels(visual != "off" && bgMode == "flow")
    val tilt = rememberTilt()
    // The artwork makes room for the picture once it is really there.
    val artShown by animateFloatAsState(if (video && videoReady && mode == Mode.Main) 0f else 1f, tween(500), label = "art-video")
    val grow = LocalGrow.current
    val mostlyOpen by remember(grow) { derivedStateOf { grow() > 0.55f } }
    DarkBars(mostlyOpen && room.text.luminance() > 0.5f)
    val scope = rememberCoroutineScope()
    val backdrop = rememberLayerBackdrop()
    val dismissDrag = Modifier.pointerInput(Unit) { hold(scope) }
    // 0 = the cover fills the top of the page, 1 = it sits small above the lyrics or the queue.
    val docked = remember { Animatable(if (mode == Mode.Main) 0f else 1f) }
    LaunchedEffect(mode == Mode.Main) {
        if (motion == "reduced") docked.snapTo(if (mode == Mode.Main) 0f else 1f)
        else docked.animateTo(if (mode == Mode.Main) 0f else 1f, spring(dampingRatio = 0.86f, stiffness = 240f))
    }
    var dock by remember { mutableStateOf(Rect.Zero) }
    // Sideways: how far the finger has pulled the full cover, and the cover's answer.
    var pull by remember { mutableFloatStateOf(0f) }

    Room(room) {
        Box(Modifier.fillMaxSize().growFromBar()) {
            // Background + artwork: recorded so the glass buttons refract it.
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                when {
                    blurred -> {
                        Image(art!!.asImageBitmap(), null, Modifier.fillMaxSize().blur(90.dp), contentScale = ContentScale.Crop)
                        Box(Modifier.fillMaxSize().background(Color(0xFF0A0A0E).copy(alpha = 0.54f)))
                    }
                    bgMode == "solid" -> Box(Modifier.fillMaxSize().background(room.bg))
                    else -> FlowBackground(palette, room.bg, strength = 0.24f, animate = animatedBg && motion == "full") { levels.frame; levels.beat }
                }
                if (artShown > 0f && immersiveStyle) Box(Modifier.fillMaxSize().graphicsLayer { alpha = artShown }) {
                    if (wide) { if (mode == Mode.Main) ImmersiveArtWide(s, tilt) }
                    else ImmersiveArt(s, tilt, { pull }, { docked.value }, { dock })
                }
            }
            CompositionLocalProvider(LocalBackdrop provides backdrop) {
                if (wide) WideLayout(s, mode, dismissDrag, immersiveStyle, tilt)
                else AnimatedContent(mode, transitionSpec = {
                    (fadeIn(tween(300, delayMillis = 80)) + slideInVertically(spring(dampingRatio = 0.9f, stiffness = 260f)) { it / 14 }) togetherWith fadeOut(tween(150))
                }, label = "mode") { m ->
                    when (m) {
                        Mode.Main -> MainLayout(s, dismissDrag, immersive, tilt) { pull = it }
                        else -> SubLayout(s, m, dismissDrag, immersive, { docked.value }, { dock = it }) {
                            if (m == Mode.Lyrics) LyricsView(room.text, Modifier.weight(1f)) else QueueView(room.text, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** Colours for words and panels lying on the artwork itself (blurred, or its plain colour). */
private fun overPicture(base: MouaraColors, paleWords: Boolean, keepAccent: Boolean): MouaraColors {
    val ink = if (paleWords) Pearl else Ink
    val panel = if (paleWords) Color.White.copy(alpha = 0.13f) else Color.White.copy(alpha = 0.42f)
    val accent = if (keepAccent) base.accent else ink
    return base.copy(
        dark = paleWords, card = panel, cardPressed = panel, chip = ink.copy(alpha = 0.20f), bgElevated = panel, text = ink, text2 = ink.copy(alpha = 0.80f), text3 = ink.copy(alpha = 0.68f),
        line = ink.copy(alpha = 0.10f), accent = accent, onAccent = onAccent(accent), soft = ink.copy(alpha = 0.22f), love = if (paleWords) Color(0xFFFF7F93) else Color(0xFFD92A50),
    )
}

/** Landscape counterpart of [ImmersiveArt]: the artwork fills the left edge top to bottom and fades out to the right. */
@Composable
private fun ImmersiveArtWide(s: Song, tilt: State<Offset>) {
    val grow = LocalGrow.current
    Box(
        Modifier.fillMaxHeight().aspectRatio(1.12f).flyingCover(0.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.horizontalGradient(0f to Color.Black, 0.62f to Color.Black, 1f to Color.Black.copy(alpha = 1f - ease(grow()))), blendMode = BlendMode.DstIn)
            },
    ) { CoverPicture(s, Modifier.fillMaxSize().depth(tilt), RectangleShape) }
}

/**
 * Full-bleed artwork melting into the room. It comes flying out of the small player, breathes in a little while the music
 * plays, follows a sideways finger, and hands over to the next cover like a page turned.
 */
@Composable
private fun ImmersiveArt(s: Song, tilt: State<Offset>, pull: () -> Float, docked: () -> Float, dock: () -> Rect) {
    val grow = LocalGrow.current
    val playing by NowPlaying.playing.collectAsState()
    val breath by animateFloatAsState(if (playing) 1.05f else 1f, spring(dampingRatio = 0.7f, stiffness = 70f), label = "breath")
    val lean by animateFloatAsState(pull(), spring(dampingRatio = 0.72f, stiffness = 380f), label = "lean")
    val index by PlayerConn.index.collectAsState()
    val last = remember { intArrayOf(index) }
    val dir = remember(s.id) { val d = if (index < last[0]) -1 else 1; last[0] = index; d }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().height(maxWidth * 1.22f).flyingCover(0.dp, docked, dock)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val on = ease(grow()) * (1f - docked().coerceIn(0f, 1f)) // small, the cover has no fades
                    drawRect(Brush.verticalGradient(0f to Color(0xFF0A0A0E).copy(alpha = 0.50f * on), 0.26f to Color.Transparent)) // the header stays readable on any cover
                    drawRect(Brush.verticalGradient(0f to Color.Black, 0.58f to Color.Black, 0.80f to Color.Black.copy(alpha = 1f - 0.55f * on), 1f to Color.Black.copy(alpha = 1f - on)), blendMode = BlendMode.DstIn)
                },
        ) {
            AnimatedContent(
                s, contentKey = { it.id }, label = "full-cover", transitionSpec = {
                    (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 170f)) { it * dir } + scaleIn(spring(dampingRatio = 0.9f, stiffness = 170f), initialScale = 1.18f)) togetherWith
                        (slideOutHorizontally(spring(dampingRatio = 0.9f, stiffness = 170f)) { -it * dir / 3 } + fadeOut(tween(420))) using SizeTransform(clip = false)
                },
            ) { now ->
                CoverPicture(now, Modifier.fillMaxSize().graphicsLayer {
                    val z = breath + kotlin.math.abs(lean) / size.width * 0.10f
                    scaleX = z; scaleY = z; translationX = lean * 0.42f
                }.depth(tilt), RectangleShape)
            }
        }
    }
}

/** The song's cover: the full picture once it is here, the small one until then. */
@Composable
private fun CoverPicture(s: Song, modifier: Modifier, shape: Shape) {
    val bmp by NowPlaying.art.collectAsState()
    val now by NowPlaying.song.collectAsState()
    if (bmp != null && now?.id == s.id) Image(bmp!!.asImageBitmap(), null, modifier.clip(shape), contentScale = ContentScale.Crop)
    else Artwork(s.thumbnail, modifier, shape, hdSize = 1200)
}

/** The bar to pull the player down by; a tap closes it as well. */
@Composable
private fun Handle(drag: Modifier) {
    Box(Modifier.fillMaxWidth().then(drag).height(26.dp).pressable({ Nav.queueOpen = false; Nav.lyricsOpen = false; Nav.playerOpen = false }).semantics { contentDescription = tr("Tutup pemain", "Close the player") }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(36.dp, 5.dp).clip(Capsule()).background(M.c.text.copy(alpha = 0.42f)))
    }
}

/** Where the music comes from, and song or video. */
@Composable
private fun Header(s: Song, drag: Modifier) {
    val name by NowPlaying.queueName.collectAsState()
    val c = M.c
    Row(Modifier.fillMaxWidth().then(drag).height(52.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(if (name.isNotBlank()) tr("Dimainkan dari", "Playing from") else tr("Sedang dimainkan", "Now playing"), style = M.t.footnote, color = c.text2, maxLines = 1)
            Text(name.ifBlank { s.album?.title ?: s.artistText }, style = M.t.headline, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SleepChip(c.text)
        SongVideoSwitch(s)
    }
}

/** Song on the left, video on the right; the white half slides between them, stretching as it goes. */
@Composable
private fun SongVideoSwitch(s: Song, modifier: Modifier = Modifier) {
    if (s.isLocal) return
    val c = M.c
    val on by VideoMode.wanted.collectAsState()
    val state by VideoMode.state.collectAsState()
    val x by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.70f, stiffness = 380f), label = "song-video")
    val half = 68.dp
    Box(modifier.height(42.dp).width(half * 2 + 6.dp).clip(Capsule()).background(c.text.copy(alpha = 0.15f)).pressable({ VideoMode.toggle() }).padding(3.dp)) {
        Box(Modifier.graphicsLayer {
            translationX = x * half.toPx(); scaleX = 1f + 0.18f * (1f - kotlin.math.abs(2f * x - 1f)).coerceIn(0f, 1f)
        }.width(half).fillMaxHeight().clip(Capsule()).background(c.text))
        Row(Modifier.fillMaxHeight()) {
            listOf(tr("Lagu", "Song"), "Video").forEachIndexed { i, label ->
                val sel = if (i == 1) x else 1f - x
                val tint = androidx.compose.ui.graphics.lerp(c.text, if (c.text.luminance() > 0.5f) Ink else Color.White, sel.coerceIn(0f, 1f))
                Box(Modifier.width(half).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    if (i == 1 && on && state == VideoMode.State.Looking) CircularProgressIndicator(color = tint, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    else Text(label, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = tint, maxLines = 1)
                }
            }
        }
    }
}

/**
 * The player: cover, name, time, the five buttons, the volume, and five small doors. In the immersive style the cover is the
 * top of the page itself instead of a card.
 */
@Composable
private fun MainLayout(s: Song, drag: Modifier, immersive: Boolean, tilt: State<Offset>, onPull: (Float) -> Unit) {
    val c = M.c
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
        Column(Modifier.rise(0)) { Handle(drag); Header(s, drag) }
        Box(Modifier.weight(1f).fillMaxWidth().then(drag), contentAlignment = Alignment.Center) {
            if (videoOn()) VideoCard(Modifier.fillMaxSize().padding(vertical = 10.dp))
            if (!immersive) {
                val shown by animateFloatAsState(if (videoOn() && VideoMode.ready.collectAsState().value) 0f else 1f, tween(500), label = "art-card")
                if (shown > 0f) SwipeCover(s, Modifier.graphicsLayer { alpha = shown }.padding(vertical = 18.dp), tilt)
            } else if (!videoOn()) Box(Modifier.fillMaxSize().pointerInput(s.id) { swipeToSkip(onPull) })
            VideoNote(Modifier.align(Alignment.TopCenter).padding(top = 20.dp))
        }
        TitleRow(s, Modifier.rise(1))
        if (Prefs.lyricsPreviewInPlayer.value) LyricPreview(c.text, { Nav.lyricsOpen = true }, Modifier.rise(2).padding(top = 10.dp))
        Scrubber(c.text, Modifier.rise(2).padding(top = 8.dp), fill = c.accent, track = c.chip)
        Transport(Modifier.rise(3).padding(top = 4.dp, bottom = 8.dp), 74.dp)
        Loudness(Modifier.rise(4))
        Doors(Mode.Main, s, Modifier.rise(5).padding(top = 10.dp, bottom = 10.dp))
    }
}

/** The five buttons without discs, as in the beginning, with the music itself moving softly behind them. */
@Composable
private fun Transport(modifier: Modifier, big: Dp) {
    val c = M.c
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Visualizer(c.accent.copy(alpha = 0.15f), Modifier.matchParentSize().padding(horizontal = 6.dp))
        PlainControls(c.text, big)
    }
}

/** The phone's volume, thin and quiet. */
@Composable
private fun Loudness(modifier: Modifier = Modifier) = VolumeRow(M.c.text, modifier, height = 6.dp, fill = M.c.text.copy(alpha = 0.86f), track = M.c.chip)

/** The cover as a card: it breathes in while the music rests, follows the finger, and the next one slides in. */
@Composable
private fun SwipeCover(s: Song, modifier: Modifier, tilt: State<Offset>) {
    val playing by NowPlaying.playing.collectAsState()
    val ambient by Prefs.ambientMode.flow.collectAsState()
    val index by PlayerConn.index.collectAsState()
    val last = remember { intArrayOf(index) }
    val dir = remember(s.id) { val d = if (index < last[0]) -1 else 1; last[0] = index; d }
    val rest by animateFloatAsState(if (playing) 1f else 0.90f, spring(dampingRatio = 0.62f, stiffness = 220f), label = "rest")
    var dx by remember { mutableFloatStateOf(0f) }
    val lean by animateFloatAsState(dx, spring(dampingRatio = 0.68f, stiffness = 420f), label = "lean")
    val c = M.c
    BoxWithConstraints(modifier.pointerInput(s.id) { swipeToSkip { dx = it } }, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight).coerceAtMost(520.dp)
        AnimatedContent(
            s, contentKey = { it.id }, contentAlignment = Alignment.Center, label = "cover",
            transitionSpec = {
                (slideInHorizontally(spring(dampingRatio = 0.8f, stiffness = 240f)) { it * dir } + scaleIn(spring(dampingRatio = 0.8f, stiffness = 240f), initialScale = 0.82f) + fadeIn(tween(200))) togetherWith
                    (slideOutHorizontally(tween(300)) { -it * dir } + scaleOut(tween(300), targetScale = 0.82f) + fadeOut(tween(240))) using SizeTransform(clip = false)
            },
        ) { song ->
            Box(
                Modifier.size(side).graphicsLayer {
                    scaleX = rest; scaleY = rest
                    translationX = lean * 0.55f; rotationZ = lean / size.width * 7f
                }.card3d(tilt).lift(Round.l, if (ambient) 44.dp else 26.dp, if (ambient) c.accent else Color.Black),
            ) { CoverPicture(song, Modifier.fillMaxSize().flyingCover(22.dp), Round.l) }
        }
    }
}

/** Lyrics or queue: the song small at the top, the words, then time, buttons and doors. */
@Composable
private fun SubLayout(s: Song, mode: Mode, drag: Modifier, flown: Boolean, docked: () -> Float, onDock: (Rect) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = M.c
    val grow = LocalGrow.current
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            Handle(drag)
            Row(Modifier.fillMaxWidth().then(drag).padding(top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                // The full cover itself flies here; this one only takes its place once it has landed.
                Box(Modifier.size(56.dp).onGloballyPositioned { onDock(Rect(it.positionInRoot(), it.size.toSize())) }) {
                    Artwork(s.thumbnail, Modifier.fillMaxSize().graphicsLayer { alpha = if (!flown || (docked() > 0.995f && grow() > 0.9995f)) 1f else 0f }.pressable({ Nav.queueOpen = false; Nav.lyricsOpen = false }), Round.s, hdSize = 226)
                }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(s.title, style = M.t.headline, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.artistText, style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SleepChip(c.text)
                LikeButton(s)
                MoreButton(s)
            }
        }
        content()
        Column(Modifier.padding(horizontal = 24.dp)) {
            Scrubber(c.text, fill = c.accent, track = c.chip)
            PlainControls(c.text, 58.dp)
            Doors(mode, s, Modifier.padding(top = 6.dp, bottom = 10.dp))
        }
    }
}

/**
 * Landscape: everything the portrait player has (header, both styles, swipe to skip, lyric preview, all buttons), with
 * the artwork, lyrics or queue on the left.
 */
@Composable
private fun WideLayout(s: Song, mode: Mode, drag: Modifier, immersiveStyle: Boolean, tilt: State<Offset>) {
    val c = M.c
    Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight().then(drag), contentAlignment = Alignment.Center) {
            when (mode) {
                Mode.Lyrics -> LyricsView(c.text, contentPadding = PaddingValues(vertical = 80.dp))
                Mode.Queue -> QueueView(c.text)
                // Immersive: the artwork is the background layer, this area only takes the gestures.
                Mode.Main -> if (videoOn()) VideoCard(Modifier.fillMaxSize().padding(vertical = 8.dp))
                else if (immersiveStyle) Spacer(Modifier.fillMaxSize().pointerInput(s.id) { swipeToSkip {} })
                else SwipeCover(s, Modifier.fillMaxSize().padding(vertical = 18.dp), tilt)
            }
            if (mode == Mode.Main) VideoNote(Modifier.align(Alignment.TopCenter).padding(top = 16.dp))
        }
        Spacer(Modifier.width(30.dp))
        Column(Modifier.weight(1f).fillMaxHeight().widthIn(max = 520.dp)) {
            Column(Modifier.rise(0)) { Handle(drag); Header(s, drag) }
            // Short screens: the controls scroll rather than get cut off.
            Column(Modifier.weight(1f).fillMaxWidth().rise(2).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                TitleRow(s)
                if (mode != Mode.Lyrics && Prefs.lyricsPreviewInPlayer.value) LyricPreview(c.text, { Nav.lyricsOpen = true })
                Scrubber(c.text, fill = c.accent, track = c.chip)
                Transport(Modifier, 60.dp)
                Loudness()
                Doors(mode, s)
            }
        }
    }
}

@Composable
private fun videoOn(): Boolean = VideoMode.state.collectAsState().value == VideoMode.State.On

/** Sideways: the next or the previous song. [follow] hears how far the finger is, and 0 when it lifts. */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.swipeToSkip(follow: (Float) -> Unit) {
    var dx = 0f
    detectHorizontalDragGestures(onDragEnd = {
        if (dx < -140) PlayerConn.next() else if (dx > 140) PlayerConn.prev()
        dx = 0f; follow(0f)
    }, onDragCancel = { dx = 0f; follow(0f) }) { _, d -> dx += d; follow(dx) }
}

/** The name whole wherever possible: a long one is set a little smaller, and only what still does not fit has to run. */
@Composable
private fun SongName(name: String) {
    val c = M.c
    val measure = rememberTextMeasurer()
    val base = M.t.title1
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = constraints.maxWidth
        val style = remember(name, room, base) {
            listOf(23f, 21.5f, 20f, 18.5f).map { base.copy(fontSize = it.sp, lineHeight = 29.sp) }.firstOrNull { measure.measure(name, it, maxLines = 1, softWrap = false).size.width <= room }
        }
        if (style != null) Text(name, style = style, color = c.text, maxLines = 1, softWrap = false)
        else Text(name, style = base.copy(fontSize = 21.5f.sp, lineHeight = 29.sp), color = c.text, maxLines = 1, modifier = Modifier.fadeOutEnd().basicMarqueeSafe())
    }
}

/** Name and artist; a new song's name rolls in from below, the old one leaves upwards. */
@Composable
private fun TitleRow(s: Song, modifier: Modifier = Modifier) {
    val c = M.c
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(s, Modifier.weight(1f), contentKey = { it.id }, contentAlignment = Alignment.CenterStart, label = "name", transitionSpec = {
            (slideInVertically(spring(dampingRatio = 0.8f, stiffness = 240f)) { it / 2 } + fadeIn(tween(260, delayMillis = 60))) togetherWith (slideOutVertically(tween(240)) { -it / 2 } + fadeOut(tween(160))) using SizeTransform(clip = false)
        }) { now ->
            Column {
                SongName(now.title)
                Text(now.artistText, style = M.t.body, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp).pressable({ Nav.playerOpen = false; Actions.goArtist(now) }))
            }
        }
        Spacer(Modifier.width(6.dp))
        LikeButton(s)
        MoreButton(s)
    }
}

/**
 * A title too long for the line dissolves at both ends instead of being cut off. It reaches a little further left than
 * its place, so a title at rest is not touched by the fade there ([basicMarqueeSafe] starts the words after that gap).
 */
private fun Modifier.fadeOutEnd(): Modifier = layout { m, cons ->
    val gap = 12.dp.roundToPx()
    // Always the whole line wide: the fade belongs to the end of the line, not to the last letters of a short title.
    val p = m.measure(cons.copy(minWidth = cons.maxWidth + gap, maxWidth = cons.maxWidth + gap))
    layout(cons.maxWidth, p.height) { p.place(-gap, 0) }
}.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val w = 28.dp.toPx(); val g = 12.dp.toPx()
    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = g),
        size = androidx.compose.ui.geometry.Size(g, size.height), blendMode = BlendMode.DstIn)
    drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - w, endX = size.width),
        topLeft = Offset(size.width - w, 0f), blendMode = BlendMode.DstIn)
}

private fun Modifier.basicMarqueeSafe(): Modifier = this.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2500).padding(start = 12.dp)

/** The heart: fills with a small jump, and lets a few drops go. */
@Composable
private fun LikeButton(s: Song) {
    val c = M.c
    val lib by Library.data.collectAsState()
    val liked = lib.likedAt.containsKey(s.id)
    val pop = remember { Animatable(1f) }
    val burst = remember { Animatable(1f) }
    val before = remember(s.id) { booleanArrayOf(liked) }
    LaunchedEffect(liked, s.id) {
        if (liked && !before[0] && Prefs.motion.value != "reduced") {
            launch { burst.snapTo(0f); burst.animateTo(1f, tween(620)) }
            pop.snapTo(0.6f); pop.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 420f))
        }
        before[0] = liked
    }
    Box(
        Modifier.size(48.dp).drawBehind {
            val f = burst.value
            if (f < 1f) for (i in 0 until 7) {
                val a = i / 7f * 2f * Math.PI.toFloat() - 1.2f; val r = size.minDimension * (0.34f + 0.52f * f)
                drawCircle(c.love.copy(alpha = (1f - f) * 0.9f), 3.dp.toPx() * (1f - f * 0.6f), center + Offset(kotlin.math.cos(a) * r, kotlin.math.sin(a) * r))
            }
        }.clip(CircleShape).pressable({ Library.toggleLike(s) }),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(if (liked) R.drawable.io_heart else R.drawable.ic_heart), tr("Suka", "Like"), tint = if (liked) c.love else c.text, modifier = Modifier.size(24.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
    }
}

@Composable
private fun MoreButton(s: Song) {
    var bounds by remember { mutableStateOf<Rect?>(null) }
    Box(Modifier.size(44.dp).onGloballyPositioned { bounds = it.boundsInRoot() }.clip(CircleShape).pressable({ playerMenu(s, bounds) }), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_ellipsis), tr("Lagi", "More"), tint = M.c.text, modifier = Modifier.size(23.dp))
    }
}

/** The small doors at the foot of the player: lyrics, queue, device, sleep timer, share. The open one rests on a soft disc. */
@Composable
private fun Doors(mode: Mode, s: Song, modifier: Modifier = Modifier) {
    val c = M.c
    val asleep by NowPlaying.sleepAt.collectAsState()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        @Composable fun Door(icon: Int, label: String, on: Boolean = false, onClick: () -> Unit) {
            val disc by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 380f), label = "door")
            Box(Modifier.size(50.dp).clip(CircleShape).pressable(onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                if (disc > 0.01f) Box(Modifier.size(46.dp).graphicsLayer { scaleX = disc; scaleY = disc; alpha = disc.coerceIn(0f, 1f) }.clip(CircleShape).background(c.text.copy(alpha = 0.18f)))
                Icon(painterResource(icon), null, tint = c.text.copy(alpha = if (on) 1f else 0.90f), modifier = Modifier.size(23.dp).graphicsLayer { val z = 1f + 0.06f * disc; scaleX = z; scaleY = z })
            }
        }
        Door(R.drawable.ic_message_square_quote, tr("Lirik", "Lyrics"), mode == Mode.Lyrics) { Nav.queueOpen = false; Nav.lyricsOpen = !Nav.lyricsOpen }
        Door(R.drawable.ic_list_music, tr("Barisan", "Queue"), mode == Mode.Queue) { Nav.lyricsOpen = false; Nav.queueOpen = !Nav.queueOpen }
        Door(R.drawable.ic_cast, tr("Peranti", "Device")) { deviceSheet() }
        Door(R.drawable.ic_moon, tr("Pemasa tidur", "Sleep timer"), asleep > 0) { Actions.sleepTimer() }
        Door(R.drawable.ic_share, tr("Kongsi", "Share")) { Actions.shareSong(s) }
    }
}

/** Where the sound comes out, how loud, and other ways to control it. */
fun deviceSheet() = Overlay.sheet { dismiss ->
    val ctx = LocalContext.current
    SheetTitle(tr("Peranti", "Device"), deviceName(ctx))
    VolumeRow(M.c.text, Modifier.padding(horizontal = 22.dp, vertical = 6.dp))
    MenuDivider()
    MenuItem(tr("Tukar peranti audio", "Change audio device"), R.drawable.ic_cast) { dismiss(); openOutputSwitcher(ctx) }
    MenuItem(tr("Kawal dari peranti lain", "Control from another device"), R.drawable.ic_gamepad_2) { dismiss(); Nav.playerOpen = false; Nav.push(Route.Remote) }
    Spacer(Modifier.height(8.dp))
}

/** The glass context menu from the reference: song, quick actions, song and sound sections. */
fun playerMenu(song: Song, anchor: Rect?) = Overlay.popover(anchor) { dismiss ->
    val lib by Library.data.collectAsState()
    val liked = lib.likedAt.containsKey(song.id)
    val style by Prefs.soundStyle.flow.collectAsState()
    val speed by Prefs.speed.flow.collectAsState()
    val ambient by Prefs.ambientMode.flow.collectAsState()
    MenuHeader(song.title, song.artistText, song.thumbnail) {
        Box(Modifier.size(40.dp).pressable({ Library.toggleLike(song) }), contentAlignment = Alignment.Center) {
            Icon(painterResource(if (liked) R.drawable.io_heart else R.drawable.ic_heart), null, tint = if (liked) M.c.love else M.c.text, modifier = Modifier.size(22.dp))
        }
    }
    MenuDivider()
    MenuQuickActions(listOf(
        QuickAction(R.drawable.ic_list_plus, "Playlist") { dismiss(); Actions.addToPlaylist(listOf(song)) },
        QuickAction(R.drawable.ic_share, tr("Kongsi", "Share")) { dismiss(); Actions.shareSong(song) },
        QuickAction(R.drawable.ic_radio, "Radio") { dismiss(); PlayerConn.playRadio(song) },
        QuickAction(R.drawable.ic_timer, tr("Pemasa", "Timer")) { dismiss(); Actions.sleepTimer() },
    ))
    MenuSection(tr("Lagu", "Song"))
    if (!song.isLocal) {
        MenuItem(tr("Pergi ke album", "Go to album"), R.drawable.ic_disc_3) { dismiss(); Nav.playerOpen = false; Actions.goAlbum(song) }
        MenuItem(tr("Pergi ke artis", "Go to artist"), R.drawable.ic_mic_vocal) { dismiss(); Nav.playerOpen = false; Actions.goArtist(song) }
        MenuItem(tr("Salin pautan", "Copy link"), R.drawable.ic_link) { dismiss(); Actions.copy(Actions.link(song)) }
        MenuItem(tr("Tulis ke tag NFC", "Write to NFC tag"), R.drawable.ic_nfc) { dismiss(); Actions.writeNfc(com.mouara.music.nfc.NfcTags.WriteJob(song.title, song.artistText, com.mouara.music.nfc.NfcTags.songLink(song.id))) }
    }
    MenuItem(tr("Mod memandu", "Driving mode"), R.drawable.ic_steering_wheel) { dismiss(); com.mouara.music.drive.Drive.start() }
    MenuItem(tr("Mod meja", "Desk mode"), R.drawable.ic_clock, value = tr("Jam, piring hitam, lirik", "Clock, record, lyrics")) { dismiss(); com.mouara.music.ui.desk.Desk.open = true }
    MenuItem(tr("Buat poster", "Make poster"), R.drawable.ic_image) { dismiss(); Actions.makePoster(song) }
    if (!song.isLocal) MenuItem(tr("Kongsi saat ini", "Share this moment"), R.drawable.ic_users) {
        dismiss(); Actions.share("${song.title} — ${song.artistText}\n${Actions.link(song)}&t=${NowPlaying.position.value / 1000}s")
    }
    if (!song.isLocal) {
        val video by VideoMode.wanted.collectAsState()
        MenuSection(tr("Paparan", "Display"))
        MenuItem(tr("Tonton video", "Watch video"), R.drawable.ic_clapperboard, value = if (video) tr("Hidup", "On") else null) { dismiss(); VideoMode.toggle() }
        VisualiserItem()
    }
    MenuSection(tr("Bunyi", "Sound"))
    MenuItem(tr("Kualiti", "Quality"), R.drawable.ic_gem, value = NowPlaying.badge.collectAsState().value.ifBlank { null }) { dismiss(); qualitySheet() }
    MenuItem(tr("Studio bunyi", "Sound studio"), R.drawable.ic_sliders_horizontal) { dismiss(); Nav.playerOpen = false; Nav.push(Route.Equalizer) }
    MenuItem(tr("Gaya bunyi", "Sound style"), R.drawable.ic_sparkles, value = AudioFx.styleLabel(style)) { dismiss(); Actions.soundStyle() }
    MenuItem(tr("Tempo dan pic", "Tempo and pitch"), R.drawable.ic_gauge, value = "%.1f×".format(speed)) { dismiss(); Actions.tempoPitch() }
    MenuItem(tr("Mod ambien", "Ambient mode"), R.drawable.ic_moon, value = if (ambient) tr("Hidup", "On") else null) { Prefs.ambientMode.value = !ambient }
    MenuDivider()
    MenuItem(tr("Sumber lirik", "Lyrics source"), R.drawable.ic_message_square_text) { dismiss(); lyricsSourceSheet(song) }
    if (!song.isLocal) MenuItem(tr("Muat turun", "Download"), R.drawable.ic_download, value = if (Library.isDownloaded(song.id)) "✓" else null) {
        dismiss(); PlaybackService.instance?.download(song); Overlay.toast(tr("Memuat turun…", "Downloading…"))
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun VisualiserItem() {
    val kind by Prefs.visualizer.flow.collectAsState()
    MenuItem(tr("Visualiser", "Visualiser"), R.drawable.ic_audio_waveform, value = when (kind) { "off" -> tr("Mati", "Off"); "wave" -> tr("Gelombang", "Wave"); else -> tr("Bar", "Bars") }) {
        Prefs.visualizer.value = when (kind) { "off" -> "bars"; "bars" -> "wave"; else -> "off" }
    }
}

private fun lyricsSourceSheet(song: Song) = Overlay.sheet { dismiss ->
    val cur by NowPlaying.lyrics.collectAsState()
    SheetTitle(tr("Sumber lirik", "Lyrics source"), cur?.source?.let { tr("Sekarang: ", "Current: ") + it })
    allLyricsProviders.forEach { p ->
        MenuItem(p.label, if (cur?.source?.startsWith(p.label) == true) R.drawable.ic_check else null, tint = M.c.accent) {
            dismiss()
            Overlay.toast(tr("Mencari di ${p.label}…", "Searching ${p.label}…"))
            MainScope().launch {
                val l = LyricsRepo.get(song, NowPlaying.duration.value, only = p.id)
                if (l != null && NowPlaying.song.value?.id == song.id) { NowPlaying.lyrics.value = l; LyricsRepo.store(song.id, l) }
                else Overlay.toast(tr("${p.label}: tiada lirik", "${p.label}: no lyrics"))
            }
        }
    }
    MenuItem(tr("Cari semula semua", "Search all again"), R.drawable.ic_refresh_cw) {
        dismiss()
        MainScope().launch {
            LyricsRepo.forget(song.id)
            NowPlaying.lyricsLoading.value = true
            val l = LyricsRepo.get(song, NowPlaying.duration.value, force = true)
            if (NowPlaying.song.value?.id == song.id) NowPlaying.lyrics.value = l
            NowPlaying.lyricsLoading.value = false
        }
    }
    Spacer(Modifier.height(6.dp))
}
