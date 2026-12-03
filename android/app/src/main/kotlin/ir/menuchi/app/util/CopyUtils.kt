package ir.menuchi.app.util

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import java.io.File

object CopyUtils {

    /**
     * Copies a content [Uri] into `filesDir/<subfolder>` so the app keeps a stable,
     * durable copy of the picked image. Returns the copied [File] or null on failure.
     */
    fun copyToAppFiles(context: Context, source: Uri, subfolder: String): File? {
        return try {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(source) ?: "application/octet-stream"
            val extension = extensionFor(mimeType)
            val directory = File(context.filesDir, subfolder).apply { mkdirs() }
            val target = File(directory, "${System.currentTimeMillis()}.$extension")
            val input = resolver.openInputStream(source) ?: return null
            input.use { inputStream ->
                target.outputStream().use { outputStream ->
                    inputStream.copyTo(outputStream)
                }
            }
            if (target.length() > 0L) target else null
        } catch (throwable: Throwable) {
            null
        }
    }

    private fun extensionFor(mimeType: String): String {
        return when (mimeType) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType) ?: "bin"
        }
    }
}
