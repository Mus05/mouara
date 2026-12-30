package com.mouara.music.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.keysOf
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.components.rowMotion
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.player.makeRoom
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import kotlinx.coroutines.launch
import java.text.Collator
import kotlin.math.roundToInt

/** What the listener is looking for in one list of songs, and in which order it stands. */
class ListLook(sort: String = "own", private val keep: (String) -> Unit = {}) {
    var query by mutableStateOf("")
    private var order by mutableStateOf(sort)
    var sort: String get() = order; set(v) { order = v; keep(v) }

    fun of(songs: List<Song>): List<Song> {
        val q = query.trim()
        val some = if (q.isEmpty()) songs else songs.filter { it.title.contains(q, true) || it.artistText.contains(q, true) || it.album?.title?.contains(q, true) == true }
        val by = Collator.getInstance().apply { strength = Collator.PRIMARY }
        return when (order) {
            "title" -> some.sortedWith { a, b -> by.compare(a.title, b.title) }
            "artist" -> some.sortedWith { a, b -> by.compare(a.artistText, b.artistText).takeIf { it != 0 } ?: by.compare(a.title, b.title) }
            "old" -> some.asReversed()
            "length" -> some.sortedBy { it.durationSec ?: Int.MAX_VALUE }
            "plays" -> { val n = Library.data.value.stats.songPlays; some.sortedByDescending { n[it.id] ?: 0 } }
            "stars" -> { val n = Library.data.value.notes; some.sortedByDescending { n[it.id]?.stars ?: 0 } }
            else -> some
        }
    }

    companion object {
        val orders get() = listOf("own" to tr("Terbaru / asal", "Newest / original"), "old" to tr("Terlama dahulu", "Oldest first"), "title" to tr("Tajuk A-Z", "Title A-Z"), "artist" to tr("Artis A-Z", "Artist A-Z"), "length" to tr("Paling pendek", "Shortest first"), "plays" to tr("Paling kerap didengar", "Most played"), "stars" to tr("Bintang tertinggi", "Most stars"))
    }
}

/** A field to search this list and a button to sort it. */
@Composable
fun ListTools(look: ListLook) {
    val c = M.c
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).height(42.dp).clip(Capsule()).background(c.chip).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_search), null, tint = c.text3, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f)) {
                if (look.query.isEmpty()) Text(tr("Cari dalam senarai ini", "Search this list"), style = M.t.callout, color = c.text3, maxLines = 1)
                BasicTextField(look.query, { look.query = it }, singleLine = true, textStyle = M.t.callout.copy(color = c.text), cursorBrush = SolidColor(c.accent), modifier = Modifier.fillMaxWidth())
            }
            if (look.query.isNotEmpty()) Icon(painterResource(R.drawable.ic_x), tr("Kosongkan", "Clear"), tint = c.text2, modifier = Modifier.size(18.dp).pressable({ look.query = "" }))
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(42.dp).clip(Capsule()).background(if (look.sort == "own") c.chip else c.accent.copy(alpha = 0.18f)).pressable({ Overlay.choose(tr("Susun ikut", "Sort by"), ListLook.orders, look.sort) { look.sort = it; Haptic.tap() } }), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_arrow_up_down), tr("Susun", "Sort"), tint = if (look.sort == "own") c.text2 else c.accent, modifier = Modifier.size(18.dp))
        }
    }
}

/** First letters at the right edge of a long list sorted by name. A finger on them runs through the list. */
@Composable
fun LetterBar(names: List<String>, state: LazyListState, before: Int, modifier: Modifier) {
    val at = remember(names) { val m = LinkedHashMap<Char, Int>(); names.forEachIndexed { i, n -> val ch = n.trim().firstOrNull()?.uppercaseChar() ?: '#'; m.putIfAbsent(if (ch.isLetter()) ch else '#', i) }; m.entries.toList() }
    if (at.size < 4) return
    val scope = rememberCoroutineScope(); var on by remember(names) { mutableStateOf(-1) }
    val c = M.c
    fun go(y: Float, h: Int) { val i = (y / h * at.size).toInt().coerceIn(0, at.size - 1); if (i != on) { on = i; Haptic.tick(); scope.launch { state.scrollToItem(before + at[i].value) } } }
    Column(
        modifier.width(22.dp).pointerInput(at) { detectVerticalDragGestures(onDragStart = { go(it.y, size.height) }, onDragEnd = { on = -1 }, onDragCancel = { on = -1 }) { ch, _ -> ch.consume(); go(ch.position.y, size.height) } }
            .pointerInput(at) { detectTapGestures { go(it.y, size.height); on = -1 } }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        at.forEachIndexed { i, (ch, _) ->
            val s by animateFloatAsState(if (on < 0) 1f else 1f + 1.1f * (1f - (kotlin.math.abs(on - i) / 3f)).coerceAtLeast(0f), spring(0.7f, 600f), label = "letter")
            Text(ch.toString(), style = M.t.caption2.copy(fontSize = 10.sp), color = c.accent, modifier = Modifier.padding(vertical = 1.dp).graphicsLayer { scaleX = s; scaleY = s; translationX = -(s - 1f) * 16.dp.toPx() })
        }
    }
}

