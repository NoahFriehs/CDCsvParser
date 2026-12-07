package at.msd.friehs_bicha.cdcsvparser.app.networth

import java.time.LocalDate

/**
 * Cost basis of coins that moved without a price in the export (deposits,
 * withdrawals, transfers): the core lists each wallet's zero-cost
 * movements per day ("CURRENCY;YYYY-MM-DD;qty"), this prices them at that
 * day's close. Added to the wallet's money spent it gives what was
 * invested, so P/L agrees with the flow-based TWR / IRR, which value the
 * same movements at the same closes.
 *
 * A movement before the coin's first close has no price: the total is
 * unknown then, never valued at 0 or at a later close.
 */
object TransferCost {

    data class Leg(val currency: String, val day: LocalDate, val qty: Double)

    /**
     * One currency's priced movements. [pending] = the history for the
     * currency is not loaded (yet); [unpriced] = legs dated before its
     * first close. [eur] holds only the priced legs.
     */
    data class Cost(val eur: Double, val unpriced: Int = 0, val pending: Boolean = false) {
        val known: Boolean get() = unpriced == 0 && !pending
    }

    fun parse(lines: List<String>): List<Leg> = lines.mapNotNull { line ->
        val parts = line.split(';')
        if (parts.size != 3) return@mapNotNull null
        val day = runCatching { LocalDate.parse(parts[1]) }.getOrNull() ?: return@mapNotNull null
        val qty = parts[2].toDoubleOrNull() ?: return@mapNotNull null
        Leg(parts[0], day, qty)
    }

    /**
     * Per currency with movements: the EUR cost of the moved coins (in > 0,
     * out < 0). [history] = currency -> ascending (epochDay, close).
     */
    fun price(legs: List<Leg>, history: Map<String, List<Pair<Long, Double>>>): Map<String, Cost> =
        legs.groupBy { it.currency }.mapValues { (currency, own) ->
            val closes = history[currency]?.filter { it.second > 0.0 }
            if (closes.isNullOrEmpty()) return@mapValues Cost(0.0, pending = true)
            var eur = 0.0
            var unpriced = 0
            for (leg in own) {
                val close = closeAtOrBefore(closes, leg.day.toEpochDay())
                if (close == null) unpriced++ else eur += leg.qty * close
            }
            Cost(eur, unpriced)
        }

    /**
     * The priced legs as EUR flows per day (the chart adds them to the spent
     * flow, so its P/L line ends where the P/L card does). A leg without a
     * price is left out: the card shows "unknown" then.
     */
    fun dailyFlows(legs: List<Leg>, history: Map<String, List<Pair<Long, Double>>>): List<Pair<LocalDate, Double>> =
        legs.mapNotNull { leg ->
            val closes = history[leg.currency]?.filter { it.second > 0.0 }.orEmpty()
            closeAtOrBefore(closes, leg.day.toEpochDay())?.let { leg.day to leg.qty * it }
        }

    /** The sum over [costs]; unknown as soon as one part is. */
    fun total(costs: Collection<Cost>): Cost =
        Cost(
            eur = costs.sumOf { it.eur },
            unpriced = costs.sumOf { it.unpriced },
            pending = costs.any { it.pending },
        )

    private fun closeAtOrBefore(closes: List<Pair<Long, Double>>, day: Long): Double? {
        var lo = 0
        var hi = closes.size - 1
        var found: Double? = null
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (closes[mid].first <= day) {
                found = closes[mid].second
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }
}
