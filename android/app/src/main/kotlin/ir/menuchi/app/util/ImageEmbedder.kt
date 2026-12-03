package ir.menuchi.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.ceil
import kotlin.math.max

/**
 * Turns local image URIs into self-contained `data:` URIs so generated menu HTML
 * (preview, export and APK builds) renders everywhere without touching the file
 * system: WebViews with a null base URL and browsers block `file://` subresources,
 * which previously made product images invisible.
 *
 * Images are downscaled (longest edge [MAX_DIMENSION_PX]) and re-encoded before
 * embedding so a single HTML file stays small even with large photos.
 */
object ImageEmbedder {

    private const val MAX_DIMENSION_PX = 720
    private const val JPEG_QUALITY = 82
    private const val MAX_SOURCE_BYTES = 12L * 1024 * 1024

    /**
     * Returns a `data:image/...;base64,...` URI for the given local image,
     * or null when the image cannot be read/decoded.
     */
    fun embed(context: Context, imageUri: String?): String? {
        if (imageUri.isNullOrBlank()) return null
        if (imageUri.startsWith("data:")) return imageUri
        return runCatching {
            val source = Uri.parse(imageUri)
            val resolver = context.contentResolver
            val (width, height) = decodeBounds(resolver, source) ?: return null
            val sampleSize = computeSampleSize(width, height)
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bytes = resolver.openInputStream(source)?.use { input ->
                val buffered = input.readBytes()
                if (buffered.size > MAX_SOURCE_BYTES) return null
                buffered
            } ?: return null
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
            val scaled = scaleDown(bitmap)
            val encoded = encode(scaled)
            if (scaled !== bitmap) bitmap.recycle()
            scaled.recycle()
            encoded
        }.getOrNull()
    }

    private fun decodeBounds(
        resolver: android.content.ContentResolver,
        source: Uri,
    ): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(source)?.use { input ->
            BitmapFactory.decodeStream(input, null, options)
        } ?: return null
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        return options.outWidth to options.outHeight
    }

    private fun computeSampleSize(width: Int, height: Int): Int {
        var sample = 1
        var longest = max(width, height)
        while (longest / 2 >= MAX_DIMENSION_PX) {
            sample *= 2
            longest /= 2
        }
        return sample
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= MAX_DIMENSION_PX) return bitmap
        val scale = MAX_DIMENSION_PX.toFloat() / longest
        val width = max(1, ceil(bitmap.width * scale).toInt())
        val height = max(1, ceil(bitmap.height * scale).toInt())
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private fun encode(bitmap: Bitmap): String {
        val hasAlpha = bitmap.config == Bitmap.Config.ARGB_8888 && bitmap.hasAlpha()
        val stream = ByteArrayOutputStream()
        if (hasAlpha) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            val bytes = stream.toByteArray()
            return "data:image/png;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        }
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
        val bytes = stream.toByteArray()
        return "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
}
