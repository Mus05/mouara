package com.mouara.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.VideoMode
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.components.rememberAppIconPainter
import com.mouara.music.ui.components.webProfileDir
import com.mouara.music.ui.painterResource
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.MouaraTheme
import io.github.kdroidfilter.webview.web.WebView
import io.github.kdroidfilter.webview.web.WebViewNavigator
import io.github.kdroidfilter.webview.web.rememberWebViewNavigator
import io.github.kdroidfilter.webview.web.rememberWebViewState
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * YouTube asks every page that embeds its player for a real address, so the page is served from this PC to this PC
 * (127.0.0.1, unreachable from the network). It holds nothing but YouTube's own player.
 */
internal object VideoPage {
    private var server: ServerSocket? = null

    @Synchronized fun address(): String {
        val s = server?.takeIf { !it.isClosed } ?: ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).also { ss ->
            server = ss
            thread(isDaemon = true, name = "mouara-video-page") {
                while (!ss.isClosed) runCatching {
                    ss.accept().use { c ->
                        c.soTimeout = 4000
                        val first = c.getInputStream().bufferedReader().readLine().orEmpty()
                        val ok = first.startsWith("GET / ")
                        val body = if (ok) html.toByteArray() else ByteArray(0)
                        c.getOutputStream().apply {
                            write("HTTP/1.1 ${if (ok) "200 OK" else "404 Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\nReferrer-Policy: strict-origin-when-cross-origin\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            write(body); flush()
                        }
                    }
                }
            }
        }
        return "http://127.0.0.1:${s.localPort}/"
    }

    fun clean(id: String) = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }

    /** mou() answers "state;seconds;height;error;videoId", which is all Mouara ever asks. */
    private val html = """<!doctype html><html><head><meta charset="utf-8"><title>Mouara Video</title>
<style>html,body,#p{margin:0;width:100%;height:100%;background:#000;overflow:hidden}</style></head><body><div id="p"></div><script>
var p,ok=0,err=0,q=0,cur='',Q={highres:4320,hd2160:2160,hd1440:1440,hd1080:1080,hd720:720,large:480,medium:360,small:240,tiny:144};
function onYouTubeIframeAPIReady(){p=new YT.Player('p',{width:'100%',height:'100%',playerVars:{autoplay:1,controls:0,disablekb:1,playsinline:1,rel:0,fs:0,iv_load_policy:3,origin:location.origin},
events:{onReady:function(){ok=1},onPlaybackQualityChange:function(e){q=Q[e.data]||0},onError:function(e){err=e.data}}})}
function show(id,s){err=0;q=0;cur=id;p.loadVideoById({videoId:id,startSeconds:s})}
function mou(){return ok?[p.getPlayerState?p.getPlayerState():-1,p.getCurrentTime?p.getCurrentTime():0,q,err,cur].join(';'):''}
</script><script src="https://www.youtube.com/iframe_api"></script></body></html>"""
}

private class PageState(val state: Int, val ms: Long, val height: Int, val error: Int, val id: String)

private suspend fun WebViewNavigator.ask(js: String): String =
    withTimeoutOrNull(2000) { suspendCancellableCoroutine<String> { c -> evaluateJavaScript(js) { r -> if (c.isActive) c.resume(r) } } }.orEmpty().trim().trim('"')

private fun parse(t: String): PageState? {
    val f = t.split(';'); if (f.size != 5) return null
    return PageState(f[0].toDoubleOrNull()?.toInt() ?: return null, ((f[1].toDoubleOrNull() ?: 0.0) * 1000).toLong(), f[2].toDoubleOrNull()?.toInt() ?: 0, f[3].toDoubleOrNull()?.toInt() ?: 0, f[4])
}

/** The video window: YouTube's player and, below it (never on top of it), Mouara's own small control row. */
@Composable
fun VideoWindowHost() {
    val mode by VideoMode.state.collectAsState()
    if (mode == VideoMode.State.Off) return
    val win = rememberWindowState(size = DpSize(960.dp, 620.dp), position = WindowPosition(Alignment.Center))
    val song by NowPlaying.song.collectAsState()
    Window(onCloseRequest = { VideoMode.off() }, state = win, title = song?.let { "${it.title} — ${it.artistText}" } ?: "Mouara Video", icon = rememberAppIconPainter()) {
        window.minimumSize = java.awt.Dimension(420, 320)
        MouaraTheme {
            Column(Modifier.fillMaxSize().background(Color.Black)) {
                Player(Modifier.weight(1f).fillMaxWidth())
                Bar(mode, full = win.placement == WindowPlacement.Fullscreen) { win.placement = if (win.placement == WindowPlacement.Fullscreen) WindowPlacement.Floating else WindowPlacement.Fullscreen }
            }
        }
    }
}

