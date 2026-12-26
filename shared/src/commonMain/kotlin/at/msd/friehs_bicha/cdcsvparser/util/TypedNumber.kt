package at.msd.friehs_bicha.cdcsvparser.util


/**
 * A number the user typed. A comma is always a decimal mark (a German
 * decimal keyboard writes one, whatever the app language). In a German
 * locale with a decimal comma (Germany, Austria) a dot is the thousands mark when it reads like one: "1.500" is
 * 1500 and "1.234,5" is 1234.5, while "1.5" and "0.500" stay decimals.
 */
object TypedNumber {

    /** A whole number in dot-grouped thousands: no leading zero, groups of three. */
    private val DOT_GROUPED = Regex("""[+-]?[1-9]\d{0,2}(\.\d{3})+""")

    /** Dot-grouped thousands followed by a decimal comma. */
    private val DOT_GROUPED_COMMA = Regex("""[+-]?[1-9]\d{0,2}(\.\d{3})+,\d*""")

    fun parse(text: String, dotGroups: Boolean = dotsGroup()): Double? {
        val t = text.trim()
        val normalized = when {
            dotGroups && (DOT_GROUPED.matches(t) || DOT_GROUPED_COMMA.matches(t)) ->
                t.replace(".", "").replace(',', '.')
            else -> t.replace(',', '.')
        }
        return normalized.toDoubleOrNull()
    }

    /**
     * [value] as an edit field's text that [parse] reads back to the same
     * number: plain digits (15 significant, as the core keeps an entry), a comma decimal in a German
     * locale ("2,125", where "2.125" would read as 2125). "" = not finite.
     */
    fun editText(value: Double, dotGroups: Boolean = dotsGroup()): String {
        if (!value.isFinite()) return ""
        val plain = Decimal.trimmed(Fmt.significant(value, 15))
        return if (dotGroups) plain.replace('.', ',') else plain
    }

    private fun dotsGroup(): Boolean = Fmt.isGerman() && Fmt.decimalComma()
}
