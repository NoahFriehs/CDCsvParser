package at.msd.friehs_bicha.cdcsvparser.app

/** Renders [E1kvLines.ReportLine]s as a PDF document. */
interface E1kvPdfWriter {
    fun render(lines: List<E1kvLines.ReportLine>): ByteArray
}

/** The A4 page every renderer draws on, in PDF points (the paging is [E1kvLines.paginate]). */
object E1kvPage {
    const val WIDTH = 595
    const val HEIGHT = 842
    const val MARGIN = 48f
    const val LINE = 18f
    /** Room on a row for the right-aligned value. */
    const val VALUE_WIDTH = 72f

    /** A label too long for its column is set smaller, down to this share of the size. */
    const val MIN_LABEL_SCALE = 0.85f

    /** Lines that fit between the margins. */
    val LINES_PER_PAGE = ((HEIGHT - 2 * MARGIN) / LINE).toInt()
}

/** The platform's writer. */
internal expect val e1kvPdfWriter: E1kvPdfWriter

object E1kvPdf : E1kvPdfWriter by e1kvPdfWriter
