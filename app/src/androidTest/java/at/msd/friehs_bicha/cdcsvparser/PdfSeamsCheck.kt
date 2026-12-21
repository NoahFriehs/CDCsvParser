package at.msd.friehs_bicha.cdcsvparser

import androidx.test.ext.junit.runners.AndroidJUnit4
import at.msd.friehs_bicha.cdcsvparser.app.E1kvLines.ReportLine
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPdf
import at.msd.friehs_bicha.cdcsvparser.util.PdfText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The two PDF seams on the device's own renderer and reader: an E1kv
 * report rendered by [E1kvPdf] reads back through [PdfText] with its
 * texts, values and page breaks.
 */
@RunWith(AndroidJUnit4::class)
class PdfSeamsCheck {

    @Test
    fun aRenderedReportReadsBack() {
        val rows = (1..E1kvPage.LINES_PER_PAGE + 5).map { ReportLine.Row("Kennzahl $it", "$it,00") }
        val lines = listOf(ReportLine.Heading("E1kv 2025"), ReportLine.Text("Nur zur Information")) + rows
        val bytes = E1kvPdf.render(lines)
        assertTrue(PdfText.isPdf(bytes))
        val text = PdfText.lines(bytes)
        assertEquals("E1kv 2025", text.first().trim())
        assertTrue(text.any { it.contains("Nur zur Information") })
        rows.forEach { row ->
            assertTrue(row.label, text.any { it.contains(row.label) && it.contains(row.value) } ||
                (text.any { it.trim() == row.label } && text.any { it.trim() == row.value }))
        }
    }
}
