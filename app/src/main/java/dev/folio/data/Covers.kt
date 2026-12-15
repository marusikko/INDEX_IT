package dev.folio.data

import android.content.Context
import android.graphics.Rect
import okhttp3.Request
import java.io.Serializable
import kotlin.math.roundToInt
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException

private const val MAX_EDGE = 1440

data class CoverChoice(val address: String, val crop: Crop? = null) : Serializable {
    val online get() = address.startsWith("https://", ignoreCase = true)
    val uri: Uri get() = Uri.parse(address)
}

data class Crop(val left: Float, val top: Float, val width: Float, val height: Float) : Serializable {
    fun bounds(w: Int, h: Int) = Rect(
        (left * w).roundToInt().coerceIn(0, w - 1),
        (top * h).roundToInt().coerceIn(0, h - 1),
        ((left + width) * w).roundToInt().coerceIn(1, w),
        ((top + height) * h).roundToInt().coerceIn(1, h)
    )
}

// Keep only a bounded temporary copy of remote bytes. Saved covers always go through
// the same size, orientation and JPEG processing as locally selected photos.
internal fun saveImage(context: Context, choice: CoverChoice, target: File): String {
    if (!choice.online) return encode(target, choice.crop) {
        context.contentResolver.openInputStream(choice.uri) ?: throw IOException()
    }
    val temp = File.createTempFile("cover-", ".part", context.cacheDir)
    try {
        val request = Request.Builder().url(choice.address).build()
        catalogHttp.newCall(request).execute().use { response ->
            val body = response.body ?: throw IOException()
            val max = 20L * 1024 * 1024
            if (!response.isSuccessful || body.contentLength() > max) throw IOException()
            body.byteStream().use { stream ->
                temp.outputStream().use { out ->
                    val buffer = ByteArray(16384)
                    var total = 0L
                    while (true) {
                        val n = stream.read(buffer)
                        if (n == -1) break
                        total += n
                        if (total > max) throw IOException("Image too large")
                        out.write(buffer, 0, n)
                    }
                }
            }
        }
        return encode(target, choice.crop) { temp.inputStream() }
    } finally {
        temp.delete()
    }
}

private fun encode(target: File, crop: Crop?, open: () -> java.io.InputStream): String {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, options) }
    require(options.outWidth > 0 && options.outHeight > 0)
    val edge = maxOf(options.outWidth, options.outHeight)
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (edge.toLong() > MAX_EDGE.toLong() * options.inSampleSize) {
        options.inSampleSize *= 2
    }
    val matrix = Matrix()
    try {
        val exif = open().use { ExifInterface(it) }
        if (exif.isFlipped) matrix.setScale(-1f, 1f)
        matrix.postRotate(exif.rotationDegrees.toFloat())
    } catch (_: IOException) {
        // Some picker formats have no EXIF support but still decode with BitmapFactory.
    }
    val bitmap = open().use { BitmapFactory.decodeStream(it, null, options) }
        ?: throw IOException("Unsupported image")
    try {
        val upright = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        try {
            val clipped = crop?.bounds(upright.width, upright.height)?.let {
                Bitmap.createBitmap(upright, it.left, it.top, it.width(), it.height())
            } ?: upright
            try {
                target.outputStream().use {
                    if (!clipped.compress(Bitmap.CompressFormat.JPEG, 90, it)) throw IOException()
                }
            } finally {
                if (clipped !== upright) clipped.recycle()
            }
        } finally {
            if (upright !== bitmap) upright.recycle()
        }
    } finally {
        bitmap.recycle()
    }
    return target.absolutePath
}

internal fun validateCover(file: File, drawing: Boolean = false) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    require(bounds.outMimeType == (if (drawing) "image/png" else "image/jpeg"))
    require(bounds.outWidth in 1..MAX_EDGE && bounds.outHeight in 1..MAX_EDGE)
    val image = BitmapFactory.decodeFile(file.absolutePath) ?: throw IOException("Invalid JPEG")
    image.recycle()
}
