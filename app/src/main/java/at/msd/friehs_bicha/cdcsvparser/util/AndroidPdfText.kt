package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.App
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.IOException

/** [PdfTextExtractor] over pdfbox-android (no crypto provider is bundled: an encrypted PDF fails). */
object AndroidPdfText : PdfTextExtractor {

    override fun lines(bytes: ByteArray): List<String> {
        PDFBoxResourceLoader.init(App.instance)
        try {
            // What a page unpacks to goes to a temp file past the first megabytes.
            PDDocument.load(ByteArrayInputStream(bytes), MemoryUsageSetting.setupMixed(MAX_MEMORY)).use { document ->
                if (document.numberOfPages > MAX_PAGES) throw IOException("PDF with ${document.numberOfPages} pages")
                val stripper = PDFTextStripper().apply { sortByPosition = false }
                return stripper.getText(document).lines().filter { it.isNotBlank() }
            }
        } catch (e: LinkageError) {
            throw IOException("Encrypted PDFs cannot be read", e)
        } catch (e: OutOfMemoryError) {
            throw IOException("The PDF is too large to read", e)
        } catch (e: StackOverflowError) {
            throw IOException("The PDF is damaged", e)
        }
    }

    private const val MAX_MEMORY = 16L * 1024 * 1024

    /** Far past any statement: a scanned book is no broker file. */
    private const val MAX_PAGES = 1000
}
