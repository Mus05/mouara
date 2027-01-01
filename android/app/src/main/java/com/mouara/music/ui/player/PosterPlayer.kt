package com.mouara.music.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.VideoMode
import com.mouara.music.ui.alive.PlayPauseIcon
import com.mouara.music.ui.alive.SlideIn
import com.mouara.music.ui.alive.Spinner
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.poster
import com.mouara.music.yt.Song
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/*
 * The player of 6.0, as on the PC: a poster. The cover fills the screen; the title stands below it in letters as large as the room
 * allows, or the words of the song while they are read. What one touches lies bare at the foot, the rest in a pill of glass.
 */

private val Edge = 24.dp
internal enum class Sheet { Title, Words, Queue }

@Composable
internal fun PosterLayout(s: Song, fg: Color, sheet: Sheet, drag: Modifier, onClose: () -> Unit) {
    val name by NowPlaying.queueName.collectAsState(); val badge by NowPlaying.badge.collectAsState(); val cover = LocalCover.current
    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        val w = maxWidth.value; val h = maxHeight.value; val low = h < 700f
        Column(Modifier.fillMaxSize()) {
            // The way back, and where the music comes from.
            Row(Modifier.fillMaxWidth().then(drag).padding(start = 18.dp, end = 18.dp, top = 8.dp).graphicsLayer { alpha = cover.awake() }, verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(R.drawable.ic_chevron_down, onClose, size = 44.dp, iconSize = 20.dp, tint = fg, surface = fg.copy(alpha = 0.06f), contentDescription = tr("Tutup pemain", "Close the player")); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Dimainkan dari", "Playing from"), style = M.t.caption.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = 0.84f), maxLines = 1)
                    Text(name.ifBlank { s.album?.title ?: s.artistText }, style = M.t.callout.copy(fontWeight = FontWeight.Bold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (badge.isNotBlank() && Prefs.showCodec.now()) Row(Modifier.padding(start = 12.dp).height(30.dp).clip(Capsule()).background(Color.Black.copy(alpha = 0.22f)).background(fg.copy(alpha = 0.12f)).pressable({ qualitySheet() }).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (superbOn()) Icon(painterResource(R.drawable.ic_gem), null, tint = fg, modifier = Modifier.padding(end = 5.dp).size(11.dp))
                    Text(badge, style = M.t.caption, color = fg.copy(alpha = 0.92f), maxLines = 1)
                }
            }
            AnimatedContent(
                sheet, Modifier.weight(1f).fillMaxWidth(), label = "poster",
                transitionSpec = { (fadeIn(tween(360, 90)) + slideInVertically(spring(0.86f, 220f)) { it / 16 }) togetherWith fadeOut(tween(150)) },
            ) { at -> when (at) {
                Sheet.Title -> Column(Modifier.fillMaxSize()) {
                    // The cover itself: pulled, swiped and tapped here.
                    Box(Modifier.weight(1f).fillMaxWidth().then(drag).pointerInput(s.id) { cover.swipe.listen(this) }.coverTaps(cover.taps, s, cover.open)) {
                        if (videoOn()) VideoCard(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp))
                        else Visualizer(fg.copy(alpha = 0.7f), Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(40.dp).padding(horizontal = Edge), ring = Modifier.align(Alignment.Center).fillMaxSize())
                        VideoNote(Color.White, Modifier.align(Alignment.TopCenter).padding(top = 14.dp))
                        NextHint(fg, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
                        BigHearts(cover.taps)
                    }
                    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = cover.awake() }.padding(horizontal = Edge)) {
                        SlideIn(s, Fx.on(Fx.titleSlide), Modifier.fillMaxWidth(), { it.id }) { x ->
                            // As large as it can be and still stand in two lines, or three when it is long.
                            val most = (w * 0.145f).coerceIn(38f, 76f) * if (low) 0.8f else 1f; val n = x.title.length; val word = x.title.split(' ').maxOf { it.length }
                            val size = minOf(most * when { n <= 18 -> 1f; n <= 32 -> 0.80f; n <= 54 -> 0.62f; else -> 0.48f }, (w - 48f) / (word * 0.56f).coerceAtLeast(1f)).coerceAtLeast(24f)
                            Text(x.title, style = poster(size), color = fg, maxLines = if (n <= 32) 2 else 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().offset(x = (-size * 0.05f).dp))
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { Text(s.artistText, style = poster(21f, 600), color = fg.copy(alpha = 0.66f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.pressable({ Nav.playerOpen = false; Actions.goArtist(s) })) }
                            Spacer(Modifier.width(12.dp)); LikeButton(s, fg); Spacer(Modifier.width(9.dp)); MoreButton(s, fg)
                        }
                        if (Prefs.lyricsPreviewInPlayer.now()) Box(Modifier.padding(top = 8.dp)) { LyricPreview(fg, { Nav.lyricsOpen = true }) }
                        com.mouara.music.ui.geng.JamStrip(fg)
                        LiveChips(fg, Modifier.padding(top = 8.dp))
                    }
                }
                Sheet.Words -> LyricsView(fg, Modifier.fillMaxSize().padding(top = 8.dp), contentPadding = PaddingValues(top = 70.dp, bottom = (h * 0.3f).dp))
                Sheet.Queue -> {
                    val shape = RoundedRectangle(34.dp)
                    Box(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp).glass(shape, tint = Color(0xFF0A0C10).copy(alpha = 0.46f), blur = 24.dp, lens = 22.dp, lensAmount = 40.dp).clip(shape).padding(top = 10.dp)) { QueueView(fg, Modifier.fillMaxSize()) }
                }
            } }
            // The foot rises as the player opens.
            Column(Modifier.fillMaxWidth().graphicsLayer { alpha = cover.awake(); translationY = (1f - PlayerOpen.p.value).coerceIn(0f, 1f) * 60.dp.toPx() }.padding(horizontal = Edge).padding(bottom = if (low) 8.dp else 14.dp)) {
                if (sheet != Sheet.Title) Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = poster(20f, 600), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.artistText, style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = 0.80f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.pressable({ Nav.playerOpen = false; Actions.goArtist(s) }))
                    }
                    Spacer(Modifier.width(12.dp)); LikeButton(s, fg); Spacer(Modifier.width(9.dp)); MoreButton(s, fg)
                }
                Spacer(Modifier.height(if (low) 6.dp else 12.dp))
                Scrubber(fg, inline = true)
                Buttons(fg, Modifier.padding(vertical = if (low) 2.dp else 8.dp))
                if (Fx.showVolume.now() && !low) { PlainVolume(fg); Spacer(Modifier.height(12.dp)) }
                Tools(s, fg, sheet)
            }
        }
    }
}

