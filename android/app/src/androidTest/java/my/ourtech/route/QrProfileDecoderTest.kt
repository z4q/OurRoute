package my.ourtech.route

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QrProfileDecoderTest {
    @Test fun decodesWireGuardConfigTextFromQrBitmap() {
        val expected = """[Interface]
PrivateKey = test-private-key
Address = 10.0.0.2/32
"""
        val matrix = QRCodeWriter().encode(expected, BarcodeFormat.QR_CODE, 512, 512)
        val pixels = IntArray(matrix.width * matrix.height) { index ->
            val x = index % matrix.width
            val y = index / matrix.width
            if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, matrix.width, 0, 0, matrix.width, matrix.height)
        try { assertEquals(expected, QrProfileDecoder.decode(bitmap)) }
        finally { bitmap.recycle() }
    }

    @Test fun decodesLiveCameraLuminanceFrame() {
        val expected = "[Interface]\\nPrivateKey = hidden\\n[Peer]\\nPublicKey = hidden"
        val matrix = QRCodeWriter().encode(expected, BarcodeFormat.QR_CODE, 512, 512)
        val luminance = ByteArray(matrix.width * matrix.height) { index ->
            val x = index % matrix.width
            val y = index / matrix.width
            if (matrix[x, y]) 0 else 0xFF.toByte()
        }
        assertEquals(expected, QrProfileDecoder.decodeLuminance(luminance, matrix.width, matrix.height))
    }

    @Test fun decodesCameraFrameWhenQrIsRotated() {
        val expected = "[Interface]\\nPrivateKey = hidden\\n[Peer]\\nPublicKey = hidden"
        val matrix = QRCodeWriter().encode(expected, BarcodeFormat.QR_CODE, 512, 512)
        val luminance = ByteArray(matrix.width * matrix.height) { index ->
            val x = index % matrix.width
            val y = index / matrix.width
            if (matrix[x, y]) 0 else 0xFF.toByte()
        }
        val rotated = ByteArray(luminance.size)
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            val clockwiseX = matrix.height - 1 - y
            val clockwiseY = x
            rotated[clockwiseY * matrix.height + clockwiseX] = luminance[y * matrix.width + x]
        }
        assertEquals(expected, QrProfileDecoder.decodeLuminance(rotated, matrix.height, matrix.width))
    }

    @Test fun reportsInvalidCameraFrameWithoutReturningContents() {
        assertThrows(IllegalArgumentException::class.java) {
            QrProfileDecoder.decodeLuminance(ByteArray(128 * 128) { 0xFF.toByte() }, 128, 128)
        }
    }

    @Test fun invalidQrImageReturnsAnActionableLocalizedResourceId() {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFFFFFF.toInt()) }
        try {
            val error = assertThrows(QrProfileDecoder.InvalidQrCode::class.java) {
                QrProfileDecoder.decode(bitmap)
            }
            assertEquals(R.string.profile_error_image_no_qr, error.messageResId)
        } finally {
            bitmap.recycle()
        }
    }
}
