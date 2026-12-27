package at.msd.friehs_bicha.cdcsvparser.app.networth

import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import kotlinx.datetime.LocalDate
import kotlin.math.abs

/**
 * Cost basis of coins that moved without a cost in the ledger (deposits,
 * withdrawals, transfers): the core lists each wallet's movements per day
 * ("CURRENCY;YYYY-MM-DD;unvaluedQty;eur") with the export's own EUR value
 * where the rows carry one; the rest is priced here at that day's close.
 * Added to the wallet's money spent it gives what was invested, so P/L
 * agrees with the flow-based TWR / IRR, which value the same movements.
 *
 * A movement before the coin's first close (the price history reaches back
 * about a year without an API key) is valued at that oldest close and
 * counted as estimated: the figure is shown as approximate, never as 0.
 * A coin the finished history pass has no closes for at all is valued at
 * today's price (estimated) or, without any price, left out (unpriced).
 */
object TransferCost {

    data class Leg(val currency: String, val day: LocalDate, val unvaluedQty: Double, val eur: Double)

    /**
     * One currency's movements in EUR. [estimated] = legs valued at the
     * oldest close because they predate the history; [pending] = no price of
     * anything is loaded yet, so the cost is unknown for now.
     */
    data class Cost(val eur: Double, val estimated: Int = 0, val pending: Boolean = false, val unpriced: Int = 0,
        /** The arrivals alone: [eur] is net of what left. */
        val inEur: Double = 0.0,
        /** The movements behind [estimated] and [unpriced]. */
        val open: List<Movement> = emptyList(),
    ) {
        val known: Boolean get() = !pending

        /** How much money the estimated movements stand for, both directions added up. */
        val estimatedEur: Double get() = open.sumOf { abs(it.eur ?: 0.0) }
    }

    /** A day's movement of [currency] without a price of that day: [eur] = its estimate, null = no price at all. */
    data class Movement(val currency: String, val day: LocalDate, val qty: Double, val eur: Double?)

    fun parse(lines: List<String>): List<Leg> = lines.mapNotNull { line ->
        val parts = line.split(';')
        if (parts.size != 4) return@mapNotNull null
        val day = runCatching { LocalDate.parse(parts[1]) }.getOrNull() ?: return@mapNotNull null
        val qty = parts[2].toDoubleOrNull() ?: return@mapNotNull null
        val eur = parts[3].toDoubleOrNull() ?: return@mapNotNull null
        Leg(parts[0], day, qty, eur)
    }

    /**
     * Per currency with movements: the EUR cost of the moved coins (in > 0,
     * out < 0). [history] = currency -> ascending (epochDay, close);
     * [historyLoading] = the pass may still publish a missing currency. As
     * soon as any price is known, a missing one makes the figure approximate,
     * not unknown: one airdrop without a source would hide it for the whole pass.
     * [todayPrices] = the cached current prices, the last resort.
     */
    fun price(
        legs: List<Leg>,
        history: Map<String, List<Pair<Long, Double>>>,
        historyLoading: Boolean = false,
        todayPrices: Map<String, Double> = emptyMap(),
    ): Map<String, Cost> =
        legs.groupBy { it.currency }.mapValues { (currency, own) ->
            val nothingKnown = historyLoading && todayPrices.none { it.value > 0.0 } &&
                history.none { (cur, closes) -> !FiatCash.isFiat(cur) && closes.any { it.second > 0.0 } }
            val closes = history[currency]?.filter { it.second > 0.0 }.orEmpty()
            val today = todayPrices[currency]?.takeIf { it > 0.0 }
            var eur = 0.0
            var inEur = 0.0
            var estimated = 0
            var unpriced = 0
            var pending = false
            val open = ArrayList<Movement>()
            fun add(value: Double) {
                eur += value
                if (value > 0.0) inEur += value
            }
            for (leg in own) {
                add(leg.eur)
                if (leg.unvaluedQty == 0.0) continue
                val close = valueOf(closes, leg.day)
                when {
                    close != null -> {
                        add(leg.unvaluedQty * close.first)
                        if (close.second) {
                            estimated++
                            open.add(Movement(currency, leg.day, leg.unvaluedQty, leg.unvaluedQty * close.first))
                        }
                    }
                    nothingKnown -> pending = true
                    today != null -> {
                        add(leg.unvaluedQty * today)
                        estimated++
                        open.add(Movement(currency, leg.day, leg.unvaluedQty, leg.unvaluedQty * today))
                    }
                    else -> {
                        unpriced++
                        open.add(Movement(currency, leg.day, leg.unvaluedQty, null))
                    }
                }
            }
            Cost(eur, estimated, pending, unpriced, inEur, open)
        }

    /**
     * One movement's EUR value by the same rule as [price]: the day's close,
     * else the oldest close (estimated), else today's price once the pass is
     * done (estimated). Returns (eur, estimated); null = still loading or no
     * price at all.
     */
    fun valueOne(
        currency: String,
        day: LocalDate,
        qty: Double,
        history: Map<String, List<Pair<Long, Double>>>,
        historyLoading: Boolean = false,
        todayPrices: Map<String, Double> = emptyMap(),
    ): Pair<Double, Boolean>? {
        val closes = history[currency]?.filter { it.second > 0.0 }.orEmpty()
        valueOf(closes, day)?.let { return qty * it.first to it.second }
        if (historyLoading) return null
        return todayPrices[currency]?.takeIf { it > 0.0 }?.let { qty * it to true }
    }

    /**
     * The legs as EUR flows per day (the chart adds them to the spent flow,
     * so its P/L line ends where the P/L card does). A leg whose currency has
     * no history yet carries only its export value.
     */
    fun dailyFlows(
        legs: List<Leg>,
        history: Map<String, List<Pair<Long, Double>>>,
        todayPrices: Map<String, Double> = emptyMap(),
    ): List<Pair<LocalDate, Double>> =
        legs.map { leg ->
            val closes = history[leg.currency]?.filter { it.second > 0.0 }.orEmpty()
            val unit = valueOf(closes, leg.day)?.first ?: todayPrices[leg.currency]?.takeIf { it > 0.0 } ?: 0.0
            leg.day to leg.eur + leg.unvaluedQty * unit
        }

    /** The sum over [costs]: estimated when one part is, unknown when one part is. */
    fun total(costs: Collection<Cost>): Cost =
        Cost(
            eur = costs.sumOf { it.eur },
            estimated = costs.sumOf { it.estimated },
            pending = costs.any { it.pending },
            unpriced = costs.sumOf { it.unpriced },
            open = costs.flatMap { it.open },
        )

    /** A log line naming the currencies whose cost is not exact; null when all are. */
    fun describe(costs: Map<String, Cost>): String? {
        val pending = costs.filterValues { it.pending }.keys.sorted()
        val estimated = costs.filterValues { it.estimated > 0 }.keys.sorted()
        val unpriced = costs.filterValues { it.unpriced > 0 }.keys.sorted()
        if (pending.isEmpty() && estimated.isEmpty() && unpriced.isEmpty()) return null
        return "transfer cost: pending $pending, estimated $estimated, unpriced $unpriced"
    }

    /** The close at or before [day], else the oldest one (estimated = true); null without any. */
    private fun valueOf(closes: List<Pair<Long, Double>>, day: LocalDate): Pair<Double, Boolean>? {
        if (closes.isEmpty()) return null
        return closeAtOrBefore(closes, day.toEpochDays())?.let { it to false } ?: (closes.first().second to true)
    }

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
