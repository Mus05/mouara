package com.mouara.music.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Prefs
import com.mouara.music.core.formatMinutes
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.Ways
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EqBars
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.keysOf
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.components.rowMotion
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val Red = Color(0xFFFF453A)

/** Where row [i] stands while row [from] is held over the place of row [to]. */
internal fun makeRoom(i: Int, from: Int, to: Int): Int = when { i == from -> 0; i in (from + 1)..to -> -1; i in to until from -> 1; else -> 0 }

/** "Playing Next": reorder with a long-press drag, swipe a row away to remove it (and take that back). */
@Composable
fun QueueView(fg: Color, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null) {
    val queue by PlayerConn.queue.collectAsState()
    val index by PlayerConn.index.collectAsState()
    val jam by com.mouara.music.geng.Jams.session.collectAsState()
    val shuffle by PlayerConn.shuffle.collectAsState()
    val repeat by PlayerConn.repeat.collectAsState()
    val auto by Prefs.autoRadio.flow.collectAsState()
    val name by NowPlaying.queueName.collectAsState()
    val upcoming = remember(queue, index) { queue.drop(index + 1) }
    val keys = remember(upcoming) { keysOf(upcoming) }
    val state = rememberLazyListState()
    val rowPx = with(LocalDensity.current) { 64.dp.toPx() }
    val moving = Fx.on(Fx.listMotion); val hints = Fx.swipeHint.now()
    var drag by remember { mutableStateOf<Int?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var find by remember { mutableStateOf<String?>(null) }; var chosen by remember { mutableStateOf<Set<String>?>(null) }
    val locked = Ways.queueLock.now(); val picking = chosen != null
    val shown = remember(upcoming, find) { val q = find?.trim().orEmpty(); if (q.isEmpty()) upcoming.indices.toList() else upcoming.indices.filter { upcoming[it].title.contains(q, true) || upcoming[it].artistText.contains(q, true) } }
    androidx.activity.compose.BackHandler(picking || find != null) { if (picking) chosen = null else find = null }
    fun goal(): Int = drag?.let { (it + (dragY / rowPx).roundToInt()).coerceIn(0, (upcoming.size - 1).coerceAtLeast(0)) } ?: -1
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (onClose != null) tr("Barisan", "Queue") else tr("Seterusnya", "Playing Next"), style = com.mouara.music.ui.theme.poster(21f), color = fg)
                val left = upcoming.sumOf { (it.durationSec ?: 0) * 1000L }
                Text(
                    listOfNotNull(name.ifBlank { null }?.takeIf { onClose == null }?.let { tr("Dari ", "From ") + it }, if (upcoming.isEmpty()) null else "${upcoming.size} " + tr("lagu", "songs"), if (left > 60_000) formatMinutes(left) else null, if (left > 60_000) endsAt(left) else null).joinToString(" · "),
                    style = M.t.footnote, color = fg.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            SmallIcon(R.drawable.ic_shuffle, fg, active = shuffle, fg = fg, size = 18.dp, label = tr("Rawak", "Shuffle"), spin = 180f) { PlayerConn.toggleShuffle() }
            SmallIcon(if (repeat == 2) R.drawable.ic_repeat_1 else R.drawable.ic_repeat, fg, active = repeat != 0, fg = fg, size = 18.dp, label = tr("Ulang", "Repeat"), spin = 360f) { PlayerConn.cycleRepeat() }
            SmallIcon(R.drawable.ic_infinity, fg, active = auto, fg = fg, size = 20.dp, label = tr("Radio tanpa henti", "Endless radio")) { Prefs.autoRadio.value = !auto }
            SmallIcon(R.drawable.ic_ellipsis, fg, fg = fg, size = 18.dp, label = tr("Pilihan barisan", "Queue options")) { queueSheet({ find = ""; chosen = null }, { chosen = emptySet() }) }
            if (onClose != null) SmallIcon(R.drawable.ic_x, fg, fg = fg, size = 17.dp, label = tr("Tutup", "Close"), box = 38.dp) { onClose() }
        }
        if (find != null) FindRow(find!!, fg, { find = it }) { find = null }
        if (locked) Row(Modifier.padding(horizontal = 22.dp, vertical = 2.dp).pressable({ Ways.queueLock.value = false; Haptic.tap() }), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_lock), null, tint = fg.copy(alpha = 0.7f), modifier = Modifier.size(13.dp)); Spacer(Modifier.width(6.dp)); Text(tr("Barisan dikunci, ketik untuk buka", "The queue is locked, tap to unlock"), style = M.t.footnote, color = fg.copy(alpha = 0.7f))
        }
        chosen?.let { ch -> PickRow(ch.size, fg, { chosen = null }) { what -> act(what, ch, keys, upcoming, index + 1); chosen = null } } ?: NowRow(fg)
        if (upcoming.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                Text(if (auto) tr("Radio akan sambung selepas lagu ini", "Autoplay continues after this song") else tr("Tiada lagu seterusnya", "Nothing up next"),
                    style = M.t.subhead, color = fg.copy(alpha = 0.6f))
            }
        }
        LazyColumn(state = state, modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(shown.size, key = { n -> keys[shown[n]] }) { n ->
                val i = shown[n]; val s = upcoming[i]; val abs = index + 1 + i
                val held = drag == i
                // The others step aside while one is carried over them; when it is put down the list itself has that order.
                val room = drag?.let { makeRoom(i, it, goal()) * rowPx } ?: 0f
                val aside by animateFloatAsState(room, if (moving && drag != null) spring(0.8f, 500f) else snap(), label = "aside")
                QueueRow(
                    s, abs, fg, hints, moving, jam?.let { j -> val by = com.mouara.music.ui.geng.addedBy(j, abs); val note = com.mouara.music.ui.geng.slotNote(j, abs); if (note == null) by else "$by: “$note”" },
                    Modifier.then(if (drag == null) rowMotion() else Modifier).zIndex(if (held) 1f else 0f).graphicsLayer {
                        translationY = if (held) dragY else aside
                        if (held) { scaleX = 1.03f; scaleY = 1.03f }
                    }.background(if (held) fg.copy(alpha = 0.10f) else Color.Transparent),
                    picked = chosen?.let { keys[i] in it }, locked = locked, onPick = { chosen = chosen?.let { c -> if (keys[i] in c) c - keys[i] else c + keys[i] }; Haptic.tick() },
                ) {
                    if (!picking) jam?.let { com.mouara.music.ui.geng.QueueHeart(it, abs, fg) }
                    if (!picking && !locked && find.isNullOrBlank()) Box(
                        Modifier.size(40.dp).clip(CircleShape).pointerInput(keys, i) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { drag = i; dragY = 0f; Haptic.thump() },
                                onDragEnd = { val to = goal(); drag = null; dragY = 0f; if (to != i) { PlayerConn.move(abs, index + 1 + to); Haptic.tap() } },
                                onDragCancel = { drag = null; dragY = 0f },
                            ) { ch, d -> ch.consume(); val was = goal(); dragY += d.y; if (goal() != was) Haptic.tick() }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Icon(painterResource(R.drawable.ic_grip_vertical), tr("Pindah", "Move"), tint = fg.copy(alpha = 0.5f), modifier = Modifier.size(20.dp)) }
                }
            }
            if (upcoming.isNotEmpty() && !picking && !locked && find == null) item(key = "clear") {
                Text(tr("Kosongkan", "Clear"), style = M.t.callout, color = fg.copy(alpha = 0.7f),
                    modifier = Modifier.padding(22.dp).pressable({ clearQueue() }))
            }
        }
    }
}

