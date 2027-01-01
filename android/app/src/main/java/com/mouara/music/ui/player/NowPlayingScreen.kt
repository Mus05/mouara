package com.mouara.music.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.ui.alive.LightMotes
import com.mouara.music.ui.alive.SlideIn
import com.mouara.music.ui.alive.breathing
import com.mouara.music.ui.alive.heartBurst
import com.mouara.music.ui.alive.sheen
import com.mouara.music.core.tr
import com.mouara.music.data.Library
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
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.glass.LocalBackdrop
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import kotlinx.coroutines.launch

private enum class Mode { Main, Lyrics, Queue }

/** Set from the player's menu, let go by a long press. */
internal object PlayerLock { var on by mutableStateOf(false) }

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
    val conf = LocalConfiguration.current
    val wide = conf.screenWidthDp > conf.screenHeightDp && conf.screenWidthDp >= 560
    val mode = when { Nav.queueOpen -> Mode.Queue; Nav.lyricsOpen -> Mode.Lyrics; else -> Mode.Main }
    val onPoster = style == "poster"
    val disc = style != "immersive" && style != "card" && !onPoster
    val immersiveStyle = style == "immersive"
    val immersive = immersiveStyle && !wide
    val stage = rememberDiscStage()
    // 1 while lyrics or queue are open: the playing cover moves up into their header.
    val lifted = animateFloatAsState(if ((disc || onPoster) && mode != Mode.Main && !wide) 1f else 0f, spring(0.82f, 260f), label = "lifted")
    // Dark text on light artwork (immersive/flow), white text everywhere else.
    val fg = if (lightArt && bgMode != "blur" && mode == Mode.Main && immersive) Color(0xFF121214) else Color.White
    val view = LocalView.current
    val videoState by VideoMode.state.collectAsState()
    val videoReady by VideoMode.ready.collectAsState()
    val video = videoState == VideoMode.State.On
    val playing by NowPlaying.playing.collectAsState()
    val awake = ambient || (video && playing) || Fx.playerAwake.now() || (mode == Mode.Lyrics && Fx.lyricsAwake.now())
    DisposableEffect(awake) { view.keepScreenOn = awake; onDispose { view.keepScreenOn = false } }
    val visual by Prefs.visualizer.flow.collectAsState()
    val floating = Fx.on(Fx.particles)
    val levels = rememberLevels(visual != "off" || floating || Fx.on(Fx.playGlow))
    val pulse = Fx.bgBeat.now() / 100f; val dim = Fx.bgDim.now() / 100f
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val swipe = remember { CoverSwipe(scope) }; val taps = remember { CoverTaps() }
    var coverOpen by remember { mutableStateOf(false) }
    val rest = rememberRest(Fx.focusMode.now() && playing && mode == Mode.Main && Overlay.entries.isEmpty() && !coverOpen)
    val awakeness = animateFloatAsState(if (rest.asleep) 0.06f else 1f, tween(if (rest.asleep) 1200 else 220), label = "rest")
    val swipeQueue = Fx.swipeQueue.now()
    var upY by remember { mutableFloatStateOf(0f) }
    val tilt = rememberTilt()
    // The artwork makes room for the picture once it is really there.
    val artShown by animateFloatAsState(if (video && videoReady && mode == Mode.Main) 0f else 1f, tween(500), label = "art-video")
    val height = with(androidx.compose.ui.platform.LocalDensity.current) { conf.screenHeightDp.dp.toPx() }.coerceAtLeast(1f)
    var dragY by remember { mutableFloatStateOf(0f) }
    val backdrop = rememberLayerBackdrop()
    val dismissDrag = Modifier.pointerInput(swipeQueue, height) {
        fun end(cancelled: Boolean) {
            val far = dragY; dragY = 0f
            if (!cancelled && far > 150f) onClose()
            else {
                if (far > 0f) scope.launch { PlayerOpen.go(true); com.mouara.music.ui.shell.Cover.settled = true; com.mouara.music.ui.shell.Cover.held = false }
                if (!cancelled && far <= 0f && swipeQueue && upY < -150f && !Nav.queueOpen) { Haptic.tap(); Nav.lyricsOpen = false; Nav.queueOpen = true }
            }
            upY = 0f
        }
        detectVerticalDragGestures(onDragStart = { upY = 0f; dragY = 0f }, onDragEnd = { end(false) }, onDragCancel = { end(true) }) { ch, d ->
            // Pulled down, the player shrinks back towards the bar; the finger decides how far.
            if (dragY + d > 0f && upY == 0f) { dragY += d; com.mouara.music.ui.shell.Cover.held = true; ch.consume(); val to = (1f - dragY / (height * 0.85f)).coerceIn(0.02f, 1f); scope.launch { PlayerOpen.p.snapTo(to) } }
            else upY = (upY + d).coerceAtMost(0f)
        }
    }

    Box(
        Modifier.fillMaxSize().wakes(rest)
            // Nothing beneath the player may be touched, not even while it is still opening.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        // Background + artwork: recorded so the glass buttons refract it.
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = PlayerOpen.part(0f, 0.62f) }) { when {
                bgMode == "blur" && art != null && android.os.Build.VERSION.SDK_INT >= 31 -> {
                    Image(art!!.asImageBitmap(), null, Modifier.fillMaxSize().blur(90.dp), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f)))
                }
                bgMode == "solid" -> Box(Modifier.fillMaxSize().background(Color(surface)))
                bgMode != "river" && onPoster -> {
                    com.mouara.music.ui.glass.HeroLight(full = true, url = s.thumbnail, open = true)
                    // Words and queue want it darker; the picture of a video stands on its own ground.
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = maxOf(lifted.value * 0.62f, 1f - artShown) }.background(Color(0xFF07090C)))
                    if (dim > 0.22f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (dim - 0.22f).coerceIn(0f, 0.7f))))
                }
                bgMode != "river" -> {
                    com.mouara.music.ui.glass.LightField(Modifier.fillMaxSize(), player = true, lyrics = { lifted.value })
                    if (dim > 0.22f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (dim - 0.22f).coerceIn(0f, 0.7f))))
                }
                else -> {
                    FlowBackground(palette, Color(surface), animate = animatedBg && motion == "full" && Fx.moves()) { levels.frame; if (visual == "off") 0f else levels.beat * pulse }
                    if (!lightArt || !immersive) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
                }
            }
            }
            if (floating) LightMotes(fg, Modifier.fillMaxSize()) { levels.frame; levels.beat }
            if (disc) DiscCovers(stage, s, { if (mode == Mode.Main || !wide) artShown else 0f }, { lifted.value })
            if (artShown > 0f && !disc && !onPoster) Box(Modifier.fillMaxSize().graphicsLayer { alpha = artShown * PlayerOpen.part(0.2f, 0.9f) }.follows(swipe, card = false)) {
                if (immersive && mode == Mode.Main) ImmersiveArt(s, tilt)
                if (wide && immersiveStyle && mode == Mode.Main) ImmersiveArtWide(s, tilt)
            }
        }
        CompositionLocalProvider(LocalBackdrop provides backdrop, LocalLevels provides levels, LocalStage provides stage, LocalCover provides CoverTouch(swipe, taps, { awakeness.value }) { coverOpen = true }) { Box(Modifier.fillMaxSize().graphicsLayer {
            // The buttons come after the cover, from below.
            alpha = PlayerOpen.part(0.45f, 0.95f)
        }) {
            if (onPoster) { val sheet = when (mode) { Mode.Main -> Sheet.Title; Mode.Lyrics -> Sheet.Words; Mode.Queue -> Sheet.Queue }; if (wide) PosterWide(s, fg, sheet, dismissDrag, onClose) else PosterLayout(s, fg, sheet, dismissDrag, onClose) }
            else if (wide) WideLayout(s, fg, mode, dismissDrag, immersiveStyle, disc)
            else AnimatedContent(mode, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) }, label = "mode") { m ->
                when (m) {
                    Mode.Main -> if (disc) DiscLayout(s, fg, dismissDrag, stage, { 1f - lifted.value }) else if (immersive) ImmersiveLayout(s, fg, dismissDrag) else CardLayout(s, fg, dismissDrag)
                    Mode.Lyrics -> SubLayout(s, fg, dismissDrag, stage.takeIf { disc }) { LyricsView(fg, Modifier.weight(1f)) }
                    Mode.Queue -> SubLayout(s, fg, dismissDrag, stage.takeIf { disc }) { QueueView(fg, Modifier.weight(1f)) }
                }
            }
        } }
        com.mouara.music.ui.geng.CheerRain()
        com.mouara.music.ui.geng.MomentRain()
        com.mouara.music.ui.geng.CountDown()
        CoverView(s, coverOpen) { coverOpen = false }
        EdgeVolume(fg)
        com.mouara.music.ui.geng.QuizHost()
        TouchLock(PlayerLock.on) { PlayerLock.on = false }
    }
}

