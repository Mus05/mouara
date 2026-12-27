package com.mouara.music.ui.player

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
    // The room is painted in the cover's own quiet colour; words and buttons follow the room.
    val base = M.c
    val ownAccent = accentKey != "pearl" && accentKey != "artwork"
    val target = remember(palette, base, ownAccent, blurred, bgMode, surface, lightArt) {
        when {
            blurred -> overPicture(base, true, ownAccent)
            bgMode == "solid" -> overPicture(base, !lightArt, ownAccent).copy(bg = Color(surface))
            else -> roomColors(palette, base, ownAccent)
        }
    }
    val bg by animateColorAsState(target.bg, tween(800), label = "room")
    val panel by animateColorAsState(target.card, tween(800), label = "panel")
    val accent by animateColorAsState(target.accent, tween(800), label = "room-accent")
    val room = target.copy(bg = bg, card = panel, accent = accent)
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
    // In the immersive style the header lies on the artwork itself.
    val onArt = immersive && mode == Mode.Main && !(video && videoReady)
    DarkBars(onArt || room.text.luminance() > 0.5f)
    var dragY by remember { mutableFloatStateOf(0f) }
    val backdrop = rememberLayerBackdrop()
    val dismissDrag = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragEnd = { if (dragY > 220f) onClose(); dragY = 0f },
            onDragCancel = { dragY = 0f },
        ) { ch, d -> if (dragY + d >= 0) { dragY += d; ch.consume() } }
    }
    val settle by animateFloatAsState(dragY, spring(dampingRatio = 0.8f, stiffness = 700f), label = "drag")

    Room(room) {
        Box(
            Modifier.fillMaxSize().offset { IntOffset(0, settle.roundToInt().coerceAtLeast(0)) }
                .graphicsLayer { val p = (settle / 1400f).coerceIn(0f, 0.12f); scaleX = 1f - p; scaleY = 1f - p }
                .clip(RoundedRectangle(if (settle > 1f) 40.dp else 0.dp)),
        ) {
            // Background + artwork: recorded so the glass buttons refract it.
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                when {
                    blurred -> {
                        Image(art!!.asImageBitmap(), null, Modifier.fillMaxSize().blur(90.dp), contentScale = ContentScale.Crop)
                        Box(Modifier.fillMaxSize().background(Color(0xFF1A120C).copy(alpha = 0.56f)))
                    }
                    bgMode == "solid" -> Box(Modifier.fillMaxSize().background(room.bg))
                    else -> FlowBackground(palette, room.bg, strength = if (room.dark) 0.16f else 0.20f, animate = animatedBg && motion == "full") { levels.frame; levels.beat }
                }
                if (artShown > 0f && immersiveStyle && mode == Mode.Main) Box(Modifier.fillMaxSize().graphicsLayer { alpha = artShown }) {
                    if (wide) ImmersiveArtWide(s, tilt) else ImmersiveArt(s, tilt)
                }
            }
            CompositionLocalProvider(LocalBackdrop provides backdrop) {
                if (wide) WideLayout(s, mode, dismissDrag, immersiveStyle, tilt)
                else AnimatedContent(mode, transitionSpec = {
                    (fadeIn(tween(280)) + scaleIn(spring(dampingRatio = 0.85f, stiffness = 300f), initialScale = 0.96f)) togetherWith fadeOut(tween(160))
                }, label = "mode") { m ->
                    when (m) {
                        Mode.Main -> MainLayout(s, dismissDrag, immersive, if (onArt) Pearl else room.text, tilt)
                        Mode.Lyrics -> SubLayout(s, tr("Lirik", "Lyrics"), dismissDrag) { LyricsView(room.text, Modifier.weight(1f)) }
                        Mode.Queue -> SubLayout(s, tr("Barisan", "Queue"), dismissDrag) { QueueView(room.text, Modifier.weight(1f)) }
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
        dark = paleWords, card = panel, cardPressed = panel, chip = panel, bgElevated = panel, text = ink, text2 = ink.copy(alpha = 0.80f), text3 = ink.copy(alpha = 0.68f),
        line = ink.copy(alpha = 0.10f), accent = accent, onAccent = onAccent(accent), soft = ink.copy(alpha = 0.22f), love = if (paleWords) Color(0xFFF2A08B) else base.love,
    )
}

/** Landscape counterpart of [ImmersiveArt]: the artwork fills the left edge top to bottom and fades out to the right. */
@Composable
private fun ImmersiveArtWide(s: Song, tilt: State<Offset>) {
    Box(
        Modifier.fillMaxHeight().aspectRatio(1.12f)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.horizontalGradient(0f to Color.Black, 0.62f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            },
    ) { CoverPicture(s, Modifier.fillMaxSize().depth(tilt), RectangleShape) }
}

/** Full-bleed artwork fading into the room. */
@Composable
private fun ImmersiveArt(s: Song, tilt: State<Offset>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().height(maxWidth * 1.16f)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0f to Color(0xFF1A120C).copy(alpha = 0.55f), 0.28f to Color.Transparent)) // the header stays readable on any cover
                    drawRect(Brush.verticalGradient(0f to Color.Black, 0.66f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        ) { CoverPicture(s, Modifier.fillMaxSize().depth(tilt), RectangleShape) }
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

/** Close, where the music comes from, video, and the menu. */
@Composable
private fun Header(s: Song, title: String, small: String?, head: Color, drag: Modifier, onArt: Boolean = false, showVideo: Boolean = true, like: Boolean = false) {
    Row(Modifier.fillMaxWidth().then(drag).padding(top = 8.dp, bottom = 4.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(R.drawable.ic_chevron_down, tr("Tutup pemain", "Close the player"), head, onArt) { if (!(Nav.queueOpen || Nav.lyricsOpen)) Nav.playerOpen = false else { Nav.queueOpen = false; Nav.lyricsOpen = false } }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            if (small != null) Text(small, style = M.t.caption, color = head.copy(alpha = 0.76f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(title, style = M.t.callout, color = head, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SleepChip(head)
        if (like) LikeButton(s, plain = true)
        if (showVideo && !s.isLocal) { VideoButton(head, onArt); Spacer(Modifier.width(8.dp)) }
        MoreButton(s, head, onArt)
    }
}

@Composable
private fun RoundIcon(icon: Int, label: String, tint: Color, onArt: Boolean, modifier: Modifier = Modifier, fill: Color = if (onArt) Color(0xFF1A120C).copy(alpha = 0.34f) else M.c.card, onClick: () -> Unit) {
    Box(modifier.size(46.dp).clip(CircleShape).background(fill).pressable(onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, tint = tint, modifier = Modifier.size(21.dp))
    }
}

/** Song or video, in one button that fills while the video is on. */
@Composable
private fun VideoButton(head: Color, onArt: Boolean) {
    val on by VideoMode.wanted.collectAsState()
    val state by VideoMode.state.collectAsState()
    val c = M.c
    val rest = if (onArt) Color(0xFF1A120C).copy(alpha = 0.34f) else c.card
    if (on && state == VideoMode.State.Looking) Box(Modifier.size(46.dp).clip(CircleShape).background(rest).pressable({ VideoMode.toggle() }), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = head, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
    } else RoundIcon(R.drawable.ic_clapperboard, if (on) tr("Balik ke lagu", "Back to the song") else tr("Tonton video", "Watch the video"), if (on) c.onAccent else head, onArt, fill = if (on) c.accent else rest) { VideoMode.toggle() }
}

/**
 * The player: cover, name, time, five buttons, and four doors. In the immersive style the cover is the top of the page
 * itself instead of a card.
 */
@Composable
private fun MainLayout(s: Song, drag: Modifier, immersive: Boolean, head: Color, tilt: State<Offset>) {
    val name by NowPlaying.queueName.collectAsState()
    val c = M.c
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
        Header(s, name.ifBlank { s.album?.title ?: s.artistText }, if (name.isNotBlank()) tr("Dimainkan dari", "Playing from") else tr("Sedang dimainkan", "Now playing"), head, drag, onArt = head != c.text)
        Box(Modifier.weight(1f).fillMaxWidth().then(drag), contentAlignment = Alignment.Center) {
            if (videoOn()) VideoCard(Modifier.fillMaxSize().padding(vertical = 10.dp))
            if (!immersive) {
                val shown by animateFloatAsState(if (videoOn() && VideoMode.ready.collectAsState().value) 0f else 1f, tween(500), label = "art-card")
                if (shown > 0f) SwipeCover(s, Modifier.graphicsLayer { alpha = shown }.padding(top = 16.dp, bottom = 22.dp), tilt)
            } else if (!videoOn()) Box(Modifier.fillMaxSize().pointerInput(s.id) { swipeToSkip {} })
            VideoNote(Modifier.align(Alignment.TopCenter).padding(top = 20.dp))
        }
        TitleRow(s)
        if (Prefs.lyricsPreviewInPlayer.value) LyricPreview(c.text, { Nav.lyricsOpen = true }, Modifier.padding(top = 10.dp))
        Scrubber(c.text, Modifier.padding(top = 10.dp), fill = c.accent, track = c.card)
        Transport(Modifier.padding(top = 10.dp, bottom = 16.dp), 80.dp)
        Doors(Mode.Main, Modifier.padding(bottom = 12.dp))
    }
}

/** The five buttons, with the music itself moving softly behind them. */
@Composable
private fun Transport(modifier: Modifier, big: Dp) {
    val c = M.c
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Visualizer(c.accent.copy(alpha = if (c.dark) 0.16f else 0.13f), Modifier.matchParentSize().padding(horizontal = 6.dp))
        Controls(c.text, big = big, fill = c.accent, ink = c.onAccent)
    }
}

/** The cover as a soft card: it breathes in while the music rests, follows the finger, and the next one slides in. */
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
                }.card3d(tilt).lift(Round.xl, if (ambient) 44.dp else 26.dp, if (ambient) c.accent else Color(0xFF3A2614)),
            ) { CoverPicture(song, Modifier.fillMaxSize(), Round.xl) }
        }
    }
}