/** Lists that fill themselves from the listening history. */
object Smart {
    private const val DAY = 24 * 3600_000L
    val kinds get() = listOf(
        Triple("smart-top", tr("Paling kerap", "Most played"), R.drawable.ic_trophy), Triple("smart-lost", tr("Lama tak dengar", "Long time no hear"), R.drawable.ic_hourglass),
        Triple("smart-new", tr("Baru disukai", "Recently liked"), R.drawable.ic_heart),
    )
    fun title(kind: String) = kinds.firstOrNull { it.first == kind }?.second ?: kind

    fun songs(kind: String, d: LibraryData, now: Long = System.currentTimeMillis()): List<Song> = when (kind) {
        "smart-top" -> { val by = (d.history.map { it.song } + d.liked + d.downloads).associateBy { it.id }; d.stats.songPlays.entries.sortedByDescending { it.value }.mapNotNull { by[it.key] }.take(100) }
        "smart-lost" -> d.history.groupBy { it.song.id }.values.filter { l -> l.size >= 2 && now - l.maxOf { it.at } > 30 * DAY }.sortedByDescending { it.size }.map { it.first().song }.take(100)
        else -> d.liked.filter { now - (d.likedAt[it.id] ?: 0L) < 30 * DAY }
    }
}

/** Puts the songs of one of Mouara's own playlists in another order, by dragging their handles. */
@Composable
fun RearrangeScreen(r: Route.Rearrange) {
    val lib by Library.data.collectAsState(); val p = lib.playlists.firstOrNull { it.id == r.id }
    val c = M.c; val state = rememberLazyListState()
    val songs = p?.songs.orEmpty(); val keys = remember(songs) { keysOf(songs) }
    val rowPx = with(LocalDensity.current) { 62.dp.toPx() }; val moving = Fx.on(Fx.listMotion)
    var drag by remember { mutableStateOf<Int?>(null) }; var dragY by remember { mutableFloatStateOf(0f) }
    fun goal(): Int = drag?.let { (it + (dragY / rowPx).roundToInt()).coerceIn(0, (songs.size - 1).coerceAtLeast(0)) } ?: -1
    LargeTitleScreen(p?.name ?: tr("Susun semula", "Rearrange"), state = state, actions = {}) {
        item(key = "how") { Text(tr("Tahan pemegang di kanan, kemudian seret.", "Hold the handle at the right, then drag."), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
        if (songs.isEmpty()) item { EmptyState(R.drawable.ic_list_music, tr("Playlist kosong", "Empty playlist")) }
        items(songs.size, key = { keys[it] }) { i ->
            val s = songs[i]; val held = drag == i
            val room = drag?.let { makeRoom(i, it, goal()) * rowPx } ?: 0f
            val aside by animateFloatAsState(room, if (moving && drag != null) spring(0.8f, 500f) else snap(), label = "aside")
            Row(
                Modifier.then(if (drag == null) rowMotion() else Modifier).zIndex(if (held) 1f else 0f).graphicsLayer { translationY = if (held) dragY else aside; if (held) { scaleX = 1.03f; scaleY = 1.03f } }
                    .fillMaxWidth().height(62.dp).background(if (held) c.bgElevated.copy(alpha = 0.94f) else Color.Transparent).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(s.thumbnail, Modifier.size(46.dp), androidx.compose.foundation.shape.CircleShape, hdSize = 226); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = M.t.body.copy(fontWeight = FontWeight.Medium), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.artistText, style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.size(44.dp).pointerInput(keys, i) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { drag = i; dragY = 0f; Haptic.thump() }, onDragCancel = { drag = null; dragY = 0f },
                        onDragEnd = { val to = goal(); drag = null; dragY = 0f; if (to != i) { Library.movePlaylistSong(r.id, i, to); Haptic.tap() } },
                    ) { ch, d -> ch.consume(); val was = goal(); dragY += d.y; if (goal() != was) Haptic.tick() }
                }, contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_grip_vertical), tr("Pindah", "Move"), tint = c.text3, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

