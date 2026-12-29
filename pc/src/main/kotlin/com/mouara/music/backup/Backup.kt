package com.mouara.music.backup

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.mouara.music.core.AppDirs
import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.concurrent.thread

@Serializable
data class BackupFile(
    val app: String = "Mouara",
    val format: Int = 1,
    val version: String = AppDirs.VERSION,
    val createdAt: Long = System.currentTimeMillis(),
    val prefs: Map<String, String> = emptyMap(),
    val library: LibraryData = LibraryData(),
)

/** Export / import of settings + library, as a file or over Wi-Fi with a QR code (the same format the phone app uses). */
object Backup {
    fun build(): BackupFile = BackupFile(
        prefs = Prefs.exportable.associate { it.key to it.raw() },
        library = Library.data.value,
    )

    fun toJson(): String = Net.json.encodeToString(BackupFile.serializer(), build())

    fun restore(json: String): Result<Int> = runCatching {
        val b = Net.json.decodeFromString(BackupFile.serializer(), json)
        require(b.app == "Mouara" || b.app == "Muara") { tr("Bukan fail backup Mouara", "Not a Mouara backup") }
        Prefs.exportable.forEach { p -> b.prefs[p.key]?.let { p.setRaw(it) } }
        com.mouara.music.playback.AudioFx.reload()
        Library.replaceAll(b.library)
        com.mouara.music.core.Lang.load()
        b.library.liked.size + b.library.playlists.size
    }

    fun fileName(): String = "Mouara-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"

    suspend fun writeTo(file: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            file.writeText(toJson())
            Prefs.lastBackup.value = System.currentTimeMillis()
        }
    }

    suspend fun readFrom(file: File): Result<Int> = withContext(Dispatchers.IO) {
        runCatching { file.readText() }.mapCatching { restore(it).getOrThrow() }
    }

    /** With test data of its own, Mouara keeps its hands off the real Documents. */
    val dir: File get() = (System.getProperty("mouara.data")?.let { File(it, "backups") } ?: File(System.getProperty("user.home"), "Documents/Mouara/Backups")).apply { mkdirs() }

    /** "Back up now": writes a dated copy into Documents\Mouara\Backups and returns it. */
    suspend fun backupNow(): File = withContext(Dispatchers.IO) {
        val f = File(dir, fileName())
        f.writeText(toJson())
        // Only what Mouara named itself; a file somebody put here stays.
        locals().filter { it.name.startsWith("Mouara-backup-") }.drop(10).forEach { it.delete() }
        Prefs.lastBackup.value = System.currentTimeMillis()
        f
    }

    /** Newest first. */
    fun locals(): List<File> = dir.listFiles()?.filter { it.name.endsWith(".json") }?.sortedByDescending { it.lastModified() }.orEmpty()

    /** Once a week, by itself, if there is anything to keep. */
    suspend fun weekly() {
        if (!com.mouara.music.core.Fx.autoBackup.value || System.currentTimeMillis() - Prefs.lastBackup.value < 7 * 24 * 3600_000L) return
        val d = Library.data.value
        if (d.liked.isEmpty() && d.playlists.isEmpty() && d.history.size < 10) return
        runCatching { backupNow() }
    }

    fun latestLocal(): File? = locals().firstOrNull()

    fun qr(text: String, size: Int = 720): ImageBitmap {
        val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 1)
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val img = java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until size) for (x in 0 until size) img.setRGB(x, y, if (m[x, y]) 0xFF111114.toInt() else 0xFFFFFFFF.toInt())
        return img.toComposeImageBitmap()
    }

    private fun param(link: String, name: String): String =
        link.substringAfter('?').split('&').firstOrNull { it.startsWith("$name=") }?.substringAfter('=').orEmpty()

    /** Fetches a backup that another device (or Mouara PC) is serving, from a scanned QR link. */
    suspend fun receive(link: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val url = link.trim().let { if (it.startsWith("mouara://sync?")) "http://" + param(it, "host") + "/mouara?token=" + param(it, "token") else it }
            require(url.startsWith("http")) { tr("Kod QR bukan dari Mouara", "That QR code isn't from Mouara") }
            Net.get(url, timeoutSec = 30) ?: error(tr("Peranti lain tidak dapat dihubungi", "Couldn't reach the other device"))
        }.mapCatching { restore(it).getOrThrow() }
    }
}

/**
 * Serves the current backup on the local Wi-Fi for a few minutes. The QR code carries the address and a
 * one-time token, so only the device that scans it (another phone or Mouara PC) can download it.
 */
