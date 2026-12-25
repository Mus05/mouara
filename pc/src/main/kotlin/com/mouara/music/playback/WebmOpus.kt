package com.mouara.music.playback

import java.io.EOFException
import java.io.IOException

/** One compressed audio frame and the time it starts at. */
class Packet(val data: ByteArray, val timeMs: Long)

/**
 * Minimal WebM (Matroska) reader for YouTube's audio-only Opus files: reads the track header,
 * the seek index (Cues) and then hands out Opus packets cluster by cluster.
 */
class WebmOpus(private val src: ByteSource) {
    var channels = 2; private set
    var preSkip = 0; private set
    var durationMs = 0L; private set
    var codec = ""; private set

    private var pos = 0L
    private var segmentStart = 0L
    private var firstCluster = -1L
    private var timeScale = 1_000_000L
    private var clusterTime = 0L
    private var trackNumber = 1L
    private val cueTimes = ArrayList<Long>()
    private val cuePos = ArrayList<Long>()

    private val buf = ByteArray(65_536)
    private var bufStart = 0L
    private var bufLen = 0

    private fun fill(at: Long): Boolean {
        val n = src.read(at, buf, 0, buf.size)
        if (n <= 0) return false
        bufStart = at; bufLen = n
        return true
    }

    private fun u8(): Int {
        if (pos < bufStart || pos >= bufStart + bufLen) if (!fill(pos)) throw EOFException()
        return buf[(pos++ - bufStart).toInt()].toInt() and 0xFF
    }

    private fun bytes(n: Int): ByteArray {
        val out = ByteArray(n)
        var done = 0
        while (done < n) {
            if (pos < bufStart || pos >= bufStart + bufLen) if (!fill(pos)) throw EOFException()
            val o = (pos - bufStart).toInt()
            val c = minOf(n - done, bufLen - o)
            System.arraycopy(buf, o, out, done, c)
            done += c; pos += c
        }
        return out
    }

    private fun id(): Long {
        val b = u8()
        val len = when {
            b and 0x80 != 0 -> 1
            b and 0x40 != 0 -> 2
            b and 0x20 != 0 -> 3
            b and 0x10 != 0 -> 4
            else -> throw IOException("Bad EBML id")
        }
        var v = b.toLong()
        repeat(len - 1) { v = (v shl 8) or u8().toLong() }
        return v
    }

    /** Element size; -1 when the writer left it unknown. */
    private fun size(): Long {
        val b = u8()
        var len = 1
        var mask = 0x80
        while (len <= 8 && b and mask == 0) { len++; mask = mask shr 1 }
        if (len > 8) throw IOException("Bad EBML size")
        var v = (b and (mask - 1)).toLong()
        var ones = v == (mask - 1).toLong()
        repeat(len - 1) { val x = u8(); if (x != 0xFF) ones = false; v = (v shl 8) or x.toLong() }
        return if (ones) -1 else v
    }

    private fun uint(n: Long): Long { var v = 0L; repeat(n.toInt()) { v = (v shl 8) or u8().toLong() }; return v }

    private fun float(n: Long): Double = when (n) {
        4L -> java.lang.Float.intBitsToFloat(uint(4).toInt()).toDouble()
        8L -> java.lang.Double.longBitsToDouble(uint(8))
        else -> { pos += n; 0.0 }
    }

