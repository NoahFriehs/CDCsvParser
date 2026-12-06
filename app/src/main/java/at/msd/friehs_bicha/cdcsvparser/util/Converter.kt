package at.msd.friehs_bicha.cdcsvparser.util

import android.annotation.SuppressLint
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import java.math.BigDecimal
import java.text.DateFormat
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
            //            return null;
        }
    }

    /**
     * Converts a String to a Date
     *
     * @param s the String to be converted
     * @return the Date of the String
     */
    @SuppressLint("SimpleDateFormat")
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
     * Converts a Date to a String
     *
     * @param s the Date to be converted
     * @return the String of the Date
     */
    fun stringToDateConverter(s: Date?): String? {
        if (s == null) return null
        return try {
            val dateFormat: DateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
            dateFormat.format(s)
        } catch (e: Exception) {
            FileLog.w("Converter", "stringToDateConverter: $s | ${e.message}")
            null
        }
    }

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


    fun amountConverter(s: String): BigDecimal? {
        return try {
            BigDecimal(s)
        } catch (e: Exception) {
            FileLog.w("Converter", "amountConverter: $s | ${e.message}")
            null
        }
    }
}