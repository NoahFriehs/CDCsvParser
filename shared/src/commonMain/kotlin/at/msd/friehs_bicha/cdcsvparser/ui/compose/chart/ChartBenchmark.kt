package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import kotlinx.datetime.LocalDate

/**
 * The benchmark overlay of the portfolio-value chart (pure, JVM-tested):
 * "what the same money would be worth in the benchmark". The line starts
 * at the first bucket where the portfolio has a value and the benchmark a
 * price, at that bucket's portfolio value; it then moves with the
 * benchmark's price, and every later payment goes into the benchmark too.
 * Holding the starting value alone drew a flat line over a portfolio that
 * began with a few euros.
 */
object ChartBenchmark {

    /** The pickable presets: crypto symbols or Yahoo tickers. */
    val PRESETS = listOf("BTC", "ETH", MSCI_WORLD)

    /** iShares Core MSCI World on Xetra - the broad-market reference. */
    const val MSCI_WORLD = "EUNL.DE"

    /**
     * The benchmark value per [values] bucket (null before the line starts
     * or where the benchmark has no price yet). [daily] = (epoch day, EUR
     * close) ascending; each bucket takes the last close inside it, a
     * bucket without one carries the previous close forward. [pl] = the P/L
     * on the same buckets: what it does not explain of a value's change was
     * paid in or out, and buys or sells the benchmark at that bucket's
     * close. Without it only the starting value is held. The leading
     * [estimatedCount] values rest on back-filled prices: no start. [fine] =
     * the benchmark's own intraday prices (epoch second, EUR) for the frames
     * below a day; where they do not reach, the close of the day before holds.
     */
    fun line(
        values: List<ChartPoint>,
        daily: List<Pair<Long, Double>>,
        timeFrame: TimeFrame,
        pl: List<ChartPoint>? = null,
        estimatedCount: Int = 0,
        fine: List<Pair<Long, Double>> = emptyList(),
    ): List<Double?> {
        val prices = timeFrame.intradayFrame?.let { intradayPrices(values, daily, fine, it.windowSeconds.toLong()) } ?: prices(values, daily, timeFrame)
        val plByKey = pl?.associate { it.key to it.value }.orEmpty()
        val paid = values.indices.map { i ->
            val now = plByKey[values[i].key]
            val before = values.getOrNull(i - 1)?.let { plByKey[it.key] }
            if (now == null || before == null) 0.0 else values[i].value - values[i - 1].value - (now - before)
        }
        var units: Double? = null
        return values.mapIndexed { i, point ->
            if (i < estimatedCount) return@mapIndexed null
            val price = prices[i] ?: return@mapIndexed null
            val held = units
            units = when {
                held != null -> (held + paid[i] / price).coerceAtLeast(0.0)
                point.value > 0.0 -> point.value / price
                else -> null
            }
            units?.let { it * price }
        }
    }

    /** The last price known at each window's end, like the portfolio's ([flattenIntraday]): an intraday one, else the close of an earlier day. */
    private fun intradayPrices(
        values: List<ChartPoint>,
        daily: List<Pair<Long, Double>>,
        fine: List<Pair<Long, Double>>,
        windowSeconds: Long,
    ): List<Double?> {
        // A close stands from the end of its day on.
        val known = (daily.map { (day, close) -> (day + 1) * SECONDS_PER_DAY to close } + fine)
            .filter { it.second > 0.0 && it.second.isFinite() }
            .sortedBy { it.first }
        var k = 0
        var price: Double? = null
        return values.map { point ->
            val at = toEpochSecond(point.key) + windowSeconds - 1
            while (k < known.size && known[k].first <= at) price = known[k++].second
            price
        }
    }

    private const val SECONDS_PER_DAY = 86_400L

    /** The benchmark's close per bucket, carried forward; null before its first one. */
    private fun prices(values: List<ChartPoint>, daily: List<Pair<Long, Double>>, timeFrame: TimeFrame): List<Double?> {
        val closeByKey = LinkedHashMap<String, Double>()
        for ((day, close) in daily) {
            if (close > 0.0 && close.isFinite()) closeByKey[bucketKey(LocalDate.fromEpochDays(day), timeFrame)] = close
        }
        // Bucket keys sort chronologically in every frame: carry forward in key order.
        val sortedKeys = closeByKey.keys.sorted()
        var k = 0
        var carry: Double? = null
        return values.map { point ->
            while (k < sortedKeys.size && sortedKeys[k] <= point.key) {
                carry = closeByKey[sortedKeys[k]]
                k++
            }
            carry
        }
    }

    /**
     * The benchmark's own price change over the range [start]..[end] (null =
     * open), read from the closes so every interval states the same one, from
     * the close before [start] like the portfolio's change. [days] = the
     * portfolio's daily value line with its estimated prefix: a range that
     * reaches back further begins with its first known value, as the drawn
     * line does. null = fewer than two closes in it.
     */
    fun change(
        days: Pair<List<ChartPoint>, Int>,
        daily: List<Pair<Long, Double>>,
        start: LocalDate? = null,
        end: LocalDate? = null,
    ): Double? {
        val (values, estimated) = days
        val held = values.withIndex().firstOrNull { (i, p) -> i >= estimated && p.value > 0.0 }?.value ?: return null
        val firstDay = bucketEndDay(held.key)?.toEpochDays() ?: return null
        val base = maxOf(firstDay, start?.let { it.toEpochDays() - 1 } ?: firstDay)
        val closes = daily.filter { (day, close) -> close > 0.0 && close.isFinite() && (end == null || day <= end.toEpochDays()) }
        val first = closes.lastOrNull { it.first <= base } ?: closes.firstOrNull() ?: return null
        val last = closes.last()
        return if (last.first <= first.first) null else last.second / first.second - 1.0
    }

    /** A benchmark symbol the user typed: trimmed, upper-cased; null = not a usable symbol. */
    fun normalize(input: String): String? {
        val s = input.trim().uppercase()
        if (s.isEmpty() || s.length > 16) return null
        return s.takeIf { it.all { c -> c in 'A'..'Z' || c in '0'..'9' || c in ".^=-" } }
    }

    /** A ticker with a venue / index / FX marker is a Yahoo symbol; a bare one is tried as crypto first. */
    fun looksLikeStock(symbol: String): Boolean = symbol.any { it in ".^=-" }
}
