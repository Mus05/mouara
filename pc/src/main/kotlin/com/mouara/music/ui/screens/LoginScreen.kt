package com.mouara.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Desktop
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.sync.YtMusicSync
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.YouTube
import androidx.compose.foundation.layout.fillMaxSize
import com.mouara.music.ui.components.WebSignIn
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.shell.LocalChromePadding
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Numbered instructions plus "open the site" and "paste" buttons, shared by both sign-in screens. */
@Composable
fun SignInSteps(
    color: Color, intro: String, steps: List<String>, openLabel: String, onOpen: () -> Unit,
    busy: Boolean, error: String?, onPaste: () -> Unit,
) {
    val c = M.c
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp).widthIn(max = 640.dp).fillMaxWidth()
                .clip(RoundedRectangle(28.dp)).background(c.card).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(intro, style = M.t.subhead, color = c.text2)
            steps.forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = M.t.caption.copy(fontWeight = FontWeight.Bold), color = Color.White)
                    }
                    Text(s, style = M.t.body, color = c.text, modifier = Modifier.padding(start = 12.dp))
                }
            }
            if (error != null) Text(error, style = M.t.footnote, color = c.danger)
            Spacer(Modifier.height(2.dp))
            if (busy) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
            } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AccentButton(openLabel, R.drawable.ic_external_link, onOpen, Modifier.weight(1f), filled = false)
                AccentButton(tr("Tampal", "Paste"), R.drawable.ic_copy, onPaste, Modifier.weight(1f))
            }
        }
    }
}

private const val LOGIN_URL = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"

/**
 * YouTube Music sign-in on PC. Google's own page opens in an embedded browser; once it lands on
 * music.youtube.com with a SAPISID cookie, Mouara keeps that cookie (plus the visitor data and data-sync id
 * from the page config) on this PC only and starts a sync. If Google refuses the embedded browser, the
 * manual way (paste the Cookie header from your own browser) does the same job.
 */
