package com.mouara.music.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.playback.Loop
import com.mouara.music.ui.alive.PlayPauseIcon
import com.mouara.music.ui.alive.RollTime
import com.mouara.music.ui.alive.SlideIn
import com.mouara.music.ui.alive.Spinner
import com.mouara.music.ui.alive.bassGlow
import com.mouara.music.ui.alive.heartBurst
import com.mouara.music.ui.alive.sheen
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.player.FancyLine
import com.mouara.music.ui.player.JumpButton
import com.mouara.music.ui.player.ScrubExtras
import com.mouara.music.ui.player.rememberLevels
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.basicMarquee
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.mouara.music.core.formatTime
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.Repeat
import com.mouara.music.ui.components.AppIconArt
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.painterResource
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.Mono

/** Width of the sidebar including its outer margin; the content starts right after it. */
val SidebarWidth = 264.dp
val PlayerBarHeight = 84.dp

/** Apple-Music-style desktop chrome: a sidebar on the left and a floating glass player bar at the bottom. */
@Composable
fun DesktopChrome(hasSong: Boolean) {
    Box(Modifier.fillMaxSize()) {
        Sidebar(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(SidebarWidth).padding(start = 12.dp, top = 12.dp, bottom = 12.dp))
        if (hasSong) PlayerBar(
            Modifier.align(Alignment.BottomCenter).padding(start = SidebarWidth + 14.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().height(PlayerBarHeight),
        )
    }
}

private fun openLibrary(kind: String) {
    Nav.playerOpen = false
    if (Nav.tab != Tab.Library) Nav.select(Tab.Library)
    if (Nav.current != Route.LibraryList(kind)) Nav.push(Route.LibraryList(kind))
}

private fun openInLibrary(route: Route) {
    Nav.playerOpen = false
    if (Nav.tab != Tab.Library) Nav.select(Tab.Library)
    if (Nav.current != route) Nav.push(route)
}

@Composable
private fun Sidebar(modifier: Modifier = Modifier) {
    val c = M.c
    val lib by Library.data.collectAsState()
    val name by Prefs.ytName.flow.collectAsState()
    val cookie by Prefs.ytCookie.flow.collectAsState()
    Column(
        modifier.shadow(if (c.dark) 0.dp else 18.dp, RoundedRectangle(26.dp), ambientColor = Color.Black.copy(alpha = 0.08f), spotColor = Color.Black.copy(alpha = 0.08f))
            .clip(RoundedRectangle(26.dp)).background(if (c.dark) c.card else c.bgElevated)
            .border(0.6.dp, c.line.copy(alpha = if (c.dark) 0.9f else 0.6f), RoundedRectangle(26.dp)),
    ) {
        Row(Modifier.padding(start = 18.dp, end = 14.dp, top = 18.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIconArt(size = 30.dp)
            Spacer(Modifier.width(10.dp))
            Text("Mouara", style = M.t.title3.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp), color = c.text)
        }
        // Search field look-alike: jumps to the Search tab.
        Row(
            Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(40.dp).clip(Capsule()).background(c.chip)
                .pressable({ Nav.playerOpen = false; Nav.select(Tab.Search) }).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_search), null, tint = if (Nav.tab == Tab.Search) c.accent else c.text2, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(10.dp))
            Text(tr("Cari", "Search"), style = M.t.subhead, color = c.text2, modifier = Modifier.weight(1f))
            Text("Ctrl F", style = M.t.caption2.copy(fontFamily = Mono), color = c.text3)
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
            items(listOf(Tab.Home, Tab.Explore, Tab.Radio, Tab.Library), key = { it.name }) { t ->
                val sel = Nav.tab == t && Nav.depth == 1
                SideItem(tabIcon(t, sel), tabLabel(t), sel, tintIcon = true, onMenu = { tabShortcuts(t) }) { Nav.playerOpen = false; Nav.select(t) }
            }
            item(key = "lib-label") { SideLabel(tr("Pustaka", "Library")) }
            item(key = "liked") { LibItem(R.drawable.ic_heart, tr("Lagu disukai", "Liked songs"), "liked", lib.liked.size) }
            item(key = "albums") { LibItem(R.drawable.ic_disc_3, tr("Album", "Albums"), "albums", lib.albums.size) }
            item(key = "artists") { LibItem(R.drawable.ic_mic_vocal, tr("Artis", "Artists"), "artists", lib.artists.size) }
            item(key = "downloads") { LibItem(R.drawable.ic_download, tr("Dimuat turun", "Downloads"), "downloads", lib.downloads.size) }
            item(key = "history") { LibItem(R.drawable.ic_clock, tr("Sejarah", "History"), "history", 0) }
            item(key = "pl-label") {
                SideLabel(tr("Playlist", "Playlists")) {
                    Box(
                        Modifier.size(26.dp).clip(CircleShape).pressable({
                            Overlay.prompt(tr("Playlist baharu", "New playlist"), tr("Nama", "Name")) { n -> Library.createPlaylist(n) }
                        }),
                        contentAlignment = Alignment.Center,
                    ) { Icon(painterResource(R.drawable.ic_plus), tr("Playlist baharu", "New playlist"), tint = c.text2, modifier = Modifier.size(16.dp)) }
                }
            }
            if (lib.playlists.isEmpty() && lib.savedPlaylists.isEmpty()) item(key = "pl-empty") {
                Text(tr("Belum ada playlist", "No playlists yet"), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
            items(lib.playlists, key = { "lp-" + it.id }) { p ->
                val route = Route.LocalPlaylistPage(p.id)
                PlaylistItem(p.name, p.cover, Nav.current == route, { Actions.playlistMenu(p.asPlaylist(), p.songs) }) { openInLibrary(route) }
            }
            items(lib.savedPlaylists, key = { "sp-" + it.id }) { p ->
                val sel = (Nav.current as? Route.PlaylistPage)?.id == p.id
                PlaylistItem(p.title, p.thumbnail, sel, null) { openInLibrary(Route.PlaylistPage(p.id, p)) }
            }
        }
        Box(Modifier.fillMaxWidth().height(0.6.dp).background(c.line))
        Row(
            Modifier.fillMaxWidth().pressable({ Nav.playerOpen = false; if (Nav.current != Route.Settings) Nav.push(Route.Settings) }).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            com.mouara.music.ui.screens.ProfileButton()
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    name.ifBlank { if (cookie.isBlank()) tr("Belum log masuk", "Not signed in") else tr("Akaun disambung", "Account connected") },
                    style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(tr("Tetapan", "Settings"), style = M.t.caption, color = c.text2)
            }
            Icon(painterResource(R.drawable.ic_settings), null, tint = c.text2, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SideLabel(text: String, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = M.t.caption2.copy(letterSpacing = 0.8.sp), color = M.c.text3, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
private fun SideItem(icon: Int, label: String, selected: Boolean, count: Int = 0, tintIcon: Boolean = false, onMenu: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = M.c
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(RoundedRectangle(12.dp)).background(if (selected) c.accent.copy(alpha = if (c.dark) 0.20f else 0.12f) else Color.Transparent)
            .pressable(onClick, onMenu).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = if (selected || tintIcon) c.accent else c.text2, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            label, style = M.t.callout.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium), color = c.text,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (count > 0) Text("$count", style = M.t.caption, color = c.text3)
    }
}

@Composable
private fun LibItem(icon: Int, label: String, kind: String, count: Int) =
    SideItem(icon, label, Nav.current == Route.LibraryList(kind), count) { openLibrary(kind) }

@Composable
private fun PlaylistItem(name: String, cover: String?, selected: Boolean, onMenu: (() -> Unit)?, onClick: () -> Unit) {
    val c = M.c
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedRectangle(12.dp)).background(if (selected) c.accent.copy(alpha = if (c.dark) 0.20f else 0.12f) else Color.Transparent)
            .pressable(onClick, onMenu).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(cover, Modifier.size(30.dp), RoundedRectangle(7.dp), hdSize = 120)
        Spacer(Modifier.width(10.dp))
        Text(name, style = M.t.callout, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// --------------------------------------------------------------------------------------------- player bar

@Composable
private fun PlayerBar(modifier: Modifier = Modifier) {
    val c = M.c
    val song by NowPlaying.song.collectAsState()
    val playing by NowPlaying.playing.collectAsState()
    val buffering by NowPlaying.buffering.collectAsState()
    val shuffle by PlayerConn.shuffle.collectAsState()
    val repeat by PlayerConn.repeat.collectAsState()
    val lib by Library.data.collectAsState()
    val mini by Prefs.miniPlayer.flow.collectAsState()
    val s = song ?: return
    val liked = lib.likedAt.containsKey(s.id)
    val slide = Fx.on(Fx.titleSlide); val marquee = Fx.on(Fx.miniMarquee); val glows = Fx.on(Fx.playGlow) && playing && !Nav.playerOpen
    val levels = rememberLevels(glows, slow = true)
    Row(
        // Wobbles when a song lands in it (ui/alive/TapFx.kt).
        modifier.graphicsLayer { val k = Chrome.kick; scaleY = 1f + k; scaleX = 1f - k * 0.3f }.glass(RoundedRectangle(28.dp), tint = c.glassTint).then(if (Fx.on(Fx.glassSheen)) Modifier.clip(RoundedRectangle(28.dp)).sheen(s.id, true, 0.26f) else Modifier).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Song: click to open the full player.
        Row(Modifier.weight(1f).pressable({ Nav.playerOpen = true }), verticalAlignment = Alignment.CenterVertically) {
            Artwork(s.thumbnail, Modifier.size(56.dp).onGloballyPositioned { com.mouara.music.ui.alive.TapFx.target = it.boundsInRoot().center }, RoundedRectangle(12.dp), hdSize = 226)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f, fill = false)) { SlideIn(s, slide, contentKey = { it.id }) { s -> Column {
                Text(s.title, style = M.t.callout.copy(fontWeight = FontWeight.Bold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = if (marquee) Modifier.basicMarquee(iterations = 3, initialDelayMillis = 3000, repeatDelayMillis = 4000) else Modifier)
                Text(s.artistText, style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } } }
            Spacer(Modifier.width(6.dp))
            Box(Modifier.heartBurst(liked, s.id, c.accent)) { BarIcon(if (liked) R.drawable.io_heart else R.drawable.ic_heart, if (liked) c.accent else c.text2, label = if (liked) tr("Buang suka", "Unlike") else tr("Suka", "Like")) { Library.toggleLike(s) } }
        }
        // Transport + scrubber.
        Column(Modifier.weight(1.35f).widthIn(max = 620.dp).padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val jumps = Fx.jumpButtons.now()
                BarIcon(R.drawable.ic_shuffle, if (shuffle) c.accent else c.text2, 18.dp, tr("Rawak", "Shuffle"), spin = 180f) { PlayerConn.toggleShuffle() }
                if (jumps) JumpButton(-1, c.text)
                BarIcon(R.drawable.io_play_back, c.text, 22.dp, tr("Lagu sebelum", "Previous song"), push = -1) { PlayerConn.prev() }
                Box(Modifier.bassGlow(glows, c.text) { levels.frame; levels.beat }.size(40.dp).clip(CircleShape).background(c.text).pressable({ PlayerConn.toggle() }), contentAlignment = Alignment.Center) {
                    if (buffering && playing) Spinner(c.bg, 18.dp, 2.dp)
                    else PlayPauseIcon(playing, c.bg, 18.dp, 1.5f)
                }
                BarIcon(R.drawable.io_play_forward, c.text, 22.dp, tr("Lagu seterusnya", "Next song"), push = 1) { PlayerConn.next() }
                if (jumps) JumpButton(1, c.text)
                BarIcon(if (repeat == Repeat.ONE) R.drawable.ic_repeat_1 else R.drawable.ic_repeat, if (repeat != Repeat.OFF) c.accent else c.text2, 18.dp, tr("Ulang", "Repeat"), spin = 360f) { PlayerConn.cycleRepeat() }
            }
            BarScrubber(c.text)
        }
        // Lyrics, queue, volume, mini player.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
            BarNote(c.text2)
            BarIcon(R.drawable.ic_message_square_quote, c.text2, label = tr("Lirik", "Lyrics")) { Nav.queueOpen = false; Nav.lyricsOpen = true; Nav.playerOpen = true }
            BarIcon(R.drawable.ic_list_music, c.text2, label = tr("Barisan", "Queue")) { Nav.lyricsOpen = false; Nav.queueOpen = true; Nav.playerOpen = true }
            // Clicking the song opens the player too, so in a narrower window its button makes room.
            val roomy = com.mouara.music.ui.LocalConfiguration.current.screenWidthDp >= 1400
            val tight = com.mouara.music.ui.LocalConfiguration.current.screenWidthDp < 1120 // else the last icon is squeezed
            // Beside a note only the loudspeaker stays; the wheel over it still changes the volume.
            BarVolume(c.text, Modifier.width(if (roomy) 128.dp else if (hasNote()) 36.dp else if (tight) 66.dp else 96.dp))
            val video by com.mouara.music.playback.VideoMode.state.collectAsState()
            if (!s.isLocal) BarIcon(R.drawable.ic_clapperboard, if (video != com.mouara.music.playback.VideoMode.State.Off) c.accent else c.text2, label = "Video") { com.mouara.music.playback.VideoMode.toggle() }
            BarIcon(R.drawable.ic_app_window, if (mini) c.accent else c.text2, label = tr("Pemain mini", "Mini player")) { Prefs.miniPlayer.value = !mini }
            if (roomy) BarIcon(R.drawable.ic_maximize_2, c.text2, label = tr("Buka pemain", "Open the player")) { Nav.lyricsOpen = false; Nav.queueOpen = false; Nav.playerOpen = true }
        }
    }
}

@Composable
private fun BarIcon(icon: Int, tint: Color, size: Dp = 19.dp, label: String? = null, spin: Float = 0f, push: Int = 0, onClick: () -> Unit) {
    val scope = rememberCoroutineScope(); val turn = remember { Animatable(0f) }
    Box(Modifier.size(36.dp).clip(CircleShape).pressable({
        // Shuffle and repeat turn, previous and next push the way they point.
        if (spin != 0f && Fx.live(Fx.iconMorph)) scope.launch { turn.snapTo(-spin); turn.animateTo(0f, spring(0.72f, 180f)) }
        if (push != 0 && Fx.live(Fx.nudge)) scope.launch { turn.snapTo(push * 7f); turn.animateTo(0f, spring(0.38f, 420f)) }
        onClick()
    }), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, tint = tint, modifier = Modifier.size(size).graphicsLayer { if (push != 0) translationX = turn.value.dp.toPx() else if (spin == 180f) rotationX = turn.value else rotationZ = turn.value })
    }
}

/** Whether [BarNote] says anything. A narrow window has no room for it; the player shows the same. */
@Composable
private fun hasNote(): Boolean {
    val at by NowPlaying.sleepAt.collectAsState(); val songs by NowPlaying.sleepSongs.collectAsState(); val a by Loop.a.collectAsState()
    val says = at > 0 || songs > 0 || a != null || Prefs.speed.now() != 1f || Prefs.pitch.now() != 1f || Fx.privateSession.now()
    return says && com.mouara.music.ui.LocalConfiguration.current.screenWidthDp >= 1180
}

/** Only while it applies: what the sleep timer has left, a changed tempo, a repeated part, a private session. Click to change it. */
@Composable
private fun BarNote(tint: Color) {
    val at by NowPlaying.sleepAt.collectAsState(); val songs by NowPlaying.sleepSongs.collectAsState(); val a by Loop.a.collectAsState(); val b by Loop.b.collectAsState()
    val speed = Prefs.speed.now(); val pitch = Prefs.pitch.now()
    if (!hasNote()) return
    val (icon, text, act) = when {
        songs > 0 -> Triple(R.drawable.ic_moon, "$songs", { Actions.sleepTimer() })
        at > 0 -> {
            var now by remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
            androidx.compose.runtime.LaunchedEffect(at) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
            Triple(R.drawable.ic_moon, formatTime((at - now).coerceAtLeast(0)), { Actions.sleepTimer() })
        }
        a != null -> Triple(R.drawable.ic_repeat, if (b == null) "A" else "A-B", { if (b == null) Loop.mark() else Loop.clear() })
        speed != 1f || pitch != 1f -> Triple(R.drawable.ic_gauge, "%.2f".format(java.util.Locale.US, speed).trimEnd('0').trimEnd('.') + "×", { Actions.tempoPitch() })
        else -> Triple(R.drawable.ic_eye_off, "", { Fx.privateSession.value = false; Overlay.toast(tr("Sejarah disimpan semula", "History is kept again"), R.drawable.ic_clock) })
    }
    Row(Modifier.padding(end = 6.dp).clip(Capsule()).background(tint.copy(alpha = 0.12f)).pressable(act).padding(horizontal = 9.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(13.dp))
        if (text.isNotEmpty()) { Spacer(Modifier.width(5.dp)); Text(text, style = M.t.caption, color = tint, maxLines = 1) }
    }
}

/** Elapsed time, seek bar, time left: click anywhere or drag to seek. */
@Composable
private fun BarScrubber(fg: Color) {
    val pos by NowPlaying.position.collectAsState()
    val dur by NowPlaying.duration.collectAsState()
    val buffered by NowPlaying.buffered.collectAsState()
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(0f) }
    val frac = if (dragging) dragFrac else if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val shown = if (dragging) (dragFrac * dur).toLong() else pos
    val time = M.t.caption.copy(fontFamily = Mono, fontSize = 11.sp)
    val look = Fx.scrubStyle.now(); val total = Fx.timeTotal.now()
    Row(Modifier.fillMaxWidth().height(22.dp), verticalAlignment = Alignment.CenterVertically) {
        RollTime(formatTime(shown), time, fg.copy(alpha = 0.6f), Modifier.width(40.dp), still = dragging)
        Box(
            Modifier.weight(1f).fillMaxHeight()
                .pointerInput(dur) { detectTapGestures { o -> if (dur > 0) PlayerConn.seek((o.x / size.width * dur).toLong()) } }
                .pointerInput(dur) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragging = true; dragFrac = (o.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { if (dur > 0) PlayerConn.seek((dragFrac * dur).toLong()); dragging = false },
                        onDragCancel = { dragging = false },
                    ) { ch, _ -> dragFrac = (ch.position.x / size.width).coerceIn(0f, 1f) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            if (look != "plain") FancyLine(look, frac, fg, dragging)
            else Box(Modifier.fillMaxWidth().height(if (dragging) 7.dp else 4.dp).clip(Capsule()).background(fg.copy(alpha = 0.14f))) {
                Box(Modifier.fillMaxWidth(buffered.coerceIn(0f, 1f)).fillMaxHeight().background(fg.copy(alpha = 0.10f)))
                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(fg.copy(alpha = 0.85f)))
            }
            ScrubExtras(frac, dragging, dur, fg, if (dragging) 7.dp else 4.dp)
        }
        // A click changes between the whole length and what is left.
        RollTime(if (total) "-" + formatTime((dur - shown).coerceAtLeast(0)) else formatTime(dur), time, fg.copy(alpha = 0.6f), Modifier.width(if (total) 46.dp else 40.dp).pressable({ Fx.timeTotal.value = !total }), end = true, still = dragging)
    }
}

