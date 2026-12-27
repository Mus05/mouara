package com.mouara.music.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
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

/** Pulls the sp_dc value out of a Cookie header string. */
private fun spDcOf(cookies: String?): String? =
    cookies?.split(';')?.map { it.trim() }?.firstOrNull { it.startsWith("sp_dc=") }?.substringAfter('=')?.takeIf { it.isNotBlank() }

/**
 * Spotify sign-in on Spotify's own page inside a WebView (the user types their own password). When the browser
 * reaches open.spotify.com with an sp_dc cookie, the session is handed to [SpotifyAccount].
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SpotifyLoginScreen() {
    val c = M.c
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var finishing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var page by remember { mutableStateOf("") }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    DisposableEffect(Unit) { onDispose { web?.apply { stopLoading(); destroy() }; web = null } }

    fun finish() {
        if (finishing) return
        val spDc = spDcOf(CookieManager.getInstance().getCookie("https://open.spotify.com/")) ?: return
        finishing = true
        scope.launch {
            SpotifyAccount.signIn(spDc)
                .onSuccess { p ->
                    Overlay.toast(tr("Log masuk Spotify sebagai ${p.name}", "Signed in to Spotify as ${p.name}"))
                    Nav.pop(); Nav.push(Route.Spotify)
                }
                .onFailure { e -> finishing = false; error = e.message ?: tr("Log masuk Spotify gagal", "Spotify sign-in failed") }
        }
    }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize().padding(top = top + 52.dp)) {
            Text(
                tr("Log masuk dengan akaun Spotify anda untuk import lagu disukai dan semua playlist (termasuk peribadi). Sesi disimpan dalam telefon ini sahaja.",
                    "Sign in with your Spotify account to import your liked songs and every playlist (private ones too). The session stays on this phone only."),
                style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                // Which page is showing (helps when the page stays blank), and a manual way in.
                Text(
                    android.net.Uri.parse(page.ifBlank { SPOTIFY_LOGIN }).host.orEmpty(),
                    style = M.t.caption, color = c.text3, maxLines = 1, modifier = Modifier.weight(1f),
                )
                Text(
                    tr("Tampal kod sp_dc", "Paste sp_dc code"), style = M.t.caption, color = c.accent,
                    modifier = Modifier.clip(RoundedRectangle(8.dp)).pressable({
                        Overlay.prompt(tr("Kod sesi Spotify (sp_dc)", "Spotify session code (sp_dc)"), "AQ…", confirm = tr("Sambung", "Connect")) { v ->
                            finishing = true
                            scope.launch {
                                SpotifyAccount.signIn(v.removePrefix("sp_dc=").trim())
                                    .onSuccess { p -> Overlay.toast(tr("Log masuk Spotify sebagai ${p.name}", "Signed in to Spotify as ${p.name}")); Nav.pop(); Nav.push(Route.Spotify) }
                                    .onFailure { e -> finishing = false; error = e.message ?: tr("Kod tidak sah", "That code didn't work") }
                            }
                        }
                    }).padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
            Box(
                Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp).padding(top = 6.dp, bottom = (LocalChromePadding.current - 40.dp).coerceAtLeast(12.dp))
                    .clip(RoundedRectangle(24.dp)).background(Color(0xFF121212)),
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                            setBackgroundColor(0xFF121212.toInt())
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                allowFileAccess = false
                                allowContentAccess = false
                                cacheMode = WebSettings.LOAD_DEFAULT
                                // A desktop browser UA: the phone UA makes Spotify push its app (spotify:// / intent://), which a
                                // WebView cannot open and shows as a blank page.
                                userAgentString = SPOTIFY_UA
                                useWideViewPort = true
                                loadWithOverviewMode = true
                            }
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webChromeClient = android.webkit.WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { loading = true; page = url.orEmpty() }
                                override fun onPageFinished(view: WebView, url: String?) {
                                    loading = false
                                    page = url.orEmpty()
                                    if (url != null && url.startsWith("https://open.spotify.com")) finish()
                                }
                                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                                    if (url != null && url.startsWith("https://open.spotify.com")) finish()
                                }
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val scheme = request.url.scheme.orEmpty()
                                    // Ignore app links (spotify:, intent:, market:) instead of failing on them.
                                    return scheme != "https" && scheme != "http"
                                }
                                override fun onReceivedError(view: WebView, request: WebResourceRequest?, err: WebResourceError) {
                                    if (request?.isForMainFrame == true) { error = tr("Halaman gagal dimuat: ", "The page didn't load: ") + err.description; loading = false }
                                }
                            }
                            web = this
                            loadUrl(SPOTIFY_LOGIN)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                // Errors sit inside the page box, where the mini player can't cover them.
                error?.let { msg ->
                    Column(
                        Modifier.align(Alignment.Center).padding(20.dp).clip(RoundedRectangle(20.dp)).background(c.card).padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(msg, style = M.t.subhead, color = c.danger)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            tr("Cuba lagi", "Retry"), style = M.t.callout, color = c.accent,
                            modifier = Modifier.clip(RoundedRectangle(10.dp)).background(c.chip)
                                .pressable({ error = null; web?.loadUrl(SPOTIFY_LOGIN) }).padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
                val busy by animateFloatAsState(if (loading || finishing) 1f else 0f, label = "busy")
                if (busy > 0.01f) Column(
                    Modifier.align(Alignment.Center).graphicsLayer { alpha = busy }
                        .clip(RoundedRectangle(20.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                    if (finishing) {
                        Spacer(Modifier.height(10.dp))
                        Text(tr("Menyambung Spotify…", "Connecting Spotify…"), style = M.t.footnote, color = Color.White)
                    }
                }
            }
        }
        TopBlurBar(rememberLayerBackdrop(), { 1f }, tr("Log masuk Spotify", "Sign in to Spotify"), showBack = true)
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