/** Landscape counterpart of [ImmersiveArt]: the artwork fills the left edge top to bottom and fades out to the right. */
@Composable
private fun ImmersiveArtWide(s: Song, tilt: androidx.compose.runtime.State<androidx.compose.ui.geometry.Offset>) {
    Box(
        Modifier.fillMaxHeight().aspectRatio(1.12f)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.horizontalGradient(0f to Color.Black, 0.62f to Color.Black, 1f to Color.Transparent, startX = 0f, endX = size.width), androidx.compose.ui.geometry.Offset(-4f, -4f), androidx.compose.ui.geometry.Size(size.width + 8f, size.height + 8f), blendMode = BlendMode.DstIn)
            },
    ) {
            PlayingCover(s, Modifier.fillMaxSize().breathing(Fx.on(Fx.artBreath) && NowPlaying.playing.collectAsState().value).depth(tilt), RoundedRectangle(0.dp))
            Box(Modifier.fillMaxSize().sheen(s.id, Fx.on(Fx.artSheen)))
    }
}

/** Full-bleed artwork fading into the flowing background. */
@Composable
private fun ImmersiveArt(s: Song, tilt: androidx.compose.runtime.State<androidx.compose.ui.geometry.Offset>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val h = maxWidth * 1.08f
        Box(
            Modifier.fillMaxWidth().height(h)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0f to Color.Black, 0.62f to Color.Black, 1f to Color.Transparent, startY = 0f, endY = size.height), androidx.compose.ui.geometry.Offset(-4f, -4f), androidx.compose.ui.geometry.Size(size.width + 8f, size.height + 8f), blendMode = BlendMode.DstIn)
                },
        ) {
                PlayingCover(s, Modifier.fillMaxSize().breathing(Fx.on(Fx.artBreath) && NowPlaying.playing.collectAsState().value).depth(tilt), RoundedRectangle(0.dp))
                Box(Modifier.fillMaxSize().sheen(s.id, Fx.on(Fx.artSheen)))
        }
    }
}

