package at.msd.friehs_bicha.cdcsvparser.ui.compose

import kotlinx.datetime.LocalDate

/**
 * The benchmark overlay of the portfolio-value chart (pure, JVM-tested):
 * "what the starting value would be worth had it been held in the
 * benchmark". The line starts at the first bucket where the portfolio has
 * a value and the benchmark a price, at that bucket's portfolio value,
 * and then moves with the benchmark's price.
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
     * bucket without one carries the previous close forward.
     */
    fun line(values: List<ChartPoint>, daily: List<Pair<Long, Double>>, timeFrame: TimeFrame): List<Double?> {
        if (values.isEmpty() || daily.isEmpty()) return List(values.size) { null }
        val closeByKey = LinkedHashMap<String, Double>()
        for ((day, close) in daily) {
            if (close > 0.0 && close.isFinite()) closeByKey[bucketKey(LocalDate.fromEpochDays(day), timeFrame)] = close
        }
        // Bucket keys sort chronologically in every frame: carry forward in key order.
        val sortedKeys = closeByKey.keys.sorted()
        var k = 0
        var carry: Double? = null
        var scale: Double? = null
        return values.map { point ->
            while (k < sortedKeys.size && sortedKeys[k] <= point.key) {
                carry = closeByKey[sortedKeys[k]]
                k++
            }
            val price = carry
            if (scale == null && price != null && point.value > 0.0) scale = point.value / price
            val s = scale
            if (s != null && price != null) s * price else null
        }
    }

    /** The benchmark's change over the drawn line (last / first - 1); null = fewer than two points. */
    fun change(line: List<Double?>): Double? {
        val drawn = line.filterNotNull()
        if (drawn.size < 2 || drawn.first() <= 0.0) return null
        return drawn.last() / drawn.first() - 1.0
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