/** "ends 22:41": when the queue is over if nobody touches it. */
private fun endsAt(left: Long): String { val rest = (NowPlaying.duration.value - NowPlaying.position.value).coerceAtLeast(0); return tr("habis ", "ends ") + java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(System.currentTimeMillis() + ((left + rest) / Prefs.speed.value.coerceAtLeast(0.25f)).toLong())) }

@Composable
private fun FindRow(q: String, fg: Color, set: (String) -> Unit, close: () -> Unit) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(42.dp).clip(com.kyant.shapes.Capsule()).background(fg.copy(alpha = 0.12f)).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_search), null, tint = fg.copy(alpha = 0.6f), modifier = Modifier.size(17.dp)); Spacer(Modifier.width(9.dp))
        Box(Modifier.weight(1f)) {
            if (q.isEmpty()) Text(tr("Cari dalam barisan", "Search the queue"), style = M.t.callout, color = fg.copy(alpha = 0.5f))
            androidx.compose.foundation.text.BasicTextField(q, set, singleLine = true, textStyle = M.t.callout.copy(color = fg), cursorBrush = androidx.compose.ui.graphics.SolidColor(fg), modifier = Modifier.fillMaxWidth().focusRequester(focus))
        }
        Box(Modifier.size(40.dp).pressable(close), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_x), tr("Tutup", "Close"), tint = fg.copy(alpha = 0.7f), modifier = Modifier.size(18.dp)) }
    }
}

