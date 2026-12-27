package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.onDay

/**
 * The core's monthly wrap-up (`coreQuery("WRAPUP;YYYY-MM")`), parsed thin:
 * spending (card and bank) vs the previous month, its categories and budgets, the
 * crypto side (purchase money, rewards) and each coin's balance change.
 * The core computes every figure; [movers] only prices the coins that moved.
 */
object WrapUpLines {

    data class Month(
        val spentEur: Double,
        val payments: Int,
        val previousSpentEur: Double,
        val categories: List<SpendingLines.CategorySpend>,
        val budgets: List<SpendingLines.BudgetStatus>,
        val investedEur: Double,
        val rewardsEur: Double,
        val rewards: Int,
        /** Currency -> net balance change in the month. */
        val moved: Map<String, Double>,
        /** Coins with rows in the month the core could not split out: not in the crypto figures. */
        val skipped: List<String> = emptyList(),
    )

    /**
     * One coin's price move over the month (fraction: 0.12 = +12 %). [eur] =
     * what it did to the balance held when the month began (no buys or
     * sells in it); null = nothing held then.
     */
    data class Mover(val currency: String, val change: Double, val eur: Double? = null)

    /** The month's moves by direction, the largest first; an unchanged price is in neither. */
    data class Sides(val winners: List<Mover>, val losers: List<Mover>)

    fun split(movers: List<Mover>): Sides = Sides(
        winners = movers.filter { it.change > 0.0 }.sortedByDescending { it.change },
        losers = movers.filter { it.change < 0.0 }.sortedBy { it.change },
    )

    fun parse(lines: List<String>): Month? {
        var head: List<String>? = null
        var crypto: List<String>? = null
        val categories = ArrayList<SpendingLines.CategorySpend>()
        val budgets = ArrayList<SpendingLines.BudgetStatus>()
        val moved = LinkedHashMap<String, Double>()
        val skipped = ArrayList<String>()
        val dropped = DroppedLines("WrapUpLines")
        for (line in lines) {
            val f = line.split(';')
            when (f.firstOrNull()) {
                "WSP" -> if (dropped.fits("WSP", f.size == 4)) head = f
                "WCR" -> if (dropped.fits("WCR", f.size == 4)) crypto = f
                "WMV" -> if (dropped.fits("WMV", f.size == 3)) f[2].toDoubleOrNull()?.let { moved[f[1]] = it }
                "WSKIP" -> if (dropped.fits("WSKIP", f.size == 2) && f[1].isNotEmpty()) skipped.add(f[1])
                "CAT" -> dropped.read("CAT", SpendingLines.parseCategory(line))?.let { categories.add(it) }
                "BUD" -> dropped.read("BUD", SpendingLines.parseBudget(line))?.let { budgets.add(it) }
            }
        }
        dropped.report()
        val h = head ?: return null
        val c = crypto ?: return null
        return Month(
            spentEur = h[1].toDoubleOrNull() ?: return null,
            payments = h[2].toIntOrNull() ?: return null,
            previousSpentEur = h[3].toDoubleOrNull() ?: return null,
            categories = categories.sortedByDescending { it.eur },
            budgets = budgets,
            investedEur = c[1].toDoubleOrNull() ?: return null,
            rewardsEur = c[2].toDoubleOrNull() ?: return null,
            rewards = c[3].toIntOrNull() ?: return null,
            moved = moved,
            skipped = skipped,
        )
    }

    /**
     * The price change over [month] of each of [currencies]: the last close
     * at or before the month's last day (today for the running month) against
     * the last close before the month began. Largest move (either way) first;
     * a coin without both closes is left out. [balances] as in [sharesOn].
     */
    fun movers(
        month: YearMonth,
        currencies: Collection<String>,
        history: Map<String, List<Pair<Long, Double>>>,
        today: LocalDate,
        balances: Map<String, List<Pair<Long, Double>>> = emptyMap(),
    ): List<Mover> {
        val startDay = month.onDay(1).toEpochDays() - 1
        val endDay = minOf(month.lastDay, today).toEpochDays()
        return currencies.mapNotNull { cur ->
            val closes = history[cur] ?: return@mapNotNull null
            val start = closes.lastOrNull { it.first <= startDay && it.second > 0.0 } ?: return@mapNotNull null
            val end = closes.lastOrNull { it.first <= endDay && it.second > 0.0 } ?: return@mapNotNull null
            if (end.first <= start.first) return@mapNotNull null
            val held = balances[cur]?.lastOrNull { it.first <= startDay }?.second?.takeIf { it > 0.0 }
            Mover(cur, end.second / start.second - 1.0, held?.let { it * (end.second - start.second) })
        }.sortedByDescending { kotlin.math.abs(it.change) }
    }

    /**
     * Each currency's share of the priced portfolio on [day] (0.05 = 5 %):
     * its last balance up to then times its last close up to then, over
     * the sum of those values. [balances] = per currency (epoch day,
     * balance) ascending; a currency without a close adds nothing.
     */
    fun sharesOn(
        day: Long,
        balances: Map<String, List<Pair<Long, Double>>>,
        history: Map<String, List<Pair<Long, Double>>>,
    ): Map<String, Double> {
        val values = balances.mapNotNull { (cur, points) ->
            val balance = points.lastOrNull { it.first <= day }?.second ?: return@mapNotNull null
            val close = history[cur]?.lastOrNull { it.first <= day && it.second > 0.0 }?.second
                ?: return@mapNotNull null
            (cur to balance * close).takeIf { it.second > 0.0 }
        }.toMap()
        val total = values.values.sum()
        if (total <= 0.0) return emptyMap()
        return values.mapValues { it.value / total }
    }

    /** [movers] without the positions below [minShare] of the portfolio at the month's end. */
    fun aboveShare(
        movers: List<Mover>,
        shares: Map<String, Double>,
        minShare: Double,
        /** Held on the day but without a close: unknown size, never hidden as small. */
        unpriced: Set<String> = emptySet(),
    ): List<Mover> =
        movers.filter { it.currency in unpriced || (shares[it.currency] ?: 0.0) >= minShare }

    /** The currencies held on [day] (balance > 0) that have no close up to it. */
    fun unpricedOn(
        day: Long,
        balances: Map<String, List<Pair<Long, Double>>>,
        history: Map<String, List<Pair<Long, Double>>>,
    ): Set<String> = balances.filter { (cur, points) ->
        (points.lastOrNull { it.first <= day }?.second ?: 0.0) > 0.0 &&
            history[cur]?.any { it.first <= day && it.second > 0.0 } != true
    }.keys

    /** The threshold input ("1", "0,5") as a fraction; null = not a percentage in [0, 100]. */
    fun parsePercent(text: String): Double? =
        TypedNumber.parse(text)?.takeIf { it.isFinite() && it in 0.0..100.0 }?.div(100.0)
}
