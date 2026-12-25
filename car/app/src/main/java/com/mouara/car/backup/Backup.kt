package com.mouara.car.backup

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.wifi.WifiManager
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.mouara.car.App
import com.mouara.car.BuildConfig
import com.mouara.car.core.Net
import com.mouara.car.core.Prefs
import com.mouara.car.core.tr
import com.mouara.car.data.Library
import com.mouara.car.data.LibraryData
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
    val version: String = BuildConfig.VERSION_NAME,
    val createdAt: Long = System.currentTimeMillis(),
    val prefs: Map<String, String> = emptyMap(),
    val library: LibraryData = LibraryData(),
)

/** Export / import of settings + library, as a file or over Wi-Fi with a QR code (ready for Mouara PC). */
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
        Library.replaceAll(b.library)
        com.mouara.car.core.Lang.load()
        b.library.liked.size + b.library.playlists.size
    }

    fun fileName(): String = "Mouara-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"

    suspend fun writeTo(ctx: Context, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(toJson().toByteArray()) }
            Prefs.lastBackup.value = System.currentTimeMillis()
        }
    }

    suspend fun readFrom(ctx: Context, uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.mapCatching { restore(it).getOrThrow() }
    }

    /** "Back up now": keeps a copy inside the app (survives until uninstall) and returns it for sharing. */
    suspend fun backupNow(): File = withContext(Dispatchers.IO) {
        val dir = File(App.ctx.getExternalFilesDir(null) ?: App.ctx.filesDir, "backups").apply { mkdirs() }
        val f = File(dir, fileName())
        f.writeText(toJson())
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach { it.delete() }
        Prefs.lastBackup.value = System.currentTimeMillis()
        f
    }

    fun latestLocal(): File? = File(App.ctx.getExternalFilesDir(null) ?: App.ctx.filesDir, "backups").listFiles()?.maxByOrNull { it.lastModified() }

    fun qr(text: String, size: Int = 720): Bitmap {
        val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 1)
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val px = IntArray(size * size) { i -> if (m[i % size, i / size]) 0xFF111114.toInt() else 0xFFFFFFFF.toInt() }
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    }

    /** True for the code Mouara PC shows under "Receive from your phone": it wants a backup sent to it. */
    fun isSendLink(link: String): Boolean = Regex("^http://[^/]+/r[?]token=").containsMatchIn(link.trim())

    /** Sends this phone's backup to Mouara PC, which is waiting behind the scanned QR link. Returns what the PC restored. */
    suspend fun sendTo(link: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val reply = Net.postJson(link.trim(), toJson())
                ?: error(tr("PC tidak dapat dihubungi, atau kod QR sudah tamat. Tunjuk kod baharu di PC.", "Couldn't reach the PC, or the QR code expired. Show a new code on the PC."))
            Prefs.lastBackup.value = System.currentTimeMillis()
            Regex("\"items\" *: *([0-9]+)").find(reply)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        }
    }

    /** Fetches a backup that another device (or Mouara PC) is serving, from a scanned QR link. */
    suspend fun receive(link: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val url = link.trim().let { if (it.startsWith("mouara://sync?")) "http://" + Uri.parse(it).getQueryParameter("host") + "/mouara?token=" + Uri.parse(it).getQueryParameter("token") else it }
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

    fun localIp(ctx: Context): String? {
        runCatching {
            NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
                .firstOrNull { !it.isLoopbackAddress && it is Inet4Address && (it.hostAddress?.startsWith("192.") == true || it.hostAddress?.startsWith("10.") == true || it.hostAddress?.startsWith("172.") == true) }
                ?.hostAddress?.let { return it }
        }
        @Suppress("DEPRECATION")
        val ip = (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.connectionInfo?.ipAddress ?: 0
        return if (ip == 0) null else "%d.%d.%d.%d".format(ip and 0xff, ip shr 8 and 0xff, ip shr 16 and 0xff, ip shr 24 and 0xff)
    }

    fun start(ctx: Context): String? {
        stop()
        val ip = localIp(ctx) ?: return null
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
 * Mouara Car: waits for a phone to send its backup. The QR code carries `http://ip:port/r?token=…`, the same
 * "receive" link Mouara PC shows, so Mouara on the phone (1.4 and later) recognises it after a scan and POSTs its
 * backup straight here; nothing on the phone needs to change. Phone hotspot + head unit works too.
 */
object WifiReceive {
    val state = MutableStateFlow<String?>(null)       // the link while waiting
    val received = MutableStateFlow<Int?>(null)       // items restored from the last send
    private var server: ServerSocket? = null

    fun start(ctx: Context): String? {
        stop()
        val ip = WifiShare.localIp(ctx) ?: return null
        val token = UUID.randomUUID().toString().replace("-", "").take(16)
        val ss = runCatching { ServerSocket(8766) }.getOrElse { runCatching { ServerSocket(0) }.getOrNull() } ?: return null
        server = ss
        val link = "http://$ip:${ss.localPort}/r?token=$token"
        state.value = link
        received.value = null
        thread(isDaemon = true, name = "mouara-receive") {
            val until = System.currentTimeMillis() + 10 * 60_000
            ss.soTimeout = 2000
            while (!ss.isClosed && System.currentTimeMillis() < until) {
                val s: Socket = runCatching { ss.accept() }.getOrNull() ?: continue
                runCatching {
                    s.soTimeout = 15_000
                    val input = java.io.BufferedInputStream(s.getInputStream())
                    val req = readLine(input)
                    var length = 0
                    while (true) {
                        val h = readLine(input)
                        if (h.isEmpty()) break
                        if (h.startsWith("content-length:", ignoreCase = true)) length = h.substringAfter(':').trim().toIntOrNull() ?: 0
                    }
                    val ok = req.startsWith("POST ") && req.contains("token=$token") && length in 1..(64 * 1024 * 1024)
                    val reply = if (!ok) {
                        if (req.startsWith("POST ")) 403 to """{"ok":false,"error":"bad token"}"""
                        else 200 to """{"ok":false,"error":"Open Mouara on your phone and scan the code to send."}"""
                    } else {
                        val body = ByteArray(length)
                        var read = 0
                        while (read < length) { val n = input.read(body, read, length - read); if (n < 0) break; read += n }
                        val n = Backup.restore(String(body, 0, read, Charsets.UTF_8)).getOrNull()
                        if (n != null) { received.value = n; 200 to """{"ok":true,"items":$n}""" } else 400 to """{"ok":false,"error":"not a Mouara backup"}"""
                    }
                    val bytes = reply.second.toByteArray()
                    val head = "HTTP/1.1 ${reply.first} ${if (reply.first == 200) "OK" else "Error"}\r\nContent-Type: application/json; charset=utf-8\r\n" +
                        "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    s.getOutputStream().apply { write(head.toByteArray()); write(bytes); flush() }
                }
                runCatching { s.close() }
            }
            runCatching { ss.close() }
            if (server === ss) state.value = null
        }
        return link
    }

    private fun readLine(i: java.io.InputStream): String {
        val sb = StringBuilder()
        while (true) {
            val b = i.read()
            if (b < 0 || b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        state.value = null
    }
}
