package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.App
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.IOException

/** [PdfTextExtractor] over pdfbox-android (no crypto provider is bundled: an encrypted PDF fails). */
object AndroidPdfText : PdfTextExtractor {

    override fun lines(bytes: ByteArray): List<String> {
        PDFBoxResourceLoader.init(App.instance)
        try {
            PDDocument.load(bytes).use { document ->
                val stripper = PDFTextStripper().apply { sortByPosition = false }
                return stripper.getText(document).lines().filter { it.isNotBlank() }
            }
        } catch (e: LinkageError) {
            throw IOException("Encrypted PDFs cannot be read", e)
        }
    }
}