private enum class Do { Next, List, Drop }

@Composable
private fun PickRow(n: Int, fg: Color, close: () -> Unit, act: (Do) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedRectangle(14.dp)).background(fg.copy(alpha = 0.10f)).padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        SmallIcon(R.drawable.ic_x, fg, fg = fg, size = 19.dp, label = tr("Tutup", "Close")) { close() }
        Text(if (n == 0) tr("Pilih lagu", "Choose songs") else "$n " + tr("dipilih", "chosen"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = fg, modifier = Modifier.weight(1f).padding(start = 4.dp))
        val on = if (n > 0) fg else fg.copy(alpha = 0.35f)
        SmallIcon(R.drawable.ic_list_ordered, on, fg = fg, size = 20.dp, label = tr("Main seterusnya", "Play next")) { if (n > 0) act(Do.Next) }
        SmallIcon(R.drawable.ic_list_plus, on, fg = fg, size = 20.dp, label = tr("Tambah ke playlist", "Add to playlist")) { if (n > 0) act(Do.List) }
        if (!Ways.queueLock.now()) SmallIcon(R.drawable.ic_trash, on, fg = fg, size = 20.dp, label = tr("Buang dari barisan", "Remove from the queue")) { if (n > 0) act(Do.Drop) }
    }
}

/** What is done with the chosen rows. [first]: where the rest of the queue begins. */
private fun act(what: Do, chosen: Set<String>, keys: List<String>, upcoming: List<Song>, first: Int) {
    val at = keys.indices.filter { keys[it] in chosen }; val songs = at.map { upcoming[it] }
    if (songs.isEmpty()) return
    when (what) {
        Do.List -> com.mouara.music.ui.components.Actions.addToPlaylist(songs)
        // Each goes to the front in turn; the ones in between keep their order.
        Do.Next -> { at.forEachIndexed { n, i -> if (i != n) PlayerConn.move(first + i, first + n) }; Haptic.tap() }
        Do.Drop -> {
            at.asReversed().forEach { PlayerConn.removeAt(first + it) }; Haptic.thump()
            Overlay.toast(tr("${songs.size} lagu dibuang", "${songs.size} songs removed"), R.drawable.ic_trash, tr("Batal", "Undo")) { at.forEachIndexed { n, i -> PlayerConn.insert(first + i, listOf(songs[n])) } }
        }
    }
}

private fun clearQueue() {
    val at = PlayerConn.index.value + 1; val was = PlayerConn.queue.value.drop(at)
    PlayerConn.clearUpcoming(); Haptic.thump()
    if (was.isNotEmpty()) Overlay.toast(tr("${was.size} lagu dibuang", "${was.size} songs removed"), R.drawable.ic_trash, tr("Batal", "Undo")) { PlayerConn.insert(at, was) }
}

