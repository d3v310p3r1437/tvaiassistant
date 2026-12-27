package com.example.companion

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** A square QR code as on/off modules, built with ZXing. */
class QrMatrix private constructor(val size: Int, private val bits: BooleanArray) {
    fun get(x: Int, y: Int): Boolean = bits[y * size + x]

    companion object {
        fun encode(content: String): QrMatrix {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 0,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            // Width/height 0 gives exactly one pixel per module.
            val m = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
            val size = m.width
            val bits = BooleanArray(size * size) { i -> m.get(i % size, i / size) }
            return QrMatrix(size, bits)
        }
    }
}
