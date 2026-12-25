package com.mouara.music.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.mouara.music.ui.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.sync.SpotifyAccount
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SLabel
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.shell.LocalChromePadding
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.launch

private const val SPOTIFY_LOGIN = "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
private val SpotifyGreen = Color(0xFF1DB954)
private const val SPOTIFY_UA = "Mozilla/5.0 (X11; Linux x86_64; rv:153.0) Gecko/20100101 Firefox/153.0"

/**
 * Spotify sign-in on PC: the user signs in to open.spotify.com in their own browser and pastes the
 * `sp_dc` session cookie here. The session is handed to [SpotifyAccount] and stays on this PC.
 */
@Composable
fun SpotifyLoginScreen() {
    val c = M.c
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun connect(raw: String) {
        val v = raw.trim().removePrefix("sp_dc=").substringBefore(';').trim()
        if (v.length < 20) { error = tr("Itu bukan kod sp_dc.", "That isn't an sp_dc code."); return }
        busy = true; error = null
        scope.launch {
            SpotifyAccount.signIn(v)
                .onSuccess { Overlay.toast(tr("Spotify disambung: ${it.name}", "Spotify connected: ${it.name}")); Nav.pop(); Nav.push(com.mouara.music.ui.nav.Route.Spotify) }
                .onFailure { error = it.message ?: tr("Log masuk gagal", "Sign-in failed") }
            busy = false
        }
    }

    var manual by remember { mutableStateOf(false) }
    if (manual) {
        LargeTitleScreen(tr("Log masuk Spotify", "Sign in to Spotify"), actions = {}) {
            item(key = "steps") {
                SignInSteps(
                    color = SpotifyGreen,
                    intro = tr("Cara manual: log masuk dalam pelayar anda sendiri, kemudian salin kod sesi ke Mouara.",
                        "Manual way: sign in in your own browser, then copy the session code into Mouara."),
                    steps = listOf(
                        tr("Buka open.spotify.com dan log masuk.", "Open open.spotify.com and sign in."),
                        tr("Tekan F12 → tab Application → Cookies → https://open.spotify.com.", "Press F12 → Application tab → Cookies → https://open.spotify.com."),
                        tr("Salin nilai cookie bernama sp_dc.", "Copy the value of the cookie named sp_dc."),
                        tr("Kembali ke sini dan tekan Tampal.", "Come back here and press Paste."),
                    ),
                    openLabel = tr("Buka Spotify", "Open Spotify"), onOpen = { com.mouara.music.core.Desktop.open("https://open.spotify.com/") },
                    busy = busy, error = error,
                    onPaste = { connect(com.mouara.music.core.Desktop.paste()) },
                )
            }
            item(key = "auto") {
                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    Text(tr("Guna pelayar terbenam", "Use the built-in browser"), style = M.t.callout, color = c.accent,
                        modifier = Modifier.clip(RoundedRectangle(10.dp)).pressable({ manual = false }).padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
        }
        return
    }
    Column(Modifier.fillMaxSize().background(c.bg).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = com.mouara.music.ui.shell.LocalChromePadding.current)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            BackButton()
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(tr("Log masuk Spotify", "Sign in to Spotify"), style = M.t.title3, color = c.text)
                Text(
                    error ?: tr("Halaman Spotify sendiri. Mouara hanya membaca pustaka anda untuk diimport.", "Spotify's own page. Mouara only reads your library to import it."),
                    style = M.t.footnote, color = if (error != null) c.danger else c.text2,
                )
            }
            Text(tr("Cara manual", "Manual way"), style = M.t.callout, color = c.accent,
                modifier = Modifier.clip(RoundedRectangle(10.dp)).background(c.chip).pressable({ manual = true }).padding(horizontal = 14.dp, vertical = 8.dp))
        }
        var open by remember { mutableStateOf(true) }
        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedRectangle(24.dp)).background(c.card), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp), modifier = Modifier.padding(32.dp)) {
                if (open) CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                Text(
                    if (open) tr("Log masuk dalam tetingkap Spotify yang baru dibuka. Halaman ini akan tertutup sendiri bila selesai.",
                        "Sign in in the Spotify window that just opened. This page closes by itself when you're done.")
                    else tr("Tetingkap log masuk ditutup.", "The sign-in window was closed."),
                    style = M.t.body, color = c.text2, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                if (!open) com.mouara.music.ui.components.AccentButton(tr("Buka semula", "Open again"), R.drawable.ic_external_link, { open = true })
            }
        }
        if (open) com.mouara.music.ui.components.WebSignInWindow(
            tr("Log masuk Spotify", "Spotify sign-in"), "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F", "spotify", onClose = { open = false },
        ) { page ->
            if (!page.url.startsWith("https://open.spotify.com")) return@WebSignInWindow false
            val spDc = page.cookies(listOf("spotify.com")).split(';').map { it.trim() }
                .firstOrNull { it.startsWith("sp_dc=") }?.substringAfter('=')?.takeIf { it.isNotBlank() } ?: return@WebSignInWindow false
            val r = SpotifyAccount.signIn(spDc)
            r.onSuccess { Overlay.toast(tr("Spotify disambung: ${it.name}", "Spotify connected: ${it.name}")); Nav.pop(); Nav.push(com.mouara.music.ui.nav.Route.Spotify) }
                .onFailure { error = it.message ?: tr("Log masuk gagal", "Sign-in failed") }
            r.isSuccess
        }
    }
}

