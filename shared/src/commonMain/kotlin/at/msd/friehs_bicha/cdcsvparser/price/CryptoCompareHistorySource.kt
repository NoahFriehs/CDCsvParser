package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.DAY_SECONDS
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * CryptoCompare **deep** history — the budgeted last fallback: the key
 * ships **100 calls per MONTH** (and 1 per second, 10 per minute), so this
 * source is deliberately scarcest:
 *
 * - DEEP-ONLY: it declines any window inside the last [DEEP_HORIZON_DAYS]
 *   days — recent tails are one cheap call on every free source (Bitstamp,
 *   Kraken, keyless CoinGecko 365), and the cache keeps the settled CC days.
 * - Never twice for the same answer: the [CcDeepLedger] remembers coins CC
 *   does not list (404) and the days it already served per coin, so a coin
 *   listed after the window start (cache older days never fill) or one whose
 *   CC series the cache rejected is not bought again every pass.
 * - Budgets: [MAX_CALLS_PER_PASS] per pass and [MAX_CALLS_PER_MONTH] in the
 *   shared ledger (the pass builds a new source each time); hitting either,
 *   or a rate-limit reply from the API, exhausts the source for the pass
 *   (the rest of the day/next visit continues on the free sources).
 *
 * Endpoint: the CoinDesk Data API's CADLI index, which quotes EUR directly
 * ([PriceApi.CryptoCompareDeepApi]). Pagination walks BACKWARDS via `to_ts`.
 *
 * Without a key in the build the source is inert (zero requests — a 401
 * would needlessly burn the shared endpoint's error paths).
 */
class CryptoCompareHistorySource(
    private val api: CryptoCompareDeepApi = PriceApi.cryptoCompareDeep,
    private val apiKey: String = PriceApiKey.builtInCryptoCompare,
    private val ledger: CcDeepLedger = CcDeepLedger.shared,
    /** The pause between two calls. */
    spacingMs: Long = SPACING_MS,
) : DeepHistorySource {

    override val name = "CryptoCompare"
    override var passExhausted = false

    private var callsThisPass = 0
    private val spacer = CallSpacer(spacingMs)

    override fun onPassStart() {
        callsThisPass = 0
    }

    override fun onCacheSaved(saved: Boolean) = ledger.settle(saved)

    override fun dailyEur(symbol: String, fromDay: Long, toDay: Long): List<Pair<Long, Double>>? {
        if (apiKey.isBlank()) return null   // keyless build: never burn a request
        if (passExhausted) return null
        if (fromDay > toDay - DEEP_HORIZON_DAYS) {
            return null   // recent-only window: the free sources handle it
        }
        if (ledger.isUnknown(symbol)) return null
        if (ledger.covers(symbol, fromDay, toDay - DEEP_HORIZON_DAYS)) {
            FileLog.d(TAG, "CC $symbol: these days were served before; not buying them again.")
            return null
        }
        if (callsThisPass >= MAX_CALLS_PER_PASS || ledger.callsThisMonth() >= MAX_CALLS_PER_MONTH) {
            passExhausted = true
            FileLog.w(TAG, "CC budget exhausted (${callsThisPass} this pass / ${ledger.callsThisMonth()} this month); skipping CC for this pass.")
            return null
        }
        val candles = ArrayList<Candle>()
        var toTs = toDay * DAY_SECONDS
        var pages = 0
        // The oldest day CC vouches for; MIN = it has nothing older.
        var servedFrom: Long? = null
        while (pages < MAX_PAGES) {
            pages++
            callBudget() ?: break    // budget gone → keep what the earlier pages brought
            spacer.space()
            val page = when (val reply = fetchPage(symbol, toTs)) {
                is Page.Candles -> reply.candles
                Page.Unknown -> {
                    ledger.markUnknown(symbol)
                    null
                }
                Page.Failed -> null
            } ?: break
            if (page.isEmpty()) {
                servedFrom = Long.MIN_VALUE
                break
            }
            candles.addAll(page)
            val oldestDay = page.minOf { it.day }
            if (oldestDay <= fromDay) {
                servedFrom = fromDay
                break
            }
            if (page.size < PAGE_SIZE) {   // reached the listing day
                servedFrom = Long.MIN_VALUE
                break
            }
            toTs = (oldestDay - 1) * DAY_SECONDS
            // Out of pages with more to come: the same ask would buy the same pages.
            if (pages == MAX_PAGES) ledger.markCapped(symbol, oldestDay, toDay)
        }
        servedFrom?.let { ledger.markServed(symbol, it, toDay) }
        val byDay = candles.prices()?.toMap().orEmpty()
        val out = trimWindow(fromDay, toDay, byDay)
        if (out == null) {
            FileLog.d(TAG, "CC $symbol: pages came back without data for the window.")
            return null
        }
        FileLog.d(TAG, "CC deep history for $symbol: ${out.size} days in $pages call(s) (${ledger.callsThisMonth()} this month).")
        return out
    }

    /** Counts the call; null when the budget is gone (and exhausts the pass). */
    private fun callBudget(): Boolean? {
        if (callsThisPass >= MAX_CALLS_PER_PASS || ledger.callsThisMonth() >= MAX_CALLS_PER_MONTH) {
            passExhausted = true
            FileLog.w(TAG, "CC budget exhausted mid-series; stopping at ${ledger.callsThisMonth()} calls this month.")
            return null
        }
        callsThisPass++
        ledger.countCall()
        return true
    }

    private sealed interface Page {
        data class Candles(val candles: List<Candle>) : Page

        /** CC does not list the instrument. */
        data object Unknown : Page

        /** Any other failure (a quota or key reply also exhausts the pass). */
        data object Failed : Page
    }

    private fun fetchPage(symbol: String, toTs: Long): Page {
        return try {
            val response = api.historicalDays(
                market = MARKET, instrument = "$symbol-EUR", limit = PAGE_SIZE, toTs = toTs, apiKey = apiKey,
            ).execute()
            val reply = response.body
                ?: response.errorText?.let { text -> runCatching { lenient.parseToJsonElement(text) }.getOrNull() }
            val code = response.code
            when {
                code == 429 || reply?.let(::errorType) == RATE_LIMITED -> {
                    passExhausted = true
                    FileLog.w(TAG, "CC rate limited (HTTP $code); skipping CC for this pass.")
                    Page.Failed
                }

                code == 401 || code == 403 -> {
                    passExhausted = true
                    FileLog.w(TAG, "CC key rejected (HTTP $code); skipping CC for this pass.")
                    Page.Failed
                }

                code == 404 -> {
                    FileLog.d(TAG, "CC $symbol: not listed (HTTP 404); not asked again for a while.")
                    Page.Unknown
                }

                code != 200 || reply == null -> {
                    FileLog.d(TAG, "CC $symbol: no history (HTTP $code, error type ${reply?.let(::errorType)}).")
                    Page.Failed
                }

                else -> parseCandles(reply)?.let(Page::Candles) ?: Page.Failed
            }
        } catch (e: Exception) {
            FileLog.d(TAG, "CC history failed for $symbol: $e")
            Page.Failed
        }
    }

    companion object {
        private const val TAG = "DeepCC"

        private const val MARKET = "cadli"

        /** The API caps `limit` at 2000 points per call. */
        private const val PAGE_SIZE = 2000

        /** 2000 d/page * 2 pages ≈ 11 years; a 3rd only for 10-year exports. */
        private const val MAX_PAGES = 2

        /**
         * Windows ending inside the last 400 days are NOT CC's job: Bitstamp,
         * Kraken and the keyless CoinGecko 365-window each serve them in one
         * free call. CC spends its 100/month only on deep backfills.
         */
        private const val DEEP_HORIZON_DAYS = 400L

        /**
         * Hard caps — the key's 100 calls per month, with room left for the
         * live price path; a pass stays inside the API's 10-per-minute window.
         */
        private const val MAX_CALLS_PER_PASS = 10
        private const val MAX_CALLS_PER_MONTH = 60

        /** The API allows one call per second; the margin absorbs clock skew. */
        private const val SPACING_MS = 1100L

        /** `Err.type` of a reply over any of the key's rate limits. */
        private const val RATE_LIMITED = 99

        private val lenient = Json { ignoreUnknownKeys = true }

        /** The reply's `Err.type`; null without an error. */
        internal fun errorType(json: JsonElement): Int? = runCatching {
            json.jsonObject["Err"]?.jsonObject?.get("type")?.jsonPrimitive?.intOrNull
        }.getOrNull()

        internal fun parsePage(json: JsonElement): List<Pair<Long, Double>>? = parseCandles(json)?.prices()

        /**
         * One reply → its candles ascending (days without volume flagged);
         * null for an error reply or another shape.
         * `{"Data":[{"TIMESTAMP":1609459200,"CLOSE":76000.1,"VOLUME":12.3,…},…]}`.
         */
        internal fun parseCandles(json: JsonElement): List<Candle>? {
            if (errorType(json) != null) return null
            val data = runCatching { json.jsonObject["Data"]!!.jsonArray }.getOrNull() ?: return null
            return data.mapNotNull { candle ->
                val o = runCatching { candle.jsonObject }.getOrNull() ?: return@mapNotNull null
                val timeSec = o["TIMESTAMP"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: return@mapNotNull null
                val close = o["CLOSE"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return@mapNotNull null
                val traded = tradedVolume(o["VOLUME"]?.jsonPrimitive?.contentOrNull)
                if (!close.isFinite() || close <= 0.0) null else Candle(timeSec / DAY_SECONDS, close, traded)
            }.sortedBy { it.day }
        }
    }
}
