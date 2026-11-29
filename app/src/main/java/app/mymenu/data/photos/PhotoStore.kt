package app.mymenu.data.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Meal photos live in app-private storage and are referenced from log entries by absolute path. */
@Singleton
class PhotoStore @Inject constructor(@ApplicationContext private val context: Context) {

    private val dir get() = File(context.filesDir, "photos").apply { mkdirs() }

    fun newFile(): File = File(dir, "meal_${System.currentTimeMillis()}.jpg")

    /** Copies a picked image into app storage (photo-picker grants are temporary). */
    suspend fun import(uri: Uri): File = withContext(Dispatchers.IO) {
        val file = newFile()
        context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
        file
    }

    /**
     * Re-encodes a photo at most [STORE_SIDE] px on the long side, upright (ImageDecoder applies
     * EXIF rotation). Full-resolution camera shots are 3–5 MB; this keeps them around 300 KB.
     */
    suspend fun shrink(file: File) = withContext(Dispatchers.IO) {
        val bytes = encode(file, STORE_SIDE, quality = 85)
        file.writeBytes(bytes)
    }

    /** JPEG for the vision model: 1024 px is plenty for recognition and keeps the upload small. */
    suspend fun forUpload(path: String): ByteArray = withContext(Dispatchers.IO) { encode(File(path), UPLOAD_SIDE, quality = 80) }

    fun delete(path: String) {
        File(path).takeIf { it.parentFile == dir }?.delete()
    }

    private fun encode(file: File, maxSide: Int, quality: Int): ByteArray {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val (w, h) = info.size.width to info.size.height
            val scale = minOf(1.0, maxSide.toDouble() / maxOf(w, h))
            decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            // Software bitmaps can be compressed; hardware ones can't.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private companion object {
        const val STORE_SIDE = 1600
        const val UPLOAD_SIDE = 1024
    }
}
