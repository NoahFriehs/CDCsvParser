package at.msd.friehs_bicha.cdcsvparser.ui.compose

/**
 * The line chart's change over the shown range: from the first real point
 * to the last one (or to the touched one). [amount] is in the series'
 * unit (display currency); [fraction] = null where a percentage would
 * mislead (flows, P/L, rewards, a start at or below zero). [fromKey] = the
 * start point's bucket.
 */
data class ChartRangeChange(val amount: Double, val fraction: Double?, val fromKey: String = "") {
    companion object {
        /**
         * The change of [series] over [points] up to the point keyed [toKey]
         * (null = the last point). The leading [estimatedCount] points are
         * back-filled, never a start. VALUE needs [pl] on the same buckets:
         * its amount is the profit (the P/L's change, so money paid in is no
         * gain) and its fraction the time-weighted return of the buckets,
         * each bucket's payments = the value's change minus the P/L's.
         * null = no change to show (fewer than two points, a missing P/L).
         */
        fun of(
            series: ChartSeries,
            points: List<ChartPoint>,
            estimatedCount: Int = 0,
            pl: List<ChartPoint>? = null,
            toKey: String? = null,
            /** The SPENT line is the running total (Σ on), not each bucket's own spend. */
            spentCumulative: Boolean = true,
        ): ChartRangeChange? {
            val skip = if (series == ChartSeries.NET_WORTH || series == ChartSeries.SPENT) 0 else estimatedCount
            val from = skip.coerceAtLeast(0)
            val to = if (toKey == null) points.lastIndex else points.indexOfFirst { it.key == toKey }
            if (to <= from || from >= points.size) return null
            val first = points[from].value
            val last = points[to].value
            val change = when (series) {
                ChartSeries.VALUE -> valueChange(points, pl ?: return null, from, to) ?: return null
                ChartSeries.NET_WORTH -> ChartRangeChange(last - first, if (first > 0.0) last / first - 1.0 else null)
                ChartSeries.PL, ChartSeries.BONUS -> ChartRangeChange(last - first, null)
                // A flow line holds each bucket's own spend; the cumulative
                // line (Σ) the running total - both give the spend after the start point.
                ChartSeries.SPENT -> if (spentCumulative) {
                    ChartRangeChange(last - first, null)
                } else {
                    ChartRangeChange((from + 1..to).sumOf { points[it].value }, null)
                }
            }
            return change.copy(fromKey = points[from].key)
        }

        private fun valueChange(value: List<ChartPoint>, pl: List<ChartPoint>, from: Int, to: Int): ChartRangeChange? {
            val plByKey = pl.associate { it.key to it.value }
            val plFrom = plByKey[value[from].key] ?: return null
            val plTo = plByKey[value[to].key] ?: return null
            // Chained bucket returns: R = (V_t - paid_t) / V_{t-1}; a bucket
            // starting at no value has no return and is left out.
            var product = 1.0
            var periods = 0
            for (i in from + 1..to) {
                val prev = value[i - 1].value
                val plPrev = plByKey[value[i - 1].key] ?: return null
                val plNow = plByKey[value[i].key] ?: return null
                if (prev <= 0.0) continue
                val paid = (value[i].value - value[i - 1].value) - (plNow - plPrev)
                product *= (value[i].value - paid) / prev
                periods++
            }
            // A product at or below zero (more paid in than a bucket holds: a
            // price landing mid-series moves the P/L alone) is no return.
            return ChartRangeChange(plTo - plFrom, if (periods > 0 && product > 0.0) product - 1.0 else null)
        }
    }
}