/** Lyrics or queue: a slim header, the words, and the song in one soft panel. */
@Composable
private fun SubLayout(s: Song, title: String, drag: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = M.c
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.padding(horizontal = 24.dp)) { Header(s, title, null, c.text, drag, showVideo = false, like = true) }
        content()
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SongPanel(s)
            Doors(if (Nav.queueOpen) Mode.Queue else Mode.Lyrics, Modifier.padding(bottom = 12.dp))
        }
    }
}

@Composable
private fun SongPanel(s: Song) {
    val c = M.c
    Column(Modifier.fillMaxWidth().clip(Round.l).background(c.card).padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(s.thumbnail, Modifier.size(54.dp).pressable({ Nav.queueOpen = false; Nav.lyricsOpen = false }), Round.s, hdSize = 226)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, style = M.t.headline, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.artistText, style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Controls(c.text, Modifier.width(156.dp), big = 52.dp, showSideButtons = false, fill = c.accent, ink = c.onAccent)
        }
        Scrubber(c.text, Modifier.padding(horizontal = 4.dp), fill = c.accent, track = c.bg)
    }
}

/**
 * Landscape: everything the portrait player has (header, both styles, swipe to skip, lyric preview, all buttons), with
 * the artwork, lyrics or queue on the left.
 */
