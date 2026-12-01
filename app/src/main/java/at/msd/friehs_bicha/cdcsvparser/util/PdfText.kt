package at.msd.friehs_bicha.cdcsvparser.util

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.IOException

/**
 * The text of a picked PDF, one entry per line, for the core's statement
 * parsers. Content order (not sorted by position): a table row's cells come
 * out together - the order the Trade Republic parser reads.
 */
object PdfText {

    fun isPdf(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte()

    /** @throws IOException for an unreadable or encrypted PDF (no crypto provider is bundled). */
    fun lines(context: Context, bytes: ByteArray): List<String> {
        PDFBoxResourceLoader.init(context.applicationContext)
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
