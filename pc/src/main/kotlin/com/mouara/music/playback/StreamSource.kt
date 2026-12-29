package com.mouara.music.playback

import com.mouara.music.core.AppDirs
import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.yt.ResolvedStream
import okhttp3.Request
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** Random-access bytes of one audio file. */
interface ByteSource : Closeable {
    val length: Long
    /** Blocks until at least one byte at [pos] is available. Returns -1 at the end. */
    fun read(pos: Long, buf: ByteArray, off: Int, len: Int): Int
    /** Hint that reading will continue from [pos] (after a seek). */
    fun prioritize(pos: Long) {}
    /** Set when the rest of the file cannot be had, usually long before the music gets there. */
    val failed: IOException? get() = null
    /** 0..1 of the file that is already on this PC. */
    val buffered: Float get() = 1f
}

class FileSource(file: File) : ByteSource {
    private val raf = RandomAccessFile(file, "r")
    override val length: Long = raf.length()
    @Synchronized override fun read(pos: Long, buf: ByteArray, off: Int, len: Int): Int {
        if (pos >= length) return -1
        raf.seek(pos)
        return raf.read(buf, off, len)
    }
    override fun close() { runCatching { raf.close() } }
}

/** YouTube will not serve (the rest of) this stream. */
class RefusedException(code: Int, chunk: Int) : IOException("HTTP $code at part $chunk")

/**
 * A YouTube audio file read in ~1 MiB `Range:` requests (larger direct requests get throttled or 403).
 * A background thread downloads ahead of the reader, so decoding never waits on the network once it has
 * started, and a finished file is kept in the audio cache for instant replays.
 */
class HttpChunkSource(
    private var stream: ResolvedStream,
    private val cacheFile: File?,
    private val reresolve: () -> ResolvedStream?,
) : ByteSource {
    override val length: Long = stream.contentLength?.takeIf { it > 0 } ?: probeLength()
    private val chunkSize = stream.chunkSize.toInt().coerceIn(65_536, 1_048_576)
    private val count = ((length + chunkSize - 1) / chunkSize).toInt()
    private val chunks = arrayOfNulls<ByteArray>(count)
    private val lock = Object()
    @Volatile private var want = 0
    @Volatile private var closed = false
    @Volatile private var failure: IOException? = null
    private var done = 0
    private val worker = Thread({ run() }, "mouara-fetch").apply { isDaemon = true; start() }

    companion object {
        /** Tests only: this many streams are refused after their first part, like YouTube does. */
        @Volatile var cutsForTest = 0
    }

    override val failed: IOException? get() = failure
    override val buffered: Float get() = if (count == 0) 1f else done.toFloat() / count

    private fun request(first: Long, last: Long): Request =
        Request.Builder().url(stream.url).apply { stream.headers.forEach { (k, v) -> header(k, v) } }
            .header("Accept", "*/*").header("Accept-Encoding", "identity")
            .header("Range", "bytes=$first-$last").build()

    private fun probeLength(): Long {
        Net.okHttp.newCall(request(0, 0)).execute().use { r ->
            val cr = r.header("Content-Range") ?: throw IOException("HTTP ${r.code}")
            return cr.substringAfter('/').toLongOrNull() ?: throw IOException("Unknown length")
        }
    }

    private fun run() {
        try {
            while (!closed) {
                val i = synchronized(lock) {
                    var n = next()
                    while (n < 0 && !closed) {
                        if (done == count) { persist(); return }
                        lock.wait(500)
                        n = next()
                    }
                    n
                }
                if (closed) return
                val data = fetch(i)
                synchronized(lock) {
                    if (chunks[i] == null) { chunks[i] = data; done++ }
                    lock.notifyAll()
                }
            }
        } catch (e: IOException) {
            failure = e
            synchronized(lock) { lock.notifyAll() }
        } catch (_: InterruptedException) {
        }
    }

    /** Next missing chunk at or after the reader, then anything missing before it. */
    private fun next(): Int {
        val w = want.coerceIn(0, (count - 1).coerceAtLeast(0))
        for (i in w until count) if (chunks[i] == null) return i
        for (i in 0 until w) if (chunks[i] == null) return i
        return -1
    }

    private fun fetch(i: Int): ByteArray {
        val first = i.toLong() * chunkSize
        val last = minOf(length, first + chunkSize) - 1
        if (first > 0 && cutsForTest > 0) { cutsForTest--; throw RefusedException(403, i) }
        var attempt = 0
        var fresh = false
        var lastError: IOException? = null
        while (!closed) {
            try {
                Net.okHttp.newCall(request(first, last)).execute().use { r ->
                    when (r.code) {
                        206 -> return r.body.bytes().also { if (it.size.toLong() != last - first + 1) throw IOException("Short chunk") }
                        200 -> {
                            val all = r.body.byteStream()
                            all.skipNBytes(first)
                            return all.readNBytes((last - first + 1).toInt())
                        }
                        401, 403, 404, 410 -> {
                            // An address may simply have expired: one new one. If that is refused as well, waiting will not help.
                            if (fresh) throw RefusedException(r.code, i)
                            fresh = true
                            val s = reresolve() ?: throw RefusedException(r.code, i)
                            // Never splice two different files together.
                            if (s.itag != stream.itag || (s.contentLength ?: length) != length) throw RefusedException(r.code, i)
                            stream = s
                        }
                        else -> throw IOException("HTTP ${r.code}")
                    }
                }
            } catch (e: RefusedException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (++attempt >= 5) throw e
                Thread.sleep(400L * attempt)
            }
        }
        throw lastError ?: IOException("Closed")
    }

    private fun persist() {
        val f = cacheFile ?: return
        runCatching {
            f.parentFile.mkdirs()
            val tmp = File(f.parentFile, f.name + ".part")
            tmp.outputStream().use { o -> chunks.forEach { o.write(it!!) } }
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            AudioCache.trim()
        }
    }

    override fun prioritize(pos: Long) {
        want = (pos / chunkSize).toInt()
        synchronized(lock) { lock.notifyAll() }
    }

    override fun read(pos: Long, buf: ByteArray, off: Int, len: Int): Int {
        if (pos >= length) return -1
        val i = (pos / chunkSize).toInt()
        val data = synchronized(lock) {
            if (chunks[i] == null) { want = i; lock.notifyAll() }
            while (chunks[i] == null) {
                failure?.let { throw it }
                if (closed) throw IOException("Closed")
                lock.wait(250)
            }
            // Keep the downloader just ahead of where we are reading.
            if (want < i) want = i
            chunks[i]!!
        }
        val o = (pos - i.toLong() * chunkSize).toInt()
        val n = minOf(len, data.size - o)
        System.arraycopy(data, o, buf, off, n)
        return n
    }

    override fun close() {
        closed = true
        worker.interrupt()
        synchronized(lock) { lock.notifyAll() }
    }
}

