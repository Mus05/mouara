package com.mouara.music

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import com.mouara.music.ui.components.rememberAppIconPainter
import org.jetbrains.skia.EncodedImageFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Renders the app icon at every Windows size and writes them into one .ico (and a 512 px .png next to it). */
object IconFile {
    private fun png(size: Int): ByteArray {
        val scene = ImageComposeScene(size, size, Density(1f)) { Image(rememberAppIconPainter(), null, Modifier.fillMaxSize()) }
        try {
            scene.render()
            return scene.render(16_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes
        } finally { scene.close() }
    }

    fun write(ico: File) {
        val sizes = listOf(16, 20, 24, 32, 40, 48, 64, 128, 256)
        val images = sizes.map { png(it) }
        val out = ByteArrayOutputStream()
        val head = ByteBuffer.allocate(6 + 16 * sizes.size).order(ByteOrder.LITTLE_ENDIAN)
        head.putShort(0).putShort(1).putShort(sizes.size.toShort())
        var offset = 6 + 16 * sizes.size
        sizes.forEachIndexed { i, s ->
            head.put((if (s >= 256) 0 else s).toByte()).put((if (s >= 256) 0 else s).toByte()).put(0).put(0)
            head.putShort(1).putShort(32).putInt(images[i].size).putInt(offset)
            offset += images[i].size
        }
        out.write(head.array())
        images.forEach { out.write(it) }
        ico.parentFile?.mkdirs()
        ico.writeBytes(out.toByteArray())
        File(ico.parentFile, ico.nameWithoutExtension + ".png").writeBytes(png(512))
        println("IconFile: wrote ${ico.absolutePath}")
    }
}
