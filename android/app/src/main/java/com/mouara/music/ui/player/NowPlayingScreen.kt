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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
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
import com.mouara.music.ui.theme.Pearl
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.edge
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
    val conf = LocalConfiguration.current
    val wide = conf.screenWidthDp > conf.screenHeightDp && conf.screenWidthDp >= 560
    val mode = when { Nav.queueOpen -> Mode.Queue; Nav.lyricsOpen -> Mode.Lyrics; else -> Mode.Main }
    val immersiveStyle = style == "immersive"
    val immersive = immersiveStyle && !wide
    val c = M.c
    val blurred = bgMode == "blur" && art != null && android.os.Build.VERSION.SDK_INT >= 31
    // On the stone background the words follow the theme; on the artwork's own colour they follow that colour.
    val fg = when { blurred -> Pearl; bgMode == "solid" -> if (lightArt) Ink else Pearl; else -> c.text }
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
    DarkBars(onArt || fg.luminance() > 0.5f)
    var dragY by remember { mutableFloatStateOf(0f) }
    val backdrop = rememberLayerBackdrop()
    val dismissDrag = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragEnd = { if (dragY > 220f) onClose(); dragY = 0f },
            onDragCancel = { dragY = 0f },
        ) { ch, d -> if (dragY + d >= 0) { dragY += d; ch.consume() } }
    }
    val settle by animateFloatAsState(dragY, spring(stiffness = 900f), label = "drag")

    Box(
        Modifier.fillMaxSize().offset { IntOffset(0, settle.roundToInt()) }
            .graphicsLayer { val p = (settle / 1400f).coerceIn(0f, 0.12f); scaleX = 1f - p; scaleY = 1f - p }
            .clip(RoundedRectangle(if (settle > 1f) 28.dp else 0.dp)),
    ) {
        // Background + artwork: recorded so the glass buttons refract it.
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            when {
                blurred -> {
                    Image(art!!.asImageBitmap(), null, Modifier.fillMaxSize().blur(90.dp), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.52f)))
                }
                bgMode == "solid" -> Box(Modifier.fillMaxSize().background(Color(surface)))
                else -> FlowBackground(palette, c.bg, strength = (if (c.dark) 0.42f else 0.20f) * (if (mode == Mode.Main) 1f else 0.72f), animate = animatedBg && motion == "full") { levels.frame; levels.beat }
            }
            if (artShown > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = artShown }) {
                if (immersive && mode == Mode.Main) ImmersiveArt(s, tilt)
                if (wide && immersiveStyle && mode == Mode.Main) ImmersiveArtWide(s, tilt)
            }
        }
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            if (wide) WideLayout(s, fg, mode, dismissDrag, immersiveStyle)
            else AnimatedContent(mode, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) }, label = "mode") { m ->
                when (m) {
                    Mode.Main -> if (immersive) ImmersiveLayout(s, fg, if (onArt) Pearl else fg, dismissDrag) else CardLayout(s, fg, dismissDrag)
                    Mode.Lyrics -> SubLayout(s, fg, dismissDrag) { LyricsView(fg, Modifier.weight(1f)) }
                    Mode.Queue -> SubLayout(s, fg, dismissDrag) { QueueView(fg, Modifier.weight(1f)) }
                }
            }
        }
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
                drawRect(Brush.horizontalGradient(0f to Color.Black, 0.62f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            },
    ) {
            val bmp by NowPlaying.art.collectAsState()
            if (bmp != null) Image(bmp!!.asImageBitmap(), null, Modifier.fillMaxSize().depth(tilt), contentScale = ContentScale.Crop)
            else Artwork(s.thumbnail, Modifier.fillMaxSize(), RoundedRectangle(0.dp), hdSize = 1200)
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
                    drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.58f), 0.30f to Color.Transparent)) // the header stays readable on any cover
                    drawRect(Brush.verticalGradient(0f to Color.Black, 0.60f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        ) {
                val bmp by NowPlaying.art.collectAsState()
                if (bmp != null) Image(bmp!!.asImageBitmap(), null, Modifier.fillMaxSize().depth(tilt), contentScale = ContentScale.Crop)
                else Artwork(s.thumbnail, Modifier.fillMaxSize(), RoundedRectangle(0.dp), hdSize = 1200)
        }
    }
}

@Composable
private fun Handle(fg: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(34.dp, 3.dp).clip(Capsule()).background(fg.copy(alpha = 0.5f)).pressable({ Nav.playerOpen = false }))
    }
}