@Composable
private fun Handle(fg: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(40.dp, 5.dp).clip(Capsule()).background(fg.copy(alpha = 0.45f)).pressable({ Nav.playerOpen = false }))
    }
}

/** The glass disc with everything round it (5.0). */
@Composable
private fun DiscLayout(s: Song, fg: Color, drag: Modifier, stage: DiscStage, shown: () -> Float) {
    val name by NowPlaying.queueName.collectAsState()
    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        val roomy = maxHeight > 700.dp
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().then(drag)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(R.drawable.ic_chevron_down, { Nav.playerOpen = false }, size = 46.dp, iconSize = 22.dp, tint = fg, surface = fg.copy(alpha = 0.05f), contentDescription = tr("Tutup pemain", "Close the player"))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { SongVideoSwitch(s, fg) }
                    MoreButton(s, fg)
                }
                Row(Modifier.padding(start = 24.dp, end = 18.dp, top = if (roomy) 14.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SlideIn(s, Fx.on(Fx.titleSlide), Modifier.weight(1f), { it.id }) { s -> Column(Modifier.fillMaxWidth()) {
                        if (roomy && name.isNotBlank()) Text(tr("Dari ", "From ") + name, style = M.t.footnote, color = fg.copy(alpha = 0.62f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.title, style = M.t.title1.copy(fontWeight = FontWeight.Medium, fontSize = 29.sp, lineHeight = 36.sp, letterSpacing = (-1).sp), color = fg, maxLines = 1, modifier = Modifier.basicMarqueeSafe())
                        Text(s.artistText, style = M.t.headline.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = 0.68f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.pressable({ Nav.playerOpen = false; Actions.goArtist(s) }))
                    } }
                    Spacer(Modifier.width(10.dp))
                    LikeButton(s, fg)
                }
            }
            DiscSpot(s, fg, stage, shown, drag, Modifier.weight(1f).fillMaxWidth())
            val cover = LocalCover.current
            Column(Modifier.graphicsLayer { alpha = cover.awake(); translationY = (1f - PlayerOpen.p.value).coerceIn(0f, 1f) * 70.dp.toPx() }.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(if (roomy) 12.dp else 6.dp)) {
                if (Prefs.lyricsPreviewInPlayer.value) LyricPreview(fg, { Nav.lyricsOpen = true })
                com.mouara.music.ui.geng.JamStrip(fg)
                LiveChips(fg)
                Scrubber(fg)
                Controls(fg)
                if (Fx.showVolume.now() && roomy) VolumeRow(fg)
                BottomActions(fg, s, Mode.Main)
            }
        }
    }
}