/** The song being played, above what follows. */
@Composable
private fun NowRow(fg: Color) {
    val song by NowPlaying.song.collectAsState(); val playing by NowPlaying.playing.collectAsState()
    val s = song ?: return
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedRectangle(14.dp)).background(fg.copy(alpha = 0.10f)).padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(s.thumbnail, Modifier.size(40.dp), com.kyant.shapes.RoundedRectangle(11.dp), hdSize = 226)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(tr("Sedang dimainkan", "Now playing"), style = M.t.caption2, color = fg.copy(alpha = 0.6f))
            Text(s.title, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        EqBars(playing, fg, Modifier.size(18.dp, 16.dp)); Spacer(Modifier.width(10.dp))
    }
}

@Composable
private fun QueueRow(s: Song, abs: Int, fg: Color, hints: Boolean, moving: Boolean, by: String?, modifier: Modifier, picked: Boolean? = null, locked: Boolean = false, onPick: () -> Unit = {}, grip: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val x = remember(s.id) { Animatable(0f) }
    var far by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth().height(64.dp)) {
        if (hints && x.value != 0f) Row(
            Modifier.matchParentSize().padding(horizontal = 10.dp, vertical = 4.dp).clip(RoundedRectangle(14.dp)).background(Red.copy(alpha = if (far) 0.85f else 0.35f)).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (x.value > 0) androidx.compose.foundation.layout.Arrangement.Start else androidx.compose.foundation.layout.Arrangement.End,
        ) { Icon(painterResource(R.drawable.ic_trash), null, tint = Color.White, modifier = Modifier.size(20.dp).graphicsLayer { val p = (abs(x.value) / 220f).coerceIn(0.4f, 1f) * (if (far) 1.2f else 1f); scaleX = p; scaleY = p }) }
        Row(
            Modifier.fillMaxSize().graphicsLayer { translationX = x.value; alpha = 1f - (abs(x.value) / 600f).coerceIn(0f, 0.7f) }
                .then(if (picked != null || locked) Modifier else Modifier.pointerInput(s.id, abs) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (abs(x.value) > 220) scope.launch {
                                x.animateTo(if (x.value > 0) size.width.toFloat() else -size.width.toFloat(), tween(if (moving) 160 else 0))
                                PlayerConn.removeAt(abs); Haptic.thump()
                                Overlay.toast(tr("Dibuang dari barisan", "Removed from the queue"), R.drawable.ic_trash, tr("Batal", "Undo")) { PlayerConn.insert(abs, listOf(s)) }
                            } else scope.launch { if (moving) x.animateTo(0f, spring(0.55f, 420f)) else x.snapTo(0f) }
                            far = false
                        },
                        onDragCancel = { far = false; scope.launch { x.animateTo(0f) } },
                    ) { ch, d -> ch.consume(); scope.launch { x.snapTo(x.value + d) }; val f = abs(x.value) > 220; if (f != far) { far = f; Haptic.tick() } }
                })
                .pressable({ if (picked != null) onPick() else PlayerConn.jumpTo(abs) })
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (picked != null) { Icon(painterResource(if (picked) R.drawable.ic_check else R.drawable.ic_circle_dot), null, tint = fg.copy(alpha = if (picked) 1f else 0.3f), modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp)) }
            Artwork(s.thumbnail, Modifier.size(46.dp), com.kyant.shapes.RoundedRectangle(12.dp), hdSize = 226)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (by.isNullOrBlank()) s.artistText else "$by · ${s.artistText}", style = M.t.footnote, color = fg.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            grip()
        }
    }
}

