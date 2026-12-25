package com.mouara.music.remote

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.mouara.music.App
import com.mouara.music.backup.WifiShare
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import com.mouara.music.yt.hdArt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * "Control from another device": this phone serves a small HTTP API on the local Wi-Fi. Another phone running Mouara
 * (Remote screen) or any browser (the built-in web remote) pairs by scanning a QR code that carries the address and a
 * random key. Every request must carry that key; a new key unpairs everyone.
 *
 * API (all GET, `k` = key): `/` web remote · `/api/state` · `/api/cmd?c=toggle|next|prev|seek&ms=|volume&v=0..1|jump&i=|
 * play&id=|like|shuffle|repeat` · `/api/search?q=`.
 */
object RemoteServer {
    data class Client(val address: String, val name: String, val lastSeen: Long)

    val link = MutableStateFlow<String?>(null)
    val clients = MutableStateFlow<List<Client>>(emptyList())
    private val seen = ConcurrentHashMap<String, Client>()
    private var server: ServerSocket? = null
    private var key = ""
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(4)
    /** Songs from the last searches, so "play this result" keeps its title and artwork. */
    private val found = ConcurrentHashMap<String, Song>()

    val running: Boolean get() = server != null

    private fun newKey(): String {
        val abc = "abcdefghjkmnpqrstuvwxyz23456789"
        val r = SecureRandom()
        return (1..10).map { abc[r.nextInt(abc.length)] }.joinToString("")
    }

    /** Starts serving; returns the pairing link (null without Wi-Fi). */
    fun start(ctx: Context, freshKey: Boolean = false): String? {
        if (server != null && !freshKey) return link.value
        stop()
        val ip = WifiShare.localIp(ctx) ?: return null
        key = newKey()
        val ss = runCatching { ServerSocket(8790) }.getOrElse { runCatching { ServerSocket(0) }.getOrNull() } ?: return null
        server = ss
        val l = "http://$ip:${ss.localPort}/?k=$key"
        link.value = l
        thread(isDaemon = true, name = "mouara-remote") {
            while (!ss.isClosed) {
                val s: Socket = runCatching { ss.accept() }.getOrNull() ?: break
                pool.execute { runCatching { serve(s) }; runCatching { s.close() } }
            }
            if (server === ss) { server = null; link.value = null }
        }
        thread(isDaemon = true, name = "mouara-remote-clients") {
            while (server === ss) {
                val now = System.currentTimeMillis()
                seen.entries.removeIf { now - it.value.lastSeen > 15_000 }
                clients.value = seen.values.sortedBy { it.name }
                Thread.sleep(3000)
            }
        }
        return l
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        link.value = null
        seen.clear(); clients.value = emptyList()
    }

    // ---------------------------------------------------------------- HTTP

    private fun serve(s: Socket) {
        s.soTimeout = 8000
        val input = BufferedInputStream(s.getInputStream())
        val requestLine = readLine(input) ?: return
        var agent = ""
        while (true) {
            val h = readLine(input) ?: break
            if (h.isEmpty()) break
            if (h.startsWith("User-Agent:", true)) agent = h.substringAfter(':').trim()
        }
        val target = requestLine.split(' ').getOrNull(1) ?: "/"
        val path = target.substringBefore('?')
        val q = target.substringAfter('?', "").split('&').filter { '=' in it }
            .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        if (q["k"] != key) return respond(s, 403, "text/plain", "Mouara: wrong or expired pairing code. Scan the QR again.".toByteArray())
        val addr = s.inetAddress?.hostAddress ?: "?"
        seen[addr] = Client(addr, deviceName(agent, q["n"]), System.currentTimeMillis())
        when (path) {
            "/", "/index.html" -> respond(s, 200, "text/html; charset=utf-8", webPage())
            "/api/state" -> respond(s, 200, "application/json; charset=utf-8", state().toString().toByteArray())
            "/api/cmd" -> { command(q); respond(s, 200, "application/json; charset=utf-8", state().toString().toByteArray()) }
            "/api/search" -> respond(s, 200, "application/json; charset=utf-8", search(q["q"].orEmpty()).toString().toByteArray())
            else -> respond(s, 404, "text/plain", "not found".toByteArray())
        }
    }