/** The room of the disc: tells the covers behind the glass where they belong, and takes the turns, taps and pulls. */
@Composable
private fun DiscSpot(s: Song, fg: Color, stage: DiscStage, shown: () -> Float, drag: Modifier, modifier: Modifier) {
    val cover = LocalCover.current
    BoxWithConstraints(modifier.then(drag).pointerInput(stage) { stage.listen(this) }.coverTaps(cover.taps, s, cover.open), contentAlignment = Alignment.Center) {
        val d = minOf(maxWidth * 0.84f, maxHeight - 14.dp, 380.dp).coerceAtLeast(80.dp)
        val shownArt by animateFloatAsState(if (videoOn() && VideoMode.ready.collectAsState().value) 0f else 1f, tween(500), label = "disc")
        Box(Modifier.size(d).onGloballyPositioned { if (it.isAttached) { val b = it.boundsInRoot(); if (b.width > 0f) stage.center = b.center }; stage.width = it.size.width.toFloat() }.graphicsLayer { alpha = shownArt * shown().coerceIn(0f, 1f); val k = 0.8f + 0.2f * shown(); scaleX = k; scaleY = k }) { GlassDisc(d, stage) }
        if (Prefs.visualizer.now() == "ring" && !videoOn()) Visualizer(fg.copy(alpha = 0.8f), Modifier.size(d))
        // The time line already moves with the music; bars on top of it would say the same twice.
        else if (!videoOn() && !(Prefs.visualizer.now() == "bars" && Fx.scrubStyle.now() == "wave")) Visualizer(fg.copy(alpha = 0.6f), Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(26.dp).padding(horizontal = 24.dp), ring = null)
        if (videoOn()) VideoCard(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp))
        VideoNote(Color.White, Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
        NextHint(fg, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
        BigHearts(cover.taps)
    }
}

@Composable
private fun ImmersiveLayout(s: Song, fg: Color, drag: Modifier) {
    val name by NowPlaying.queueName.collectAsState()
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxWidth().then(drag)) {
            Handle(Color.White)
            Row(Modifier.padding(start = 22.dp, end = 18.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f)) {
                Text(tr("Sedang dimainkan", "Now playing"), style = M.t.callout.copy(fontWeight = FontWeight.Medium), color = Color.White,
                    modifier = Modifier.graphicsLayer { shadowElevation = 0f })
                Text(
                    name.ifBlank { s.album?.title ?: s.artistText }, style = M.t.title2.copy(fontStyle = FontStyle.Italic, fontWeight = FontWeight.SemiBold),
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
              }
              Spacer(Modifier.width(10.dp))
              SongVideoSwitch(s, Color.White)
            }
        }
        val cover = LocalCover.current
        Box(Modifier.weight(1f).fillMaxWidth().then(drag).pointerInput(s.id) { cover.swipe.listen(this) }.coverTaps(cover.taps, s, cover.open)) {
            Visualizer(fg.copy(alpha = 0.9f), Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(56.dp).padding(horizontal = 24.dp).padding(bottom = 6.dp), ring = Modifier.align(Alignment.Center).fillMaxSize())
            if (videoOn()) VideoCard(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp))
            VideoNote(Color.White, Modifier.align(Alignment.TopCenter).padding(top = 14.dp))
            NextHint(fg, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
            BigHearts(cover.taps)
        }
        Column(Modifier.graphicsLayer { alpha = cover.awake() }.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TitleRow(s, fg)
            if (Prefs.lyricsPreviewInPlayer.value) LyricPreview(fg, { Nav.lyricsOpen = true })
            com.mouara.music.ui.geng.JamStrip(fg)
            LiveChips(fg)
            Scrubber(fg)
            Controls(fg, Modifier.padding(vertical = 4.dp))
            if (Fx.showVolume.now()) VolumeRow(fg)
            BottomActions(fg, s, Mode.Main)
        }
    }
}