@Composable
private fun ImmersiveLayout(s: Song, fg: Color, head: Color, drag: Modifier) {
    val name by NowPlaying.queueName.collectAsState()
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxWidth().then(drag)) {
            Handle(head)
            Row(Modifier.padding(start = 22.dp, end = 18.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f)) {
                Text(tr("Sedang dimainkan", "Now playing"), style = M.t.footnote, color = head.copy(alpha = 0.8f))
                Text(
                    name.ifBlank { s.album?.title ?: s.artistText }, style = M.t.headline,
                    color = head, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
              }
              Spacer(Modifier.width(10.dp))
              SongVideoSwitch(s, head)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().then(drag).pointerInput(s.id) { swipeToSkip() }) {
            Visualizer(fg.copy(alpha = 0.55f), Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(44.dp).padding(horizontal = 24.dp).padding(bottom = 6.dp))
            if (videoOn()) VideoCard(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp))
            VideoNote(Color.White, Modifier.align(Alignment.TopCenter).padding(top = 14.dp))
        }
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TitleRow(s, fg)
            if (Prefs.lyricsPreviewInPlayer.value) LyricPreview(fg, { Nav.lyricsOpen = true })
            Scrubber(fg)
            Controls(fg, Modifier.padding(vertical = 4.dp))
            VolumeRow(fg)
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
    val scale by animateFloatAsState(if (playing) 1f else 0.92f, spring(dampingRatio = 0.9f, stiffness = 160f), label = "art")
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
        Box(Modifier.weight(1f).fillMaxWidth().then(drag).pointerInput(s.id) { swipeToSkip() }, contentAlignment = Alignment.Center) {
            val shown by animateFloatAsState(if (videoOn() && VideoMode.ready.collectAsState().value) 0f else 1f, tween(500), label = "art-card")
            if (videoOn()) VideoCard(Modifier.fillMaxSize().padding(vertical = 10.dp))
            else Visualizer(fg.copy(alpha = 0.5f), Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp))
            if (shown > 0f) Box(
                Modifier.graphicsLayer { alpha = shown }.padding(vertical = 40.dp).tiltCard(),
                contentAlignment = Alignment.Center,
            ) { Box(
                Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer { scaleX = scale; scaleY = scale }
                    .shadow(if (ambient) 60.dp else 36.dp, Round.l, ambientColor = if (ambient) Color(accent) else Color.Black, spotColor = if (ambient) Color(accent) else Color.Black)
                    .clip(Round.l).edge(Round.l),
            ) {
                val bmp by NowPlaying.art.collectAsState()
                if (bmp != null) Image(bmp!!.asImageBitmap(), null, Modifier.fillMaxSize().clip(Round.l), contentScale = ContentScale.Crop)
                else Artwork(s.thumbnail, Modifier.fillMaxSize(), Round.l, hdSize = 1200)
            } }
            VideoNote(Color.White, Modifier.align(Alignment.TopCenter))
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TitleRow(s, fg)
            if (Prefs.lyricsPreviewInPlayer.value) LyricPreview(fg, { Nav.lyricsOpen = true })
            Scrubber(fg)
            Controls(fg, big = 68.dp)
            VolumeRow(fg)
            BottomActions(fg, s, Mode.Main, cardStyle = true)
            Text(deviceName(ctx), style = M.t.footnote, color = fg.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp))
        }
    }
}

