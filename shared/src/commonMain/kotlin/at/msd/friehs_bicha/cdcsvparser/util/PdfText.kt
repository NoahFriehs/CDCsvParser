package at.msd.friehs_bicha.cdcsvparser.util

import kotlin.concurrent.Volatile
import kotlinx.io.IOException

/** The text of a PDF, one entry per line. */
interface PdfTextExtractor {
    /**
     * Content order (not sorted by position): a table row's cells come out
     * together - the order the Trade Republic parser reads. Blank lines dropped.
     *
     * @throws kotlinx.io.IOException for an unreadable or encrypted PDF
     */
    fun lines(bytes: ByteArray): List<String>
}

/** The text of a picked PDF, for the core's statement parsers. */
object PdfText : PdfTextExtractor {

    /** The platform's extractor, set at start; null = PDFs cannot be read here. */
    @Volatile
    var extractor: PdfTextExtractor? = null

    override fun lines(bytes: ByteArray): List<String> =
        (extractor ?: throw IOException("PDFs cannot be read on this platform")).lines(bytes)

    fun isPdf(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte()
}