@Composable
private fun Player(modifier: Modifier) {
    val web = rememberWebViewState(VideoPage.address()).apply {
        webSettings.desktopWebSettings.transparent = false
        webSettings.desktopWebSettings.dataDirectory = webProfileDir("video").absolutePath
    }
    val nav = rememberWebViewNavigator()
    LaunchedEffect(Unit) { follow(nav) }
    DisposableEffect(Unit) { onDispose { PlayerConn.engine.silent = false } }
    WebView(state = web, navigator = nav, modifier = modifier)
}

/** Keeps player and engine together: Mouara's buttons steer the picture, the picture's clock steers the silent engine. */
private suspend fun follow(nav: WebViewNavigator) {
    val engine = PlayerConn.engine
    var shown = ""; var seeks = PlayerConn.seeks; var asked = 0L; var before = -1; var volume = -1
    while (true) {
        delay(220)
        val clip = VideoMode.match.value?.videoId?.let(VideoPage::clean).takeIf { VideoMode.on }
        if (clip == null) {
            engine.silent = false
            if (shown.isNotEmpty()) { nav.ask("p.pauseVideo()"); shown = "" }
            continue
        }
        val page = parse(nav.ask("typeof mou=='function'?mou():''")) ?: continue
        val now = System.currentTimeMillis()
        if (shown != clip) {
            nav.ask("show('$clip',${engine.positionMs / 1000.0})")
            shown = clip; seeks = PlayerConn.seeks; asked = now; before = -1; volume = -1
            continue
        }
        if (page.id != clip) continue
        if (page.error != 0) { shown = ""; VideoMode.failed(); continue }
        VideoMode.height.value = page.height; VideoMode.pictureMs = page.ms
        val v = if (PlayerConn.muted) 0 else (Prefs.volume.value * Prefs.volume.value * PlayerConn.fade * 100).toInt()
        if (v != volume) { nav.ask(if (v == 0) "p.mute()" else "p.unMute();p.setVolume($v)"); volume = v }

        val playing = NowPlaying.playing.value
        // A click on the picture pauses there: do the same here. Anything else Mouara decides.
        if (before == 1 && page.state == 2 && playing && now - asked > 900) { PlayerConn.pause(); before = 2; asked = now; continue }
        if (before == 2 && page.state == 1 && !playing && now - asked > 900) { PlayerConn.resume(); before = 1; asked = now; continue }
        if (playing && page.state == 2 && now - asked > 900) { nav.ask("p.playVideo()"); asked = now }
        if (!playing && page.state == 1 && now - asked > 900) { nav.ask("p.pauseVideo()"); asked = now }
        before = page.state

        if (seeks != PlayerConn.seeks) { seeks = PlayerConn.seeks; nav.ask("p.seekTo(${engine.positionMs / 1000.0},true)"); asked = now; continue }
        val heard = page.state == 1 || page.state == 2
        engine.silent = heard
        if (page.state == 1 && now - asked > 1500 && !NowPlaying.buffering.value && abs(engine.positionMs - page.ms) > 600) engine.seek(page.ms)
    }
}

@Composable
private fun Bar(mode: VideoMode.State, full: Boolean, onFull: () -> Unit) {
    val playing by NowPlaying.playing.collectAsState()
    val song by NowPlaying.song.collectAsState()
    val height by VideoMode.height.collectAsState()
    Row(Modifier.fillMaxWidth().height(64.dp).background(Color(0xFF121216)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(song?.title.orEmpty(), style = M.t.callout.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when (mode) {
                    VideoMode.State.Finding -> tr("Mencari video…", "Looking for the video…")
                    VideoMode.State.None -> tr("Tiada video untuk lagu ini", "No video for this song")
                    else -> song?.artistText.orEmpty() + if (height > 0) " · ${height}p" else ""
                },
                style = M.t.footnote, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        BarBtn(R.drawable.io_play_back) { PlayerConn.prev() }
        BarBtn(if (playing) R.drawable.io_pause else R.drawable.io_play) { PlayerConn.toggle() }
        BarBtn(R.drawable.io_play_forward) { PlayerConn.next() }
        Spacer(Modifier.width(10.dp))
        BarBtn(if (full) R.drawable.ic_minimize else R.drawable.ic_maximize, onFull)
        BarBtn(R.drawable.ic_x) { VideoMode.off() }
    }
}

@Composable
private fun BarBtn(icon: Int, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).pressable(onClick), contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(22.dp)) }
}