/** Lyrics or queue: compact header, content, slim controls. */
@Composable
private fun SubLayout(s: Song, fg: Color, drag: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxWidth().then(drag)) {
            Handle(fg)
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(s.thumbnail, Modifier.size(52.dp), Round.s, hdSize = 226)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = M.t.headline.copy(fontWeight = FontWeight.Medium), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.artistText, style = M.t.subhead, color = fg.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                LikeButton(s, fg)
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
private fun WideLayout(s: Song, fg: Color, mode: Mode, drag: Modifier, immersiveStyle: Boolean) {
    val name by NowPlaying.queueName.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val ambient by Prefs.ambientMode.flow.collectAsState()
    val accent by NowPlaying.accent.collectAsState()
    val ctx = LocalContext.current
    val cardStyle = !immersiveStyle
    val scale by animateFloatAsState(if (playing) 1f else 0.92f, spring(dampingRatio = 0.9f, stiffness = 160f), label = "art-wide")
    Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 8.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight().then(drag), contentAlignment = Alignment.Center) {
            when (mode) {
                Mode.Lyrics -> LyricsView(fg, contentPadding = PaddingValues(vertical = 80.dp))
                Mode.Queue -> QueueView(fg)
                // Immersive: the artwork is the background layer, this area only takes the gestures.
                Mode.Main -> if (videoOn()) VideoCard(Modifier.fillMaxSize().padding(vertical = 8.dp))
                else if (immersiveStyle) Spacer(Modifier.fillMaxSize().pointerInput(s.id) { swipeToSkip() })
                else Box(Modifier.fillMaxSize().pointerInput(s.id) { swipeToSkip() }, contentAlignment = Alignment.Center) {
                        val bmp by NowPlaying.art.collectAsState()
                        Box(
                            Modifier.fillMaxHeight(0.86f).aspectRatio(1f).graphicsLayer { scaleX = scale; scaleY = scale }
                                .shadow(if (ambient) 60.dp else 36.dp, Round.l, ambientColor = if (ambient) Color(accent) else Color.Black, spotColor = if (ambient) Color(accent) else Color.Black),
                        ) {
                            if (bmp != null) Image(bmp!!.asImageBitmap(), null, Modifier.fillMaxSize().clip(Round.l), contentScale = ContentScale.Crop)
                            else Artwork(s.thumbnail, Modifier.fillMaxSize(), Round.l, hdSize = 1200)
                        }
                }
            }
            if (mode == Mode.Main) {
                VideoNote(Color.White, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
                if (!videoOn()) Visualizer((if (immersiveStyle) Pearl else fg).copy(alpha = 0.6f), Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(34.dp))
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
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            ) {
                TitleRow(s, fg)
                if (mode != Mode.Lyrics && Prefs.lyricsPreviewInPlayer.value) LyricPreview(fg, { Nav.lyricsOpen = true })
                Scrubber(fg)
                Controls(fg, big = 60.dp)
                VolumeRow(fg)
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
private fun videoOn(): Boolean = VideoMode.state.collectAsState().value == VideoMode.State.On

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.swipeToSkip() {
    var dx = 0f
    detectHorizontalDragGestures(onDragEnd = {
        if (dx < -140) PlayerConn.next() else if (dx > 140) PlayerConn.prev()
        dx = 0f
    }) { _, d -> dx += d }
}

@Composable
private fun TitleRow(s: Song, fg: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.title, style = M.t.title1.copy(fontSize = 26.sp, lineHeight = 33.sp), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fadeOutEnd().basicMarqueeSafe())
            Text(s.artistText, style = M.t.headline.copy(fontWeight = FontWeight.Normal), color = fg.copy(alpha = 0.66f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pressable({ Nav.playerOpen = false; Actions.goArtist(s) }))
        }
        Spacer(Modifier.width(12.dp))
        LikeButton(s, fg)
        MoreButton(s, fg)
    }
}

/**
 * A title too long for the line dissolves at both ends instead of being cut off. It reaches a little further left than
 * its place, so a title at rest is not touched by the fade there ([basicMarqueeSafe] starts the words after that gap).
 */
private fun Modifier.fadeOutEnd(): Modifier = layout { m, cons ->
    val gap = 12.dp.roundToPx()
    val p = m.measure(cons.copy(minWidth = 0, maxWidth = cons.maxWidth + gap))
    layout((p.width - gap).coerceAtLeast(0), p.height) { p.place(-gap, 0) }
}.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val w = 28.dp.toPx(); val g = 12.dp.toPx()
    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = g),
        size = androidx.compose.ui.geometry.Size(g, size.height), blendMode = BlendMode.DstIn)
    drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - w, endX = size.width),
        topLeft = androidx.compose.ui.geometry.Offset(size.width - w, 0f), blendMode = BlendMode.DstIn)
}

private fun Modifier.basicMarqueeSafe(): Modifier = this.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2500).padding(start = 12.dp)

@Composable
private fun LikeButton(s: Song, fg: Color) {
    val lib by Library.data.collectAsState()
    val liked = lib.likedAt.containsKey(s.id)
    Box(Modifier.size(44.dp).clip(CircleShape).pressable({ Library.toggleLike(s) }), contentAlignment = Alignment.Center) {
        Icon(painterResource(if (liked) R.drawable.io_heart else R.drawable.ic_heart), tr("Suka", "Like"), tint = if (liked) M.c.love else fg.copy(alpha = 0.9f), modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun MoreButton(s: Song, fg: Color) {
    var bounds by remember { mutableStateOf<Rect?>(null) }
    Box(
        Modifier.size(44.dp).onGloballyPositioned { bounds = it.boundsInRoot() }.clip(CircleShape).pressable({ playerMenu(s, bounds) }),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(R.drawable.ic_ellipsis), tr("Lagi", "More"), tint = fg.copy(alpha = 0.9f), modifier = Modifier.size(22.dp)) }
}

@Composable
private fun BottomActions(text: Color, s: Song, mode: Mode, cardStyle: Boolean = false) {
    val fg = text.copy(alpha = 0.72f)
    Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(0.7.dp).background(text.copy(alpha = 0.12f)))
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
        SmallIcon(R.drawable.ic_message_square_quote, fg, active = mode == Mode.Lyrics, fg = text) {
            Nav.queueOpen = false; Nav.lyricsOpen = !Nav.lyricsOpen
        }
        if (cardStyle) SmallIcon(R.drawable.ic_cast, fg, fg = fg) { openOutputSwitcherFromCompose() }
        SmallIcon(R.drawable.ic_list_music, fg, active = mode == Mode.Queue, fg = text) { Nav.lyricsOpen = false; Nav.queueOpen = !Nav.queueOpen }
        if (!cardStyle) {
            SmallIcon(R.drawable.ic_share, fg, fg = fg) { Actions.shareSong(s) }
            SmallIcon(R.drawable.ic_moon, fg, active = NowPlaying.sleepAt.collectAsState().value > 0, fg = text) { Actions.sleepTimer() }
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