    private fun readLine(i: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = i.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8192) return null
            sb.append(b.toChar())
        }
    }

    private fun respond(s: Socket, code: Int, type: String, body: ByteArray) {
        val status = when (code) { 200 -> "200 OK"; 403 -> "403 Forbidden"; else -> "404 Not Found" }
        val head = "HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nCache-Control: no-store\r\n" +
            "Access-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n"
        s.getOutputStream().apply { write(head.toByteArray()); write(body); flush() }
    }

    private fun deviceName(agent: String, given: String?): String = given?.takeIf { it.isNotBlank() }?.take(40) ?: when {
        agent.contains("Mouara", true) -> "Mouara"
        agent.contains("iPhone", true) -> "iPhone"
        agent.contains("Android", true) -> "Android browser"
        agent.contains("Windows", true) -> "Windows browser"
        agent.contains("Mac OS", true) -> "Mac browser"
        else -> "Browser"
    }

    /** Runs [block] on the main thread (MediaController lives there) and waits briefly for it. */
    private fun onMain(block: () -> Unit) {
        val done = CountDownLatch(1)
        main.post { runCatching(block); done.countDown() }
        done.await(2, TimeUnit.SECONDS)
    }

    // ---------------------------------------------------------------- state & commands

    private fun audio() = App.ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun state(): JsonObject {
        val s = NowPlaying.song.value
        val am = audio()
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val queue = PlayerConn.queue.value
        return buildJsonObject {
            put("ok", true)
            put("device", android.os.Build.MODEL ?: "Android")
            put("title", s?.title.orEmpty())
            put("artist", s?.artistText.orEmpty())
            put("art", hdArt(s?.thumbnail, 544) ?: s?.thumbnail.orEmpty())
            put("id", s?.id.orEmpty())
            put("liked", s != null && Library.isLiked(s.id))
            put("playing", NowPlaying.playing.value)
            put("pos", NowPlaying.position.value)
            put("dur", NowPlaying.duration.value)
            put("volume", am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max)
            put("shuffle", PlayerConn.shuffle.value)
            put("repeat", PlayerConn.repeat.value)
            put("lyric", NowPlaying.currentLineText())
            put("index", PlayerConn.index.value)
            put("queue", buildJsonArray {
                queue.take(200).forEach { q ->
                    add(buildJsonObject { put("id", q.id); put("title", q.title); put("artist", q.artistText); put("art", q.thumbnail.orEmpty()) })
                }
            })
        }
    }

    private fun command(q: Map<String, String>) {
        when (q["c"]) {
            "toggle" -> onMain { PlayerConn.toggle() }
            "next" -> onMain { PlayerConn.next() }
            "prev" -> onMain { PlayerConn.prev() }
            "seek" -> q["ms"]?.toLongOrNull()?.let { ms -> onMain { PlayerConn.seek(ms) } }
            "jump" -> q["i"]?.toIntOrNull()?.let { i -> onMain { PlayerConn.jumpTo(i) } }
            "shuffle" -> onMain { PlayerConn.toggleShuffle() }
            "repeat" -> onMain { PlayerConn.cycleRepeat() }
            "like" -> onMain { NowPlaying.song.value?.let { Library.toggleLike(it) } }
            "volume" -> q["v"]?.toFloatOrNull()?.let { v ->
                val am = audio()
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, (v.coerceIn(0f, 1f) * max).toInt(), 0)
            }
            "play" -> q["id"]?.takeIf { it.isNotBlank() }?.let { id ->
                val known = found[id]
                App.scope.launch {
                    if (known != null) PlayerConn.playRadio(known, "Remote")
                    else {
                        val r = runCatching { YouTube.next(id) }.getOrNull()
                        val songs = r?.songs.orEmpty()
                        if (songs.isNotEmpty()) PlayerConn.play(songs, songs.indexOfFirst { it.id == id }.coerceAtLeast(0), from = "Remote")
                    }
                }
            }
        }
    }

    private fun search(query: String): JsonObject {
        if (query.isBlank()) return buildJsonObject { put("results", buildJsonArray {}) }
        val songs = runCatching {
            runBlocking { YouTube.search(query, SearchFilter.Songs).items.filterIsInstance<Song>() }
        }.getOrDefault(emptyList()).take(25)
        songs.forEach { found[it.id] = it }
        return buildJsonObject {
            put("results", buildJsonArray {
                songs.forEach { s -> add(buildJsonObject { put("id", s.id); put("title", s.title); put("artist", s.artistText); put("art", s.thumbnail.orEmpty()) }) }
            })
        }
    }

    private fun webPage(): ByteArray = App.ctx.assets.open("remote/index.html").use { it.readBytes() }
}
