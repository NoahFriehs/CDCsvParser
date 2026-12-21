package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType

/**
 * Helper-class to convert types
 */
object Converter {
    /**
     * Converts a String to a TransactionType
     *
     * @param s the String to be converted
     * @return the TransactionType
     */
    fun ttConverter(s: String): TransactionType {
        var s = s
        s = s.trim().lowercase()
        return try {
            TransactionType.valueOf(s)
        } catch (e: Exception) {
            FileLog.w("Converter", "ttConverter: $s | ${e.message}")
            throw IllegalArgumentException("Please give a correct TransactionType")
        }
    }

    /**
     * [v] as plain dot decimals for a core line: at most [maxDecimals]
     * decimals (half-up), trailing zeros and a bare dot dropped.
     */
    fun plainDecimal(v: Double, maxDecimals: Int): String =
        Decimal.rounded(v, maxDecimals)

    fun doubleToStringConverter(number: Double?): String? {
        if (number == null) return null
        return try {
            // Locale-independent: a localized format would write a comma as the
            // decimal separator on e.g. de_DE devices.
            Decimal.plain(number)
        } catch (e: Exception) {
            FileLog.w("Converter", "doubleToStringConverter: $number | ${e.message}")
            null
        }
    }
}