/** Lying on its side: the player of the PC. The title or the words at the left, the foot over the whole width, the queue as a pane of glass at the right. */
@Composable
internal fun PosterWide(s: Song, fg: Color, sheet: Sheet, drag: Modifier, onClose: () -> Unit) {
    val name by NowPlaying.queueName.collectAsState(); val lyrics by NowPlaying.lyrics.collectAsState(); val loading by NowPlaying.lyricsLoading.collectAsState(); val badge by NowPlaying.badge.collectAsState(); val cover = LocalCover.current
    val video = videoOn(); val words = sheet == Sheet.Words
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal))) {
        val w = maxWidth; val h = maxHeight; val low = h < 640.dp; val foot = if (low) 112.dp else 138.dp; val head = if (low) 76.dp else 106.dp; val edge = if (low) 38.dp else 47.dp
        // The cover itself is pulled, swiped and tapped here.
        Box(Modifier.align(Alignment.CenterEnd).width(w * 0.46f).height(h - head - foot).then(drag).pointerInput(s.id) { cover.swipe.listen(this) }.coverTaps(cover.taps, s, cover.open)) {
            if (video && sheet != Sheet.Queue) VideoCard(Modifier.fillMaxSize().padding(end = edge, bottom = 8.dp)) else Visualizer(fg.copy(alpha = 0.7f), Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(44.dp).padding(end = edge), ring = Modifier.align(Alignment.Center).fillMaxSize())
            VideoNote(Color.White, Modifier.align(Alignment.TopCenter).padding(top = 10.dp)); BigHearts(cover.taps); NextHint(fg, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
        }
        AnimatedContent(
            words, Modifier.align(Alignment.TopStart).padding(top = head).width(w * 0.54f).height(h - head - foot), label = "left",
            transitionSpec = { (fadeIn(tween(420, 120)) + slideInVertically(spring(0.86f, 200f)) { it / 14 }) togetherWith fadeOut(tween(160)) },
        ) { sung ->
            if (sung) LyricsView(fg, Modifier.fillMaxSize().padding(start = edge - 28.dp), contentPadding = PaddingValues(top = (h - head - foot) * 0.26f, bottom = (h - head - foot) * 0.5f))
            else Column(Modifier.fillMaxSize().then(drag).padding(start = edge), verticalArrangement = Arrangement.Center) {
                SlideIn(s, Fx.on(Fx.titleSlide), Modifier.fillMaxWidth(), { it.id }) { x -> Column(Modifier.fillMaxWidth()) {
                    // As large as it can be and still stand in two or three lines.
                    val most = (h.value * 0.112f).coerceIn(44f, 118f); val n = x.title.length; val size = most * when { n <= 22 -> 1f; n <= 36 -> 0.82f; n <= 60 -> 0.64f; else -> 0.5f }
                    Text(x.title, style = poster(size), color = fg, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.offset(x = (-size * 0.05f).dp))
                    Text(x.artistText, style = poster(if (low) 22f else 26f, 600), color = fg.copy(alpha = 0.60f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (low) 12.dp else 22.dp).pressable({ Nav.playerOpen = false; Actions.goArtist(x) }))
                } }
                Spacer(Modifier.height(if (low) 14.dp else 22.dp))
                if (lyrics != null) { if (Prefs.lyricsPreviewInPlayer.now()) LyricPreview(fg, { Nav.lyricsOpen = true }, Modifier.widthIn(max = 560.dp)) }
                else if (!loading) Row(verticalAlignment = Alignment.CenterVertically) { Text(tr("Belum ada lirik untuk lagu ini.", "No lyrics for this song yet."), style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = 0.84f)); Spacer(Modifier.width(12.dp)); com.mouara.music.ui.screens.SmallPill(tr("Cari lirik", "Find lyrics")) { lyricsToolsSheet(s) } }
                Column(Modifier.padding(top = 12.dp).widthIn(max = 560.dp)) { com.mouara.music.ui.geng.JamStrip(fg); LiveChips(fg) }
            }
        }
        // The way back, and where the music comes from.
        Row(Modifier.align(Alignment.TopStart).then(drag).padding(start = edge, top = if (low) 18.dp else 32.dp).graphicsLayer { alpha = cover.awake() }, verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(R.drawable.ic_chevron_down, onClose, size = 44.dp, iconSize = 19.dp, tint = fg, surface = fg.copy(alpha = 0.06f), contentDescription = tr("Tutup pemain", "Close the player")); Spacer(Modifier.width(13.dp))
            Column(Modifier.widthIn(max = 320.dp)) {
                Text(tr("Dimainkan dari", "Playing from"), style = M.t.caption2.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = 0.84f))
                Text(name.ifBlank { s.album?.title ?: s.artistText }, style = M.t.footnote.copy(fontWeight = FontWeight.Bold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (badge.isNotBlank() && Prefs.showCodec.now()) Row(Modifier.padding(start = 16.dp).height(28.dp).clip(Capsule()).background(fg.copy(alpha = 0.10f)).pressable({ qualitySheet() }).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { Text(badge, style = M.t.caption2, color = fg.copy(alpha = 0.84f)) }
        }
        // The foot: the song, the buttons, a pane with the rest, and under them the time from one side to the other.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = edge).padding(bottom = if (low) 12.dp else 29.dp).graphicsLayer { alpha = cover.awake(); translationY = (1f - PlayerOpen.p.value).coerceIn(0f, 1f) * 60.dp.toPx() }) {
            Row(Modifier.fillMaxWidth().height(58.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    SlideIn(s, Fx.on(Fx.titleSlide), Modifier.weight(1f, fill = false), { it.id }) { x -> Column {
                        Text(x.title, style = poster(21f, 600), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(x.artistText, style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = 0.84f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.pressable({ Nav.playerOpen = false; Actions.goArtist(x) }))
                    } }
                    Spacer(Modifier.width(18.dp)); LikeButton(s, fg); Spacer(Modifier.width(9.dp)); MoreButton(s, fg); Spacer(Modifier.width(12.dp))
                }
                Buttons(fg, Modifier.width(if (Fx.jumpButtons.now()) 380.dp else 306.dp), wide = true)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { Tools(s, fg, sheet, Modifier.widthIn(max = 384.dp), wide = true) }
            }
            Spacer(Modifier.height(if (low) 2.dp else 10.dp))
            Scrubber(fg, inline = true, tall = 28.dp, line = 5.5.dp)
        }
        AnimatedVisibility(
            sheet == Sheet.Queue, Modifier.align(Alignment.TopEnd).padding(top = if (low) 16.dp else 70.dp, end = 20.dp),
            enter = fadeIn(tween(200)) + slideInHorizontally(spring(0.80f, 280f)) { it / 3 }, exit = fadeOut(tween(140)) + slideOutHorizontally(tween(200)) { it / 4 },
        ) {
            val shape = RoundedRectangle(34.dp)
            Box(Modifier.width(400.dp).height(h - foot - (if (low) 16.dp else 70.dp) - 4.dp).glass(shape, tint = Color(0xFF0A0C10).copy(alpha = 0.46f), blur = 26.dp, lens = 22.dp, lensAmount = 40.dp).clip(shape).padding(top = 12.dp)) { QueueView(fg, onClose = { Nav.queueOpen = false }) }
        }
    }
}

/** Bare signs, no circles round them. */
@Composable
private fun Buttons(fg: Color, modifier: Modifier, wide: Boolean = false) {
    val playing by NowPlaying.playing.collectAsState(); val buffering by NowPlaying.buffering.collectAsState(); val shuffle by PlayerConn.shuffle.collectAsState(); val repeat by PlayerConn.repeat.collectAsState()
    val c = M.c; val large = if (Fx.bigControls.now()) 1.2f else 1f; val soft = fg.copy(alpha = 0.66f); val jumps = Fx.jumpButtons.now()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Bare(R.drawable.ic_shuffle, if (shuffle) c.accent else soft, 20.dp, tr("Rawak", "Shuffle"), spin = 180f, box = 44.dp) { PlayerConn.toggleShuffle() }
        if (jumps) JumpButton(-1, fg)
        Bare(R.drawable.io_play_back, fg, (if (wide) 31.dp else 36.dp) * large, tr("Lagu sebelum", "Previous song"), push = -1, box = 60.dp) { PlayerConn.prev() }
        Box(Modifier.size(if (wide) 64.dp else 74.dp).pressable({ Haptic.tap(); PlayerConn.toggle() }), contentAlignment = Alignment.Center) { if (buffering && !playing) Spinner(fg, 38.dp, 3.dp) else PlayPauseIcon(playing, fg, (if (wide) 39.dp else 46.dp) * large, 2f) }
        Bare(R.drawable.io_play_forward, fg, (if (wide) 31.dp else 36.dp) * large, tr("Lagu seterusnya", "Next song"), push = 1, box = 60.dp) { PlayerConn.next() }
        if (jumps) JumpButton(1, fg)
        Bare(if (repeat == 2) R.drawable.ic_repeat_1 else R.drawable.ic_repeat, if (repeat != 0) c.accent else soft, 20.dp, tr("Ulang", "Repeat"), spin = 360f, box = 44.dp) { PlayerConn.cycleRepeat() }
    }
}

/** A sign without a surface. Shuffle and repeat turn when touched, previous and next push the way they point. */
@Composable
internal fun Bare(icon: Int, tint: Color, size: Dp, label: String, modifier: Modifier = Modifier, spin: Float = 0f, push: Int = 0, box: Dp = 44.dp, onClick: () -> Unit) {
    val scope = rememberCoroutineScope(); val turn = remember { androidx.compose.animation.core.Animatable(0f) }
    Box(modifier.size(box).clip(CircleShape).pressable({
        Haptic.tap()
        if (spin != 0f && Fx.live(Fx.iconMorph)) scope.launch { turn.snapTo(-spin); turn.animateTo(0f, spring(0.72f, 180f)) }
        if (push != 0 && Fx.live(Fx.nudge)) scope.launch { turn.snapTo(push * 9f); turn.animateTo(0f, spring(0.38f, 420f)) }
        onClick()
    }), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, tint = tint, modifier = Modifier.size(size).graphicsLayer { if (push != 0) translationX = turn.value.dp.toPx() else if (spin == 180f) rotationX = turn.value else rotationZ = turn.value })
    }
}