@Composable
private fun WideLayout(s: Song, mode: Mode, drag: Modifier, immersiveStyle: Boolean, tilt: State<Offset>) {
    val c = M.c
    val name by NowPlaying.queueName.collectAsState()
    Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 8.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight().then(drag), contentAlignment = Alignment.Center) {
            when (mode) {
                Mode.Lyrics -> LyricsView(c.text, contentPadding = PaddingValues(vertical = 80.dp))
                Mode.Queue -> QueueView(c.text)
                // Immersive: the artwork is the background layer, this area only takes the gestures.
                Mode.Main -> if (videoOn()) VideoCard(Modifier.fillMaxSize().padding(vertical = 8.dp))
                else if (immersiveStyle) Spacer(Modifier.fillMaxSize().pointerInput(s.id) { swipeToSkip {} })
                else SwipeCover(s, Modifier.fillMaxSize().padding(vertical = 12.dp), tilt)
            }
            if (mode == Mode.Main) VideoNote(Modifier.align(Alignment.TopCenter).padding(top = 16.dp))
        }
        Spacer(Modifier.width(30.dp))
        Column(Modifier.weight(1f).fillMaxHeight().widthIn(max = 520.dp)) {
            Header(s, name.ifBlank { s.album?.title ?: s.artistText }, if (name.isNotBlank()) tr("Dimainkan dari", "Playing from") else tr("Sedang dimainkan", "Now playing"), c.text, drag)
            // Short screens: the controls scroll rather than get cut off.
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                TitleRow(s)
                if (mode != Mode.Lyrics && Prefs.lyricsPreviewInPlayer.value) LyricPreview(c.text, { Nav.lyricsOpen = true })
                Scrubber(c.text, fill = c.accent, track = c.card)
                Transport(Modifier, 64.dp)
                Doors(mode, Modifier.padding(top = 4.dp))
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

@Composable
private fun TitleRow(s: Song) {
    val c = M.c
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            // A longer name gets a second line where there is room for one; only the longest (or a short screen) has to run.
            if (s.title.length in 19..46 && LocalConfiguration.current.screenHeightDp >= 740) Text(s.title, style = M.t.title1.copy(fontSize = 24.sp, lineHeight = 29.sp), color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            else Text(s.title, style = M.t.title1, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fadeOutEnd().basicMarqueeSafe())
            Text(s.artistText, style = M.t.body, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pressable({ Nav.playerOpen = false; Actions.goArtist(s) }))
        }
        Spacer(Modifier.width(14.dp))
        LikeButton(s)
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
private fun LikeButton(s: Song, plain: Boolean = false) {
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
        }.clip(CircleShape).background(if (plain) Color.Transparent else c.card).pressable({ Library.toggleLike(s) }),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(if (liked) R.drawable.io_heart else R.drawable.ic_heart), tr("Suka", "Like"), tint = if (liked) c.love else c.text, modifier = Modifier.size(22.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
    }
}

@Composable
private fun MoreButton(s: Song, head: Color, onArt: Boolean) {
    var bounds by remember { mutableStateOf<Rect?>(null) }
    RoundIcon(R.drawable.ic_ellipsis, tr("Lagi", "More"), head, onArt, Modifier.onGloballyPositioned { bounds = it.boundsInRoot() }) { playerMenu(s, bounds) }
}

/** The four doors out of the player, in one soft panel: lyrics, queue, sound, device. */
@Composable
private fun Doors(mode: Mode, modifier: Modifier = Modifier) {
    val c = M.c
    Row(modifier.fillMaxWidth().height(66.dp).clip(Round.m).background(c.card).padding(5.dp)) {
        @Composable fun Door(icon: Int, label: String, on: Boolean = false, onClick: () -> Unit) {
            val fill by animateColorAsState(if (on) c.accent else c.accent.copy(alpha = 0f), tween(240), label = "door")
            val ink = if (on) c.onAccent else c.text
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedRectangle(20.dp)).background(fill).pressable(onClick),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                Icon(painterResource(icon), null, tint = ink, modifier = Modifier.size(20.dp))
                Text(label, style = M.t.caption, color = ink, maxLines = 1)
            }
        }
        Door(R.drawable.ic_message_square_quote, tr("Lirik", "Lyrics"), mode == Mode.Lyrics) { Nav.queueOpen = false; Nav.lyricsOpen = !Nav.lyricsOpen }
        Door(R.drawable.ic_list_music, tr("Barisan", "Queue"), mode == Mode.Queue) { Nav.lyricsOpen = false; Nav.queueOpen = !Nav.queueOpen }
        Door(R.drawable.ic_sliders_horizontal, tr("Bunyi", "Sound")) { Nav.queueOpen = false; Nav.lyricsOpen = false; Nav.playerOpen = false; Nav.push(Route.Equalizer) }
        Door(R.drawable.ic_cast, tr("Peranti", "Device")) { deviceSheet() }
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