@Composable
private fun BarVolume(fg: Color, modifier: Modifier = Modifier) {
    val vol by Prefs.volume.flow.collectAsState()
    var before by remember { mutableFloatStateOf(1f) }
    Row(
        modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent()
                    if (e.type == PointerEventType.Scroll) {
                        PlayerConn.setVolume(Prefs.volume.value - (e.changes.firstOrNull()?.scrollDelta?.y ?: 0f) * 0.05f)
                        e.changes.forEach { it.consume() }
                    }
                }
            }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarIcon(if (vol <= 0.001f) R.drawable.ic_volume else if (vol < 0.5f) R.drawable.ic_volume_1 else R.drawable.ic_volume_2, fg.copy(alpha = 0.7f)) {
            if (vol > 0.001f) { before = vol; PlayerConn.setVolume(0f) } else PlayerConn.setVolume(before.coerceAtLeast(0.2f))
        }
        Box(
            Modifier.weight(1f).height(26.dp)
                .pointerInput(Unit) { detectTapGestures { o -> PlayerConn.setVolume(o.x / size.width) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { ch, _ -> PlayerConn.setVolume(ch.position.x / size.width) } },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(Capsule()).background(fg.copy(alpha = 0.14f))) {
                Box(Modifier.fillMaxWidth(vol.coerceIn(0f, 1f)).fillMaxHeight().background(fg.copy(alpha = 0.75f)))
            }
        }
    }
}
