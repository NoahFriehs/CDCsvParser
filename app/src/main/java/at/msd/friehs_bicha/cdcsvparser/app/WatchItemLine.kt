package at.msd.friehs_bicha.cdcsvparser.app

import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * ONE watchlist entry of the balance sheet (`W;<id>;<symbol>;<added>`): a
 * coin or ticker the user follows without holding it. The core validates
 * and stores the line; this is the thin JVM mirror.
 */
data class WatchItemLine(val id: String, val symbol: String, val added: LocalDate) {
    companion object {
        const val KIND = "W"
        private const val MAX_SYMBOL_LENGTH = 16

        /** A coin or market ticker: 1..16 chars of [A-Z0-9.^=-] (the core's rule). */
        fun isValidSymbol(symbol: String): Boolean =
            symbol.isNotEmpty() && symbol.length <= MAX_SYMBOL_LENGTH &&
                symbol.all { it in 'A'..'Z' || it in '0'..'9' || it in ".^=-" }

        fun buildLine(id: String, symbol: String, added: LocalDate): String = "$KIND;$id;$symbol;$added"

        /** null = not a well-formed watchlist line. */
        fun parse(line: String): WatchItemLine? {
            val f = line.split(';')
            if (f.size != 4 || f[0] != KIND || f[1].isEmpty() || !isValidSymbol(f[2])) return null
            val added = try {
                LocalDate.parse(f[3])
            } catch (e: DateTimeParseException) {
                return null
            }
            return WatchItemLine(f[1], f[2], added)
        }
    }
}

/**
 * "What if I had bought": a lump sum put into one coin or ticker on a past
 * day, valued at its latest close. Pure, over the daily EUR closes
 * (epoch day, close; ascending) the price stack already provides.
 */
object Backtest {

    data class Result(
        /** The close the money bought at: the last one at or before the chosen day. */
        val buyDay: LocalDate,
        val buyPrice: Double,
        val units: Double,
        val lastDay: LocalDate,
        val lastPrice: Double,
        val valueEur: Double,
        val profitEur: Double,
        /** Fraction (0.21 = +21 %). */
        val change: Double,
    )

    /** null = no positive close at or before [day] (the data starts later), or no amount. */
    fun run(amountEur: Double, day: LocalDate, closes: List<Pair<Long, Double>>): Result? {
        if (!(amountEur > 0.0) || !amountEur.isFinite()) return null
        val buy = closeAtOrBefore(day.toEpochDay(), closes) ?: return null
        val last = closes.lastOrNull { it.second > 0.0 } ?: return null
        val units = amountEur / buy.second
        val value = units * last.second
        return Result(
            buyDay = LocalDate.ofEpochDay(buy.first),
            buyPrice = buy.second,
            units = units,
            lastDay = LocalDate.ofEpochDay(last.first),
            lastPrice = last.second,
            valueEur = value,
            profitEur = value - amountEur,
            change = last.second / buy.second - 1.0,
        )
    }

    /**
     * The change from [day] to the latest close: from the close at or before
     * the day, or - for a day before the data starts - from the first close.
     */
    fun changeSince(day: LocalDate, closes: List<Pair<Long, Double>>): Double? {
        val priced = closes.filter { it.second > 0.0 }
        val start = closeAtOrBefore(day.toEpochDay(), priced) ?: priced.firstOrNull() ?: return null
        return priced.last().second / start.second - 1.0
    }

    /** The day [changeSince] measures from: [day], or the first close when the data starts after it. */
    fun changeFrom(day: LocalDate, closes: List<Pair<Long, Double>>): LocalDate? {
        val priced = closes.filter { it.second > 0.0 }
        val start = closeAtOrBefore(day.toEpochDay(), priced) ?: priced.firstOrNull() ?: return null
        return if (start.first > day.toEpochDay()) LocalDate.ofEpochDay(start.first) else day
    }

    private fun closeAtOrBefore(day: Long, closes: List<Pair<Long, Double>>): Pair<Long, Double>? =
        closes.lastOrNull { it.first <= day && it.second > 0.0 }
}
