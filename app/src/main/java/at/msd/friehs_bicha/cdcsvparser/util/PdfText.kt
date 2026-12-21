package at.msd.friehs_bicha.cdcsvparser.util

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
object PdfText : PdfTextExtractor by AndroidPdfText {

    fun isPdf(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte()
}
