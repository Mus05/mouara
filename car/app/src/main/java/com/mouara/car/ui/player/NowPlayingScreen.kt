package com.mouara.car.ui.player

import android.view.SurfaceView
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.car.R
import com.mouara.car.core.Prefs
import com.mouara.car.core.tr
import com.mouara.car.data.Library
import com.mouara.car.lyrics.LyricsRepo
import com.mouara.car.lyrics.allLyricsProviders
import com.mouara.car.playback.AudioFx
import com.mouara.car.playback.NowPlaying
import com.mouara.car.playback.PlaybackService
import com.mouara.car.playback.PlayerConn
import com.mouara.car.ui.components.Actions
import com.mouara.car.ui.components.Artwork
import com.mouara.car.ui.components.MenuDivider
import com.mouara.car.ui.components.MenuHeader
import com.mouara.car.ui.components.MenuItem
import com.mouara.car.ui.components.MenuQuickActions
import com.mouara.car.ui.components.MenuSection
import com.mouara.car.ui.components.Overlay
import com.mouara.car.ui.components.QuickAction
import com.mouara.car.ui.components.SheetTitle
import com.mouara.car.ui.components.pressable
import com.mouara.car.ui.glass.GlassIconButton
import com.mouara.car.ui.glass.LocalBackdrop
import com.mouara.car.ui.nav.Nav
import com.mouara.car.ui.nav.Route
import com.mouara.car.ui.theme.M
import com.mouara.car.yt.Song
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
    val video by NowPlaying.video.collectAsState()
    val ambient by Prefs.ambientMode.flow.collectAsState()
    val conf = LocalConfiguration.current
    val wide = conf.screenWidthDp > conf.screenHeightDp && conf.screenWidthDp >= 560
    val mode = when { Nav.queueOpen -> Mode.Queue; Nav.lyricsOpen -> Mode.Lyrics; else -> Mode.Main }
    val immersiveStyle = style == "immersive"
    val immersive = immersiveStyle && !wide
    // Dark text on light artwork (immersive/flow), white text everywhere else.
    val fg = if (lightArt && bgMode != "blur" && mode == Mode.Main && immersive) Color(0xFF121214) else Color.White
    val view = LocalView.current
    DisposableEffect(ambient) { view.keepScreenOn = ambient; onDispose { view.keepScreenOn = false } }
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
            .clip(RoundedRectangle(if (settle > 1f) 36.dp else 0.dp)),
    ) {
        // Background + artwork: recorded so the glass buttons refract it.
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            when {
                bgMode == "blur" && art != null && android.os.Build.VERSION.SDK_INT >= 31 -> {
                    Image(art!!.asImageBitmap(), null, Modifier.fillMaxSize().blur(90.dp), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f)))
                }
                bgMode == "solid" -> Box(Modifier.fillMaxSize().background(Color(surface)))
                else -> {
                    FlowBackground(palette, Color(surface), animate = animatedBg && motion == "full")
                    if (!lightArt || !immersive) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.22f)))
                }
            }
            if (immersive && mode == Mode.Main) ImmersiveArt(s, video)
            if (wide && immersiveStyle && mode == Mode.Main) ImmersiveArtWide(s, video)
        }
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            if (wide) WideLayout(s, fg, mode, dismissDrag, immersiveStyle)
            else AnimatedContent(mode, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) }, label = "mode") { m ->
                when (m) {
                    Mode.Main -> if (immersive) ImmersiveLayout(s, fg, dismissDrag) else CardLayout(s, fg, video, dismissDrag)
                    Mode.Lyrics -> SubLayout(s, fg, dismissDrag) { LyricsView(fg, Modifier.weight(1f)) }
                    Mode.Queue -> SubLayout(s, fg, dismissDrag) { QueueView(fg, Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Landscape counterpart of [ImmersiveArt]: the artwork fills the left edge top to bottom and fades out to the right. */
@Composable
private fun ImmersiveArtWide(s: Song, video: Boolean) {
    Box(
        Modifier.fillMaxHeight().aspectRatio(1.12f)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.horizontalGradient(0f to Color.Black, 0.62f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            },
    ) {
        if (video) VideoSurface(Modifier.fillMaxSize())
        else {
            val bmp by NowPlaying.art.collectAsState()
            if (bmp != null) Image(bmp!!.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Artwork(s.thumbnail, Modifier.fillMaxSize(), RoundedRectangle(0.dp), hdSize = 1200)
        }
    }
}

/** Full-bleed artwork (or the music video) fading into the flowing background. */
@Composable
private fun ImmersiveArt(s: Song, video: Boolean) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val h = maxWidth * 1.08f
        Box(
            Modifier.fillMaxWidth().height(h)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0f to Color.Black, 0.62f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        ) {
            if (video) VideoSurface(Modifier.fillMaxSize())
            else {
                val bmp by NowPlaying.art.collectAsState()
                if (bmp != null) Image(bmp!!.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Artwork(s.thumbnail, Modifier.fillMaxSize(), RoundedRectangle(0.dp), hdSize = 1200)
            }
        }
    }
}

@Composable
fun VideoSurface(modifier: Modifier = Modifier) {
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx -> SurfaceView(ctx).also { PlayerConn.attachSurface(it) } },
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            onRelease = { PlayerConn.detachSurface(it) },
        )
    }
}

@Composable
private fun Handle(fg: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(40.dp, 5.dp).clip(Capsule()).background(fg.copy(alpha = 0.45f)).pressable({ Nav.playerOpen = false }))
    }
}