@Composable
fun LoginScreen() {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var manual by remember { mutableStateOf(false) }

    suspend fun finish(cookie: String, visitor: String, dataSync: String): Boolean {
        val before = Triple(Prefs.ytCookie.value, Prefs.ytVisitor.value, Prefs.ytDataSyncId.value)
        Prefs.ytCookie.value = cookie
        if (visitor.isNotBlank()) Prefs.ytVisitor.value = visitor
        Prefs.ytDataSyncId.value = YouTube.sanitizeDataSyncId(dataSync)
        App.restoreAccount()
        val info = runCatching { YouTube.accountInfo() }.getOrNull()
        if (info == null && YouTube.accountBroken) {
            Prefs.ytCookie.value = before.first; Prefs.ytVisitor.value = before.second; Prefs.ytDataSyncId.value = before.third
            App.restoreAccount()
            return false
        }
        if (info != null) {
            Prefs.ytName.value = info.name
            Prefs.ytHandle.value = info.handle.orEmpty()
            Prefs.ytAvatar.value = info.avatar.orEmpty()
        }
        PageCache.clear()
        Overlay.toast(if (info != null) tr("Log masuk sebagai ${info.name}", "Signed in as ${info.name}") else tr("Log masuk berjaya", "Signed in"))
        App.scope.launch { YtMusicSync.syncNow() }
        Nav.pop()
        return true
    }

    fun connect(raw: String) {
        val cookie = raw.trim().removePrefix("Cookie:").removePrefix("cookie:").trim().replace("\n", "").replace("\r", "")
        if ("SAPISID=" !in cookie && "__Secure-3PAPISID=" !in cookie) {
            error = tr("Cookie itu tiada SAPISID. Salin keseluruhan nilai pengepala Cookie.", "That cookie has no SAPISID. Copy the whole Cookie header value.")
            return
        }
        busy = true; error = null
        scope.launch {
            if (!finish(cookie, "", "")) error = tr("YouTube Music menolak sesi itu. Log masuk semula dalam pelayar dan salin cookie baharu.",
                "YouTube Music rejected that session. Sign in again in the browser and copy a fresh cookie.")
            busy = false
        }
    }

    if (manual) {
        LargeTitleScreen(tr("Log masuk", "Sign in"), actions = {}) {
            item(key = "steps") {
                SignInSteps(
                    color = Color(0xFFFF375F),
                    intro = tr("Cara manual: log masuk dalam pelayar anda sendiri, kemudian salin sesi ke Mouara. Sesi disimpan dalam PC ini sahaja.",
                        "Manual way: sign in in your own browser, then copy the session into Mouara. The session stays on this PC only."),
                    steps = listOf(
                        tr("Buka music.youtube.com dan log masuk.", "Open music.youtube.com and sign in."),
                        tr("Tekan F12 → tab Network, kemudian muat semula halaman.", "Press F12 → Network tab, then reload the page."),
                        tr("Klik permintaan \"browse\" → Request Headers → salin nilai \"Cookie\".", "Click a \"browse\" request → Request Headers → copy the \"Cookie\" value."),
                        tr("Kembali ke sini dan tekan Tampal.", "Come back here and press Paste."),
                    ),
                    openLabel = tr("Buka YouTube Music", "Open YouTube Music"), onOpen = { Desktop.open("https://music.youtube.com/") },
                    busy = busy, error = error,
                    onPaste = { connect(Desktop.paste()) },
                )
            }
            item(key = "auto") {
                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    Text(tr("Guna pelayar terbenam", "Use the built-in browser"), style = M.t.callout, color = M.c.accent,
                        modifier = Modifier.clip(RoundedRectangle(10.dp)).pressable({ manual = false }).padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
        }
        return
    }

    val c = M.c
    Column(Modifier.fillMaxSize().background(c.bg).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = LocalChromePadding.current)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            BackButton()
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(tr("Log masuk YouTube Music", "Sign in to YouTube Music"), style = M.t.title3, color = c.text)
                Text(
                    tr("Halaman Google sendiri. Sesi disimpan dalam PC ini sahaja; Mouara tidak melihat kata laluan anda.",
                        "Google's own page. The session stays on this PC only; Mouara never sees your password."),
                    style = M.t.footnote, color = c.text2,
                )
            }
            Text(tr("Cara manual", "Manual way"), style = M.t.callout, color = c.accent,
                modifier = Modifier.clip(RoundedRectangle(10.dp)).background(c.chip).pressable({ manual = true }).padding(horizontal = 14.dp, vertical = 8.dp))
        }
        var open by remember { mutableStateOf(true) }
        var rejected by remember { mutableStateOf("") }
        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedRectangle(24.dp)).background(c.card), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(32.dp).widthIn(max = 460.dp)) {
                if (open) CircularProgressIndicator(color = c.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                Text(
                    if (open) tr("Log masuk dalam tetingkap Google yang baru dibuka. Halaman ini akan tertutup sendiri bila selesai.",
                        "Sign in in the Google window that just opened. This page closes by itself when you're done.")
                    else tr("Tetingkap log masuk ditutup.", "The sign-in window was closed."),
                    style = M.t.body, color = c.text2, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                error?.let { Text(it, style = M.t.footnote, color = c.danger, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                if (!open) AccentButton(tr("Buka semula", "Open again"), R.drawable.ic_external_link, { open = true })
            }
        }
        if (open) com.mouara.music.ui.components.WebSignInWindow(tr("Log masuk Google", "Google sign-in"), System.getProperty("mouara.loginUrl") ?: LOGIN_URL, "google", onClose = { open = false }) { page ->
            if (!page.url.startsWith("https://music.youtube.com")) return@WebSignInWindow false
            val cookie = page.cookies(listOf("youtube.com"))
            if (App.debug) println("Login: ${page.url} cookies=" + cookie.split("; ").map { it.substringBefore('=') })
            if ("SAPISID=" !in cookie && "__Secure-3PAPISID=" !in cookie) return@WebSignInWindow false
            if (cookie == rejected) return@WebSignInWindow false
            val js = "(function(){try{var c=window.ytcfg,y=window.yt&&window.yt.config_;" +
                "return JSON.stringify({v:(c&&c.get&&c.get('VISITOR_DATA'))||(y&&y.VISITOR_DATA)||''," +
                "d:(c&&c.get&&c.get('DATASYNC_ID'))||(y&&y.DATASYNC_ID)||''});}catch(e){return '{}';}})()"
            var cfg = "" to ""
            var tries = 0
            while (cfg.first.isBlank() && tries++ < 6) {
                cfg = runCatching {
                    val raw = kotlinx.coroutines.withTimeoutOrNull(4000) { page.evaluate(js) }.orEmpty()
                    val inner = raw.trim().let { if (it.startsWith("\"")) com.mouara.music.core.Net.json.parseToJsonElement(it).jsonPrimitive.content else it }
                    val o = com.mouara.music.core.Net.json.parseToJsonElement(inner).jsonObject
                    o["v"]?.jsonPrimitive?.content.orEmpty() to o["d"]?.jsonPrimitive?.content.orEmpty()
                }.getOrDefault("" to "")
                if (cfg.first.isBlank()) kotlinx.coroutines.delay(500)
            }
            finish(cookie, cfg.first, cfg.second).also { ok ->
                if (!ok) {
                    rejected = cookie
                    error = tr("YouTube Music menolak sesi itu. Cuba log keluar dan masuk semula dalam tetingkap Google.",
                        "YouTube Music rejected that session. Try signing out and in again in the Google window.")
                }
            }
        }
    }
}
