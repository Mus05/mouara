package com.mouara.music.ui.components

import com.mouara.music.data.Library
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import com.mouara.music.ui.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.mouara.music.ui.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import coil3.request.crossfade
import coil3.compose.AsyncImage
import com.mouara.music.playback.PlayerConn
import coil3.request.ImageRequest
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.core.formatTime
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.Mood
import com.mouara.music.yt.Playlist
import com.mouara.music.yt.Song
import com.mouara.music.yt.YtItem
import com.mouara.music.yt.hdArt
import com.mouara.music.yt.ytThumbFallback
import kotlin.math.sin

/** Artwork with HD upgrade, soft placeholder and graceful fallback. */
@Composable
fun Artwork(
    url: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedRectangle(8.dp),
    hdSize: Int = 544,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val hdOn by Prefs.hdArtwork.flow.collectAsState(); val saver = Fx.dataSaver.now()
    val hd = hdOn && !(saver && remember(saver) { com.mouara.music.playback.Quality.metered() })
    val ctx = LocalContext.current
    val target = remember(url, hd, hdSize) { if (hd) hdArt(url, hdSize) else url }
    val waiting = placeholderBrush(M.c.dark)
    // First the picture asked for, then the smaller one, then none.
    var attempt by remember(target) { mutableIntStateOf(0) }
    val loaded = remember(target) { mutableStateOf(false) }
    Box(modifier.clip(shape).background(M.c.chip)) {
        if (url != null && attempt < 2) {
            val data = if (attempt == 0) target else ytThumbFallback(target) ?: url
            // A plain image: the "subcompose" kind composes itself while the list is being laid out, once for every cover.
            AsyncImage(
                model = remember(data) { ImageRequest.Builder(ctx).data(data).crossfade(220).build() },
                contentDescription = null,
                contentScale = contentScale,
                onSuccess = { loaded.value = true },
                onError = { attempt = if (attempt == 0 && (ytThumbFallback(target) ?: url) != target) 1 else 2 },
                modifier = Modifier.fillMaxSize().drawBehind { if (!loaded.value) drawRect(waiting) },
            )
        } else ArtPlaceholder()
    }
}

private val darkPlaceholder = Brush.linearGradient(listOf(Color(0xFF2A2A30), Color(0xFF1B1B20)))
private val lightPlaceholder = Brush.linearGradient(listOf(Color(0xFFE9E9EF), Color(0xFFDADAE2)))
private fun placeholderBrush(dark: Boolean) = if (dark) darkPlaceholder else lightPlaceholder

/** The picture of any item. A playlist of Mouara's own with four different covers shows all four. */
@Composable
fun ItemArt(item: YtItem, modifier: Modifier, shape: Shape, hdSize: Int) {
    val four = if (item is Playlist && item.local) { val lib by Library.data.collectAsState(); remember(lib.playlists, item.id) { fourCovers(lib.playlists.firstOrNull { it.id == item.id }?.songs.orEmpty()) } } else null
    if (four != null) Mosaic(four, modifier, shape, hdSize) else Artwork(item.thumbnail, modifier, shape, hdSize)
}

fun fourCovers(songs: List<Song>): List<String>? = songs.asSequence().mapNotNull { it.thumbnail }.distinct().take(4).toList().takeIf { it.size == 4 }

@Composable
fun Mosaic(covers: List<String>, modifier: Modifier, shape: Shape, hdSize: Int) {
    Column(modifier.clip(shape)) { covers.chunked(2).forEach { two -> Row(Modifier.weight(1f)) { two.forEach { Artwork(it, Modifier.weight(1f).fillMaxSize(), RoundedRectangle(0.dp), hdSize / 2) } } } }
}

@Composable
fun ArtPlaceholder() {
    val c = M.c
    Box(Modifier.fillMaxSize().background(placeholderBrush(c.dark)), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.io_musical_notes), null, tint = c.text3, modifier = Modifier.fillMaxSize(0.34f))
    }
}

