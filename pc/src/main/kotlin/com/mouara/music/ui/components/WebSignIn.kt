package com.mouara.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mouara.music.core.AppDirs
import com.mouara.music.core.tr
import com.mouara.music.ui.theme.M
import io.github.kdroidfilter.webview.web.WebView
import io.github.kdroidfilter.webview.web.rememberWebViewNavigator
import io.github.kdroidfilter.webview.web.rememberWebViewState
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/** What a sign-in page exposes to Mouara once it has loaded. */
class SignInPage(
    val url: String,
    /**
     * "name=value; name=value" of every cookie the browser holds for the given sites (for example
     * "youtube.com"), including HttpOnly ones and ones set on a parent domain.
     */
    val cookies: suspend (sites: List<String>) -> String,
    val evaluate: suspend (script: String) -> String,
)

/** Where the embedded browser keeps its profile (cookies), so sign-ins survive restarts and can be cleared. */
fun webProfileDir(name: String): File = File(AppDirs.cache.parentFile, "web-$name")

/**
 * The browser's whole cookie store, HttpOnly cookies included. It has to be read on the UI thread: from any
 * other thread WebView2 answers with an empty list, which made sign-in look as if it never finished.
 * (The library's own per-URL lookup runs off that thread, and also misses cookies set on a parent domain.)
 */
private fun storedCookies(cookieManager: Any): List<Triple<String, String, String>> = runCatching {
    val panel = cookieManager.javaClass.getDeclaredField("panel").apply { isAccessible = true }.get(cookieManager) ?: return emptyList()
    var list: List<*>? = null
    val read = Runnable { list = runCatching { panel.javaClass.getMethod("getCookies").invoke(panel) as? List<*> }.getOrNull() }
    if (javax.swing.SwingUtilities.isEventDispatchThread()) read.run() else javax.swing.SwingUtilities.invokeAndWait(read)
    list.orEmpty().mapNotNull { c ->
        c ?: return@mapNotNull null
        val domain = (c.javaClass.getMethod("getDomain").invoke(c) as? String)?.removePrefix(".")?.lowercase() ?: return@mapNotNull null
        val name = c.javaClass.getMethod("getName").invoke(c) as? String ?: return@mapNotNull null
        val value = c.javaClass.getMethod("getValue").invoke(c) as? String ?: return@mapNotNull null
        Triple(domain, name, value)
    }
}.onFailure { com.mouara.music.core.CrashLog.record("sign-in cookies", it) }.getOrDefault(emptyList())

/**
 * The service's own sign-in page in an embedded Edge WebView2 (part of Windows 11). The user types their
 * password on that page. While the window is open Mouara looks at the page every second or so and calls
 * [onPage]; it returns true once it has taken what it needs, which stops the checks.
 */
@Composable
fun WebSignIn(startUrl: String, profile: String, modifier: Modifier = Modifier, onPage: suspend (SignInPage) -> Boolean) {
    val state = rememberWebViewState(startUrl).apply {
        webSettings.desktopWebSettings.transparent = false
        webSettings.desktopWebSettings.dataDirectory = webProfileDir(profile).absolutePath
    }
    val navigator = rememberWebViewNavigator()
    var done by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<String?>(null) }

    suspend fun evaluate(js: String): String =
        kotlinx.coroutines.withTimeoutOrNull(3000) {
            suspendCancellableCoroutine { c -> navigator.evaluateJavaScript(js) { r -> if (c.isActive) c.resume(r) } }
        }.orEmpty()

    suspend fun cookies(sites: List<String>): String {
        val found = LinkedHashMap<String, String>()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { storedCookies(state.cookieManager) }
            .forEach { (domain, name, value) -> if (sites.any { domain == it || domain.endsWith(".$it") }) found[name] = value }
        return found.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    LaunchedEffect(Unit) {
        delay(1500)
        while (!done) {
            // The page's own address is the truth; the tracked one can lag behind redirects and in-page navigation.
            val href = evaluate("location.href").trim().trim('"')
            val url = href.takeIf { it.startsWith("http") } ?: state.lastLoadedUrl.orEmpty()
            if (url.isNotBlank()) {
                runCatching { if (onPage(SignInPage(url, ::cookies, ::evaluate))) done = true }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; failed = it.message }
            }
            delay(1200)
        }
    }

    Box(modifier.background(Color.White)) {
        WebView(state = state, navigator = navigator, modifier = Modifier.fillMaxSize())
        if (failed != null) Text(
            tr("Ralat: ", "Error: ") + failed,
            style = M.t.footnote, color = Color(0xFFB3261E), textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(24.dp),
        )
        if (done) Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color(0xFF444444), strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
        }
    }
}

/**
 * The sign-in page in a window of its own. An embedded browser is a native surface, so giving it the whole
 * window keeps it exactly where it belongs at every display scale and clear of Mouara's glass overlays.
 */
@Composable
fun WebSignInWindow(title: String, startUrl: String, profile: String, onClose: () -> Unit, onPage: suspend (SignInPage) -> Boolean) {
    androidx.compose.ui.window.Window(
        onCloseRequest = onClose,
        state = androidx.compose.ui.window.rememberWindowState(
            size = androidx.compose.ui.unit.DpSize(520.dp, 720.dp),
            position = androidx.compose.ui.window.WindowPosition(Alignment.Center),
        ),
        title = title,
        icon = rememberAppIconPainter(),
    ) {
        WebSignIn(startUrl, profile, Modifier.fillMaxSize(), onPage)
    }
}
