package com.mouara.music.ui.player

import android.content.Context
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Prefs
import com.mouara.music.core.formatTime
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.QueueShot
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.Ways
import com.mouara.music.ui.account.ago
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.SliderBlock
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Song
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Where this one song starts and ends, how fast and how loud it is, every time it plays. */
fun songWaysSheet(s: Song) = Overlay.sheet { _ ->
    val lib by Library.data.collectAsState(); val t = lib.tweaks[s.id] ?: com.mouara.music.data.SongTweak()
    val pos by NowPlaying.position.collectAsState(); val here = NowPlaying.song.collectAsState().value?.id == s.id
    SheetTitle(tr("Cara lagu ini dimainkan", "How this song plays"), s.title)
    MenuItem(tr("Mula di", "Start at"), R.drawable.ic_skip_back, value = if (t.from > 0) formatTime(t.from) else tr("Awal lagu", "The beginning")) {
        if (t.from > 0) Library.tweak(s.id) { it.copy(from = 0) } else if (here && (t.to == 0L || pos < t.to - 5000)) Library.tweak(s.id) { it.copy(from = pos) }
        Haptic.tap()
    }
    MenuItem(tr("Tamat di", "End at"), R.drawable.ic_skip_forward, value = if (t.to > 0) formatTime(t.to) else tr("Hujung lagu", "The end")) {
        if (t.to > 0) Library.tweak(s.id) { it.copy(to = 0) } else if (here && pos > t.from + 5000) Library.tweak(s.id) { it.copy(to = pos) }
        Haptic.tap()
    }
    Text(if (here) tr("Ketik untuk guna saat sekarang (${formatTime(pos)}). Ketik lagi untuk padam.", "Tap to use this very moment (${formatTime(pos)}). Tap again to remove it.") else tr("Mainkan lagu ini untuk menanda mula dan tamat.", "Play this song to mark where it starts and ends."), style = M.t.footnote, color = M.c.text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
    val speed = Prefs.speed.now(); val pitch = Prefs.pitch.now()
    MenuItem(tr("Ingat tempo untuk lagu ini", "Remember the tempo of this song"), if (t.speed > 0) R.drawable.ic_check else null, value = "%.2f× · %.2f×".format(if (t.speed > 0) t.speed else speed, if (t.pitch > 0) t.pitch else pitch), tint = M.c.accent) {
        Haptic.tick(); Library.tweak(s.id) { if (it.speed > 0) it.copy(speed = 0f, pitch = 0f) else it.copy(speed = speed, pitch = pitch) }
        // The other songs go back to normal; this one keeps what was set.
        if (t.speed <= 0) { Prefs.speed.value = 1f; Prefs.pitch.value = 1f }
    }
    androidx.compose.runtime.key(t.gain == 0) { SliderBlock(tr("Kelantangan lagu ini", "Volume of this song"), "${100 + t.gain}%", (100 + t.gain).toFloat(), 30f..100f) { v -> Library.tweak(s.id) { it.copy(gain = v.roundToInt() - 100) } } }
    if (!t.plain) MenuItem(tr("Set semula", "Reset"), R.drawable.ic_rotate_ccw) { Library.tweak(s.id) { com.mouara.music.data.SongTweak() }; Haptic.tap() }
    Spacer(Modifier.height(6.dp))
}

fun timesSheet() = Overlay.choose(tr("Main lagu ini berapa kali?", "Play this song how many times?"), (1..10).map { it to if (it == 1) tr("Sekali sahaja", "Just once") else tr("$it kali", "$it times") }, NowPlaying.again.value + 1) { PlaybackService.instance?.playTimes(it) }

fun shuffleName(k: String) = when (k) { "fresh" -> tr("Elak lagu yang baru dimainkan", "Not what was just played"); "album" -> tr("Album demi album", "Album by album"); else -> tr("Biasa", "Ordinary") }
fun shuffleSheet() = Overlay.choose(tr("Cara rawak", "How to shuffle"), listOf("plain", "fresh", "album").map { it to shuffleName(it) }, Ways.shuffleKind.value) { Ways.shuffleKind.value = it; PlaybackService.instance?.let { s -> if (s.player.shuffleModeEnabled) { if (it == "plain") { s.player.shuffleModeEnabled = false; s.player.shuffleModeEnabled = true } else s.orderShuffle() } } }

// ---------------------------------------------------------------- queues that are kept

fun keepQueue() {
    val q = PlaybackService.instance?.shot() ?: return
    Overlay.prompt(tr("Simpan barisan", "Keep this queue"), tr("Nama", "Name"), q.name) { n -> Library.keepQueue(q.copy(name = n)); Overlay.toast(tr("Barisan disimpan", "Queue kept"), R.drawable.ic_check) }
}

@Composable
fun QueuesScreen() {
    val lib by Library.data.collectAsState(); val before by NowPlaying.before.collectAsState(); val c = M.c
    LargeTitleScreen(tr("Barisan disimpan", "Kept queues"), actions = {}) {
        before?.let { q -> item(key = "before") { QueueLine(q, tr("Barisan sebelum ini", "The queue before this one"), null) } }
        if (lib.queues.isEmpty() && before == null) item { EmptyState(R.drawable.ic_list_music, tr("Belum ada barisan", "No queues yet"), tr("Buka barisan dalam pemain, kemudian menu, dan pilih \"Simpan barisan\".", "Open the queue in the player, then its menu, and choose \"Keep this queue\".")) }
        items(lib.queues, key = { "${it.name}-${it.at}" }) { q -> QueueLine(q, q.name) { Library.dropQueue(q) } }
        item(key = "note") { Text(tr("Setiap barisan ingat lagu dan saat terakhirnya. Hanya di telefon ini.", "Each queue remembers its song and place. Only on this phone."), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) }
    }
}

@Composable
private fun QueueLine(q: QueueShot, name: String, drop: (() -> Unit)?) {
    val c = M.c; val s = q.songs.getOrNull(q.index)
    Row(Modifier.fillMaxWidth().pressable({ PlaybackService.instance?.let { it.remember(); it.playShot(q) }; Haptic.tap() }).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(s?.thumbnail, Modifier.size(50.dp), RoundedRectangle(8.dp), hdSize = 226); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = M.t.body.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${s?.title.orEmpty()} · ${formatTime(q.pos)}", style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${q.songs.size} " + tr("lagu", "songs") + " · " + ago(q.at), style = M.t.footnote, color = c.text3)
        }
        if (drop != null) Box(Modifier.size(44.dp).pressable(drop), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_x), tr("Buang", "Remove"), tint = c.text3, modifier = Modifier.size(20.dp)) }
    }
}

