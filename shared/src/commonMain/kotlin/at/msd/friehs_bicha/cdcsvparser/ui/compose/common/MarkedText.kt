package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

private val BOLD = Regex("""\*\*(\S(?:.*?\S)?)\*\*""")
private val HEADING = Regex("""^#{1,6} +(.+)$""")

/**
 * A model's answer as it is shown: models write `**bold**` and `# headings`
 * although they are asked for plain text. Both become bold, everything else
 * (a mark that is not closed yet, too) stays as written.
 */
internal fun markedText(text: String): AnnotatedString = buildAnnotatedString {
    val bold = SpanStyle(fontWeight = FontWeight.Bold)
    text.split('\n').forEachIndexed { i, line ->
        if (i > 0) append('\n')
        val heading = HEADING.find(line)
        if (heading != null) {
            withStyle(bold) { append(heading.groupValues[1].replace(BOLD, "$1")) }
            return@forEachIndexed
        }
        var from = 0
        BOLD.findAll(line).forEach { m ->
            append(line.substring(from, m.range.first))
            withStyle(bold) { append(m.groupValues[1]) }
            from = m.range.last + 1
        }
        append(line.substring(from))
    }
}
