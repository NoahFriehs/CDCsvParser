package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.io.IOException
import platform.PDFKit.PDFDocument

/** [PdfTextExtractor] over PDFKit (a page's text comes in content order). */
object IosPdfText : PdfTextExtractor {
    override fun lines(bytes: ByteArray): List<String> {
        val document = PDFDocument(bytes.toNSData())
        if (document.isLocked()) throw IOException("Encrypted PDFs cannot be read")
        if (document.pageCount == 0uL) throw IOException("Not a readable PDF")
        return (0uL until document.pageCount)
            .flatMap { document.pageAtIndex(it)?.string.orEmpty().lines() }
            .filter { it.isNotBlank() }
    }
}
