package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
     * Converts a String to a Date
     *
     * @param s the String to be converted
     * @return the Date of the String
     */
    fun dateConverter(s: String?): Date? {
        if (s == null) {
            FileLog.w("Converter", "dateConverter: String is null")
            return null
        }
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
            sdf.parse(s)
        } catch (e: Exception) {
            return try {
                // Date.toString() form ("Tue Sep 29 03:43:11 GMT+02:00 2026"):
                // always English, whatever the device language.
                val sdf = SimpleDateFormat("EEE MMM dd HH:mm:ss zzz yyyy", Locale.US)
                sdf.parse(s)
            } catch (e1: Exception) {
                return try {
                    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                    sdf.parse(s)
                } catch (e2: Exception) {
                    FileLog.w(
                        "Converter:dateConverter",
                        "error while trying to parse $s | ${e2.message}"
                    )
                    null
                }
            }
        }
    }


    /**
     * [v] as plain dot decimals for a core line: at most [maxDecimals]
     * decimals (half-up), trailing zeros and a bare dot dropped.
     */
    fun plainDecimal(v: Double, maxDecimals: Int): String =
        java.math.BigDecimal.valueOf(v).setScale(maxDecimals, java.math.RoundingMode.HALF_UP)
            .stripTrailingZeros().toPlainString().let { if (it == "-0") "0" else it }

    fun doubleToStringConverter(number: Double?): String? {
        if (number == null) return null
        return try {
            // Locale-independent: String.format would write a comma as the
            // decimal separator on e.g. de_DE devices.
            java.math.BigDecimal.valueOf(number).toPlainString()
        } catch (e: Exception) {
            FileLog.w("Converter", "doubleToStringConverter: $number | ${e.message}")
            null
        }
    }
}