/** Finished audio files, newest kept, trimmed to the cache size chosen in Settings. */
object AudioCache {
    val dir: File get() = File(AppDirs.cache, "audio").apply { mkdirs() }

    fun file(videoId: String, itag: Int) = File(dir, "${videoId}_$itag.bin")

    fun find(videoId: String): File? = dir.listFiles { f -> f.name.startsWith("${videoId}_") && f.name.endsWith(".bin") }
        ?.maxByOrNull { it.length() }?.also { it.setLastModified(System.currentTimeMillis()) }

    fun sizeBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    private fun kept(): Set<String> = com.mouara.music.data.Library.data.value.downloads.mapTo(HashSet()) { it.id }
    private fun id(f: File) = f.name.substringBeforeLast('_')

    fun downloadBytes(): Long { val k = kept(); return dir.listFiles()?.filter { id(it) in k }?.sumOf { it.length() } ?: 0L }
    fun playbackBytes(): Long { val k = kept(); return dir.listFiles()?.filter { id(it) !in k }?.sumOf { it.length() } ?: 0L }

    /** Everything that was only kept for playing it again. Downloads stay. */
    fun clearPlayback() { val k = kept(); dir.listFiles()?.filter { id(it) !in k }?.forEach { it.delete() } }
    fun remove(videoId: String) { dir.listFiles()?.filter { id(it) == videoId }?.forEach { it.delete() } }

    fun clear() { dir.listFiles()?.forEach { it.delete() } }

    /** Songs the user downloaded on purpose are never trimmed. */
    fun trim() {
        val keep = kept()
        val max = Prefs.cacheMb.value.toLong() * 1024 * 1024
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        files.forEach { f ->
            total += f.length()
            if (total > max && id(f) !in keep) f.delete()
        }
    }
}