/** The rest of the buttons in one pill of glass, in the order of the PC. */
@Composable
private fun Tools(s: Song, fg: Color, sheet: Sheet, modifier: Modifier = Modifier, wide: Boolean = false) {
    val c = M.c; val sleeping = NowPlaying.sleepAt.collectAsState().value > 0 || NowPlaying.sleepSongs.collectAsState().value > 0; val video by VideoMode.wanted.collectAsState(); val looking = VideoMode.state.collectAsState().value == VideoMode.State.Looking; val ctx = LocalContext.current
    Row(modifier.fillMaxWidth().height(if (wide) 48.dp else 54.dp).glass(Capsule(), tint = Color(0xFF0A0C10).copy(alpha = 0.22f), blur = 9.dp, lens = 18.dp, lensAmount = 30.dp).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        val size = if (wide) 17.dp else 20.dp; val box = if (wide) 38.dp else 44.dp
        fun on(x: Boolean) = if (x) c.accent else fg
        Bare(R.drawable.ic_list_music, on(sheet == Sheet.Queue), size, tr("Barisan", "Queue"), box = box) { Nav.lyricsOpen = false; Nav.queueOpen = !Nav.queueOpen }
        Bare(R.drawable.ic_message_square_quote, on(sheet == Sheet.Words), size, tr("Lirik", "Lyrics"), box = box) { Nav.queueOpen = false; Nav.lyricsOpen = !Nav.lyricsOpen }
        Bare(R.drawable.ic_mic_vocal, fg, size, tr("Karaoke skrin penuh", "Full-screen karaoke"), box = box) { Karaoke.start() }
        if (!s.isLocal) { if (looking) Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Spinner(fg, 20.dp, 2.dp) } else Bare(R.drawable.ic_clapperboard, on(video), size, "Video", box = box) { VideoMode.toggle() } }
        Bare(R.drawable.ic_moon, on(sleeping), size, tr("Pemasa tidur", "Sleep timer"), box = box) { Actions.sleepTimer() }
        Bare(R.drawable.ic_audio_lines, fg, size, tr("Studio bunyi", "Sound studio"), box = box) { Nav.playerOpen = false; if (Nav.current != Route.Equalizer) Nav.push(Route.Equalizer) }
        if (wide && Fx.showVolume.now()) PlainVolume(fg, Modifier.width(92.dp), sign = 28.dp)
        Bare(R.drawable.ic_cast, fg, size, tr("Peranti bunyi", "Sound device"), box = box) { openOutputSwitcher(ctx) }
    }
}

