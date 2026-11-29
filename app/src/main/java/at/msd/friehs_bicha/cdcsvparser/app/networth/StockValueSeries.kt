package at.msd.friehs_bicha.cdcsvparser.app.networth

import at.msd.friehs_bicha.cdcsvparser.app.StockHoldingLine
import at.msd.friehs_bicha.cdcsvparser.ui.compose.ChartPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.PriceSeries
import java.time.LocalDate

/**
 * The stock holdings' daily EUR value series (the net-worth screen's
 * stocks chart). Pure, JVM-tested.
 */
object StockValueSeries {

    /** The window an undated holding is plotted over. */
    const val UNDATED_DAYS = 365L

    /**
     * One point per day from the earliest holding start to [today]. A
     * holding starts at its held-since day; without one (the purchase day
     * is unknown) at its first known close, but at most [UNDATED_DAYS]
     * back - a decades-old listing would flatten the whole chart;
     * each day it is valued at the close valid then (the last close at or
     * before the day, the first close before the history begins), [today]
     * at the live quote when there is one. A holding with neither history
     * nor a live quote is left out (it has no value to plot).
     */
    fun build(
        holdings: List<StockHoldingLine>,
        history: Map<String, List<Pair<Long, Double>>>,
        livePrices: Map<String, Double>,
        today: LocalDate,
    ): List<ChartPoint> {
        val todayDay = today.toEpochDay()
        val priced = holdings.mapNotNull { h ->
            val series = history[h.symbol]?.takeIf { it.isNotEmpty() }?.let { PriceSeries(it) }
            val live = livePrices[h.symbol]
            if (series == null && live == null) return@mapNotNull null
            val start = h.since?.toEpochDay()
                ?: maxOf(series?.points?.first()?.first ?: todayDay, todayDay - UNDATED_DAYS)
            Triple(h, series, live).takeIf { start <= todayDay }?.let { it to start }
        }
        if (priced.isEmpty()) return emptyList()
        val first = priced.minOf { it.second }
        return (first..todayDay).map { day ->
            var value = 0.0
            for ((entry, start) in priced) {
                if (day < start) continue
                val (h, series, live) = entry
                val price = (if (day == todayDay) live else null) ?: series?.priceAt(day) ?: live ?: continue
                value += h.quantity * price
            }
            ChartPoint(LocalDate.ofEpochDay(day).toString(), value)
        }
    }
}
