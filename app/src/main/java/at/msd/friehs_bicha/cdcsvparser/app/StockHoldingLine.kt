package at.msd.friehs_bicha.cdcsvparser.app

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

/**
 * ONE stock / ETF holding of the user-owned balance sheet, as one line of
 * the core's serde (the C++ core owns the contract and the value math -
 * this class is the thin JVM mirror that builds and parses the line).
 *
 * Set form: `S;<id>;<symbol>;<label|->;<quantity>;<costEur|->;<since|->`
 * List form appends the core-computed `;val;<valueEur|->` (quantity x the
 * current EUR price the app pushed; `-` = no price yet).
 */
data class StockHoldingLine(
    val id: String,
    val symbol: String,
    val label: String?,
    val quantity: Double,
    val costEur: Double?,
    val since: LocalDate?,
    /** The core's current value; null = unpriced (or the set form). */
    val valueEur: Double?,
) {
    companion object {
        const val KIND = "S"
        private const val MAX_ID_LENGTH = 64
        private const val MAX_LABEL_LENGTH = 512
        private const val MAX_SYMBOL_LENGTH = 16
        // STRICT + uuuu: the core rejects 2026-02-30, the app must too.
        private val DATE_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT)

        /** The core's ticker vocabulary: 1..16 chars of [A-Z0-9.^=-]. */
        fun isValidSymbol(symbol: String): Boolean =
            symbol.isNotEmpty() && symbol.length <= MAX_SYMBOL_LENGTH &&
                symbol.all { it in 'A'..'Z' || it in '0'..'9' || it in ".^=-" }

        /** Builds the set form (the caller validated the dialog input). */
        fun buildLine(
            id: String,
            symbol: String,
            label: String?,
            quantity: Double,
            costEur: Double?,
            since: LocalDate?,
        ): String = buildString {
            append(KIND).append(';')
            append(id).append(';')
            append(symbol).append(';')
            append(if (label.isNullOrBlank()) "-" else LiabilityLine.escapeField(label)).append(';')
            append(LiabilityLine.formatDecimal(quantity)).append(';')
            append(costEur?.let { LiabilityLine.formatDecimal(it) } ?: "-").append(';')
            append(since?.let { DATE_FORMATTER.format(it) } ?: "-")
        }

        /**
         * Parses a set- or list-form line. null = the line does not follow
         * the contract (a contract drift, not an expected UI state).
         */
        fun parse(line: String): StockHoldingLine? {
            val f = LiabilityLine.splitLine(line)
            val withValue = f.size == 9 && f[7] == "val"
            if (f.size != 7 && !withValue) return null
            if (f[0] != KIND) return null
            val id = f[1]
            if (id.isEmpty() || id.length > MAX_ID_LENGTH || id.any { !it.isLetterOrDigit() && it != '-' }) return null
            val symbol = f[2]
            if (!isValidSymbol(symbol)) return null
            val label = if (f[3] == "-") null else f[3]
            if (label != null && label.length > MAX_LABEL_LENGTH) return null
            val quantity = f[4].toDoubleOrNull() ?: return null
            if (!quantity.isFinite() || quantity <= 0.0) return null
            val cost = if (f[5] == "-") {
                null
            } else {
                val c = f[5].toDoubleOrNull() ?: return null
                if (!c.isFinite() || c < 0.0) return null
                c
            }
            val since = if (f[6] == "-") {
                null
            } else {
                try {
                    LocalDate.parse(f[6], DATE_FORMATTER)
                } catch (e: DateTimeParseException) {
                    return null
                }
            }
            val value = if (!withValue || f[8] == "-") {
                null
            } else {
                val v = f[8].toDoubleOrNull() ?: return null
                if (!v.isFinite() || v < 0.0) return null
                v
            }
            return StockHoldingLine(id, symbol, label, quantity, cost, since, value)
        }
    }
}
