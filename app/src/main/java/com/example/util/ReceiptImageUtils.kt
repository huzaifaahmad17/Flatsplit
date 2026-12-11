package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import kotlin.math.max

object ReceiptImageUtils {

    fun decodeUriToAiBitmap(context: Context, uri: Uri, maxDim: Int = 1600): Bitmap? {
        return try {
            val original = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null
            val scale = max(original.width, original.height).toFloat() / maxDim
            if (scale > 1f) {
                Bitmap.createScaledBitmap(
                    original,
                    (original.width / scale).toInt().coerceAtLeast(1),
                    (original.height / scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                original
            }
        } catch (_: Exception) {
            null
        }
    }

    fun encodeBitmapToBase64(bitmap: Bitmap): String? {
        return try {
            val maxDim = 760
            val scale = max(bitmap.width, bitmap.height).toFloat() / maxDim
            val scaled = if (scale > 1f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width / scale).toInt().coerceAtLeast(1),
                    (bitmap.height / scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                bitmap
            }

            var quality = 78
            var bytes: ByteArray
            do {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                bytes = out.toByteArray()
                quality -= 12
            } while (bytes.size > 140_000 && quality >= 30)

            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    fun decodeBase64ToBitmap(base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    fun encodeReceiptUriToBase64(context: Context, uri: Uri): String? {
        val bmp = decodeUriToAiBitmap(context, uri, maxDim = 760) ?: return null
        return encodeBitmapToBase64(bmp)
    }

    fun decodeBase64ToImageBitmap(base64: String?): ImageBitmap? {
        return decodeBase64ToBitmap(base64)?.asImageBitmap()
    }
}