object WifiShare {
    val state = MutableStateFlow<String?>(null)      // the link while sharing
    val served = MutableStateFlow(0)
    private var server: ServerSocket? = null

    fun localIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { !it.isLoopbackAddress && it is Inet4Address && (it.hostAddress?.startsWith("192.") == true || it.hostAddress?.startsWith("10.") == true || it.hostAddress?.startsWith("172.") == true) }
            ?.hostAddress
    }.getOrNull()

    fun start(): String? {
        stop()
        val ip = localIp() ?: return null
        val token = UUID.randomUUID().toString().replace("-", "").take(16)
        val ss = runCatching { ServerSocket(8765) }.getOrElse { runCatching { ServerSocket(0) }.getOrNull() } ?: return null
        server = ss
        val link = "http://$ip:${ss.localPort}/mouara?token=$token"
        state.value = link
        served.value = 0
        thread(isDaemon = true, name = "mouara-share") {
            val until = System.currentTimeMillis() + 10 * 60_000
            ss.soTimeout = 2000
            while (!ss.isClosed && System.currentTimeMillis() < until) {
                val s: Socket = runCatching { ss.accept() }.getOrNull() ?: continue
                runCatching {
                    s.soTimeout = 5000
                    val req = s.getInputStream().bufferedReader().readLine().orEmpty()
                    val ok = req.contains("token=$token")
                    val body = if (ok) Backup.toJson().toByteArray() else "forbidden".toByteArray()
                    val head = "HTTP/1.1 ${if (ok) "200 OK" else "403 Forbidden"}\r\nContent-Type: application/json; charset=utf-8\r\n" +
                        "Content-Length: ${body.size}\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n"
                    s.getOutputStream().apply { write(head.toByteArray()); write(body); flush() }
                    if (ok) served.value++
                }
                runCatching { s.close() }
            }
            runCatching { ss.close() }
            if (server === ss) state.value = null
        }
        return link
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        state.value = null
    }
}

/**
 * The other direction: this PC waits for a backup from the phone. The QR code opens a small page (served by
 * this PC, on the home Wi-Fi) in the phone's browser, where the user picks the backup file Mouara exported;
 * the page sends it straight here and it is restored. A one-time token in the link keeps other devices out.
 * Mouara for Android 1.4+ skips the page: its own scanner recognises this link and POSTs the backup to it.
 */
object WifiReceive {
    val state = MutableStateFlow<String?>(null)        // the link while waiting
    /** Result of the last transfer: items restored, or an error message. */
    val result = MutableStateFlow<Result<Int>?>(null)
    private var server: ServerSocket? = null
    private const val MAX_BYTES = 64 * 1024 * 1024

    fun start(): String? {
        stop()
        val ip = WifiShare.localIp() ?: return null
        val token = UUID.randomUUID().toString().replace("-", "").take(16)
        val ss = runCatching { ServerSocket(8766) }.getOrElse { runCatching { ServerSocket(0) }.getOrNull() } ?: return null
        server = ss
        val link = "http://$ip:${ss.localPort}/r?token=$token"
        state.value = link
        result.value = null
        thread(isDaemon = true, name = "mouara-receive") {
            val until = System.currentTimeMillis() + 10 * 60_000
            ss.soTimeout = 2000
            while (!ss.isClosed && System.currentTimeMillis() < until) {
                val s: Socket = runCatching { ss.accept() }.getOrNull() ?: continue
                val restored = runCatching { s.soTimeout = 20_000; handle(s, token) }.getOrDefault(false)
                runCatching { s.close() }
                if (restored) break
            }
            runCatching { ss.close() }
            if (server === ss) { server = null; state.value = null }
        }
        return link
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        state.value = null
    }

    private fun readLine(i: java.io.InputStream): String? {
        val b = java.io.ByteArrayOutputStream()
        while (true) {
            val c = i.read()
            if (c < 0) return if (b.size() == 0) null else b.toString(Charsets.ISO_8859_1)
            if (c == '\n'.code) return b.toString(Charsets.ISO_8859_1).trimEnd('\r')
            b.write(c)
            if (b.size() > 16_384) return null
        }
    }

    private fun reply(s: Socket, status: String, type: String, body: ByteArray) {
        val head = "HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        s.getOutputStream().apply { write(head.toByteArray()); write(body); flush() }
    }

