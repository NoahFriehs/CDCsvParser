package at.msd.friehs_bicha.cdcsvparser.app

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream

/** Draws [E1kvLines.ReportLine]s on A4 pages (the paging is [E1kvLines.paginate]). */
object E1kvPdf {

    private const val WIDTH = 595
    private const val HEIGHT = 842
    private const val MARGIN = 48f
    private const val LINE = 18f
    /** Lines that fit between the margins. */
    val LINES_PER_PAGE = ((HEIGHT - 2 * MARGIN) / LINE).toInt()

    fun write(lines: List<E1kvLines.ReportLine>, out: OutputStream) {
        val document = PdfDocument()
        val text = Paint().apply { textSize = 10f; isAntiAlias = true }
        val bold = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD; textSize = 12f }
        val right = Paint(text).apply { textAlign = Paint.Align.RIGHT }
        try {
            E1kvLines.paginate(lines, LINES_PER_PAGE).forEachIndexed { index, page ->
                val pdfPage = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, index + 1).create())
                val canvas = pdfPage.canvas
                var y = MARGIN + LINE
                for (line in page) {
                    when (line) {
                        is E1kvLines.ReportLine.Heading -> canvas.drawText(line.text, MARGIN, y, bold)
                        is E1kvLines.ReportLine.Row -> {
                            canvas.drawText(ellipsize(line.label, text, WIDTH - 2 * MARGIN - 110f), MARGIN, y, text)
                            canvas.drawText(line.value, WIDTH - MARGIN, y, right)
                        }
                        is E1kvLines.ReportLine.Text -> canvas.drawText(ellipsize(line.text, text, WIDTH - 2 * MARGIN), MARGIN, y, text)
                    }
                    y += LINE
                }
                document.finishPage(pdfPage)
            }
            document.writeTo(out)
        } finally {
            document.close()
        }
    }

    private fun ellipsize(s: String, paint: Paint, width: Float): String {
        if (paint.measureText(s) <= width) return s
        var end = s.length
        while (end > 0 && paint.measureText(s, 0, end) + paint.measureText("…") > width) end--
        return s.substring(0, end) + "…"
    }
}
