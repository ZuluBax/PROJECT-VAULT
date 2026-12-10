package app.projectvault.android.feature.qrscanner

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import zxingcpp.BarcodeReader

/**
 * Wraps zxing-cpp (ADR 0005): fully on-device QR decoding. Only QR codes are looked for, which is
 * faster and avoids misreading other barcode types. Decoded text is returned, never logged.
 */
class QrCodeDecoder {
    private val reader = BarcodeReader(BarcodeReader.Options(formats = setOf(BarcodeReader.Format.QR_CODE)))

    /** Decodes one camera frame. The caller still owns [image] and must close it. */
    fun decode(image: ImageProxy): String? = reader.read(image).firstNotNullOfOrNull { it.text }

    fun decode(bitmap: Bitmap): String? = reader.read(bitmap).firstNotNullOfOrNull { it.text }
}
