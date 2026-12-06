package my.ourtech.route

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.LuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer

/** Decodes a WireGuard profile encoded as text in a QR image. */
object QrProfileDecoder {
    class InvalidQrCode(val messageResId: Int) : IllegalArgumentException()

    fun decode(bitmap: Bitmap): String {
        if (bitmap.width <= 0 || bitmap.height <= 0) {
            throw InvalidQrCode(R.string.profile_error_image_empty)
        }
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        val reader = MultiFormatReader().apply {
            setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
        }
        return try {
            reader.decode(BinaryBitmap(HybridBinarizer(source))).text
        } catch (_: com.google.zxing.NotFoundException) {
            throw InvalidQrCode(R.string.profile_error_image_no_qr)
        } finally {
            reader.reset()
        }
    }

    fun decodeLuminance(data: ByteArray, width: Int, height: Int): String {
        require(width > 0 && height > 0 && width.toLong() * height.toLong() <= data.size.toLong())
        var source: LuminanceSource = RotatableLuminanceSource(data, width, height)
        val reader = MultiFormatReader().apply {
            setHints(mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true
            ))
        }
        try {
            repeat(2) {
                try {
                    return reader.decode(BinaryBitmap(HybridBinarizer(source))).text
                } catch (_: ReaderException) {
                    source = try {
                        source.rotateCounterClockwise()
                    } catch (_: UnsupportedOperationException) {
                        throw InvalidQrCode(R.string.profile_error_image_no_qr)
                    }
                }
            }
            throw InvalidQrCode(R.string.profile_error_image_no_qr)
        } finally { reader.reset() }
    }

    private class RotatableLuminanceSource(
        private val pixels: ByteArray,
        width: Int,
        height: Int
    ) : LuminanceSource(width, height) {
        override fun getRow(y: Int, row: ByteArray?): ByteArray {
            require(y in 0 until height)
            val result = row?.takeIf { it.size >= width } ?: ByteArray(width)
            System.arraycopy(pixels, y * width, result, 0, width)
            return result
        }

        override fun getMatrix(): ByteArray = pixels
        override fun isRotateSupported(): Boolean = true

        override fun rotateCounterClockwise(): LuminanceSource {
            val rotated = ByteArray(pixels.size)
            val rotatedWidth = height
            for (y in 0 until height) for (x in 0 until width) {
                val rotatedX = y
                val rotatedY = width - 1 - x
                rotated[rotatedY * rotatedWidth + rotatedX] = pixels[y * width + x]
            }
            return RotatableLuminanceSource(rotated, height, width)
        }
    }
}
