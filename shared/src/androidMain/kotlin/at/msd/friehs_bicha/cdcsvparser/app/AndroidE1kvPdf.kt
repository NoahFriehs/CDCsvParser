package at.msd.friehs_bicha.cdcsvparser.app

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage.HEIGHT
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage.LINE
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage.LINES_PER_PAGE
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage.MARGIN
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage.VALUE_WIDTH
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage.WIDTH
import java.io.ByteArrayOutputStream

/** [E1kvPdfWriter] over android.graphics.pdf. */
object AndroidE1kvPdf : E1kvPdfWriter {

    override fun render(lines: List<E1kvLines.ReportLine>): ByteArray {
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
                            val room = WIDTH - 2 * MARGIN - VALUE_WIDTH
                            val scale = (room / text.measureText(line.label)).coerceIn(E1kvPage.MIN_LABEL_SCALE, 1f)
                            val fitting = Paint(text).apply { textSize = text.textSize * scale }
                            canvas.drawText(ellipsize(line.label, fitting, room), MARGIN, y, fitting)
                            canvas.drawText(line.value, WIDTH - MARGIN, y, right)
                        }
                        is E1kvLines.ReportLine.Text -> canvas.drawText(ellipsize(line.text, text, WIDTH - 2 * MARGIN), MARGIN, y, text)
                    }
                    y += LINE
                }
                document.finishPage(pdfPage)
            }
            return ByteArrayOutputStream().also { document.writeTo(it) }.toByteArray()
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
