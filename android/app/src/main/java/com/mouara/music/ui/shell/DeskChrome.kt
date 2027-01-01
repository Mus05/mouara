package com.mouara.music.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.VideoMode
import com.mouara.music.ui.alive.PlayPauseIcon
import com.mouara.music.ui.alive.SlideIn
import com.mouara.music.ui.alive.Spinner
import com.mouara.music.ui.alive.TapFx
import com.mouara.music.ui.alive.heartBurst
import com.mouara.music.ui.alive.sheen
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.AppIconArt
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.GlassIconButton
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.player.Bare
import com.mouara.music.ui.player.JumpButton
import com.mouara.music.ui.player.PlainVolume
import com.mouara.music.ui.player.PlayerOpen
import com.mouara.music.ui.player.Scrubber
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.poster
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The phone lying on its side (6.0): the same face as Mouara on the PC. A strip at the top with Mouara's name or the way back, the
 * search and the account; the menu as a pill of glass at the left; the player as a pill in the middle of the lower edge.
 *
 * A phone is half as high as a window on a PC. So that everything stands where it stands there, the page is laid out as if the screen
 * were [DeskHeight] high and drawn a little smaller ([deskScale]).
 */

private const val DeskHeight = 530f
/** How much smaller things are drawn on a screen of this height (in dp). A tablet has room enough. */
fun deskScale(height: Int): Float = (height / DeskHeight).coerceIn(0.70f, 1f)

val TopHeight = 60.dp
/** Left of every page lies the menu; the pages have a margin of their own of 18. */
val DeskInset = 89.dp
val DeskBarHeight = 64.dp
val DeskBarFoot = 11.dp

/** While the phone lies on its side the bars of the system are away, as in a full-screen window. A swipe from the edge brings them for a moment. */
object SystemBars { var away = false }

