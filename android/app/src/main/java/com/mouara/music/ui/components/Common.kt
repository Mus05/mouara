package com.mouara.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.formatTime
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Round
import com.mouara.music.ui.theme.card
import com.mouara.music.ui.theme.figures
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
    shape: Shape = Round.s,
    hdSize: Int = 544,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val hd by Prefs.hdArtwork.flow.collectAsState()
    val ctx = LocalContext.current
    val target = if (hd) hdArt(url, hdSize) else url
    Box(modifier.clip(shape).background(M.c.chip)) {
        if (url != null) {
            SubcomposeAsyncImage(
                model = remember(target) { ImageRequest.Builder(ctx).data(target).crossfade(220).build() },
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                error = {
                    val fb = ytThumbFallback(target) ?: url
                    SubcomposeAsyncImage(model = fb, contentDescription = null, contentScale = contentScale, modifier = Modifier.fillMaxSize(),
                        error = { ArtPlaceholder() })
                },
                loading = { ArtPlaceholder(loading = true) },
                success = { SubcomposeAsyncImageContent() },
            )
        } else ArtPlaceholder()
    }
}

@Composable
fun ArtPlaceholder(loading: Boolean = false) {
    val c = M.c
    Box(
        Modifier.fillMaxSize().background(
            Brush.linearGradient(
                listOf(c.chip, c.cardPressed),
            ),
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (!loading) Icon(painterResource(R.drawable.io_musical_notes), null, tint = c.text3, modifier = Modifier.fillMaxSize(0.34f))
    }
}

/** Press feedback: the item sinks like a cushion and springs back. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(onClick: () -> Unit, onLongClick: (() -> Unit)? = null): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    // Sinks quickly under the finger, springs back with a small bounce.
    val s by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 0.955f else 1f,
        if (pressed) androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 1400f)
        else androidx.compose.animation.core.spring(dampingRatio = if (Prefs.motion.value == "reduced") 1f else 0.55f, stiffness = 420f),
        label = "press",
    )
    return this
        .graphicsLayer { scaleX = s; scaleY = s }
        .combinedClickable(
            interactionSource = src,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick?.let { l -> { if (Prefs.haptics.value) haptic.performHapticFeedback(HapticFeedbackType.LongPress); l() } },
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
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = M.c
    val current by NowPlaying.song.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val isCurrent = current?.id == song.id
    Row(
        modifier.fillMaxWidth().pressable(onClick, onMore).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null) {
            Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) {
                if (isCurrent) EqBars(playing, c.accent, Modifier.size(16.dp, 14.dp))
                else Text("$index", style = M.t.subhead.figures(), color = c.text3)
            }
        }
        if (showArt) {
            Box {
                Artwork(song.thumbnail, Modifier.size(54.dp), Round.s, hdSize = 226)
                if (isCurrent) Box(Modifier.size(54.dp).clip(Round.s).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                    EqBars(playing, Color.White, Modifier.size(18.dp, 16.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                song.title, style = M.t.body.copy(fontWeight = FontWeight.SemiBold), color = if (isCurrent) c.accent else c.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (song.explicit) ExplicitBadge()
                Text(
                    subtitle ?: listOfNotNull(song.artistText.ifBlank { null }, song.album?.title?.takeIf { index == null }).joinToString(" · "),
                    style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) trailing()
        else if (index != null && song.durationSec != null) Text(formatTime(song.durationSec * 1000L), style = M.t.footnote.figures(), color = c.text3, modifier = Modifier.padding(start = 8.dp))
        if (onMore != null) {
            Box(Modifier.size(36.dp).clip(CircleShape).pressable(onMore), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_ellipsis), null, tint = c.text3, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun ExplicitBadge() {
    Box(
        Modifier.padding(end = 5.dp).size(14.dp).clip(RoundedRectangle(3.dp)).background(M.c.text3),
        contentAlignment = Alignment.Center,
    ) { Text("E", style = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = androidx.compose.ui.unit.TextUnit(9f, androidx.compose.ui.unit.TextUnitType.Sp)), color = M.c.bg) }
}

/** Square / round card used in carousels and grids. */
@Composable
fun ItemCard(item: YtItem, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = 158.dp, onLongClick: (() -> Unit)? = null) {
    val c = M.c
    val round = item is Artist
    val video = item is Song && item.isVideo
    Column(modifier.width(width).pressable(onClick, onLongClick)) {
        Artwork(
            item.thumbnail,
            Modifier.fillMaxWidth().aspectRatio(if (video) 16f / 9f else 1f),
            if (round) CircleShape else Round.m,
            hdSize = 544,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            item.title, style = M.t.callout, color = c.text, maxLines = 1,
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
    Column(modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 34.dp, bottom = 14.dp)) {
        if (subtitle != null) Text(subtitle, style = M.t.footnote, color = c.text2)
        Row(
            Modifier.fillMaxWidth().then(if (onMore != null) Modifier.pressable(onMore) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = M.t.title2, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (onMore != null) Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.padding(start = 4.dp).size(18.dp))
        }
    }
}

/** Animated equaliser glyph shown next to the playing song. */
@Composable
fun EqBars(playing: Boolean, color: Color, modifier: Modifier = Modifier, bars: Int = 4) {
    val t = rememberInfiniteTransition(label = "eq")
    val ph by t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "ph")
    Canvas(modifier) {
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
    Box(modifier.fillMaxWidth().padding(44.dp), contentAlignment = Alignment.Center) {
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
    val ink = if (filled) c.onAccent else c.text
    Row(
        modifier.height(52.dp).clip(Capsule()).background(if (filled) c.accent else c.chip).pressable(onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(painterResource(icon), null, tint = ink, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(9.dp)) }
        Text(text, style = M.t.callout, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A choice in a row of filters: a quiet pill at rest, filled when chosen. */
@Composable
fun ChoiceChip(label: String, selected: Boolean, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = M.c
    val fill by animateColorAsState(if (selected) c.accent else c.card, tween(220), label = "chip")
    val ink by animateColorAsState(if (selected) c.onAccent else c.text, tween(220), label = "chip-ink")
    Box(Modifier.height(42.dp).clip(Capsule()).background(fill).pressable(onClick, onLongClick).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
        Text(label, style = M.t.callout, color = ink, maxLines = 1)
    }
}

/** The round play button used on covers and headers. */
@Composable
fun PlayDot(size: Dp, modifier: Modifier = Modifier, fill: Color = M.c.accent, ink: Color = M.c.onAccent, icon: Int = R.drawable.io_play, onClick: (() -> Unit)? = null) {
    Box(
        modifier.size(size).clip(CircleShape).background(fill).then(if (onClick != null) Modifier.pressable(onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, tint = ink, modifier = Modifier.size(size * 0.40f).graphicsLayer { if (icon == R.drawable.io_play) translationX = this.size.width * 0.06f })
    }
}

/** One of a few equal choices under a header: icon above a word, on its own soft tile. */
@Composable
fun QuickTile(icon: Int, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.height(80.dp).card(Round.m).pressable(onClick).padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
    ) {
        Icon(painterResource(icon), null, tint = M.c.text, modifier = Modifier.size(22.dp))
        Text(label, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = M.c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A name on the left and its picture on the right: moods, stations. */
@Composable
fun PictureTile(label: String, modifier: Modifier = Modifier, selected: Boolean = false, onClick: () -> Unit, picture: @Composable (Modifier) -> Unit) {
    val c = M.c
    val fill by animateColorAsState(if (selected) c.accent else c.card, tween(260), label = "tile")
    Row(
        modifier.height(80.dp).clip(Round.m).background(fill).pressable(onClick).padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = M.t.callout.copy(lineHeight = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp)), color = if (selected) c.onAccent else c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        picture(Modifier.size(56.dp))
    }
}
