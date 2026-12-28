package at.msd.friehs_bicha.cdcsvparser.util

import java.io.ByteArrayInputStream
import java.io.IOException
import org.apache.pdfbox.io.MemoryUsageSetting
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.text.PDFTextStripper

/** [PdfTextExtractor] over Apache PDFBox, the library behind Android's: content order, not sorted by position. */
internal object DesktopPdfText : PdfTextExtractor {
    private const val MAX_MEMORY = 16L * 1024 * 1024

    /** Far past any statement: a scanned book is no broker file. */
    private const val MAX_PAGES = 1000

    override fun lines(bytes: ByteArray): List<String> = try {
        PDDocument.load(ByteArrayInputStream(bytes), MemoryUsageSetting.setupMixed(MAX_MEMORY)).use { document ->
            if (document.numberOfPages > MAX_PAGES) throw IOException("PDF with ${document.numberOfPages} pages")
            PDFTextStripper().apply { sortByPosition = false }.getText(document).lines().filter { it.isNotBlank() }
        }
    } catch (e: LinkageError) {
        throw IOException("Encrypted PDFs cannot be read", e)
    } catch (e: OutOfMemoryError) {
        throw IOException("The PDF is too large to read", e)
    } catch (e: StackOverflowError) {
        throw IOException("The PDF is damaged", e)
    }
}
