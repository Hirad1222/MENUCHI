package ir.menuchi.app.qr

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

object QrGenerator {

    /**
     * Encodes [text] into a square QR [Bitmap]; returns null when encoding fails
     * (for example when the payload is too large or blank).
     */
    fun generate(text: String, size: Int): Bitmap? {
        if (text.isBlank() || size <= 0) return null
        return try {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            )
            val matrix = QRCodeWriter().encode(
                text,
                BarcodeFormat.QR_CODE,
                size,
                size,
                hints,
            )
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (row in 0 until height) {
                val offset = row * width
                for (column in 0 until width) {
                    pixels[offset + column] =
                        if (matrix.get(column, row)) Color.BLACK else Color.WHITE
                }
            }
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            bitmap
        } catch (throwable: Throwable) {
            null
        }
    }
}