@Composable
internal fun HideSystemBars() {
    val view = LocalView.current
    DisposableEffect(view) {
        val w = (view.context as? android.app.Activity)?.window
        val bars = w?.let { WindowCompat.getInsetsController(it, view) }
        SystemBars.away = true; bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { SystemBars.away = false; bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@Composable
internal fun DeskChrome(hasSong: Boolean, picking: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - PlayerOpen.part(0.35f, 0.9f) }) {
        TopBar(Modifier.align(Alignment.TopCenter))
        // In the middle of the height, under Mouara's sign.
        val low = maxHeight < 640.dp
        Rail(if (low) maxHeight - 56.dp * 2 else maxHeight - (DeskBarHeight + DeskBarFoot + 10.dp) * 2, Modifier.align(Alignment.CenterStart))
        // What comes next, on Home: here and not on the page, so that it can be real glass over it.
        AnimatedVisibility(
            hasSong && Nav.current == Route.Home && maxWidth >= 860.dp && !picking, Modifier.align(Alignment.BottomEnd).padding(end = 30.dp, bottom = DeskBarHeight + DeskBarFoot + 14.dp + com.mouara.music.ui.screens.deskShelf(maxHeight) + 54.dp),
            enter = fadeIn() + slideInHorizontally(spring(0.82f, 260f)) { it / 5 }, exit = fadeOut(tween(120)),
        ) { com.mouara.music.ui.screens.NextCard(Modifier.width(if (low) 330.dp else 359.dp), floating = true) }
        AnimatedVisibility(
            hasSong && !picking, Modifier.align(Alignment.BottomCenter).padding(bottom = DeskBarFoot),
            enter = slideInVertically(spring(0.72f, 260f)) { it * 2 }, exit = slideOutVertically(spring(1f, 300f)) { it * 2 },
        ) { PlayerBar(Modifier.width(minOf(992.dp, this@BoxWithConstraints.maxWidth * if (low) 0.78f else 0.90f)).height(DeskBarHeight)) }
    }
}

// ------------------------------------------------------------------------------------------------ the strip at the top

@Composable
private fun TopBar(modifier: Modifier) {
    val c = M.c
    Box(modifier.fillMaxWidth().height(TopHeight)) {
        Box(Modifier.align(Alignment.CenterStart).padding(start = RailStart).width(Slim).pressable({ Nav.select(Tab.Home) }), contentAlignment = Alignment.Center) { AppIconArt(size = 32.dp) }
        Box(Modifier.align(Alignment.CenterStart).padding(start = DeskInset + 18.dp)) {
            val back = if (Nav.depth > 1) routeName(Nav.stack[Nav.depth - 2]) else null
            if (back == null) Text("Mouara", style = poster(18f), color = c.text)
            else Row(Modifier.height(40.dp).glass(Capsule(), lens = 10.dp, lensAmount = 18.dp, blur = 6.dp).pressable({ Haptic.tap(); Nav.pop() }).padding(start = 12.dp, end = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_chevron_left), tr("Balik", "Back"), tint = c.text, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(7.dp))
                Text(back, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
            }
        }
        Row(Modifier.align(Alignment.CenterEnd).padding(end = 30.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (Nav.current != Route.Search) Row(
                Modifier.width(286.dp).height(40.dp).glass(Capsule(), lens = 11.dp, lensAmount = 20.dp, blur = 6.dp).pressable({ Haptic.tap(); Nav.select(Tab.Search) }).padding(horizontal = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_search), null, tint = c.text, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(10.dp))
                Text(tr("Cari lagu, artis atau lirik", "Songs, artists or lyrics"), style = M.t.footnote.copy(fontWeight = FontWeight.Medium), color = c.text.copy(alpha = 0.92f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            GlassIconButton(R.drawable.ic_mic, { if (Nav.current != Route.Identify) Nav.push(Route.Identify) }, size = 40.dp, iconSize = 16.dp, contentDescription = tr("Kenal lagu", "Identify a song"))
            Account()
        }
    }
}

@Composable
private fun Account() {
    val avatar by Prefs.ytAvatar.flow.collectAsState(); val name by Prefs.ytName.flow.collectAsState()
    Box(Modifier.size(40.dp).glass(CircleShape, lens = 10.dp, lensAmount = 16.dp, blur = 6.dp).pressable({ if (Nav.current != Route.Account) Nav.push(Route.Account) }), contentAlignment = Alignment.Center) {
        if (avatar.isNotBlank()) AsyncImage(avatar, tr("Akaun", "Account"), Modifier.size(32.dp).clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else if (name.isNotBlank()) Text(name.take(1).uppercase(), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
        else Icon(painterResource(R.drawable.ic_user_round), tr("Akaun", "Account"), tint = Color.White, modifier = Modifier.size(16.dp))
    }
}

/** The name of a page for the button that leads back to it. */
fun routeName(r: Route): String = when (r) {
    Route.Home -> tabLabel(Tab.Home); Route.Explore -> tabLabel(Tab.Explore); Route.Radio -> tabLabel(Tab.Radio); Route.Library -> tabLabel(Tab.Library); Route.Geng -> tabLabel(Tab.Geng); Route.Search -> tabLabel(Tab.Search)
    is Route.AlbumPage -> r.seed?.title; is Route.ArtistPage -> r.seed?.title; is Route.PlaylistPage -> r.seed?.title; is Route.Browse -> r.title
    is Route.LocalPlaylistPage -> Library.playlist(r.id)?.name
    Route.Settings, is Route.SettingsPage -> tr("Tetapan", "Settings"); Route.Shelves -> tr("Semua rak", "All shelves")
    else -> null
} ?: tr("Balik", "Back")

// ------------------------------------------------------------------------------------------------ the menu

private val Slim = 64.dp
private val Broad = 208.dp
private val Usual = 48.5.dp
private val Pad = 9.dp
private val RailStart = 20.dp

private class Entry(val key: String, val label: String, val icon: Int, val on: Boolean, val menu: (() -> Unit)?, val go: () -> Unit)

/** Only signs; pulled to the right it grows wide and says what they mean. It lies over the page, so nothing moves when it opens. */
@Composable
private fun Rail(height: Dp, modifier: Modifier) {
    val lib by Library.data.collectAsState(); val moves = Fx.moves(); val scope = rememberCoroutineScope()
    var wide by remember { mutableStateOf(false) }; var touched by remember { mutableStateOf(0) }
    // It closes by itself when nobody needs it any more.
    LaunchedEffect(wide, touched) { if (wide) { delay(4500); wide = false } }
    BackHandler(wide) { wide = false }
    val p by animateFloatAsState(if (wide) 1f else 0f, if (moves) spring(0.80f, 330f) else snap(), label = "rail")
    // On a low screen the lines move closer together.
    val step = ((height - 46.dp) / 8).coerceIn(36.dp, Usual); val disc = step - 5.dp
    val inSettings = Nav.current == Route.Settings || Nav.current is Route.SettingsPage
    fun tab(t: Tab, icon: (Boolean) -> Int = { tabIcon(t, it) }): Entry { val on = Nav.tab == t && !inSettings; return Entry(t.name, tabLabel(t), icon(on), on, { tabShortcuts(t) }) { choose(t) } }
    val entries = listOf(
        tab(Tab.Home), tab(Tab.Search) { R.drawable.ic_search }, tab(Tab.Library), tab(Tab.Explore), tab(Tab.Radio), tab(Tab.Geng),
        Entry("settings", tr("Tetapan", "Settings"), R.drawable.ic_settings, inSettings, null) { Haptic.tap(); if (Nav.current != Route.Settings) Nav.push(Route.Settings) },
    )
    // As many playlists as fit between the signs and the "+", at most five.
    val lists = remember(lib.playlists, lib.savedPlaylists, lib.archived) { lib.playlists.filter { "playlist:${it.id}" !in lib.archived }.map { Triple(it.name, it.cover ?: it.songs.firstOrNull()?.thumbnail, Route.LocalPlaylistPage(it.id) as Route) to ({ Actions.playlistMenu(it.asPlaylist(), it.songs) } as () -> Unit) } +
        lib.savedPlaylists.map { Triple(it.title, it.thumbnail, Route.PlaylistPage(it.id, it) as Route) to null } }
    val room = ((height - step * (entries.size + 1) - 46.dp) / step).toInt().coerceIn(0, 5); val shown = lists.take(room)
    val at = entries.indexOfFirst { it.on }; val drop = remember { RailDrop(scope) }
    LaunchedEffect(at, moves) { drop.to(at, moves) }
    val shape = RoundedRectangle(31.dp)
    Column(
        modifier.padding(start = RailStart).width(Slim + (Broad - Slim) * p.coerceIn(0f, 1.06f))
            .pointerInput(Unit) { var x = 0f; detectHorizontalDragGestures(onDragStart = { x = 0f }) { ch, d -> ch.consume(); x += d; if (x > 24f && !wide) { wide = true; Haptic.tick() } else if (x < -24f && wide) wide = false } }
            .glass(shape, tint = Color(0xFF0A0C10).copy(alpha = 0.16f + 0.24f * p.coerceIn(0f, 1f)), blur = (9 + 7 * p.coerceIn(0f, 1f)).dp, lens = 20.dp, lensAmount = 34.dp).clip(shape)
            .padding(vertical = Pad)
            .drawBehind {
                // The white drop behind the chosen sign: its front edge hurries, the other follows, so it stretches on its way.
                val a = drop.seen.value; if (a <= 0.01f) return@drawBehind
                val s = step.toPx(); val inset = (Slim - disc).toPx() / 2; val gap = 2.5.dp.toPx()
                val y0 = drop.top.value * s + gap; val y1 = (drop.bottom.value + 1f) * s - gap; val w = size.width - inset * 2
                drawRoundRect(Color.White.copy(alpha = a), Offset(inset, y0), Size(w, (y1 - y0).coerceAtLeast(8f)), CornerRadius(minOf(w, disc.toPx()) / 2f))
            },
    ) {
        entries.forEach { e -> RailLine(Entry(e.key, e.label, e.icon, e.on, e.menu) { touched++; e.go() }, p, step) }
        Box(Modifier.padding(horizontal = 20.dp, vertical = 9.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.16f)))
        shown.forEach { (l, menu) -> RailList(l.first, l.second, Nav.current == l.third || (l.third as? Route.PlaylistPage)?.id?.let { it == (Nav.current as? Route.PlaylistPage)?.id } == true, p, step, menu) { Haptic.tap(); if (Nav.tab != Tab.Library) Nav.select(Tab.Library); if (Nav.current != l.third) Nav.push(l.third) } }
        RailLine(Entry("new", tr("Playlist baharu", "New playlist"), R.drawable.ic_plus, false, null) { Overlay.prompt(tr("Playlist baharu", "New playlist"), tr("Nama", "Name")) { n -> Library.createPlaylist(n) } }, p, step, quiet = true)
    }
}

/** Places are counted in lines, so a change of size needs no measuring. */
private class RailDrop(private val scope: kotlinx.coroutines.CoroutineScope) {
    val top = Animatable(0f); val bottom = Animatable(0f); val seen = Animatable(0f)
    fun to(i: Int, moves: Boolean) {
        if (i < 0) { scope.launch { seen.animateTo(0f, spring(1f, 600f)) }; return }
        val y = i.toFloat(); val still = !moves || seen.value < 0.05f
        scope.launch { if (moves) seen.animateTo(1f, spring(1f, 500f)) else seen.snapTo(1f) }
        if (still) { scope.launch { top.snapTo(y); bottom.snapTo(y) }; return }
        val down = y > top.value; val fast = spring<Float>(0.80f, 560f); val slow = spring<Float>(0.74f, 230f)
        scope.launch { top.animateTo(y, if (down) slow else fast) }; scope.launch { bottom.animateTo(y, if (down) fast else slow) }
    }
}

@Composable
private fun RailLine(e: Entry, p: Float, step: Dp, quiet: Boolean = false) {
    val lit by animateFloatAsState(if (e.on) 1f else 0f, if (Fx.moves()) spring(0.9f, 420f) else snap(), label = "lit")
    val ink = lerp(Color.White.copy(alpha = if (quiet) 0.72f else 0.96f), Color(0xFF0A0B0F), lit)
    Row(Modifier.fillMaxWidth().height(step).semantics { selected = e.on }.pressable(e.go, e.menu), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(Slim), contentAlignment = Alignment.Center) { Icon(painterResource(e.icon), e.label, tint = ink, modifier = Modifier.size(19.dp)) }
        if (p > 0.05f) Text(e.label, style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold), color = ink, maxLines = 1, softWrap = false, modifier = Modifier.graphicsLayer { val a = ((p - 0.25f) / 0.6f).coerceIn(0f, 1f); alpha = a; translationX = (1f - a) * -10.dp.toPx() })
    }
}

@Composable
private fun RailList(name: String, cover: String?, on: Boolean, p: Float, step: Dp, menu: (() -> Unit)?, go: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(step).pressable(go, menu), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(Slim), contentAlignment = Alignment.Center) { Artwork(cover, Modifier.size(34.dp).then(if (on) Modifier.drawBehind { drawRoundRect(Color.White, Offset(-2.5.dp.toPx(), -2.5.dp.toPx()), Size(size.width + 5.dp.toPx(), size.height + 5.dp.toPx()), CornerRadius(12.5.dp.toPx())) } else Modifier), RoundedRectangle(10.dp), hdSize = 120) }
        if (p > 0.05f) Text(name, style = M.t.subhead.copy(fontWeight = FontWeight.Medium), color = Color.White, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 14.dp).graphicsLayer { val a = ((p - 0.25f) / 0.6f).coerceIn(0f, 1f); alpha = a; translationX = (1f - a) * -10.dp.toPx() })
    }
}