/** The signed-in Spotify account: profile, and every playlist ready to import into Mouara. */
@Composable
fun SpotifyScreen() {
    val c = M.c
    val name by Prefs.spotifyName.flow.collectAsState()
    val avatar by Prefs.spotifyAvatar.flow.collectAsState()
    val cookie by Prefs.spotifyCookie.flow.collectAsState()
    val progress by SpotifyAccount.progress.collectAsState()
    val busy by SpotifyAccount.busy.collectAsState()
    val lib by Library.data.collectAsState()
    var lists by remember { mutableStateOf<List<SpotifyAccount.PlaylistMeta>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(cookie) {
        if (cookie.isBlank()) { Nav.pop(); return@LaunchedEffect }
        runCatching { SpotifyAccount.playlists() }
            .onSuccess { lists = it; loadError = null }
            .onFailure { e -> loadError = e.message; if (e is SpotifyAccount.SessionExpired) SpotifyAccount.signOut() }
    }
    val imported = lib.playlists.filter { it.source == "spotify" }.associateBy { it.sourceRef }

    fun importOne(p: SpotifyAccount.PlaylistMeta) {
        if (SpotifyAccount.busy.value) { Overlay.toast(tr("Tunggu import semasa selesai", "Wait for the current import to finish")); return }
        App.scope.launch {
            SpotifyAccount.import(p, alsoLike = p.uri == SpotifyAccount.LIKED_URI)
                .onSuccess { n -> Overlay.toast(tr("$n lagu diimport", "Imported $n songs")) }
                .onFailure { Overlay.toast(it.message ?: tr("Gagal", "Failed")) }
        }
    }

    LargeTitleScreen("Spotify", actions = {}) {
        item(key = "profile") {
            SGroup {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(54.dp).clip(CircleShape).background(SpotifyGreen), contentAlignment = Alignment.Center) {
                        if (avatar.isNotBlank()) AsyncImage(avatar, null, Modifier.size(54.dp).clip(CircleShape))
                        else Text(name.ifBlank { "S" }.take(1).uppercase(), style = M.t.title2, color = Color.White)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name.ifBlank { "Spotify" }, style = M.t.headline.copy(fontWeight = FontWeight.SemiBold), color = c.text)
                        Text(progress.ifBlank { tr("Disambung", "Connected") }, style = M.t.subhead, color = if (busy) c.accent else c.text2, maxLines = 2)
                    }
                }
                SRow(R.drawable.ic_log_out, tr("Log keluar Spotify", "Sign out of Spotify"), danger = true, divider = false) {
                    Overlay.confirm(tr("Log keluar Spotify?", "Sign out of Spotify?"), tr("Playlist yang sudah diimport tetap disimpan.", "Playlists you already imported are kept."), tr("Log keluar", "Sign out")) {
                        SpotifyAccount.signOut(); Nav.pop()
                    }
                }
            }
            SLabel(tr("Pustaka Spotify · sentuh untuk import", "Spotify library · tap to import"))
        }
        val l = lists
        when {
            loadError != null -> item(key = "err") {
                Text(loadError.orEmpty(), style = M.t.subhead, color = c.danger, modifier = Modifier.padding(horizontal = 32.dp, vertical = 12.dp))
            }
            l == null -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.text3, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                }
            }
            else -> items(l, key = { it.uri }) { p ->
                val done = imported[p.uri]
                Row(
                    Modifier.fillMaxWidth().pressable({ importOne(p) }).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (p.uri == SpotifyAccount.LIKED_URI) Box(
                        Modifier.size(54.dp).clip(RoundedRectangle(8.dp)).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF4A2FBD), Color(0xFF9BB8C9)))),
                        contentAlignment = Alignment.Center,
                    ) { Icon(painterResource(R.drawable.io_heart), null, tint = Color.White, modifier = Modifier.size(24.dp)) }
                    else Artwork(p.image, Modifier.size(54.dp), RoundedRectangle(8.dp), hdSize = 226)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = M.t.body.copy(fontWeight = FontWeight.Medium), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(p.owner, if (p.count > 0) tr("${p.count} lagu", "${p.count} songs") else null,
                                done?.let { tr("Diimport · ${it.songs.size} lagu", "Imported · ${it.songs.size} songs") }).joinToString(" · "),
                            style = M.t.subhead, color = if (done != null) c.accent else c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        painterResource(if (done != null) R.drawable.ic_refresh_cw else R.drawable.ic_download), null,
                        tint = c.text2, modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
