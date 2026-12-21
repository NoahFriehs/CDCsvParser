package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.util.Converter
import kotlinx.datetime.LocalDate

/**
 * A price the user entered for a tax figure the price history cannot answer
 * (sheet kind `TP`): EUR per one unit of a coin (`PX`) or a currency (`FX`)
 * on [day]. The tax pass takes it only where the history has no price.
 */
data class TaxPriceLine(val kind: String, val symbol: String, val day: LocalDate, val eur: Double) {

    /** The tax need it answers (`PX;BTC;2021-05-01`). */
    val need: String get() = "$kind;$symbol;$day"

    /** The sheet line (upsert by id: one price per need). */
    fun line(): String =
        "$KIND;${idOf(kind, symbol, day)};$kind;$symbol;$day;" + Converter.plainDecimal(eur, 10)

    companion object {
        const val KIND = "TP"

        /** The sheet id: letters, digits and '-' only. */
        fun idOf(kind: String, symbol: String, day: LocalDate): String =
            "$kind-" + symbol.replace(Regex("[^A-Za-z0-9]"), "-") + "-$day"

        /** The delete key of the entry for this need. */
        fun keyOf(kind: String, symbol: String, day: LocalDate): String = KIND + idOf(kind, symbol, day)

        /** The entered prices by the need they answer ([TaxLines.priceSpec]'s `manual`). */
        fun manual(lines: List<String>): Map<String, Double> =
            lines.mapNotNull(::parse).associate { it.need to it.eur }

        fun parse(line: String): TaxPriceLine? {
            val f = line.split(';')
            if (f.size != 6 || f[0] != KIND || (f[2] != "PX" && f[2] != "FX") || f[3].isEmpty()) return null
            val day = runCatching { LocalDate.parse(f[4]) }.getOrNull() ?: return null
            val eur = f[5].toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: return null
            return TaxPriceLine(f[2], f[3], day, eur)
        }

        /**
         * The need behind a missing-price entry of the overview ("BTC 2021-05-01"),
         * read off the tax pass's [needs]: a trade valued in a coin asks for an
         * `FX` rate of that coin, so the kind cannot be told from the symbol.
         * Without a matching need: a currency's rate, else a coin's price.
         */
        fun needOf(missing: String, needs: Collection<String>): Triple<String, String, LocalDate>? {
            val symbol = missing.substringBefore(' ')
            val day = runCatching { LocalDate.parse(missing.substringAfter(' ')) }.getOrNull() ?: return null
            if (symbol.isEmpty()) return null
            val kind = when {
                "PX;$symbol;$day" in needs -> "PX"
                "FX;$symbol;$day" in needs -> "FX"
                FiatCash.isFiat(symbol) -> "FX"
                else -> "PX"
            }
            return Triple(kind, symbol, day)
        }
    }
}
