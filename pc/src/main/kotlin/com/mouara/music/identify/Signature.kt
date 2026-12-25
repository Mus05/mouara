package com.mouara.music.identify

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin

/**
 * Audio fingerprint in the format the public song-recognition service expects
 * (16 kHz mono, spectral peaks in four frequency bands). Written from the publicly
 * documented algorithm (also implemented by Audile, GPL-3.0); ported from Muara.
 */
class SignatureGenerator {
    private val ring = ShortArray(2048)
    private var ringPos = 0
    private val fftOut = Array(256) { FloatArray(1025) }
    private var fftPos = 0
    private var fftWritten = 0
    private val spread = Array(256) { FloatArray(1025) }
    private var spreadPos = 0
    private var spreadWritten = 0
    private var samples = 0
    private val bands = sortedMapOf<Int, MutableList<Peak>>()

    data class Peak(val pass: Int, val magnitude: Int, val bin: Int)

    fun feed(pcm: ShortArray, len: Int = pcm.size) {
        var i = 0
        while (i + 128 <= len) {
            for (k in 0 until 128) { ring[ringPos] = pcm[i + k]; ringPos = (ringPos + 1) and 2047 }
            samples += 128
            doFft()
            doSpread()
            if (spreadWritten >= 46) doPeaks()
            i += 128
        }
    }

    private fun doFft() {
        val re = DoubleArray(2048)
        val im = DoubleArray(2048)
        for (n in 0 until 2048) re[n] = ring[(ringPos + n) and 2047] * HANNING[n]
        Fft.transform(re, im)
        val out = fftOut[fftPos]
        for (k in 0..1024) out[k] = max(((re[k] * re[k] + im[k] * im[k]) / (1 shl 17)).toFloat(), 1e-10f)
        fftPos = (fftPos + 1) and 255
        fftWritten++
    }

    private fun doSpread() {
        val origin = fftOut[(fftPos - 1) and 255]
        val s = origin.copyOf()
        for (p in 0 until 1023) s[p] = maxOf(s[p], s[p + 1], s[p + 2])
        for (p in 0..1024) {
            var m = s[p]
            for (back in intArrayOf(1, 3, 6)) {
                val former = spread[(spreadPos - back) and 255]
                former[p] = max(former[p], m)
                m = former[p]
            }
        }
        System.arraycopy(s, 0, spread[spreadPos], 0, 1025)
        spreadPos = (spreadPos + 1) and 255
        spreadWritten++
    }

    private fun doPeaks() {
        val f46 = fftOut[(fftPos - 46) and 255]
        val s49 = spread[(spreadPos - 49) and 255]
        for (bin in 10 until 1015) {
            val v = f46[bin]
            if (v < 1f / 64 || v < s49[bin - 1]) continue
            var maxNeighbor = 0f
            for (o in intArrayOf(-10, -7, -4, -3, 1, 2, 5, 8)) maxNeighbor = max(maxNeighbor, s49[bin + o])
            if (v <= maxNeighbor) continue
            var maxOther = maxNeighbor
            for (o in intArrayOf(-53, -45, 165, 172, 179, 186, 193, 200, 214, 221, 228, 235, 242, 249)) {
                maxOther = max(maxOther, spread[(spreadPos + o) and 255][bin - 1])
            }
            if (v <= maxOther) continue
            val pass = spreadWritten - 46
            val mag = ln(max(1f / 64, v)) * 1477.3f + 6144
            val before = ln(max(1f / 64, f46[bin - 1])) * 1477.3f + 6144
            val after = ln(max(1f / 64, f46[bin + 1])) * 1477.3f + 6144
            val var1 = mag * 2 - before - after
            if (var1 <= 0f) continue
            val var2 = (after - before) * 32 / var1
            val corrected = bin * 64 + var2
            val hz = corrected * (16000f / 2 / 1024 / 64)
            val band = when {
                hz < 250 -> continue
                hz < 520 -> 0
                hz < 1450 -> 1
                hz < 3500 -> 2
                hz <= 5500 -> 3
                else -> continue
            }
            bands.getOrPut(band) { mutableListOf() }.add(Peak(pass, mag.toInt(), corrected.toInt()))
        }
    }

    val sampleCount get() = samples

    fun encode(): ByteArray {
        val contents = ByteArrayOutputStream()
        for ((band, peaks) in bands) {
            val pb = ByteArrayOutputStream()
            var last = 0
            for (p in peaks) {
                if (p.pass - last >= 255) {
                    pb.write(0xff); pb.write(le32(p.pass)); last = p.pass
                }
                pb.write(p.pass - last)
                pb.write(le16(p.magnitude)); pb.write(le16(p.bin))
                last = p.pass
            }
            val bytes = pb.toByteArray()
            contents.write(le32(0x60030040 + band))
            contents.write(le32(bytes.size))
            contents.write(bytes)
            repeat((4 - bytes.size % 4) % 4) { contents.write(0) }
        }
        val c = contents.toByteArray()
        val header = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0xcafe2580.toInt())   // magic1
            putInt(0)                    // crc32 (filled below)
            putInt(c.size + 8)           // size minus header
            putInt(0x94119c00.toInt())   // magic2
            putInt(0); putInt(0); putInt(0)
            putInt(3 shl 27)             // sample rate id for 16 kHz
            putInt(0); putInt(0)
            putInt((samples + 16000 * 0.24).toInt())
            putInt((15 shl 19) + 0x40000)
        }.array()
        val body = ByteArrayOutputStream().apply {
            write(header); write(le32(0x40000000)); write(le32(c.size + 8)); write(c)
        }.toByteArray()
        val crc = CRC32().apply { update(body, 8, body.size - 8) }.value.toInt()
        ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN).putInt(4, crc)
        return body
    }

    private fun le32(v: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
    private fun le16(v: Int) = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array()

    companion object {
        /** numpy.hanning(2050)[1:-1] */
        private val HANNING = DoubleArray(2048) { n -> 0.5 - 0.5 * cos(2 * PI * (n + 1) / 2049) }
    }
}

/** In-place iterative radix-2 FFT. */
object Fft {
    fun transform(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val t = re[i]; re[i] = re[j]; re[j] = t; val u = im[i]; im[i] = im[j]; im[j] = u }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val ar = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val ai = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k + len / 2] = re[i + k] - ar; im[i + k + len / 2] = im[i + k] - ai
                    re[i + k] += ar; im[i + k] += ai
                    val ncr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }
}
