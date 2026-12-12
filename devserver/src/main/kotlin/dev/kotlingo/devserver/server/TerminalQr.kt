package dev.kotlingo.devserver.server

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * A QR code drawn with half blocks, two modules per character row, for the phone to scan off the
 * terminal. Light modules are drawn, so it reads on dark and light terminals alike.
 */
internal object TerminalQr {

    fun render(text: String, indent: String = "  "): String {
        val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 1)
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
        return buildString {
            for (y in 0 until matrix.height step 2) {
                append(indent)
                for (x in 0 until matrix.width) {
                    val top = !matrix[x, y]
                    val bottom = y + 1 < matrix.height && !matrix[x, y + 1]
                    append(
                        when {
                            top && bottom -> '█'
                            top -> '▀'
                            bottom -> '▄'
                            else -> ' '
                        },
                    )
                }
                append('\n')
            }
        }
    }
}