@Composable
private fun ImmersiveLayout(s: Song, fg: Color, drag: Modifier) {
    val name by NowPlaying.queueName.collectAsState()
    val video by NowPlaying.video.collectAsState()
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxWidth().then(drag)) {
            Handle(Color.White)
            Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp)) {
                Text(tr("Sedang dimainkan", "Now playing"), style = M.t.callout.copy(fontWeight = FontWeight.Medium), color = Color.White,
                    modifier = Modifier.graphicsLayer { shadowElevation = 0f })
                Text(
                    name.ifBlank { s.album?.title ?: s.artistText }, style = M.t.title2.copy(fontStyle = FontStyle.Italic, fontWeight = FontWeight.ExtraBold),
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.weight(1f).fillMaxWidth().then(drag).pointerInput(s.id) { swipeToSkip() })
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (s.isVideo) AudioVideoSwitch(video, fg, { PlayerConn.setVideo(it) }, Modifier.align(Alignment.CenterHorizontally))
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
private fun CardLayout(s: Song, fg: Color, video: Boolean, drag: Modifier) {
    val name by NowPlaying.queueName.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val ambient by Prefs.ambientMode.flow.collectAsState()
    val accent by NowPlaying.accent.collectAsState()
    val ctx = LocalContext.current
    val scale by animateFloatAsState(if (playing || video) 1f else 0.86f, spring(dampingRatio = 0.62f, stiffness = 300f), label = "art")
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 26.dp)) {
        Column(Modifier.fillMaxWidth().then(drag), horizontalAlignment = Alignment.CenterHorizontally) {
            Handle(fg)
            Text(
                if (name.isNotBlank()) tr("Dimainkan dari ", "Playing from ") + name else tr("Sedang dimainkan", "Now playing"),
                style = M.t.footnote.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth().then(drag).pointerInput(s.id) { swipeToSkip() }, contentAlignment = Alignment.Center) {
            if (video) VideoSurface(Modifier.fillMaxWidth().clip(RoundedRectangle(14.dp)))
            else Box(
                Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer { scaleX = scale; scaleY = scale }
                    .shadow(if (ambient) 60.dp else 30.dp, RoundedRectangle(14.dp), ambientColor = if (ambient) Color(accent) else Color.Black, spotColor = if (ambient) Color(accent) else Color.Black),
            ) {
                val bmp by NowPlaying.art.collectAsState()
                if (bmp != null) Image(bmp!!.asImageBitmap(), null, Modifier.fillMaxSize().clip(RoundedRectangle(14.dp)), contentScale = ContentScale.Crop)
                else Artwork(s.thumbnail, Modifier.fillMaxSize(), RoundedRectangle(14.dp), hdSize = 1200)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (s.isVideo) AudioVideoSwitch(video, fg, { PlayerConn.setVideo(it) }, Modifier.align(Alignment.CenterHorizontally))
            TitleRow(s, fg)
            if (Prefs.lyricsPreviewInPlayer.value) LyricPreview(fg, { Nav.lyricsOpen = true })
            Scrubber(fg)
            Controls(fg, showSideButtons = false, big = 70.dp)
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
                Artwork(s.thumbnail, Modifier.size(56.dp).shadow(10.dp, RoundedRectangle(9.dp)), RoundedRectangle(9.dp), hdSize = 226)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = M.t.headline.copy(fontWeight = FontWeight.Bold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
 * lyric preview setting, audio/video switch, volume, all actions), with the artwork, lyrics or queue on the left.
 */
@Composable
private fun WideLayout(s: Song, fg: Color, mode: Mode, drag: Modifier, immersiveStyle: Boolean) {
    val video by NowPlaying.video.collectAsState()
    val name by NowPlaying.queueName.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val ambient by Prefs.ambientMode.flow.collectAsState()
    val accent by NowPlaying.accent.collectAsState()
    val ctx = LocalContext.current
    val cardStyle = !immersiveStyle
    val scale by animateFloatAsState(if (playing || video) 1f else 0.86f, spring(dampingRatio = 0.62f, stiffness = 300f), label = "art-wide")
    Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 14.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight().then(drag), contentAlignment = Alignment.Center) {
            when (mode) {
                Mode.Lyrics -> LyricsView(fg, contentPadding = PaddingValues(vertical = 80.dp))
                Mode.Queue -> QueueView(fg)
                // Immersive: the artwork is the background layer, this area only takes the gestures.
                Mode.Main -> if (immersiveStyle) Spacer(Modifier.fillMaxSize().pointerInput(s.id) { swipeToSkip() })
                else Box(Modifier.fillMaxSize().pointerInput(s.id) { swipeToSkip() }, contentAlignment = Alignment.Center) {
                    if (video) VideoSurface(Modifier.fillMaxWidth().clip(RoundedRectangle(16.dp)))
                    else {
                        val bmp by NowPlaying.art.collectAsState()
                        Box(
                            Modifier.fillMaxHeight(0.86f).aspectRatio(1f).graphicsLayer { scaleX = scale; scaleY = scale }
                                .shadow(if (ambient) 60.dp else 30.dp, RoundedRectangle(16.dp), ambientColor = if (ambient) Color(accent) else Color.Black, spotColor = if (ambient) Color(accent) else Color.Black),
                        ) {
                            if (bmp != null) Image(bmp!!.asImageBitmap(), null, Modifier.fillMaxSize().clip(RoundedRectangle(16.dp)), contentScale = ContentScale.Crop)
                            else Artwork(s.thumbnail, Modifier.fillMaxSize(), RoundedRectangle(16.dp), hdSize = 1200)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(28.dp))
        Column(Modifier.weight(1f).fillMaxHeight().widthIn(max = 520.dp)) {
            // Car: a real close button instead of the phone's drag handle.
            Row(Modifier.fillMaxWidth().then(drag), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(R.drawable.ic_chevron_down, { Nav.playerOpen = false }, size = 56.dp, iconSize = 28.dp, tint = fg, surface = fg.copy(alpha = 0.10f))
                Spacer(Modifier.width(12.dp))
                Text(
                    if (cardStyle) (if (name.isNotBlank()) tr("Dimainkan dari ", "Playing from ") + name else tr("Sedang dimainkan", "Now playing"))
                    else tr("Sedang dimainkan", "Now playing") + " · " + name.ifBlank { s.album?.title ?: s.artistText },
                    style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold), color = fg.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            // Short screens: the controls scroll rather than get cut off.
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            ) {
                if (s.isVideo) AudioVideoSwitch(video, fg, { PlayerConn.setVideo(it) }, Modifier.align(Alignment.CenterHorizontally))
                TitleRow(s, fg)
                if (mode != Mode.Lyrics && Prefs.lyricsPreviewInPlayer.value) LyricPreview(fg, { Nav.lyricsOpen = true })
                Scrubber(fg)
                if (cardStyle && mode == Mode.Main) Controls(fg, showSideButtons = false, big = 88.dp) else Controls(fg, big = 80.dp)
                VolumeRow(fg)
                BottomActions(fg, s, mode, cardStyle = cardStyle && mode == Mode.Main)
                if (cardStyle && mode == Mode.Main) Text(
                    deviceName(ctx), style = M.t.footnote, color = fg.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 4.dp),
                )
            }
        }
    }
}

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
            Text(s.title, style = M.t.title2.copy(fontWeight = FontWeight.ExtraBold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.basicMarqueeSafe())
            Text(s.artistText, style = M.t.title3.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = 0.68f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pressable({ Nav.playerOpen = false; Actions.goArtist(s) }))
        }
        LikeButton(s, fg)
        Spacer(Modifier.width(10.dp))
        MoreButton(s, fg)
    }
}

private fun Modifier.basicMarqueeSafe(): Modifier = this.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2500)

@Composable
private fun LikeButton(s: Song, fg: Color) {
    val lib by Library.data.collectAsState()
    val liked = lib.likedAt.containsKey(s.id)
    GlassIconButton(
        if (liked) R.drawable.io_heart else R.drawable.ic_heart, { Library.toggleLike(s) },
        size = 56.dp, iconSize = 25.dp, tint = if (liked) Color(0xFFFF375F) else fg, surface = fg.copy(alpha = 0.10f),
    )
}

@Composable
private fun MoreButton(s: Song, fg: Color) {
    var bounds by remember { mutableStateOf<Rect?>(null) }
    GlassIconButton(
        R.drawable.ic_ellipsis_vertical, { playerMenu(s, bounds) }, size = 56.dp, iconSize = 25.dp, tint = fg, surface = fg.copy(alpha = 0.10f),
        modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() },
    )
}

@Composable
private fun BottomActions(fg: Color, s: Song, mode: Mode, cardStyle: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
        SmallIcon(R.drawable.ic_message_square_quote, fg, active = mode == Mode.Lyrics, fg = fg) {
            Nav.queueOpen = false; Nav.lyricsOpen = !Nav.lyricsOpen
        }
        if (cardStyle) SmallIcon(R.drawable.ic_cast, fg, fg = fg) { openOutputSwitcherFromCompose() }
        SmallIcon(R.drawable.ic_list_music, fg, active = mode == Mode.Queue, fg = fg) { Nav.lyricsOpen = false; Nav.queueOpen = !Nav.queueOpen }
        if (!cardStyle) {
            SmallIcon(R.drawable.ic_share, fg, fg = fg) { Actions.shareSong(s) }
            SmallIcon(R.drawable.ic_moon, fg, active = NowPlaying.sleepAt.collectAsState().value > 0, fg = fg) { Actions.sleepTimer() }
        }
    }
}

