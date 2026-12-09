package at.msd.friehs_bicha.cdcsvparser.util

import java.util.Locale

/**
 * A number the user typed. A comma is always a decimal mark (a German
 * decimal keyboard writes one, whatever the app language). In a German
 * locale a dot is the thousands mark when it reads like one: "1.500" is
 * 1500 and "1.234,5" is 1234.5, while "1.5" and "0.500" stay decimals.
 */
object TypedNumber {

    /** A whole number in dot-grouped thousands: no leading zero, groups of three. */
    private val DOT_GROUPED = Regex("""[+-]?[1-9]\d{0,2}(\.\d{3})+""")

    /** Dot-grouped thousands followed by a decimal comma. */
    private val DOT_GROUPED_COMMA = Regex("""[+-]?[1-9]\d{0,2}(\.\d{3})+,\d*""")

    fun parse(text: String, dotGroups: Boolean = isGermanLocale()): Double? {
        val t = text.trim()
        val normalized = when {
            dotGroups && (DOT_GROUPED.matches(t) || DOT_GROUPED_COMMA.matches(t)) ->
                t.replace(".", "").replace(',', '.')
            else -> t.replace(',', '.')
        }
        return normalized.toDoubleOrNull()
    }

    private fun isGermanLocale(): Boolean = Locale.getDefault().language == "de"
}