@Composable
private fun CardLayout(s: Song, fg: Color, drag: Modifier) {
    val name by NowPlaying.queueName.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val ambient by Prefs.ambientMode.flow.collectAsState()
    val accent by NowPlaying.accent.collectAsState()
    val ctx = LocalContext.current
    val scale by animateFloatAsState(if (playing) 1f else 0.86f, spring(dampingRatio = 0.62f, stiffness = 300f), label = "art")
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 26.dp)) {
        Column(Modifier.fillMaxWidth().then(drag), horizontalAlignment = Alignment.CenterHorizontally) {
            Handle(fg)
            Text(
                if (name.isNotBlank()) tr("Dimainkan dari ", "Playing from ") + name else tr("Sedang dimainkan", "Now playing"),
                style = M.t.footnote.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            SongVideoSwitch(s, fg, Modifier.padding(top = 10.dp))
        }
        val cover = LocalCover.current
        Box(Modifier.weight(1f).fillMaxWidth().then(drag).pointerInput(s.id) { cover.swipe.listen(this) }.coverTaps(cover.taps, s, cover.open), contentAlignment = Alignment.Center) {
            val shown by animateFloatAsState(if (videoOn() && VideoMode.ready.collectAsState().value) 0f else 1f, tween(500), label = "art-card")
            if (videoOn()) VideoCard(Modifier.fillMaxSize().padding(vertical = 10.dp))
            else Visualizer(fg.copy(alpha = 0.75f), Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(34.dp), ring = null)
            if (shown > 0f) Box(
                Modifier.graphicsLayer { alpha = shown }.follows(cover.swipe).padding(vertical = 40.dp).then(if (Fx.coverShape.now() == "square") Modifier.tiltCard() else Modifier),
                contentAlignment = Alignment.Center,
            ) { CardCover(s, 14.dp, { scale }, Modifier.fillMaxWidth().aspectRatio(1f)) }
            if (!videoOn() && Prefs.visualizer.now() == "ring") Visualizer(Color.White.copy(alpha = 0.85f), Modifier.fillMaxSize().padding(vertical = 40.dp))
            VideoNote(Color.White, Modifier.align(Alignment.TopCenter))
            NextHint(fg, Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp))
            BigHearts(cover.taps)
        }
        Column(Modifier.graphicsLayer { alpha = cover.awake() }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TitleRow(s, fg)
            if (Prefs.lyricsPreviewInPlayer.value) LyricPreview(fg, { Nav.lyricsOpen = true })
            com.mouara.music.ui.geng.JamStrip(fg)
            LiveChips(fg)
            Scrubber(fg)
            Controls(fg, showSideButtons = false, big = 70.dp)
            if (Fx.showVolume.now()) VolumeRow(fg)
            BottomActions(fg, s, Mode.Main, cardStyle = true)
            Text(deviceName(ctx), style = M.t.footnote, color = fg.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp))
        }
    }
}

/** Lyrics or queue: compact header, content, slim controls. */
@Composable
private fun SubLayout(s: Song, fg: Color, drag: Modifier, stage: DiscStage? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxWidth().then(drag)) {
            Handle(fg)
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                // The cover of the disc comes up here by itself.
                if (stage != null) Spacer(Modifier.size(56.dp).onGloballyPositioned { if (it.isAttached) stage.header = it.boundsInRoot().center })
                else Artwork(s.thumbnail, Modifier.size(56.dp).shadow(10.dp, RoundedRectangle(14.dp)), RoundedRectangle(14.dp), hdSize = 226)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = M.t.headline.copy(fontWeight = FontWeight.SemiBold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.artistText, style = M.t.subhead, color = fg.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                LikeButton(s, fg)
                Spacer(Modifier.width(8.dp))
                MoreButton(s, fg)
            }
        }
        content()
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Scrubber(fg)
            Controls(fg, big = 56.dp)
            BottomActions(fg, s, if (Nav.queueOpen) Mode.Queue else Mode.Lyrics)
        }
    }
}

/**
 * Landscape: everything the portrait player has (header, close handle, both player styles, swipe to skip,
 * lyric preview setting, volume, all actions), with the artwork, lyrics or queue on the left.
 */
