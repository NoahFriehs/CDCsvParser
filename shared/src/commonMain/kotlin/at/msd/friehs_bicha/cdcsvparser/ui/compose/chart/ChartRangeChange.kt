package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.minusDays
import kotlinx.datetime.LocalDate

/**
 * Whose change is computed in EUR and converted once, at the end day's rate:
 * between two points converted at their own days' rates lies the move of the
 * rate on everything held or paid before, and that is no gain.
 */
internal val ChartSeries.changeInEur: Boolean
    get() = this == ChartSeries.VALUE || this == ChartSeries.PL || this == ChartSeries.BONUS

/**
 * The line chart's change over the shown range: from the first real point
 * to the last one (or to the touched one). [amount] is in the series'
 * unit (display currency); [fraction] = null where a percentage would
 * mislead. What it is measured against depends on the series, see [of].
 * [fromKey] = the start point's bucket.
 */
data class ChartRangeChange(val amount: Double, val fraction: Double?, val fromKey: String = "") {
    companion object {
        /** Below this share of the end value a net-worth start says nothing: nearly all of the end was saved since. */
        private const val MIN_NET_WORTH_START = 0.1

        /**
         * The change of [series] over [points] up to the point keyed [toKey]
         * (null = the last point). The leading [estimatedCount] points are
         * back-filled, never a start.
         * - VALUE, PL: the profit (the P/L's change, so money paid in is no
         *   gain) and the time-weighted return on the money that worked.
         *   VALUE needs [pl] and PL needs [value] on the same buckets.
         * - BONUS: the rewards and their yield on the average [value].
         * - NET_WORTH: the plain change, counted from [netWorthFrom] when
         *   that day is in the range; no percentage from a near-zero start.
         * - SPENT, INVESTED: the money after the start point; what the
         *   spending compares with is [SpentComparison]'s part.
         * null = no change to show (fewer than two points, a missing P/L).
         */
        fun of(
            series: ChartSeries,
            points: List<ChartPoint>,
            estimatedCount: Int = 0,
            pl: List<ChartPoint>? = null,
            toKey: String? = null,
            /** A flow line is the running total (Σ on), not each bucket's own spend. */
            spentCumulative: Boolean = true,
            value: List<ChartPoint>? = null,
            netWorthFrom: LocalDate? = null,
        ): ChartRangeChange? {
            val skip = if (series.isFlow) 0 else estimatedCount
            var from = skip.coerceAtLeast(0)
            val to = if (toKey == null) points.lastIndex else points.indexOfFirst { it.key == toKey }
            if (series == ChartSeries.NET_WORTH && netWorthFrom != null) {
                val picked = points.indexOfFirst { p -> bucketEndDay(p.key)?.let { it >= netWorthFrom } == true }
                if (picked > from) from = picked
            }
            if (to <= from || from >= points.size) return null
            val first = points[from].value
            val last = points[to].value
            val change = when (series) {
                ChartSeries.VALUE -> {
                    val gains = pl?.let { gainOn(points, it, from, to) } ?: return null
                    ChartRangeChange(gains.first, gains.second)
                }
                ChartSeries.PL -> ChartRangeChange(last - first, value?.let { gainOn(it, points, points[from].key, points[to].key) }?.second)
                ChartSeries.NET_WORTH ->
                    ChartRangeChange(last - first, if (first > 0.0 && first >= last * MIN_NET_WORTH_START) last / first - 1.0 else null)
                ChartSeries.BONUS -> ChartRangeChange(last - first, value?.let { yieldOn(it, last - first, points[from].key, points[to].key) })
                // A flow line holds each bucket's own spend; the cumulative
                // line (Σ) the running total - both give the spend after the start point.
                ChartSeries.SPENT, ChartSeries.INVESTED -> if (spentCumulative) {
                    ChartRangeChange(last - first, null)
                } else {
                    ChartRangeChange((from + 1..to).sumOf { points[it].value }, null)
                }
            }
            return change.copy(fromKey = points[from].key)
        }

        private fun gainOn(value: List<ChartPoint>, pl: List<ChartPoint>, fromKey: String, toKey: String): Pair<Double, Double?>? {
            val from = value.indexOfFirst { it.key == fromKey }
            val to = value.indexOfFirst { it.key == toKey }
            return if (from < 0 || to <= from) null else gainOn(value, pl, from, to)
        }

        /** The profit from bucket [from] to [to] and its return (null = none to state); null = a bucket without a P/L. */
        private fun gainOn(value: List<ChartPoint>, pl: List<ChartPoint>, from: Int, to: Int): Pair<Double, Double?>? {
            val plByKey = pl.associate { it.key to it.value }
            val plFrom = plByKey[value[from].key] ?: return null
            val plTo = plByKey[value[to].key] ?: return null
            // Chained bucket returns: the bucket's gain over the money that
            // worked in it - what was there plus what was paid in. Against
            // the opening value alone, a large payment into a small pot
            // turned a small loss into less than -100 %.
            var product = 1.0
            var periods = 0
            for (i in from + 1..to) {
                val prev = value[i - 1].value
                val gain = (plByKey[value[i].key] ?: return null) - (plByKey[value[i - 1].key] ?: return null)
                val paid = value[i].value - prev - gain
                // From nothing the money paid is the base, so the first purchase's spread counts.
                if (prev < 0.0 || prev == 0.0 && paid <= 0.0) continue
                product *= 1.0 + gain / (prev + paid.coerceAtLeast(0.0))
                periods++
            }
            // More lost than was there (a price still landing) is no return.
            return (plTo - plFrom) to if (periods > 0 && product > 0.0) product - 1.0 else null
        }

        /** [rewards] over the average value held between the two buckets. */
        private fun yieldOn(value: List<ChartPoint>, rewards: Double, fromKey: String, toKey: String): Double? {
            val from = value.indexOfFirst { it.key == fromKey }
            val to = value.indexOfFirst { it.key == toKey }
            if (from < 0 || to <= from) return null
            val average = value.subList(from, to + 1).sumOf { it.value } / (to - from + 1)
            return if (average > 0.0) rewards / average else null
        }
    }
}

