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
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.sync.YtMusicSync
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.shell.LocalChromePadding
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val LOGIN_URL = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"

/**
 * Google sign-in for YouTube Music inside a WebView. The user types their own password on Google's page;
 * once the browser lands on music.youtube.com with a SAPISID cookie, Mouara keeps that cookie (plus the
 * visitor data and data-sync id from the page config) on this phone only, and starts a sync.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen() {
    val c = M.c
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var finishing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    DisposableEffect(Unit) {
        onDispose {
            web?.apply { stopLoading(); removeAllViews(); destroy() }
            web = null
        }
    }

    /** Reads VISITOR_DATA and DATASYNC_ID from the YouTube Music page. */
    suspend fun readConfig(view: WebView): Pair<String, String> {
        val done = CompletableDeferred<Pair<String, String>>()
        val js = "(function(){try{var c=window.ytcfg,y=window.yt&&window.yt.config_;" +
            "return JSON.stringify({v:(c&&c.get&&c.get('VISITOR_DATA'))||(y&&y.VISITOR_DATA)||''," +
            "d:(c&&c.get&&c.get('DATASYNC_ID'))||(y&&y.DATASYNC_ID)||''});}catch(e){return '{}';}})()"
        view.post {
            view.evaluateJavascript(js) { raw ->
                val parsed = runCatching {
                    val inner = Net.json.parseToJsonElement(raw).jsonPrimitive.content
                    val o = Net.json.parseToJsonElement(inner).jsonObject
                    (o["v"]?.jsonPrimitive?.content.orEmpty()) to (o["d"]?.jsonPrimitive?.content.orEmpty())
                }.getOrDefault("" to "")
                done.complete(parsed)
            }
        }
        return withTimeoutOrNull(5000) { done.await() } ?: ("" to "")
    }

    fun finish(view: WebView) {
        if (finishing) return
        val cookie = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
        if ("SAPISID=" !in cookie && "__Secure-3PAPISID=" !in cookie) return
        finishing = true
        scope.launch {
            // ytcfg is filled a moment after the page reports it finished.
            var cfg = readConfig(view)
            var tries = 0
            while (cfg.first.isBlank() && tries++ < 6) { delay(500); cfg = readConfig(view) }
            Prefs.ytCookie.value = cookie
            if (cfg.first.isNotBlank()) Prefs.ytVisitor.value = cfg.first
            Prefs.ytDataSyncId.value = YouTube.sanitizeDataSyncId(cfg.second)
            App.instance.restoreAccount()
            val info = runCatching { YouTube.accountInfo() }.getOrNull()
            if (info != null) {
                Prefs.ytName.value = info.name
                Prefs.ytHandle.value = info.handle.orEmpty()
                Prefs.ytAvatar.value = info.avatar.orEmpty()
            }
            PageCache.clear()
            Overlay.toast(if (info != null) tr("Log masuk sebagai ${info.name}", "Signed in as ${info.name}") else tr("Log masuk berjaya", "Signed in"))
            App.scope.launch { YtMusicSync.syncNow() }
            Nav.pop()
        }
    }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize().padding(top = top + 52.dp)) {
            Text(
                tr("Log masuk dengan akaun Google anda. Sesi disimpan dalam telefon ini sahaja, untuk menyegerak lagu disukai dan playlist.",
                    "Sign in with your Google account. The session stays on this phone only, to sync your liked songs and playlists."),
                style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            Box(
                Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp).padding(top = 6.dp, bottom = (LocalChromePadding.current - 40.dp).coerceAtLeast(12.dp))
                    .clip(RoundedRectangle(24.dp)).background(Color.White),
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                allowFileAccess = false
                                allowContentAccess = false
                                setSupportZoom(true)
                                builtInZoomControls = true
                                displayZoomControls = false
                                userAgentString = WebSettings.getDefaultUserAgent(ctx)
                            }
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                    loading = true
                                }

                                override fun onPageFinished(view: WebView, url: String?) {
                                    loading = false
                                    if (url != null && url.startsWith("https://music.youtube.com")) finish(view)
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest?, err: WebResourceError) {
                                    if (request?.isForMainFrame == true) {
                                        error = tr("Halaman gagal dimuat: ", "The page didn't load: ") + err.description
                                        loading = false
                                    }
                                }
                            }
                            web = this
                            loadUrl(LOGIN_URL)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                val busyAlpha by animateFloatAsState(if (loading || finishing) 1f else 0f, label = "busy")
                if (busyAlpha > 0.01f) {
                    Column(
                        Modifier.align(Alignment.Center).graphicsLayer { alpha = busyAlpha }
                            .clip(RoundedRectangle(20.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        if (finishing) {
                            Spacer(Modifier.height(10.dp))
                            Text(tr("Menyambung akaun…", "Connecting your account…"), style = M.t.footnote, color = Color.White)
                        }
                    }
                }
            }
            error?.let { msg ->
                Row(
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_info), null, tint = c.danger, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(msg, style = M.t.footnote, color = c.danger, modifier = Modifier.weight(1f))
                    Text(
                        tr("Cuba lagi", "Retry"), style = M.t.footnote, color = c.accent, textAlign = TextAlign.End,
                        modifier = Modifier.padding(start = 8.dp).clip(RoundedRectangle(8.dp)).background(c.chip)
                            .pressable({ error = null; web?.loadUrl(LOGIN_URL) }).padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
        TopBlurBar(rememberLayerBackdrop(), { 1f }, tr("Log masuk", "Sign in"), showBack = true)
    }
}