// ---------------------------------------------------------------- every moment in one place

/** Marked songs with their moments. The library only keeps ids, so the songs are looked for wherever they may be. */
internal fun moments(d: LibraryData): List<Pair<Song, List<Long>>> {
    val by = HashMap<String, Song>(); (d.history.asSequence().map { it.song } + d.liked + d.downloads + d.local + d.later + d.playlists.asSequence().flatMap { it.songs }).forEach { if (it.id in d.marks) by.putIfAbsent(it.id, it) }
    return d.marks.mapNotNull { (id, l) -> by[id]?.let { it to l.sorted() } }.sortedBy { it.first.title.lowercase() }
}

@Composable
fun MomentsScreen() {
    val lib by Library.data.collectAsState(); val c = M.c; val all = remember(lib.marks, lib.history) { moments(lib) }
    LargeTitleScreen(tr("Penanda masa", "Moments"), actions = {}) {
        if (all.isEmpty()) item { EmptyState(R.drawable.ic_map_pin, tr("Belum ada penanda", "No moments yet"), tr("Dalam pemain, buka menu dan pilih Penanda masa.", "In the player, open the menu and choose Moments.")) }
        items(all, key = { it.first.id }) { (s, l) ->
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Artwork(s.thumbnail, Modifier.size(44.dp), RoundedRectangle(7.dp), hdSize = 226); Spacer(Modifier.width(12.dp))
                    Column { Text(s.title, style = M.t.body.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(s.artistText, style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(start = 72.dp, end = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    l.forEach { m -> Text(formatTime(m), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.text, modifier = Modifier.clip(Capsule()).background(c.chip).pressable({ playFrom(s, m) }).padding(horizontal = 14.dp, vertical = 8.dp)) }
                }
            }
        }
    }
}

/** Plays [s] from [at]; when it already plays it only goes there. */
fun playFrom(s: Song, at: Long) {
    if (NowPlaying.song.value?.id == s.id) { PlayerConn.seek(at); return }
    if (com.mouara.music.geng.Jams.on) { PlayerConn.play(listOf(s)); return }
    PlaybackService.instance?.let { it.remember(); it.playShot(QueueShot(listOf(s), 0, at, s.title)); it.startRadio(s, s.title) }
}

// ---------------------------------------------------------------- touch lock, volume at the edge

/** Everything on the player is out of reach until the button is held for a moment: for pockets and small hands. */
@Composable
fun BoxScope.TouchLock(on: Boolean, unlock: () -> Unit) {
    if (!on) return
    BackHandler { }
    var hint by remember { mutableStateOf(true) }; var taps by remember { mutableStateOf(0) }
    LaunchedEffect(taps) { hint = true; delay(2600); hint = false }
    Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); e.changes.forEach { it.consume() }; if (e.changes.any { it.pressed && !it.previousPressed }) taps++ } } })
    if (hint) Row(
        Modifier.align(Alignment.Center).clip(Capsule()).background(Color.Black.copy(alpha = 0.62f)).pointerInput(Unit) {
            detectTapGestures(onLongPress = { Haptic.thump(); unlock() }, onTap = { taps++ })
        }.padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { Icon(painterResource(R.drawable.ic_lock), null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp)); Text(tr("Tahan di sini untuk buka kunci", "Hold here to unlock"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = Color.White) }
}

