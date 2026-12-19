package com.example.engines

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

data class DecodedScreenshot(
    val bitmap: Bitmap,
    val label: String
)

class ScreenUnderstandingEngine(private val context: Context) {

    suspend fun decodeFromUri(uri: Uri, maxEdgePx: Int = 1024): Result<DecodedScreenshot> =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                } ?: return@withContext Result.failure(IllegalStateException("Could not open selected image."))

                val largest = max(bounds.outWidth, bounds.outHeight)
                var sampleSize = 1
                while (largest / sampleSize > maxEdgePx * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return@withContext Result.failure(IllegalStateException("Failed to decode image."))

                val scaled = scaleDownIfNeeded(decoded, maxEdgePx)
                val label = "Screenshot (${scaled.width}×${scaled.height})"
                Result.success(DecodedScreenshot(scaled, label))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxEdgePx: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= maxEdgePx) return bitmap
        val ratio = maxEdgePx.toFloat() / largest.toFloat()
        val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }
}