// ------------------------------------------------------------------------------------------------ the player

@Composable
private fun PlayerBar(modifier: Modifier) {
    val c = M.c; val song by NowPlaying.song.collectAsState(); val playing by NowPlaying.playing.collectAsState(); val buffering by NowPlaying.buffering.collectAsState()
    val shuffle by PlayerConn.shuffle.collectAsState(); val repeat by PlayerConn.repeat.collectAsState(); val lib by Library.data.collectAsState(); val s = song ?: return
    val liked = lib.likedAt.containsKey(s.id); val slide = Fx.on(Fx.titleSlide); val marquee = Fx.on(Fx.miniMarquee); val soft = Color.White.copy(alpha = 0.62f); val jumps = Fx.jumpButtons.now()
    fun openAt(lyrics: Boolean, queue: Boolean) { Nav.lyricsOpen = lyrics; Nav.queueOpen = queue; Nav.playerOpen = true }
    Row(
        modifier.graphicsLayer { val k = Chrome.kick; scaleY = 1f + k; scaleX = 1f - k * 0.3f }.glass(Capsule(), tint = Color(0xFF0A0C10).copy(alpha = 0.20f), blur = 15.dp, lens = 22.dp, lensAmount = 40.dp)
            .then(if (Fx.on(Fx.glassSheen)) Modifier.clip(Capsule()).sheen(s.id, true, 0.22f) else Modifier).padding(start = 10.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The song: opens the whole player. Swiped sideways it changes, as in the small player held upright.
        Row(
            Modifier.weight(1f).pointerInput(s.id) { var x = 0f; detectHorizontalDragGestures(onDragStart = { x = 0f }, onDragEnd = { if (x < -90f) { Haptic.tick(); PlayerConn.next() } else if (x > 90f) { Haptic.tick(); PlayerConn.prev() } }) { ch, d -> ch.consume(); x += d } }
                .pressable({ openAt(false, false) }), verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(s.thumbnail, Modifier.size(46.dp).onGloballyPositioned { if (PlayerOpen.p.value < 0.002f) TapFx.target = it.boundsInRoot().center }, RoundedRectangle(14.dp), hdSize = 226)
            Spacer(Modifier.width(11.dp))
            Box(Modifier.weight(1f, fill = false)) { SlideIn(s, slide, contentKey = { it.id }) { x -> Column {
                Text(x.title, style = M.t.subhead.copy(fontWeight = FontWeight.SemiBold, lineHeight = 17.sp, letterSpacing = (-0.15).sp), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = if (marquee) Modifier.basicMarquee(iterations = 3, initialDelayMillis = 3000, repeatDelayMillis = 4000) else Modifier)
                Text(x.artistText, style = M.t.caption.copy(lineHeight = 15.sp), color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            } } }
            Spacer(Modifier.width(2.dp))
            Box(Modifier.heartBurst(liked, s.id, c.accent)) { Bare(if (liked) R.drawable.io_heart else R.drawable.ic_heart, if (liked) c.accent else c.text, 17.dp, if (liked) tr("Buang suka", "Unlike") else tr("Suka", "Like"), box = 38.dp) { Library.toggleLike(s) } }
        }
        // The buttons, and under them the time.
        Column(Modifier.weight(1.35f).widthIn(max = 400.dp).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.height(37.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Bare(R.drawable.ic_shuffle, if (shuffle) c.accent else soft, 15.dp, tr("Rawak", "Shuffle"), spin = 180f, box = 37.dp) { PlayerConn.toggleShuffle() }
                if (jumps) JumpButton(-1, c.text)
                Bare(R.drawable.io_play_back, c.text, 22.dp, tr("Lagu sebelum", "Previous song"), push = -1, box = 40.dp) { PlayerConn.prev() }
                Box(Modifier.width(52.dp).fillMaxHeight().pressable({ Haptic.tap(); PlayerConn.toggle() }), contentAlignment = Alignment.Center) { if (buffering && !playing) Spinner(c.text, 21.dp, 2.2.dp) else PlayPauseIcon(playing, c.text, 25.dp, 1.5f) }
                Bare(R.drawable.io_play_forward, c.text, 22.dp, tr("Lagu seterusnya", "Next song"), push = 1, box = 40.dp) { PlayerConn.next() }
                if (jumps) JumpButton(1, c.text)
                Bare(if (repeat == 2) R.drawable.ic_repeat_1 else R.drawable.ic_repeat, if (repeat != 0) c.accent else soft, 15.dp, tr("Ulang", "Repeat"), spin = 360f, box = 37.dp) { PlayerConn.cycleRepeat() }
            }
            Scrubber(c.text, inline = true, tall = 20.dp, line = 4.dp)
        }
        // Lyrics, queue, sound, volume, video, the whole screen.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
            val video by VideoMode.wanted.collectAsState()
            Bare(R.drawable.ic_message_square_quote, c.text, 16.dp, tr("Lirik", "Lyrics"), box = 36.dp) { openAt(true, false) }
            Bare(R.drawable.ic_list_music, c.text, 16.dp, tr("Barisan", "Queue"), box = 36.dp) { openAt(false, true) }
            Bare(R.drawable.ic_audio_lines, c.text, 16.dp, tr("Studio bunyi", "Sound studio"), box = 36.dp) { if (Nav.current != Route.Equalizer) Nav.push(Route.Equalizer) }
            if (Fx.showVolume.now()) PlainVolume(c.text, Modifier.weight(1f, fill = false).widthIn(max = 104.dp), sign = 24.dp)
            if (!s.isLocal) Bare(R.drawable.ic_clapperboard, if (video) c.accent else c.text, 16.dp, "Video", box = 36.dp) { VideoMode.toggle(); if (!video) openAt(false, false) }
            Bare(R.drawable.ic_maximize_2, c.text, 16.dp, tr("Buka pemain", "Open the player"), box = 36.dp) { openAt(false, false) }
        }
    }
}