/** The volume of the phone as a plain line, like the time above it. */
@Composable
internal fun PlainVolume(fg: Color, modifier: Modifier = Modifier, sign: Dp = 44.dp) {
    val v = rememberPhoneVolume(); val part = v.level.toFloat() / v.max
    Row(modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(sign).fillMaxHeight().pressable({ v.mute() }), contentAlignment = Alignment.CenterStart) { Icon(painterResource(if (v.level == 0) R.drawable.ic_volume else if (part < 0.5f) R.drawable.ic_volume_1 else R.drawable.ic_volume_2), tr("Senyap", "Mute"), tint = fg.copy(alpha = 0.84f), modifier = Modifier.size(18.dp)) }
        Box(
            Modifier.weight(1f).fillMaxHeight()
                .pointerInput(v.max) { detectTapGestures { o -> v.set((o.x / size.width * v.max).roundToInt()) } }
                .pointerInput(v.max) { detectHorizontalDragGestures { ch, _ -> ch.consume(); v.set((ch.position.x / size.width * v.max).roundToInt()) } }
                .semantics { contentDescription = tr("Kelantangan", "Volume"); progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f); setProgress { x -> v.set((x * v.max).roundToInt()); true } },
            contentAlignment = Alignment.CenterStart,
        ) { Box(Modifier.fillMaxWidth().height(4.dp).clip(Capsule()).background(fg.copy(alpha = 0.26f))) { Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().clip(Capsule()).background(fg)) } }
    }
}