    /** Serves the upload page on GET and restores the posted backup on POST. Returns true once a backup was restored. */
    private fun handle(s: Socket, token: String): Boolean {
        val input = s.getInputStream().buffered()
        val request = readLine(input) ?: return false
        val headers = HashMap<String, String>()
        while (true) {
            val l = readLine(input) ?: break
            if (l.isEmpty()) break
            headers[l.substringBefore(':').trim().lowercase()] = l.substringAfter(':').trim()
        }
        val method = request.substringBefore(' ')
        val path = request.substringAfter(' ').substringBefore(' ')
        if (!path.startsWith("/r") || "token=$token" !in path) {
            reply(s, "403 Forbidden", "text/plain; charset=utf-8", "Kod QR ini sudah tamat. / This QR code has expired.".toByteArray())
            return false
        }
        if (method == "GET") {
            // Mouara's in-app scanner expects a backup to download; this link is for sending, so say so plainly.
            if ("text/html" !in headers["accept"].orEmpty()) {
                reply(s, "400 Bad Request", "application/json", """{"error":"This Mouara PC link receives a backup. Open it in the phone's browser."}""".toByteArray())
                return false
            }
            reply(s, "200 OK", "text/html; charset=utf-8", page().toByteArray())
            return false
        }
        if (method != "POST") { reply(s, "405 Method Not Allowed", "text/plain", ByteArray(0)); return false }
        val length = headers["content-length"]?.toIntOrNull() ?: -1
        if (length <= 0 || length > MAX_BYTES) { reply(s, "413 Payload Too Large", "text/plain", "too large".toByteArray()); return false }
        val body = input.readNBytes(length)
        val r = Backup.restore(body.decodeToString().trim().removePrefix("\uFEFF"))
        result.value = r
        r.onSuccess { reply(s, "200 OK", "application/json", """{"ok":true,"items":$it}""".toByteArray()) }
            .onFailure { reply(s, "422 Unprocessable Entity", "application/json", """{"ok":false}""".toByteArray()) }
        return r.isSuccess
    }

    private fun page(): String = """<!doctype html><html lang="ms"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Mouara</title><style>
body{margin:0;font-family:system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;background:#f2f2f7;color:#0b0b0f;display:flex;min-height:100vh;align-items:center;justify-content:center}
.card{background:#fff;border-radius:28px;padding:28px 24px;margin:18px;max-width:420px;width:100%;box-shadow:0 10px 40px rgba(0,0,0,.08);text-align:center}
.logo{width:68px;height:68px;border-radius:18px;margin:0 auto 14px;background:linear-gradient(135deg,#ff5c7f,#e0418f 55%,#7357ff)}
h1{font-size:22px;margin:0 0 6px}p{color:#5e616b;font-size:15px;line-height:1.45;margin:8px 0}
ol{text-align:left;color:#5e616b;font-size:14.5px;line-height:1.5;padding-left:22px;margin:14px 0}
label{display:block;background:#ff375f;color:#fff;font-weight:700;font-size:17px;border-radius:999px;padding:15px;margin-top:16px}
input{display:none}#msg{font-weight:600;margin-top:16px;min-height:22px}.ok{color:#1f9d55}.bad{color:#d92d20}
@media(prefers-color-scheme:dark){body{background:#000;color:#f5f5f7}.card{background:#1c1c1f}p,ol{color:#a0a0a8}}
</style></head><body><div class="card"><div class="logo"></div><h1>Hantar ke Mouara PC</h1>
<p>Pilih fail sandaran Mouara dari telefon ini. Ia dihantar terus ke PC anda melalui Wi-Fi.</p>
<ol><li>Dalam Mouara di telefon: <b>Tetapan → Data → Eksport ke fail</b>.</li><li>Tekan butang di bawah dan pilih fail <b>Mouara-backup-….json</b> itu.</li></ol>
<label for="f">Pilih fail sandaran</label><input id="f" type="file" accept=".json,application/json">
<div id="msg"></div></div><script>
const m=document.getElementById('msg');
document.getElementById('f').onchange=async e=>{const file=e.target.files[0];if(!file)return;
m.className='';m.textContent='Menghantar…';
try{const r=await fetch(location.href,{method:'POST',body:await file.text(),headers:{'Content-Type':'application/json'}});
if(r.ok){const j=await r.json();m.className='ok';m.textContent='Selesai — '+j.items+' item dipulihkan di PC.';}
else if(r.status==422){m.className='bad';m.textContent='Itu bukan fail sandaran Mouara.';}
else{m.className='bad';m.textContent='Kod QR sudah tamat. Tunjuk kod baharu di PC.';}}
catch(x){m.className='bad';m.textContent='PC tidak dapat dihubungi. Pastikan Wi-Fi yang sama.';}};
</script></body></html>"""
}
