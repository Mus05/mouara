package com.mouara.music.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Pictures the listener chose for playlists. They stay on this phone: an account has no room for them. */
object Covers {
    private val all = mutableStateMapOf<String, String>()
    private var dir: File? = null
    private const val SIZE = 900

    fun of(id: String): String? = all[id]

    fun init(ctx: Context) {
        val d = File(ctx.filesDir, "covers"); dir = d
        d.listFiles()?.sortedBy { it.lastModified() }?.forEach { f -> if (f.name.endsWith(".jpg")) all[f.name.substringBeforeLast('-')] = Uri.fromFile(f).toString() }
    }

    /** The middle of the picture, square. The name changes each time, so no cache shows the old one. */
    suspend fun set(ctx: Context, id: String, from: Uri): Boolean = withContext(Dispatchers.IO) {
        val f = runCatching {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(from)!!.use { BitmapFactory.decodeStream(it, null, size) }
            val small = minOf(size.outWidth, size.outHeight); require(small > 0)
            var step = 1; while (small / (step * 2) >= SIZE) step *= 2
            val b = ctx.contentResolver.openInputStream(from)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = step }) }!!
            val turn = runCatching { ctx.contentResolver.openInputStream(from)!!.use { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) } }.getOrDefault(1)
            val side = minOf(b.width, b.height); val m = Matrix().apply { val z = minOf(1f, SIZE.toFloat() / side); postScale(z, z); when (turn) { 3 -> postRotate(180f); 6 -> postRotate(90f); 8 -> postRotate(270f) } }
            val square = Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side, m, true)
            val d = dir ?: File(ctx.filesDir, "covers").also { dir = it }; d.mkdirs()
            File(d, "$id-${System.currentTimeMillis()}.jpg").also { o -> o.outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, 88, it) } }
        }.getOrNull() ?: return@withContext false
        files(id).filter { it.name != f.name }.forEach { it.delete() }
        withContext(Dispatchers.Main) { all[id] = Uri.fromFile(f).toString() }
        true
    }

    fun drop(id: String) { all.remove(id); files(id).forEach { it.delete() } }
    private fun files(id: String) = dir?.listFiles()?.filter { it.name.substringBeforeLast('-') == id }.orEmpty()

    /** Pictures of playlists that are gone for good. */
    fun tidy(d: LibraryData) {
        // An empty library may also be one that could not be read.
        if (d.playlists.isEmpty()) return
        val known = d.playlists.mapTo(HashSet()) { it.id } + d.trash.map { it.list.id }
        dir?.listFiles()?.forEach { if (it.name.substringBeforeLast('-') !in known) it.delete() }
    }
}