@Composable
private fun WideLayout(s: Song, fg: Color, mode: Mode, drag: Modifier, immersiveStyle: Boolean, disc: Boolean) {
    val name by NowPlaying.queueName.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val ambient by Prefs.ambientMode.flow.collectAsState()
    val accent by NowPlaying.accent.collectAsState()
    val ctx = LocalContext.current
    val cardStyle = !immersiveStyle && !disc
    val cover = LocalCover.current
    val scale by animateFloatAsState(if (playing) 1f else 0.86f, spring(dampingRatio = 0.62f, stiffness = 300f), label = "art-wide")
    Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 8.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight().then(drag), contentAlignment = Alignment.Center) {
            when (mode) {
                Mode.Lyrics -> LyricsView(fg, contentPadding = PaddingValues(vertical = 80.dp))
                Mode.Queue -> QueueView(fg)
                // Immersive: the artwork is the background layer, this area only takes the gestures.
                Mode.Main -> if (disc) DiscSpot(s, fg, LocalStage.current, { 1f }, Modifier, Modifier.fillMaxSize())
                else if (videoOn()) VideoCard(Modifier.fillMaxSize().padding(vertical = 8.dp))
                else if (immersiveStyle) Spacer(Modifier.fillMaxSize().pointerInput(s.id) { cover.swipe.listen(this) }.coverTaps(cover.taps, s, cover.open))
                else Box(Modifier.fillMaxSize().pointerInput(s.id) { cover.swipe.listen(this) }.coverTaps(cover.taps, s, cover.open), contentAlignment = Alignment.Center) {
                        CardCover(s, 16.dp, { scale }, Modifier.follows(cover.swipe).fillMaxHeight(0.86f).aspectRatio(1f))
                }
            }
            if (mode == Mode.Main && !disc) {
                VideoNote(Color.White, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
                if (!videoOn()) Visualizer(Color.White.copy(alpha = 0.85f), Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(40.dp), ring = Modifier.fillMaxSize())
                NextHint(fg, Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp))
                BigHearts(cover.taps)
            }
        }
        Spacer(Modifier.width(28.dp))
        Column(Modifier.weight(1f).fillMaxHeight().widthIn(max = 520.dp)) {
            Column(Modifier.fillMaxWidth().then(drag), horizontalAlignment = Alignment.CenterHorizontally) {
                Handle(fg)
                Text(
                    if (cardStyle) (if (name.isNotBlank()) tr("Dimainkan dari ", "Playing from ") + name else tr("Sedang dimainkan", "Now playing"))
                    else tr("Sedang dimainkan", "Now playing") + " · " + name.ifBlank { s.album?.title ?: s.artistText },
                    style = M.t.footnote.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
                SongVideoSwitch(s, fg, Modifier.padding(top = 6.dp))
            }
            // Short screens: the controls scroll rather than get cut off.
            Column(
                Modifier.weight(1f).fillMaxWidth().graphicsLayer { alpha = if (mode == Mode.Main) cover.awake() else 1f }.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            ) {
                TitleRow(s, fg)
                if (mode != Mode.Lyrics && Prefs.lyricsPreviewInPlayer.value) LyricPreview(fg, { Nav.lyricsOpen = true })
                com.mouara.music.ui.geng.JamStrip(fg)
            LiveChips(fg)
                Scrubber(fg)
                if (cardStyle && mode == Mode.Main) Controls(fg, showSideButtons = false, big = 66.dp) else Controls(fg, big = 60.dp)
                if (Fx.showVolume.now()) VolumeRow(fg)
                BottomActions(fg, s, mode, cardStyle = cardStyle && mode == Mode.Main)
                if (cardStyle && mode == Mode.Main) Text(
                    deviceName(ctx), style = M.t.footnote, color = fg.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun Modifier.tiltCard(): Modifier = this.card3d(rememberTilt())

@Composable
internal fun videoOn(): Boolean = VideoMode.state.collectAsState().value == VideoMode.State.On

/** What the layouts share about the cover, which lies in the layer behind them. */
internal class CoverTouch(val swipe: CoverSwipe, val taps: CoverTaps, val awake: () -> Float, val open: () -> Unit)
private val LocalStage = androidx.compose.runtime.staticCompositionLocalOf<DiscStage> { error("no player") }
internal val LocalCover = androidx.compose.runtime.compositionLocalOf<CoverTouch> { error("no player") }

@Composable
private fun TitleRow(s: Song, fg: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SlideIn(s, Fx.on(Fx.titleSlide), Modifier.weight(1f), { it.id }) { s -> Column(if (Fx.on(Fx.titleSlide)) Modifier.fillMaxWidth() else Modifier.weight(1f)) {
            Text(s.title, style = M.t.title2.copy(fontWeight = FontWeight.SemiBold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.basicMarqueeSafe())
            Text(s.artistText, style = M.t.title3.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = 0.68f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pressable({ Nav.playerOpen = false; Actions.goArtist(s) }))
        } }
        LikeButton(s, fg)
        Spacer(Modifier.width(10.dp))
        MoreButton(s, fg)
    }
}

private fun Modifier.basicMarqueeSafe(): Modifier = this.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2500)

@Composable
internal fun LikeButton(s: Song, fg: Color) {
    val lib by Library.data.collectAsState()
    val liked = lib.likedAt.containsKey(s.id)
    GlassIconButton(
        if (liked) R.drawable.io_heart else R.drawable.ic_heart, { if (liked) Haptic.tap() else Haptic.thump(); Library.toggleLike(s) },
        size = 46.dp, iconSize = 21.dp, tint = if (liked) Color(0xFFFF375F) else fg, surface = fg.copy(alpha = 0.10f),
        modifier = Modifier.heartBurst(liked, s.id, Color(0xFFFF375F)), contentDescription = if (liked) tr("Buang suka", "Unlike") else tr("Suka", "Like"),
    )
}

@Composable
internal fun MoreButton(s: Song, fg: Color) {
    var bounds by remember { mutableStateOf<Rect?>(null) }
    GlassIconButton(
        R.drawable.ic_ellipsis_vertical, { playerMenu(s, bounds) }, size = 46.dp, iconSize = 21.dp, tint = fg, surface = fg.copy(alpha = 0.10f),
        modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() }, contentDescription = tr("Lagi", "More"),
    )
}

@Composable
private fun BottomActions(fg: Color, s: Song, mode: Mode, cardStyle: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
        SmallIcon(R.drawable.ic_message_square_quote, fg, active = mode == Mode.Lyrics, fg = fg, label = tr("Lirik", "Lyrics")) {
            Nav.queueOpen = false; Nav.lyricsOpen = !Nav.lyricsOpen
        }
        if (cardStyle) SmallIcon(R.drawable.ic_cast, fg, fg = fg, label = tr("Peranti bunyi", "Sound device")) { openOutputSwitcherFromCompose() }
        SmallIcon(R.drawable.ic_list_music, fg, active = mode == Mode.Queue, fg = fg, label = tr("Barisan", "Queue")) { Nav.lyricsOpen = false; Nav.queueOpen = !Nav.queueOpen }
        if (!cardStyle) {
            SmallIcon(R.drawable.ic_share, fg, fg = fg, label = tr("Kongsi", "Share")) { Actions.shareSong(s) }
            SmallIcon(R.drawable.ic_moon, fg, active = NowPlaying.sleepAt.collectAsState().value > 0 || NowPlaying.sleepSongs.collectAsState().value > 0, fg = fg, label = tr("Pemasa tidur", "Sleep timer")) { Actions.sleepTimer() }
        }
    }
}

private fun openOutputSwitcherFromCompose() = openOutputSwitcher(com.mouara.music.App.ctx)

/** The glass context menu from the reference: song, quick actions, song and sound sections. */
fun playerMenu(song: Song, anchor: Rect?) = Overlay.popover(anchor) { dismiss ->
    val lib by Library.data.collectAsState()
    val liked = lib.likedAt.containsKey(song.id)
    val style by Prefs.soundStyle.flow.collectAsState()
    val speed by Prefs.speed.flow.collectAsState()
    val ambient by Prefs.ambientMode.flow.collectAsState()
    MenuHeader(song.title, song.artistText, song.thumbnail) {
        Box(Modifier.size(40.dp).pressable({ Library.toggleLike(song) }), contentAlignment = Alignment.Center) {
            Icon(painterResource(if (liked) R.drawable.io_heart else R.drawable.ic_heart), null, tint = if (liked) M.c.accent else M.c.text, modifier = Modifier.size(24.dp))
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
    MenuItem(tr("Hantar ke geng", "Send to the gang"), R.drawable.ic_users) { dismiss(); com.mouara.music.ui.geng.sendSheet(listOf(song)) }
    MenuItem(tr("Mod memandu", "Driving mode"), R.drawable.ic_steering_wheel) { dismiss(); com.mouara.music.drive.Drive.start() }
    MenuItem(tr("Mod meja", "Desk mode"), R.drawable.ic_clock, value = tr("Jam, piring hitam, lirik", "Clock, record, lyrics")) { dismiss(); com.mouara.music.ui.desk.Desk.open = true }
    MenuItem(tr("Kunci sentuhan", "Lock the screen touch"), R.drawable.ic_lock) { dismiss(); PlayerLock.on = true; Haptic.thump() }
    MenuItem(tr("Buat poster", "Make poster"), R.drawable.ic_image) { dismiss(); Actions.makePoster(song) }
    val hidden = Fx.privateSession.now()
    MenuItem(tr("Sesi peribadi", "Private session"), R.drawable.ic_eye_off, value = if (hidden) tr("Hidup", "On") else null) { Fx.privateSession.value = !hidden; Haptic.tap() }
    MenuItem(tr("Maklumat lagu", "Song details"), R.drawable.ic_info) { dismiss(); songInfoSheet(song) }
    MenuItem(tr("Penanda masa", "Moments"), R.drawable.ic_map_pin, value = lib.marks[song.id]?.size?.takeIf { it > 0 }?.toString()) { dismiss(); marksSheet(song) }
    val together by com.mouara.music.geng.Jams.session.collectAsState()
    if (together == null) {
        MenuItem(tr("Cara lagu ini dimainkan", "How this song plays"), R.drawable.ic_sliders_horizontal, value = if (song.id in lib.tweaks) tr("Diubah", "Changed") else null) { dismiss(); songWaysSheet(song) }
        val times by NowPlaying.again.collectAsState()
        MenuItem(tr("Ulang beberapa kali", "Repeat a few times"), R.drawable.ic_repeat_1, value = if (times > 0) tr("$times lagi", "$times more") else null) { dismiss(); timesSheet() }
    }
    val later = lib.later.any { it.id == song.id }
    MenuItem(tr("Dengar kemudian", "Listen later"), if (later) R.drawable.ic_check else R.drawable.ic_list_clock) { if (later) Library.notLater(song.id) else Library.later(listOf(song)); Haptic.tap() }
    val a by com.mouara.music.playback.Loop.a.collectAsState(); val b by com.mouara.music.playback.Loop.b.collectAsState()
    MenuItem(tr("Ulang bahagian A-B", "Repeat a part (A-B)"), R.drawable.ic_repeat, value = when { a == null -> tr("Tanda A", "Set A"); b == null -> tr("Tanda B", "Set B"); else -> tr("Matikan", "Turn off") }) {
        com.mouara.music.playback.Loop.mark()
    }
    MenuItem(tr("Jangan main lagi", "Don't play again"), R.drawable.ic_ban) { dismiss(); Actions.blockSheet(song) }
    if (!song.isLocal && com.mouara.music.geng.Geng.client?.me != null) {
        MenuItem(tr("Reaksi pada saat ini", "A face at this moment"), R.drawable.ic_party_popper) { dismiss(); com.mouara.music.ui.geng.faceSheet() }
        MenuItem(tr("Hantar saat ini ke geng", "Send this moment to the gang"), R.drawable.ic_map_pin) { dismiss(); com.mouara.music.ui.geng.sendMoment(song, NowPlaying.position.value.coerceAtLeast(1)) }
    }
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
    MenuItem(tr("Alat lirik", "Lyrics tools"), R.drawable.ic_message_square_text) { dismiss(); lyricsToolsSheet(song) }
    MenuItem(tr("Karaoke skrin penuh", "Full-screen karaoke"), R.drawable.ic_mic_vocal) { dismiss(); Karaoke.start() }
    if (!song.isLocal) MenuItem(tr("Muat turun", "Download"), R.drawable.ic_download, value = if (Library.isDownloaded(song.id)) "✓" else null) {
        dismiss(); PlaybackService.instance?.download(song); Overlay.toast(tr("Memuat turun…", "Downloading…"))
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun VisualiserItem() {
    val kind by Prefs.visualizer.flow.collectAsState()
    MenuItem(tr("Visualiser", "Visualiser"), R.drawable.ic_audio_waveform, value = visualiserName(kind)) {
        Prefs.visualizer.value = visualiserKinds[(visualiserKinds.indexOf(kind) + 1) % visualiserKinds.size]
    }
}