private fun queueSheet(find: () -> Unit, pick: () -> Unit) = Overlay.sheet { dismiss ->
    val queue by PlayerConn.queue.collectAsState(); val jam by com.mouara.music.geng.Jams.session.collectAsState(); val alone = jam == null
    val lock = Ways.queueLock.now(); val times by NowPlaying.again.collectAsState(); val sampling by NowPlaying.sampling.collectAsState(); val before by NowPlaying.before.collectAsState(); val lib by Library.data.collectAsState()
    SheetTitle(tr("Barisan", "Queue"), "${queue.size} " + tr("lagu", "songs"))
    MenuItem(tr("Cari dalam barisan", "Search the queue"), R.drawable.ic_search) { dismiss(); find() }
    MenuItem(tr("Pilih beberapa lagu", "Choose several songs"), R.drawable.ic_circle_dot) { dismiss(); pick() }
    if (alone) {
        MenuItem(tr("Ulang lagu ini beberapa kali", "Repeat this song a few times"), R.drawable.ic_repeat_1, value = if (times > 0) tr("$times lagi", "$times more") else null) { dismiss(); timesSheet() }
        MenuItem(tr("Mod cuba: 30 saat setiap lagu", "Try out: 30 seconds of each"), if (sampling) R.drawable.ic_check else R.drawable.ic_fast_forward, value = if (sampling) tr("Hidup", "On") else null) { dismiss(); NowPlaying.sampling.value = !sampling; Haptic.tap() }
        MenuItem(tr("Cara rawak", "How to shuffle"), R.drawable.ic_shuffle, value = shuffleName(Ways.shuffleKind.now()).let { if (it.length > 22) it.take(21) + "…" else it }) { dismiss(); shuffleSheet() }
        MenuItem(if (lock) tr("Buka kunci barisan", "Unlock the queue") else tr("Kunci barisan", "Lock the queue"), if (lock) R.drawable.ic_lock_open else R.drawable.ic_lock) { Ways.queueLock.value = !lock; Haptic.tap(); dismiss() }
        if (before != null) MenuItem(tr("Kembali ke barisan sebelum ini", "Back to the queue before"), R.drawable.ic_rotate_ccw, value = before?.name?.take(20)) { dismiss(); PlaybackService.instance?.let { s -> val b = before!!; s.remember(); s.playShot(b) } }
        MenuItem(tr("Simpan barisan", "Keep this queue"), R.drawable.ic_star) { dismiss(); keepQueue() }
        if (lib.queues.isNotEmpty()) MenuItem(tr("Barisan disimpan", "Kept queues"), R.drawable.ic_list_music, value = "${lib.queues.size}") { dismiss(); com.mouara.music.ui.nav.Nav.playerOpen = false; com.mouara.music.ui.nav.Nav.push(com.mouara.music.ui.nav.Route.Queues) }
    }
    MenuItem(tr("Simpan jadi playlist", "Save as a playlist"), R.drawable.ic_list_plus) {
        dismiss(); val all = queue
        Overlay.prompt(tr("Playlist baharu", "New playlist"), tr("Nama", "Name"), NowPlaying.queueName.value) { Library.createPlaylist(it, all); Overlay.toast(tr("Playlist dicipta", "Playlist created"), R.drawable.ic_check) }
    }
    MenuItem(tr("Kocok baki barisan", "Shuffle what is left"), R.drawable.ic_shuffle) { dismiss(); PlayerConn.mixUpcoming(); Haptic.tap() }
    MenuItem(tr("Buang lagu berulang", "Remove repeated songs"), R.drawable.ic_copy) { dismiss(); val n = PlayerConn.dedupeUpcoming(); Overlay.toast(if (n == 0) tr("Tiada lagu berulang", "No repeated songs") else tr("$n lagu berulang dibuang", "$n repeated songs removed"), R.drawable.ic_check) }
    if (!lock) MenuItem(tr("Kosongkan barisan", "Clear the queue"), R.drawable.ic_trash, danger = true) { dismiss(); clearQueue() }
    Spacer(Modifier.height(6.dp))
}