    fun open() {
        pos = 0
        if (id() != EBML) throw IOException("Not a WebM file")
        val headerSize = size()   // read first: `pos += size()` would add to the stale position
        pos += headerSize
        if (id() != SEGMENT) throw IOException("No segment")
        size()
        segmentStart = pos
        var rawDuration = 0.0
        while (pos < src.length) {
            val at = pos
            val id = id()
            val sz = size()
            when (id) {
                INFO, TRACKS, TRACK_ENTRY, AUDIO, CUES, CUE_POINT, CUE_TRACK_POS -> Unit   // descend
                TIMECODE_SCALE -> timeScale = uint(sz)
                DURATION -> rawDuration = float(sz)
                TRACK_NUMBER -> trackNumber = uint(sz)
                CODEC_ID -> codec = String(bytes(sz.toInt()), Charsets.US_ASCII).trim('\u0000')
                CHANNELS -> channels = uint(sz).toInt()
                CODEC_PRIVATE -> {
                    val p = bytes(sz.toInt())
                    if (p.size >= 12 && String(p, 0, 8, Charsets.US_ASCII) == "OpusHead") {
                        channels = p[9].toInt() and 0xFF
                        preSkip = (p[10].toInt() and 0xFF) or ((p[11].toInt() and 0xFF) shl 8)
                    }
                }
                CUE_TIME -> cueTimes += uint(sz)
                CUE_CLUSTER_POS -> cuePos += uint(sz)
                CLUSTER -> { firstCluster = at; pos = at; break }
                else -> pos += if (sz < 0) throw IOException("Unknown-size element") else sz
            }
        }
        if (firstCluster < 0) throw IOException("No audio data")
        if (codec != "A_OPUS") throw IOException("Unsupported codec $codec")
        durationMs = (rawDuration * timeScale / 1_000_000.0).toLong()
        while (cuePos.size > cueTimes.size) cuePos.removeAt(cuePos.size - 1)
    }

    private fun ms(ticks: Long) = ticks * timeScale / 1_000_000L

    /** Next Opus packet, or null at the end of the file. */
    fun next(): Packet? {
        while (pos < src.length) {
            val id: Long
            val sz: Long
            try { id = id(); sz = size() } catch (_: EOFException) { return null }
            when (id) {
                CLUSTER, BLOCK_GROUP -> Unit
                CLUSTER_TIME -> clusterTime = uint(sz)
                SIMPLE_BLOCK, BLOCK -> {
                    val end = pos + sz
                    val track = size()
                    val rel = ((u8() shl 8) or u8()).toShort().toInt()
                    val flags = u8()
                    if (track != trackNumber || flags and 0x06 != 0) { pos = end; continue }
                    val data = try { bytes((end - pos).toInt()) } catch (_: EOFException) { return null }
                    return Packet(data, ms(clusterTime + rel))
                }
                else -> pos += if (sz < 0) return null else sz
            }
        }
        return null
    }

    /** Moves to the cluster at or before [targetMs]; the caller drops packets until it reaches the target. */
    fun seek(targetMs: Long) {
        var p = firstCluster
        for (i in cueTimes.indices) {
            if (ms(cueTimes[i]) <= targetMs) p = segmentStart + cuePos[i] else break
        }
        pos = p
        clusterTime = 0
        src.prioritize(p)
    }

    private companion object {
        const val EBML = 0x1A45DFA3L
        const val SEGMENT = 0x18538067L
        const val INFO = 0x1549A966L
        const val TIMECODE_SCALE = 0x2AD7B1L
        const val DURATION = 0x4489L
        const val TRACKS = 0x1654AE6BL
        const val TRACK_ENTRY = 0xAEL
        const val TRACK_NUMBER = 0xD7L
        const val CODEC_ID = 0x86L
        const val CODEC_PRIVATE = 0x63A2L
        const val AUDIO = 0xE1L
        const val CHANNELS = 0x9FL
        const val CUES = 0x1C53BB6BL
        const val CUE_POINT = 0xBBL
        const val CUE_TIME = 0xB3L
        const val CUE_TRACK_POS = 0xB7L
        const val CUE_CLUSTER_POS = 0xF1L
        const val CLUSTER = 0x1F43B675L
        const val CLUSTER_TIME = 0xE7L
        const val SIMPLE_BLOCK = 0xA3L
        const val BLOCK_GROUP = 0xA0L
        const val BLOCK = 0xA1L
    }
}