private fun openOutputSwitcherFromCompose() = openOutputSwitcher(com.mouara.car.App.ctx)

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
        MenuItem(tr("Tulis ke tag NFC", "Write to NFC tag"), R.drawable.ic_nfc) { dismiss(); Actions.writeNfc(com.mouara.car.nfc.NfcTags.WriteJob(song.title, song.artistText, com.mouara.car.nfc.NfcTags.songLink(song.id))) }
    }
    MenuItem(tr("Buat poster", "Make poster"), R.drawable.ic_image) { dismiss(); Actions.makePoster(song) }
    if (!song.isLocal) MenuItem(tr("Kongsi saat ini", "Share this moment"), R.drawable.ic_users) {
        dismiss(); Actions.share("${song.title} — ${song.artistText}\n${Actions.link(song)}&t=${NowPlaying.position.value / 1000}s")
    }
    MenuSection(tr("Bunyi", "Sound"))
    MenuItem("Equalizer", R.drawable.ic_sliders_horizontal) { dismiss(); Nav.playerOpen = false; Nav.push(Route.Equalizer) }
    MenuItem(tr("Gaya bunyi", "Sound style"), R.drawable.ic_sparkles, value = AudioFx.styleLabel(style)) { dismiss(); Actions.soundStyle() }
    MenuItem(tr("Tempo dan pic", "Tempo and pitch"), R.drawable.ic_gauge, value = "%.1f×".format(speed)) { dismiss(); Actions.tempoPitch() }
    MenuItem(tr("Mod ambien", "Ambient mode"), R.drawable.ic_moon, value = if (ambient) tr("Hidup", "On") else null) { Prefs.ambientMode.value = !ambient }
    MenuItem(tr("Equalizer sistem", "System equalizer"), R.drawable.ic_chart_column) { dismiss(); Actions.systemEqualizer() }
    MenuDivider()
    MenuItem(tr("Sumber lirik", "Lyrics source"), R.drawable.ic_message_square_text) { dismiss(); lyricsSourceSheet(song) }
    if (!song.isLocal) MenuItem(tr("Muat turun", "Download"), R.drawable.ic_download, value = if (Library.isDownloaded(song.id)) "✓" else null) {
        dismiss(); PlaybackService.instance?.download(song); Overlay.toast(tr("Memuat turun…", "Downloading…"))
    }
    Spacer(Modifier.height(4.dp))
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
