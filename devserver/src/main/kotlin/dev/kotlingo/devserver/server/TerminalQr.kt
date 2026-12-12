package dev.kotlingo.devserver.server

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * A QR code of just the dev server's address, for the phone to scan off the terminal. Light modules
 * are drawn, so it reads on dark and light terminals alike, with a two-module quiet zone around it.
 * With UTF-8, half blocks put two module rows in one line; otherwise each module is two `#`.
 */
internal object TerminalQr {

    fun render(text: String, unicode: Boolean, indent: String = "  "): String {
        val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 2)
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
        return if (unicode) halfBlocks(matrix, indent) else ascii(matrix, indent)
    }

    private fun halfBlocks(matrix: BitMatrix, indent: String) = buildString {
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

    private fun ascii(matrix: BitMatrix, indent: String) = buildString {
        for (y in 0 until matrix.height) {
            append(indent)
            for (x in 0 until matrix.width) append(if (matrix[x, y]) "  " else "##")
            append('\n')
        }
    }
}