/**
 * Press feedback that scales the item a little, like iOS. On PC a right-click does what a long press
 * does on the phone (opens the item's menu), and the pointer turns into a hand over anything clickable.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(onClick: () -> Unit, onLongClick: (() -> Unit)? = null): Modifier {
    val src = remember { MutableInteractionSource() }
    val press = rememberPress(src); val pressed = press.down
    // Sinks quickly under the pointer, springs back with a small bounce.
    val s by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 0.965f else 1f,
        if (pressed) androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 1400f)
        else androidx.compose.animation.core.spring(dampingRatio = if (!Fx.moves) 1f else 0.45f, stiffness = 520f),
        label = "press",
    )
    val menu by androidx.compose.runtime.rememberUpdatedState(onLongClick)
    return this
        .graphicsLayer { scaleX = s; scaleY = s }
        .touchLight(press)
        .pointerHoverIcon(PointerIcon.Hand)
        .then(
            if (onLongClick == null) Modifier else Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) {
                            e.changes.forEach { it.consume() }
                            menu?.invoke()
                        }
                    }
                }
            },
        )
        .combinedClickable(
            interactionSource = src,
            indication = null,
            onClick = { com.mouara.music.core.TouchSound.play(); onClick() },
            onLongClick = onLongClick,
        )
}

@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int? = null,
    showArt: Boolean = index == null,
    subtitle: String? = null,
    onMore: (() -> Unit)? = null,
    highlight: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = M.c
    val current by NowPlaying.song.collectAsState()
    val isCurrent = current?.id == song.id
    val picking = Pick.open
    var over by remember { mutableStateOf(false) }
    Box(modifier.hovers { over = it }) { Row(
        Modifier.fillMaxWidth().pressable(if (picking) ({ Pick.toggle(song) }) else onClick, if (picking) null else onMore).padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picking) PickCircle(Pick.has(song.id))
        if (index != null) {
            Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) {
                if (isCurrent) NowBars(c.accent, Modifier.size(16.dp, 14.dp))
                else Text("$index", style = M.t.callout, color = c.text3)
            }
        }
        if (showArt) {
            Box {
                Artwork(song.thumbnail, Modifier.size(50.dp), RoundedRectangle(7.dp), hdSize = 226)
                if (isCurrent) Box(Modifier.size(50.dp).clip(RoundedRectangle(7.dp)).background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                    NowBars(Color.White, Modifier.size(18.dp, 16.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                marked(song.title, highlight), style = M.t.body.copy(fontWeight = FontWeight.Medium), color = if (isCurrent) c.accent else c.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                DownloadSign(song.id)
                if (song.explicit) ExplicitBadge()
                Text(
                    subtitle ?: listOfNotNull(song.artistText.ifBlank { null }, song.album?.title?.takeIf { index == null }).joinToString(" · "),
                    style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) trailing()
        else if (index != null && song.durationSec != null) Text(formatTime(song.durationSec * 1000L), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(start = 8.dp))
        // The phone swipes a row to the right for this.
        if (over && !picking && !isCurrent && LocalRows.current.swipe) {
            Box(Modifier.size(36.dp).clip(CircleShape).pressable({ PlayerConn.playNext(song); Overlay.toast(tr("Dimain seterusnya", "Playing next"), R.drawable.ic_list_ordered) }), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_list_ordered), tr("Main seterusnya", "Play next"), tint = c.accent, modifier = Modifier.size(18.dp))
            }
        }
        if (onMore != null && !picking) {
            Box(Modifier.size(36.dp).clip(CircleShape).pressable(onMore), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_ellipsis), tr("Pilihan lagu", "Song options"), tint = c.text2, modifier = Modifier.size(18.dp))
            }
        }
    } }
}

@Composable
fun ExplicitBadge() {
    Box(
        Modifier.padding(end = 5.dp).size(14.dp).clip(RoundedRectangle(3.dp)).background(M.c.text3),
        contentAlignment = Alignment.Center,
    ) { Text("E", style = TextStyle(fontWeight = FontWeight.Bold, fontSize = androidx.compose.ui.unit.TextUnit(9f, androidx.compose.ui.unit.TextUnitType.Sp)), color = M.c.bg) }
}

/** Square / round card used in carousels and grids. */
@Composable
fun ItemCard(item: YtItem, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = 156.dp, onLongClick: (() -> Unit)? = null) {
    val c = M.c
    val round = item is Artist
    val video = item is Song && item.isVideo
    Column(modifier.width(width).pressable(onClick, onLongClick)) {
        ItemArt(item, Modifier.fillMaxWidth().aspectRatio(if (video) 16f / 9f else 1f), if (round) CircleShape else RoundedRectangle(10.dp), 544)
        Spacer(Modifier.height(7.dp))
        Text(
            item.title, style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = c.text, maxLines = if (round) 1 else 1,
            overflow = TextOverflow.Ellipsis, modifier = if (round) Modifier.align(Alignment.CenterHorizontally) else Modifier,
        )
        val sub = subtitleOf(item)
        if (sub.isNotBlank()) Text(
            sub, style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = if (round) Modifier.align(Alignment.CenterHorizontally) else Modifier,
        )
    }
}

