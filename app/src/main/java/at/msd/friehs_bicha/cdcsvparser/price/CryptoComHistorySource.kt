package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.DAY_SECONDS
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Crypto.com Exchange deep history - free, keyless daily candles of the
 * `<SYM>_USD` instruments; the exchange's own coin (CRO) is listed nowhere
 * else in the chain. The USD close is converted with [eurPerUsd] (Binance's
 * `EURUSDT`, the rate the USDT pairs use).
 *
 * Candles without volume are no price ([Candle.traded]).
 *
 * The endpoint answers the NEWEST `count` (max 300) candles of a range, so
 * the source pages backwards. [fetchPage] is the seam for tests:
 * (instrument, startMs, endMs) → candles ascending, null = not served.
 */
class CryptoComHistorySource(
    private val eurPerUsd: (Long, Long) -> List<Pair<Long, Double>>,
    private val api: CryptoComApi = PriceApi.cryptoCom,
    fetchPage: ((String, Long, Long) -> List<Candle>?)? = null,
) : DeepHistorySource {

    override val name = "Crypto.com"
    override var passExhausted = false

    private val spacer = CallSpacer(SPACING_MS)
    private val page: (String, Long, Long) -> List<Candle>? = fetchPage ?: ::apiPage

    override fun dailyEur(symbol: String, fromDay: Long, toDay: Long): List<Pair<Long, Double>>? {
        val sym = symbol.uppercase()
        if (sym.length > 12 || !sym.all { it.isLetterOrDigit() }) return null
        val usd = HashMap<Long, Double>()
        var end = (toDay + 1) * DAY_MS - 1
        for (i in 0 until MAX_PAGES) {
            val candles = page("${sym}_USD", fromDay * DAY_MS, end).orEmpty()
            if (candles.isEmpty()) break
            candles.forEach { if (it.traded) usd[it.day] = it.close }
            val oldest = candles.first().day
            if (oldest <= fromDay || candles.size < PAGE_SIZE) break
            end = oldest * DAY_MS - 1
        }
        if (usd.isEmpty()) return null
        val rates = eurPerUsd(fromDay, toDay).toMap()
        val eur = HashMap<Long, Double>()
        for ((day, close) in usd) {
            val rate = (0..MAX_RATE_GAP_DAYS).firstNotNullOfOrNull { rates[day - it] } ?: continue
            eur[day] = close * rate
        }
        return trimWindow(fromDay, toDay, eur)
    }

    /** One `get-candlestick` call → its candles ascending, or null (not served / exhausted). */
    private fun apiPage(instrument: String, startMs: Long, endMs: Long): List<Candle>? {
        spacer.space()
        return try {
            val response = api.candles(instrument, "1D", PAGE_SIZE, startMs, endMs).execute()
            try {
                when (response.code()) {
                    200 -> response.body()?.let { parseCandles(it) }
                    403, 429 -> {
                        passExhausted = true
                        FileLog.w(TAG, "Crypto.com rate / access wall (HTTP ${response.code()}); skipping it for this pass.")
                        null
                    }
                    else -> null
                }
            } finally {
                response.errorBody()?.close()
            }
        } catch (e: Exception) {
            FileLog.d(TAG, "Crypto.com candles failed for $instrument: $e")
            null
        }
    }

    companion object {
        private const val TAG = "DeepCryptoCom"
        private const val DAY_MS = DAY_SECONDS * 1000

        /** `count` max per call (verified 2026-12-17). */
        private const val PAGE_SIZE = 300

        /** 300 days a page * 12 pages - beyond any export. */
        private const val MAX_PAGES = 12

        private const val SPACING_MS = 300L

        private const val MAX_RATE_GAP_DAYS = 7

        internal fun parsePage(json: JsonElement): List<Pair<Long, Double>>? = parseCandles(json)?.prices()

        /** One reply → its candles ascending (untraded ones flagged); null for an error or another shape. */
        internal fun parseCandles(json: JsonElement): List<Candle>? {
            val data = runCatching {
                val root = json.jsonObject
                if (root["code"]?.jsonPrimitive?.contentOrNull != "0") return null
                root["result"]!!.jsonObject["data"]!!.jsonArray
            }.getOrNull() ?: return null
            return data.mapNotNull { candle ->
                val o = runCatching { candle.jsonObject }.getOrNull() ?: return@mapNotNull null
                val t = o["t"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: return@mapNotNull null
                val close = o["c"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return@mapNotNull null
                val traded = tradedVolume(o["v"]?.jsonPrimitive?.contentOrNull)
                if (!close.isFinite() || close <= 0.0) null else Candle(t / DAY_MS, close, traded)
            }.sortedBy { it.day }
        }
    }
}