/**
 * The change as text. The value's and the profit's percentage is the
 * time-weighted return and says so: it weighs every period alike, the
 * amount weighs the later, larger holdings more, so their signs can differ.
 */
internal fun changeFigure(series: ChartSeries, amount: String, fraction: Double?): String {
    val percent = fraction?.let(StringHelper::formatTrendPercent) ?: return amount
    return if (series == ChartSeries.VALUE || series == ChartSeries.PL) "$amount · TWR $percent" else "$amount ($percent)"
}

/**
 * What the spend of the shown range is set against: [toPrevious] = its
 * change to the equally long time just before (0.08 = 8 % more), [ofIncome]
 * = its share of the income. null = not known.
 */
data class SpentComparison(val toPrevious: Double?, val ofIncome: Double?) {
    companion object {
        /**
         * The spend on the days after the bucket [fromKey] through the bucket [toKey] (at most [today]).
         * No earlier time when it starts before the ledger's [firstDay]; the
         * income counts whole [months] with bank data only (income is known
         * per month), against the spend of the same months.
         */
        fun of(
            daily: List<DailyPoint>,
            months: List<FlowLines.Month>,
            firstDay: LocalDate,
            today: LocalDate,
            fromKey: String,
            toKey: String,
        ): SpentComparison? {
            val after = bucketEndDay(fromKey) ?: return null
            val last = bucketEndDay(toKey)?.let { minOf(it, today) } ?: return null
            val days = last.toEpochDays() - after.toEpochDays()
            if (days <= 0) return null
            fun spent(afterDay: LocalDate, lastDay: LocalDate) = daily.filter { it.date > afterDay && it.date <= lastDay }.sumOf { it.value }
            val before = after.minusDays(days)
            val previous = if (before < firstDay.minusDays(1)) 0.0 else spent(before, after)
            val whole = months.filter { it.bank && it.month.firstDay > after && it.month.lastDay <= last }
            val income = whole.sumOf { it.incomeEur }
            val inThoseMonths = whole.sumOf { spent(it.month.firstDay.minusDays(1), it.month.lastDay) }
            return SpentComparison(
                toPrevious = if (previous > 0.0) spent(after, last) / previous - 1.0 else null,
                ofIncome = if (income > 0.0) inThoseMonths / income else null,
            )
        }
    }
}
