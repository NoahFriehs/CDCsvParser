package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.DAY_SECONDS
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import at.msd.friehs_bicha.cdcsvparser.util.sortedByKey

/**
 * Binance deep history - free, keyless (the public market-data host), daily
 * closes from each pair's listing. The coins Bitstamp and Kraken do not list
 * in EUR (BNB before 2025, FUN, BUSD, ...) trade here against USDT: their EUR
 * close is the USDT close divided by the same day's `EURUSDT` close.
 *
 * The EUR pair answers first; days before it opened come from the USDT pair.
 * [fetchPage] is the seam for tests: (pair, startMs, endMs) → that page's
 * candles ascending, null = pair not served.
 */
class BinanceHistorySource(
    private val api: BinanceApi = PriceApi.binance,
    /** EUR per USD by day, for the days `EURUSDT` has no close for; asked at most once per pass. */
    private val usdRates: () -> List<Pair<Long, Double>> = { emptyList() },
    fetchPage: ((String, Long, Long) -> List<Candle>?)? = null,
) : DeepHistorySource {

    override val name = "Binance"
    override var passExhausted = false

    private val spacer = CallSpacer(SPACING_MS)
    private val page: (String, Long, Long) -> List<Candle>? = fetchPage ?: ::apiPage

    /** EURUSDT closes by day, fetched once per window and shared with [eurPerUsd]. */
    private var eurUsdt: Map<Long, Double> = emptyMap()
    private var eurUsdtFrom = Long.MAX_VALUE

    /** The [usdRates] by day; null = not needed so far. */
    private var usdStored: Map<Long, Double>? = null

    override fun dailyEur(symbol: String, fromDay: Long, toDay: Long): List<Pair<Long, Double>>? {
        val sym = symbol.uppercase()
        if (sym == "EUR" || sym.length > 12 || !sym.all { it.isLetterOrDigit() }) return null
        val byDay = HashMap<Long, Double>()
        val eurPair = daily("${sym}EUR", fromDay, toDay)
        eurPair?.forEach { (day, close) -> byDay[day] = close }
        val eurStart = eurPair?.firstOrNull()?.first
        val eurReachesToday = eurPair != null && eurPair.last().first >= toDay - 1
        if (passExhausted) return trimWindow(fromDay, toDay, byDay)
        if (eurStart == null || eurStart > fromDay || !eurReachesToday) {
            // The USDT pair fills what the EUR pair lacks; the EUR days win.
            val usdtTo = if (eurReachesToday) eurStart!! - 1 else toDay
            val usdt = if (sym == "USDT") {
                eurPerUsd(fromDay, usdtTo).map { it.first to 1.0 }   // priced by the rate itself
            } else {
                daily("${sym}USDT", fromDay, usdtTo)
            }
            usdt?.forEach { (day, close) ->
                val rate = rateOn(day) ?: return@forEach
                byDay.getOrPut(day) { close * rate }
            }
        }
        return trimWindow(fromDay, toDay, byDay)
    }

    /**
     * EUR per USDT by day over [fromDay]..[toDay] (1 / the `EURUSDT` close),
     * fetched once and widened when an older window is asked. The days before
     * its first close (all of them when Binance does not answer) take [usdRates].
     */
    fun eurPerUsd(fromDay: Long, toDay: Long): List<Pair<Long, Double>> {
        if (fromDay < eurUsdtFrom && !passExhausted) {
            val closes = daily("EURUSDT", fromDay, PriceHistoryProvider.todayUtcDay())
            if (closes != null) {
                eurUsdt = eurUsdt + closes.associate { (day, usdtPerEur) -> day to 1.0 / usdtPerEur }
                eurUsdtFrom = fromDay
            }
        }
        val first = eurUsdt.keys.minOrNull() ?: Long.MAX_VALUE
        val before = if (fromDay < first) {
            (usdStored ?: usdRates().toMap().also { usdStored = it }).filterKeys { it < first }
        } else {
            emptyMap()
        }
        return (before + eurUsdt).filterKeys { it in fromDay..toDay }.sortedByKey().map { it.key to it.value }
    }

    /** The EUR-per-USDT rate valid on [day]: that day's, else the last one at most [MAX_RATE_GAP_DAYS] before. */
    private fun rateOn(day: Long): Double? =
        (0..MAX_RATE_GAP_DAYS).firstNotNullOfOrNull { eurUsdt[day - it] }
            ?: (0..MAX_RATE_GAP_DAYS).firstNotNullOfOrNull { usdStored?.get(day - it) }

    /** Forward pagination over [fromDay]..[toDay]; null = not served, or a page failed. */
    private fun daily(pair: String, fromDay: Long, toDay: Long): List<Pair<Long, Double>>? {
        if (pair.endsWith("USDT") && pair != "EURUSDT") eurPerUsd(fromDay, toDay)
        val out = ArrayList<Pair<Long, Double>>()
        var start = fromDay
        repeat(MAX_PAGES) {
            if (start > toDay) return out.ifEmpty { null }
            val candles = page(pair, start * DAY_MS, (toDay + 1) * DAY_MS - 1)
                ?: return null   // not served, or a failed later page: a cut series would pass as complete
            candles.filter { it.traded && it.day in start..toDay }.forEach { out.add(it.day to it.close) }
            if (candles.size < PAGE_SIZE) return out.ifEmpty { null }
            start = candles.last().day + 1
        }
        return out.ifEmpty { null }
    }

    /** One `klines` call → its candles ascending, or null (not served / exhausted). */
    private fun apiPage(pair: String, startMs: Long, endMs: Long): List<Candle>? {
        spacer.space()
        return try {
            val response = api.klines(pair, "1d", startMs, endMs, PAGE_SIZE).execute()
            when (response.code) {
                200 -> response.body?.let { parseCandles(it) } ?: emptyList()
                403, 418, 429, 451 -> {
                    passExhausted = true
                    FileLog.w(TAG, "Binance rate / access wall (HTTP ${response.code}); skipping Binance for this pass.")
                    null
                }
                else -> null   // 400 -1121 = unknown pair: not served here
            }
        } catch (e: Exception) {
            FileLog.d(TAG, "Binance klines failed for $pair: $e")
            null
        }
    }

    companion object {
        private const val TAG = "DeepBinance"
        private const val DAY_MS = DAY_SECONDS * 1000

        /** `limit` max per call (verified). */
        private const val PAGE_SIZE = 1000

        /** 1000 days a page * 10 pages - beyond any export. */
        private const val MAX_PAGES = 10

        private const val SPACING_MS = 300L

        /** A rate older than this does not price a USDT close. */
        private const val MAX_RATE_GAP_DAYS = 7

        internal fun parsePage(json: JsonElement): List<Pair<Long, Double>>? = parseCandles(json)?.prices()

        /** One `klines` reply → its candles ascending (untraded ones flagged); null for another shape. */
        internal fun parseCandles(json: JsonElement): List<Candle>? {
            val rows = runCatching { json.jsonArray }.getOrNull() ?: return null
            return rows.mapNotNull { row ->
                val fields = runCatching { row.jsonArray }.getOrNull() ?: return@mapNotNull null
                if (fields.size < 5) return@mapNotNull null
                val openMs = fields[0].jsonPrimitive.contentOrNull?.toLongOrNull() ?: return@mapNotNull null
                val close = fields[4].jsonPrimitive.contentOrNull?.toDoubleOrNull() ?: return@mapNotNull null
                val traded = tradedVolume(fields.getOrNull(5)?.jsonPrimitive?.contentOrNull)
                if (!close.isFinite() || close <= 0.0) null else Candle(openMs / DAY_MS, close, traded)
            }
        }
    }
}
