package com.volna.player.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import kotlin.math.max

/** Копирует выбранную картинку в приватную папку приложения и уменьшает её. */
object MediaFiles {

    fun copyImage(context: Context, uri: Uri, prefix: String): String? {
        val bitmap = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input)
            }
        }.getOrNull() ?: return null
        val scaled = scale(bitmap, 720)
        val dir = File(context.filesDir, "covers").apply { mkdirs() }
        val file = File(dir, "${prefix}-${System.currentTimeMillis()}.jpg")
        val ok = runCatching {
            file.outputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
        }.isSuccess
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
        return if (ok) Uri.fromFile(file).toString() else null
    }

    private fun scale(bitmap: Bitmap, maxSide: Int): Bitmap {
        val side = max(bitmap.width, bitmap.height)
        if (side <= maxSide) return bitmap
        val ratio = maxSide.toFloat() / side
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true,
        )
    }
}
