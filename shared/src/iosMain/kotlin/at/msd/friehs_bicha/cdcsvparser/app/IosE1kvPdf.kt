package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage.HEIGHT
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage.LINE
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage.LINES_PER_PAGE
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage.MARGIN
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage.VALUE_WIDTH
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPage.WIDTH
import at.msd.friehs_bicha.cdcsvparser.util.toByteArray
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSString
import platform.UIKit.NSFontAttributeName
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsPDFRenderer
import platform.UIKit.drawAtPoint
import platform.UIKit.sizeWithAttributes

/** [E1kvPdfWriter] over UIKit's PDF renderer. */
@OptIn(ExperimentalForeignApi::class)
object IosE1kvPdf : E1kvPdfWriter {

    override fun render(lines: List<E1kvLines.ReportLine>): ByteArray {
        val text = UIFont.systemFontOfSize(10.0)
        val bold = UIFont.boldSystemFontOfSize(12.0)
        val right = (WIDTH - MARGIN).toDouble()
        val left = MARGIN.toDouble()
        val renderer = UIGraphicsPDFRenderer(bounds = CGRectMake(0.0, 0.0, WIDTH.toDouble(), HEIGHT.toDouble()))
        return renderer.PDFDataWithActions { context ->
            for (page in E1kvLines.paginate(lines, LINES_PER_PAGE)) {
                context?.beginPage()
                var y = (MARGIN + LINE).toDouble()
                for (line in page) {
                    when (line) {
                        is E1kvLines.ReportLine.Heading -> draw(line.text, left, y, bold)
                        is E1kvLines.ReportLine.Row -> {
                            val room = right - left - VALUE_WIDTH
                            val scale = (room / width(line.label, text)).coerceIn(E1kvPage.MIN_LABEL_SCALE.toDouble(), 1.0)
                            val fitting = UIFont.systemFontOfSize(10.0 * scale)
                            draw(ellipsize(line.label, fitting, room), left, y, fitting)
                            draw(line.value, right - width(line.value, text), y, text)
                        }
                        is E1kvLines.ReportLine.Text -> draw(ellipsize(line.text, text, right - left), left, y, text)
                    }
                    y += LINE
                }
            }
        }.toByteArray()
    }

    @Suppress("CAST_NEVER_SUCCEEDS") // a Kotlin String is an NSString here
    private fun String.ns() = this as NSString

    private fun attributes(font: UIFont) = mapOf<Any?, Any?>(NSFontAttributeName to font)

    /** [y] is the baseline, as on Android; UIKit draws from the line's top. */
    private fun draw(text: String, x: Double, y: Double, font: UIFont) =
        text.ns().drawAtPoint(CGPointMake(x, y - font.ascender), withAttributes = attributes(font))

    private fun width(text: String, font: UIFont): Double = text.ns().sizeWithAttributes(attributes(font)).useContents { width }

    private fun ellipsize(s: String, font: UIFont, room: Double): String {
        if (width(s, font) <= room) return s
        var end = s.length
        while (end > 0 && width(s.take(end) + "…", font) > room) end--
        return s.take(end) + "…"
    }
}
