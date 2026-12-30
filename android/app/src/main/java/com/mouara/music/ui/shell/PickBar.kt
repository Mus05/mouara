package com.mouara.music.ui.shell

import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.Downloads
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.Quality
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.Pick
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.glass.glass
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Over the bottom bar while songs are being chosen: what to do with all of them. */
@Composable
internal fun PickBar() {
    val c = M.c
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(Pick.open, enter = slideInVertically(spring(0.74f, 380f)) { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            val n = Pick.songs.size
            Row(
                Modifier.navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 8.dp).widthIn(max = 620.dp).fillMaxWidth().height(64.dp)
                    .glass(Capsule(), tint = androidx.compose.ui.graphics.Color(0xFF0B0D13).copy(0.58f), blur = 22.dp).padding(start = 8.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Act(R.drawable.ic_x, tr("Tutup", "Close"), true) { Pick.close() }
                Text(if (n == 0) tr("Pilih lagu", "Choose songs") else "$n " + tr("dipilih", "chosen"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp))
                Act(R.drawable.io_play, tr("Main", "Play"), n > 0) { val l = Pick.songs.toList(); Pick.close(); PlayerConn.play(l, 0, from = tr("Pilihan kau", "Your choice")) }
                Act(R.drawable.ic_list_ordered, tr("Main seterusnya", "Play next"), n > 0) { val l = Pick.songs.toList(); Pick.close(); PlayerConn.playNext(l); Overlay.toast(tr("${l.size} lagu dimain seterusnya", "${l.size} songs play next"), R.drawable.ic_list_ordered) }
                Act(R.drawable.ic_list_plus, tr("Tambah ke playlist", "Add to playlist"), n > 0) { val l = Pick.songs.toList(); Pick.close(); Actions.addToPlaylist(l) }
                Act(R.drawable.ic_ellipsis, tr("Lagi", "More"), n > 0) { val l = Pick.songs.toList(); Pick.close(); pickMore(l) }
                val from = Pick.playlist?.takeIf { Library.playlist(it)?.rule == null }
                if (from != null) Act(R.drawable.ic_trash, tr("Buang dari playlist", "Remove from playlist"), n > 0) {
                    val l = Pick.songs.toList(); Pick.close(); if (!com.mouara.music.ui.library.free(from)) return@Act
                    Library.editPlaylist(from) { p -> p.copy(songs = p.songs.filterNot { s -> l.any { it.id == s.id } }) }
                    Overlay.toast(tr("${l.size} lagu dibuang", "${l.size} songs removed"), R.drawable.ic_trash, tr("Batal", "Undo")) { Library.undoList(from) }
                } else Act(R.drawable.ic_download, tr("Muat turun", "Download"), n > 0) { val l = Pick.songs.toList(); Pick.close(); if (Downloads.start(l)) Overlay.toast(tr("Memuat turun ${l.size} lagu…", "Downloading ${l.size} songs…"), R.drawable.ic_download) }
            }
        }
    }
}

private fun pickMore(l: List<com.mouara.music.yt.Song>) = Overlay.sheet { dismiss ->
    com.mouara.music.ui.components.SheetTitle("${l.size} " + tr("lagu", "songs"))
    com.mouara.music.ui.components.MenuItem("Tag", R.drawable.ic_tag) { dismiss(); com.mouara.music.ui.library.tagSheet(l) }
    com.mouara.music.ui.components.MenuItem(tr("Radio daripada lagu ini", "Radio from these songs"), R.drawable.ic_radio) { dismiss(); Nav.push(Route.RadioMaker(l.filter { !it.isLocal }.take(5))) }
    com.mouara.music.ui.components.MenuItem(tr("Tambah ke barisan", "Add to queue"), R.drawable.ic_list_music) { dismiss(); PlayerConn.enqueue(l); Overlay.toast(tr("Ditambah ke barisan", "Added to queue"), R.drawable.ic_list_music) }
    com.mouara.music.ui.components.MenuItem(tr("Dengar kemudian", "Listen later"), R.drawable.ic_list_clock) { dismiss(); Library.later(l); Overlay.toast(tr("Ditambah ke Dengar kemudian", "Added to Listen later"), R.drawable.ic_list_clock) }
    com.mouara.music.ui.components.MenuItem(tr("Muat turun", "Download"), R.drawable.ic_download) { dismiss(); if (Downloads.start(l)) Overlay.toast(tr("Memuat turun ${l.size} lagu…", "Downloading ${l.size} songs…"), R.drawable.ic_download) }
    Spacer(Modifier.size(6.dp))
}

@Composable
private fun Act(icon: Int, label: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(46.dp).clip(CircleShape).pressable({ if (on) { Haptic.tap(); onClick() } }), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, tint = if (on) M.c.text else M.c.text3, modifier = Modifier.size(21.dp))
    }
}

/** Slides in when the internet goes away, with the way to what plays without it. */
@Composable
internal fun OfflineNote() {
    if (!Fx.offlineNote.now()) return
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val c = M.c
    var off by remember { mutableStateOf(false) }; var hidden by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        // A change from Wi-Fi to mobile data takes a moment in which there is no network: wait before saying so.
        fun look() { scope.launch { delay(2500); val o = !Quality.online(); if (o != off) { off = o; if (o) hidden = false } } }
        val cb = object : ConnectivityManager.NetworkCallback() { override fun onAvailable(network: Network) = look(); override fun onLost(network: Network) = look() }
        val ok = runCatching { cm.registerDefaultNetworkCallback(cb) }.isSuccess
        if (ok) look()
        onDispose { if (ok) runCatching { cm.unregisterNetworkCallback(cb) } }
    }
    LaunchedEffect(off) { if (off) { delay(9000); hidden = true } }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(off && !hidden, enter = slideInVertically(spring(0.7f, 360f)) { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            Row(
                Modifier.statusBarsPadding().padding(top = 8.dp, start = 20.dp, end = 20.dp).glass(Capsule(), tint = androidx.compose.ui.graphics.Color(0xFF0B0D13).copy(0.58f))
                    .pressable({ hidden = true; if (Nav.tab != Tab.Library) Nav.select(Tab.Library); Nav.push(Route.LibraryList("downloads")) }).padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_wifi), null, tint = c.danger, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(9.dp))
                Text(tr("Tiada internet · Lagu dimuat turun", "No internet · Downloaded songs"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1)
                Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.text3, modifier = Modifier.padding(start = 4.dp).size(16.dp))
            }
        }
    }
}
