package at.msd.friehs_bicha.cdcsvparser.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Privacy mode: every money amount and quantity on screen shows as [MASK];
 * percentages, dates, names and counts stay. Display-only - the core,
 * the export and the notifications keep the real figures. Snapshot state,
 * so a composable that formats an amount recomposes on a toggle by itself.
 */
object Privacy {
    const val MASK = "••••"

    var hidden by mutableStateOf(false)
        private set

    fun set(value: Boolean) {
        hidden = value
    }

    /** [text], or the mask while privacy mode is on. */
    fun mask(text: String): String = if (hidden) MASK else text

    private const val NUMBER = """[-+−]?\d(?:[\d.,'\u00A0]*\d)?(?: \d{3}(?!\d)(?:[.,]\d+)?)*(?:,-)?"""
    private const val CURRENCY = """(?:€|\$|£|EUR|USD|GBP|CHF)"""
    private const val UNIT = """(?:quantity|menge|stück|stk|shares|units|anteile)"""
    private val afterWord = Regex("""((?:^|\W)(?:$UNIT|$CURRENCY)[.:]?\s?)$NUMBER""", RegexOption.IGNORE_CASE)
    private val beforeWord = Regex("""(^|[^\w.,])$NUMBER(\s?(?:$UNIT|$CURRENCY)(?!\w))""", RegexOption.IGNORE_CASE)
    private val decimal = Regex("""(^|[^\w.,:/-])([-+−]?\d+(?:[.,]\d+)+)(?!\w)""")
    private val date = Regex("""\d{1,2}\.\d{1,2}\.(?:\d{2}|\d{4})""")

    /**
     * A bank's or broker's own [text] (a description, a purpose) with its
     * figures masked: a number at a quantity word or a currency, and any
     * number with a decimal part. Names, codes (ISIN, IBAN) and dates stay.
     */
    fun maskFigures(text: String): String {
        if (!hidden) return text
        return text
            .replace(afterWord) { it.groupValues[1] + MASK }
            .replace(beforeWord) { it.groupValues[1] + MASK + it.groupValues[2] }
            .replace(decimal) { if (date.matches(it.groupValues[2])) it.value else it.groupValues[1] + MASK }
    }
}