fun subtitleOf(item: YtItem): String = when (item) {
    is Song -> item.artistText
    is Album -> listOfNotNull(item.kind?.takeIf { it != "Album" }, item.artistText.ifBlank { null }, item.year).joinToString(" · ")
    is Artist -> item.subtitle?.substringAfter(" • ", item.subtitle).orEmpty()
    is Playlist -> item.author ?: item.countLabel.orEmpty()
    is Mood -> ""
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null, onMore: (() -> Unit)? = null) {
    val c = M.c
    Column(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 10.dp)) {
        if (subtitle != null) Text(subtitle.uppercase(), style = M.t.caption2, color = c.text2)
        Row(
            Modifier.fillMaxWidth().then(if (onMore != null) Modifier.pressable(onMore) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = M.t.title2, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (onMore != null) Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.padding(start = 2.dp).size(22.dp))
        }
    }
}

/** [EqBars] of the current song; only this one row listens to play and pause. */
@Composable
private fun NowBars(color: Color, modifier: Modifier) {
    val playing by NowPlaying.playing.collectAsState()
    EqBars(playing, color, modifier)
}

/** Animated equaliser glyph shown next to the playing song. Paused, nothing runs. */
@Composable
fun EqBars(playing: Boolean, color: Color, modifier: Modifier = Modifier, bars: Int = 4) {
    val phase = if (playing) com.mouara.music.ui.alive.drifting(0f, (2 * Math.PI).toFloat(), 1100) else null
    Canvas(modifier) {
        val ph = phase?.value ?: 0f
        val w = size.width / (bars * 2 - 1)
        for (i in 0 until bars) {
            val f = if (playing) 0.25f + 0.75f * ((sin(ph * (1 + i * 0.17f) + i * 1.9f) + 1f) / 2f) else 0.25f
            val h = size.height * f
            drawRoundRect(color, Offset(i * 2 * w, size.height - h), Size(w, h), CornerRadius(w / 2))
        }
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
        com.mouara.music.ui.alive.DropsLoading()
    }
}

@Composable
fun EmptyState(icon: Int, title: String, message: String? = null, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val c = M.c
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        com.mouara.music.ui.alive.FloatingIcon(icon, c.text2, c.accent)
        Spacer(Modifier.height(6.dp))
        Text(title, style = M.t.headline, color = c.text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (message != null) {
            Spacer(Modifier.height(6.dp))
            Text(message, style = M.t.subhead, color = c.text2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        if (action != null) { Spacer(Modifier.height(16.dp)); action() }
    }
}

@Composable
fun AccentButton(text: String, icon: Int?, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = true) {
    val c = M.c
    Row(
        modifier.height(46.dp).clip(RoundedRectangle(14.dp))
            .background(if (filled) c.accent else c.chip)
            .pressable(onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(painterResource(icon), null, tint = if (filled) c.onAccent else c.accent, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = if (filled) c.onAccent else c.accent)
    }
}

val ScreenPadding = PaddingValues(horizontal = 16.dp)
