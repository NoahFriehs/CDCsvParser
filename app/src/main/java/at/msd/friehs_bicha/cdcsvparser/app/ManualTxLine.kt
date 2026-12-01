package at.msd.friehs_bicha.cdcsvparser.app

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

/**
 * ONE manually entered transaction of the user-owned balance sheet, as one
 * line of the core's serde (the C++ core owns the contract, validates it
 * and mirrors the entry into its ledger - this class is the thin JVM
 * mirror that builds and parses the line).
 *
 * `T;<id>;<YYYY-MM-DDTHH:MM:SS>;<type>;<symbol>;<amount>;<eur>;<note|->`
 * SPEND carries the merchant as [symbol] and the paid EUR as both amounts.
 */
data class ManualTxLine(
    val id: String,
    val time: LocalDateTime,
    val type: Type,
    val symbol: String,
    val amount: Double,
    val eur: Double,
    val note: String?,
) {
    /** A stock / ETF trade: a buy or sell whose symbol is an ISIN (it books into the ISIN's wallet). */
    val isStock: Boolean
        get() = (type == Type.BUY || type == Type.SELL) && isIsin(symbol)

    /** The [isStock] price per share. */
    val pricePerShare: Double
        get() = if (amount > 0.0) eur / amount else 0.0

    /** The core's six-token vocabulary (case-sensitive serde tokens). */
    enum class Type(val token: String) {
        BUY("BUY"),
        SELL("SELL"),
        REWARD("REWARD"),
        TRANSFER_IN("TRANSFER_IN"),
        TRANSFER_OUT("TRANSFER_OUT"),
        SPEND("SPEND");

        val isSpend: Boolean get() = this == SPEND

        companion object {
            fun fromToken(token: String): Type? = entries.firstOrNull { it.token == token }
        }
    }

    companion object {
        const val KIND = "T"
        private const val MAX_ID_LENGTH = 64
        private const val MAX_TEXT_LENGTH = 512
        private const val MAX_SYMBOL_LENGTH = 16
        // STRICT + uuuu: the core rejects 2026-02-30T..., the app must too.
        private val TIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss").withResolverStyle(ResolverStyle.STRICT)
        /** The dialog's input form ("2026-11-30 14:05"). */
        val INPUT_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(ResolverStyle.STRICT)

        private val ISIN = Regex("^[A-Z]{2}[A-Z0-9]{9}[0-9]$")

        /** An ISIN with a valid check digit (letters count as 10..35, then Luhn). */
        fun isIsin(symbol: String): Boolean {
            if (!ISIN.matches(symbol)) return false
            val digits = symbol.map { if (it.isDigit()) it.digitToInt().toString() else (it - 'A' + 10).toString() }
                .joinToString("")
            val sum = digits.reversed().mapIndexed { i, c ->
                val d = c.digitToInt()
                if (i % 2 == 1) (d * 2).let { if (it > 9) it - 9 else it } else d
            }.sum()
            return sum % 10 == 0
        }

        /**
         * A stock / ETF trade as the core's BUY or SELL line: [isin] is the
         * symbol, the value is quantity x price per share. null = a field
         * fails the pre-check.
         */
        fun buildStock(
            id: String,
            sell: Boolean,
            time: String,
            isin: String,
            quantity: String,
            price: String,
            note: String,
        ): String? {
            val code = isin.trim().uppercase()
            if (!isIsin(code)) return null
            val qty = quantity.replace(',', '.').trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
                ?: return null
            val perShare = price.replace(',', '.').trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
                ?: return null
            return build(
                id = id,
                type = if (sell) Type.SELL else Type.BUY,
                time = time,
                symbol = code,
                amount = LiabilityLine.formatDecimal(qty),
                eur = LiabilityLine.formatDecimal(qty * perShare),
                note = note,
            )
        }

        /** A crypto currency symbol: 1..16 ASCII letters/digits. */
        fun isValidCurrency(symbol: String): Boolean =
            symbol.isNotEmpty() && symbol.length <= MAX_SYMBOL_LENGTH &&
                symbol.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }

        /**
         * The dialog input as the core's set line; null = a field fails the
         * pre-check (the core stays the validator). Decimal commas are
         * accepted; the symbol of a crypto type is upper-cased.
         */
        fun build(
            id: String,
            type: Type,
            time: String,
            symbol: String,
            amount: String,
            eur: String,
            note: String,
        ): String? {
            val at = try {
                LocalDateTime.parse(time.trim(), INPUT_FORMATTER)
            } catch (e: DateTimeParseException) {
                return null
            }
            val sym = if (type.isSpend) symbol.trim() else symbol.trim().uppercase()
            if (type.isSpend) {
                if (sym.isEmpty() || sym.length > MAX_TEXT_LENGTH) return null
            } else if (!isValidCurrency(sym)) {
                return null
            }
            val eurValue = eur.replace(',', '.').trim().toDoubleOrNull() ?: return null
            if (!eurValue.isFinite() || eurValue < 0.0 || (type.isSpend && eurValue <= 0.0)) return null
            val qty = if (type.isSpend) {
                eurValue
            } else {
                amount.replace(',', '.').trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
                    ?: return null
            }
            val n = note.trim()
            if (n.length > MAX_TEXT_LENGTH) return null
            return buildLine(ManualTxLine(id, at, type, sym, qty, eurValue, n.ifEmpty { null }))
        }

        fun buildLine(t: ManualTxLine): String = buildString {
            append(KIND).append(';')
            append(t.id).append(';')
            append(TIME_FORMATTER.format(t.time)).append(';')
            append(t.type.token).append(';')
            append(LiabilityLine.escapeField(t.symbol)).append(';')
            append(LiabilityLine.formatDecimal(t.amount)).append(';')
            append(LiabilityLine.formatDecimal(t.eur)).append(';')
            append(t.note?.let { LiabilityLine.escapeField(it) } ?: "-")
        }

        /** Parses a line; null = it does not follow the contract (a drift). */
        fun parse(line: String): ManualTxLine? {
            val f = LiabilityLine.splitLine(line)
            if (f.size != 8 || f[0] != KIND) return null
            val id = f[1]
            if (id.isEmpty() || id.length > MAX_ID_LENGTH || id.any { !it.isLetterOrDigit() && it != '-' }) return null
            val time = try {
                LocalDateTime.parse(f[2], TIME_FORMATTER)
            } catch (e: DateTimeParseException) {
                return null
            }
            val type = Type.fromToken(f[3]) ?: return null
            val amount = f[5].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
            val eur = f[6].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
            return ManualTxLine(id, time, type, f[4], amount, eur, if (f[7] == "-") null else f[7])
        }
    }
}