/** The right edge of the player: up is louder. */
@Composable
fun BoxScope.EdgeVolume(fg: Color) {
    if (!Ways.edgeVolume.now()) return
    val ctx = LocalContext.current; val am = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var part by remember { mutableFloatStateOf(0f) }; var held by remember { mutableStateOf(false) }
    Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.42f).width(30.dp).pointerInput(Unit) {
        detectVerticalDragGestures(onDragStart = { part = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max; held = true }, onDragEnd = { held = false }, onDragCancel = { held = false }) { ch, d ->
            ch.consume(); val was = (part * max).roundToInt(); part = (part - d / size.height * 1.2f).coerceIn(0f, 1f); val v = (part * max).roundToInt()
            if (v != was) { Haptic.tick(); runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) } }
        }
    })
    if (held) Box(Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).fillMaxHeight(0.3f).width(8.dp).clip(Capsule()).background(fg.copy(alpha = 0.22f)), contentAlignment = Alignment.BottomCenter) { Box(Modifier.fillMaxWidth().fillMaxHeight(part).background(fg.copy(alpha = 0.9f))) }
}

/** Held for a moment, a line can leave the lyrics. Without a gang there is only one thing to do with it. */
internal fun lyricLineSheet(s: Song, line: String, at: Long) {
    if (com.mouara.music.geng.Geng.client?.me == null || s.isLocal) { com.mouara.music.ui.components.Actions.makePoster(s, line); return }
    Overlay.sheet { dismiss ->
        SheetTitle("\u201C$line\u201D", s.title)
        MenuItem(tr("Buat poster", "Make poster"), R.drawable.ic_image) { dismiss(); com.mouara.music.ui.components.Actions.makePoster(s, line) }
        MenuItem(tr("Hantar baris ini ke geng", "Send this line to the gang"), R.drawable.ic_users) { dismiss(); com.mouara.music.ui.geng.sendMoment(s, at.coerceAtLeast(1), line) }
        Spacer(Modifier.height(6.dp))
    }
}
