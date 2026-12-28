package at.msd.friehs_bicha.cdcsvparser.app

import java.io.ByteArrayOutputStream
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDFont
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.encoding.WinAnsiEncoding

/** [E1kvPdfWriter] over PDFBox: the page of the Android writer. */
internal object DesktopE1kvPdf : E1kvPdfWriter {
    private const val WIDTH = E1kvPage.WIDTH.toFloat()
    private const val HEIGHT = E1kvPage.HEIGHT.toFloat()

    override fun render(lines: List<E1kvLines.ReportLine>): ByteArray = PDDocument().use { document ->
        E1kvLines.paginate(lines, E1kvPage.LINES_PER_PAGE).forEach { page ->
            val sheet = PDPage(PDRectangle(WIDTH, HEIGHT)).also(document::addPage)
            PDPageContentStream(document, sheet).use { canvas ->
                var y = HEIGHT - E1kvPage.MARGIN - E1kvPage.LINE
                fun draw(text: String, x: Float, font: PDFont, size: Float) {
                    canvas.beginText()
                    canvas.setFont(font, size)
                    canvas.newLineAtOffset(x, y)
                    canvas.showText(text)
                    canvas.endText()
                }
                for (line in page) {
                    val room = WIDTH - 2 * E1kvPage.MARGIN
                    when (line) {
                        is E1kvLines.ReportLine.Heading -> draw(known(line.text), E1kvPage.MARGIN, PDType1Font.HELVETICA_BOLD, 12f)
                        is E1kvLines.ReportLine.Row -> {
                            val label = known(line.label)
                            val size = 10f * ((room - E1kvPage.VALUE_WIDTH) / width(label, 10f)).coerceIn(E1kvPage.MIN_LABEL_SCALE, 1f)
                            draw(ellipsize(label, size, room - E1kvPage.VALUE_WIDTH), E1kvPage.MARGIN, PDType1Font.HELVETICA, size)
                            val value = known(line.value)
                            draw(value, WIDTH - E1kvPage.MARGIN - width(value, 10f), PDType1Font.HELVETICA, 10f)
                        }
                        is E1kvLines.ReportLine.Text -> draw(ellipsize(known(line.text), 10f, room), E1kvPage.MARGIN, PDType1Font.HELVETICA, 10f)
                    }
                    y -= E1kvPage.LINE
                }
            }
        }
        ByteArrayOutputStream().also(document::save).toByteArray()
    }

    private fun width(text: String, size: Float): Float = PDType1Font.HELVETICA.getStringWidth(text) / 1000f * size

    /** The PDF's own font has the letters of Western Europe; any other one becomes "?", as a missing letter ends the export. */
    private fun known(text: String): String = text.replace('\u00a0', ' ').replace('\u202f', ' ').replace('\u2212', '-')
        .map { if (WinAnsiEncoding.INSTANCE.contains(org.apache.pdfbox.pdmodel.font.encoding.GlyphList.getAdobeGlyphList().codePointToName(it.code))) it else '?' }
        .joinToString("")

    private fun ellipsize(text: String, size: Float, room: Float): String {
        if (width(text, size) <= room) return text
        var end = text.length
        while (end > 0 && width(text.substring(0, end) + "…", size) > room) end--
        return text.substring(0, end) + "…"
    }
}

internal actual val e1kvPdfWriter: E1kvPdfWriter = DesktopE1kvPdf
