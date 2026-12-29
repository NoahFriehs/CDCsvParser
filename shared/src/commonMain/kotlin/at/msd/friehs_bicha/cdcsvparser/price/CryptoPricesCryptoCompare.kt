package at.msd.friehs_bicha.cdcsvparser.price


import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.DAY_SECONDS
import at.msd.friehs_bicha.cdcsvparser.util.FileUtil
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.io.files.Path
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.readText
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import kotlinx.atomicfu.AtomicInt
import kotlinx.atomicfu.atomic
import at.msd.friehs_bicha.cdcsvparser.util.ConcurrentMap
import kotlin.concurrent.Volatile
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Crypto prices with a two-layer strategy:
 *
 * 1. CryptoCompare, with the user's / the debug build's key when one is
 *    set ([PriceApiKey]), keyless otherwise.
 * 2. CoinGecko (key-free) fallback, used when CryptoCompare fails or is
 *    rate limited. Once CryptoCompare answers with an auth error it is
 *    skipped until the key changes (circuit break).
 *
 * Bulk lookups prefer a single CoinGecko `simple/price` call per batch of
 * ids (mirrors the core tester's CoinGeckoPriceProvider) instead of one
 * call per symbol; 429 cooldowns scale up (45 s x count, cap 5 min)
 * instead of hammering the rate limit.
 *
 * Id resolution (map hit -> disk cache -> one API search) persists to
 * `symbol_id_cache.json` in the app's private storage, including negative
 * results (24 h) so junk symbols are only searched once. Bulk calls also
 * cap the number of searches ([BULK_SEARCH_LIMIT]) so a file full of unknown
 * tokens cannot turn into a search storm.
 *
 * @return null on failure, 0.0 when the symbol is unknown.
 */
class CryptoPricesCryptoCompare(
    /** Typed endpoints (the shared price client and its timeouts). */
    private val ccApi: PriceApi.CryptoCompareApi = PriceApi.cryptoCompare,
    private val clockMs: () -> Long = ::nowMs,
    private val cgApi: PriceApi.CoinGeckoApi = PriceApi.coinGecko,
) : BaseCryptoPrices() {
    private val ccKeyCircuit = KeyCircuit()

    /** Until when CryptoCompare is skipped after a rate-limit reply (epoch ms). */
    @Volatile
    private var ccRateLimitedUntilMs = 0L
    private val cgThrottle = CoinGeckoThrottle()
    private val symbolToId = ConcurrentMap<String, String>()

    /** App-private `symbol_id_cache.json`; null when no context is available yet. */
    private val idCacheFile: Path? by lazy {
        try {
            Path(AppDirs.filesDir, "symbol_id_cache.json")
        } catch (e: Exception) {
            FileLog.d(TAG_CG, "No app context yet; the id cache stays in memory only.")
            null
        }
    }

    init {
        loadIdCacheFile()
    }

    /** Result of searching CoinGecko for a symbol's id. */
    private sealed interface IdSearchResult {
        data class Found(val id: String) : IdSearchResult

        /** 200 response without a matching symbol - safe to remember. */
        data object NotInCatalog : IdSearchResult

        /** 429 / network / parse error - must NOT be cached as unknown. */
        data object TransientError : IdSearchResult
    }

    override fun getPrice(symbol: String): Double? {
        val quoted = PriceUnits.quotedAs(symbol) ?: symbol
        val price = ccQuote(quoted, cryptoCompareKey()) ?: fetchCoinGecko(quoted) ?: return null
        return PriceUnits.toHeldUnit(symbol, price)
    }

    override fun getPricesBulk(symbols: List<String>): Map<String, Double> {
        if (symbols.isEmpty()) return emptyMap()
        // A symbol held in another unit (gold in grams) asks for its quoted ticker.
        val quoted = symbols.associateWith { PriceUnits.quotedAs(it) ?: it }
        val byQuote = quotedPricesBulk(quoted.values.distinct())
        val out = LinkedHashMap<String, Double>()
        for ((symbol, q) in quoted) byQuote[q]?.let { out[symbol] = PriceUnits.toHeldUnit(symbol, it) }
        return out
    }

    /** CryptoCompare's price; null also for a market it does not have: CoinGecko may price the coin. */
    private fun ccQuote(symbol: String, key: String): Double? = fetchCryptoCompare(symbol, key)?.takeIf(::isUsableQuote)

    private fun quotedPricesBulk(symbols: List<String>): Map<String, Double> {
        if (symbols.isEmpty()) return emptyMap()
        // Pass 1: CryptoCompare, one call per symbol, while the circuit is closed.
        val prices = LinkedHashMap<String, Double>()
        val remaining = linkedSetOf<String>()
        val ccKey = cryptoCompareKey()
        for (symbol in symbols) {
            val ccPrice = ccQuote(symbol, ccKey)
            if (ccPrice == null) remaining.add(symbol) else prices[symbol] = ccPrice
        }
        if (remaining.isEmpty()) return prices
        // Pass 2: everything left goes to one bulk CoinGecko call per batch;
        // the search budget covers the whole call, not just one batch.
        val searchBudget = atomic(BULK_SEARCH_LIMIT)
        for (chunk in remaining.chunked(BULK_BATCH_SIZE)) {
            fetchCoinGeckoBulk(chunk, searchBudget)?.forEach { (symbol, price) -> prices[symbol] = price }
        }
        // Known-priceless symbols are an answer (0.0); anything else left
        // out stays missing so the caller keeps its fallback and retries.
        remaining.filter { it !in prices && isKnownPriceless(it) }.forEach { prices[it] = 0.0 }
        return prices
    }

    /** No live price by design, or CoinGecko's catalog has no id for it (negative cache). */
    private fun isKnownPriceless(symbol: String): Boolean {
        if (noLivePrice(symbol)) return true
        return isSearchMiss(symbol)
    }

    /** The effective CryptoCompare key ("" = keyless, also before the app context exists). */
    private fun cryptoCompareKey(): String =
        try {
            PriceApiKey.cryptoCompareKey()
        } catch (e: Exception) {
            ""
        }

    internal fun fetchCryptoCompare(symbol: String, apiKey: String): Double? {
        // Asked by its bare ticker, a namesake answers with another coin's price.
        if (noLivePrice(symbol)) return null
        if (!ccKeyCircuit.isOpen(apiKey)) return null
        if (clockMs() < ccRateLimitedUntilMs) return null
        return try {
            ccApi.price(symbol, "EUR", apiKey.ifBlank { null }).execute().let { response ->
                // Over quota the API still answers each call (HTTP 200, Type 99):
                // without a pause every symbol of every refresh costs a call.
                if (response.code == 429 || response.body?.Type == CC_RATE_LIMITED) {
                    ccRateLimitedUntilMs = clockMs() + CC_RATE_LIMIT_COOLDOWN_MS
                    FileLog.w(TAG_CC, "CryptoCompare rate limit reached; using CoinGecko for the next hour.")
                    return null
                }
                if (KeyCircuit.isAuthRejection(response.code)) {
                    ccKeyCircuit.reject(apiKey)
                    if (apiKey.isBlank()) {
                        FileLog.w(TAG_CC, "CryptoCompare requires an API key now; falling back to CoinGecko.")
                    } else {
                        FileLog.w(TAG_CC, "CryptoCompare rejected the API key; falling back to CoinGecko.")
                    }
                    return null
                }
                // Priced here: no longer a coin without a source.
                ccPriceOf(response.body)?.also { unknownSymbols.remove(symbol) }
            }
        } catch (e: Exception) {
            FileLog.d(TAG_CC, "Failed to get price for $symbol from CryptoCompare: $e")
            null
        }
    }

    private fun fetchCoinGecko(symbol: String): Double? {
        val skip = cgThrottle.skipMs()
        if (skip > 0) {
            FileLog.d(TAG_CG, "CoinGecko cooldown/blackout active; skipping $symbol for now (${skip / 1000} s left).")
            return null
        }
        // Unresolved: 0.0 only when the symbol is known to have no
        // price; a failed (rate-limited) search is a retry, not a zero.
        val coinId = resolveCoinGeckoId(symbol) ?: return if (isKnownPriceless(symbol)) 0.0 else null
        return cgCall("Price for $symbol", cgApi.simplePrice(coinId, "eur")) { response ->
            val json = response.body?.jsonObject
            val price = (json?.get(coinId) as? JsonObject)?.get("eur")?.jsonPrimitive?.doubleOrNull
            // A namesake answers 0.0 (no live price by design), not a retry.
            price?.takeIf(::isUsableQuote)?.let { judged(symbol, coinId, it) ?: 0.0 }
        }
    }

    /**
     * Resolves a ticker symbol to its CoinGecko id (map, disk cache, then one
     * search). [searchBudget] limits how many searches this resolution chain
     * may spend (bulk calls pass one, single lookups pass null = unlimited).
     */
    private fun resolveCoinGeckoId(symbol: String, searchBudget: AtomicInt? = null): String? {
        val upper = symbol.uppercase()
        if (noLivePrice(upper)) {
            FileLog.d(TAG_CG, "No live price for $symbol (ambiguous ticker: NO_LIVE_PRICE_SYMBOLS or a rejected namesake).")
            return null
        }
        // A curated id beats an id cached by an earlier search.
        curatedId(upper)?.let { id ->
            if (symbolToId[symbol] != id) rememberId(symbol, id)
            return id
        }
        symbolToId[symbol]?.let { return it }
        unknownSymbols[symbol]?.let { seenAt ->
            if (nowMs() - seenAt < NEGATIVE_CACHE_TTL_MS) return null
            unknownSymbols.remove(symbol) // stale; search again
        }
        if (searchBudget != null && searchBudget.decrementAndGet() < 0) {
            FileLog.d(TAG_CG, "Id search budget exhausted; not searching for $symbol")
            return null
        }
        val epoch = WipeEpoch.current()
        val result = searchCoinGeckoId(upper)
        // Everything was deleted meanwhile: the held tickers must not come back into the id file.
        if (WipeEpoch.current() != epoch) return null
        return when (result) {
            is IdSearchResult.Found -> {
                rememberId(symbol, result.id)
                result.id
            }

            IdSearchResult.NotInCatalog -> {
                rememberUnknown(symbol)
                null
            }

            IdSearchResult.TransientError -> null
        }
    }

    /**
     * [price] for [symbol] from [coinId], or null when the id is a namesake:
     * a searched (not curated) id whose price is more than [NAMESAKE_FACTOR]
     * away from the coin's static reference price. The symbol is then
     * rejected for [REJECTION_TTL_MS] (persisted; "Delete price caches"
     * re-judges at once): a genuine big move gets judged again.
     */
    private fun judged(symbol: String, coinId: String, price: Double): Double? {
        val upper = symbol.uppercase()
        if (curatedId(upper) == coinId) return price
        val reference = runCatching { staticReference(upper) }.getOrDefault(0.0)
        if (!isNamesake(price, reference)) return price
        reject(upper)
        symbolToId.remove(symbol)
        FileLog.w(
            TAG_CG,
            "Rejected CoinGecko id $coinId for $symbol: $price EUR vs the static $reference EUR " +
                "(more than ${NAMESAKE_FACTOR.toInt()}x apart - a namesake); the static price stands.",
        )
        saveIdCacheFile()
        return null
    }

    /** The history of a searched id is judged like its live price: it can arrive first. */
    private fun isTheCoin(symbol: String, coinId: String, points: List<Pair<Long, Double>>): Boolean =
        points.isEmpty() || judged(symbol, coinId, points.last().second) != null

    private fun rememberId(symbol: String, id: String) {
        symbolToId[symbol] = id
        saveIdCacheFile()
    }

    private fun rememberUnknown(symbol: String) {
        unknownSymbols[symbol] = nowMs()
        FileLog.d(TAG_CG, "No CoinGecko id found for $symbol (remembered for ${NEGATIVE_CACHE_TTL_MS / 3_600_000} h)")
        saveIdCacheFile()
    }

    /** Loads the persisted symbol -> id cache (positive + still-fresh negative). */
    private fun loadIdCacheFile() {
        val file = idCacheFile ?: return
        if (!file.exists()) return
        try {
            val json = Json.parseToJsonElement(file.readText()).jsonObject
            for ((key, element) in json) {
                val value = (element as? JsonPrimitive)?.contentOrNull.orEmpty()
                when {
                    value.isEmpty() -> {}

                    // A rejection saved before the symbol got a curated id no longer applies.
                    value.startsWith(REJECTED_MARK) -> if (curatedId(key.uppercase()) == null) {
                        rejectedAt(value, now())?.let { rejectedSymbols[key.uppercase()] = it }
                    }

                    value.startsWith("!") -> {
                        val seenAt = value.drop(1).toLongOrNull() ?: continue
                        if (nowMs() - seenAt < NEGATIVE_CACHE_TTL_MS) {
                            unknownSymbols[key] = seenAt
                        }
                    }

                    else -> symbolToId[key] = value
                }
            }
        } catch (e: Exception) {
            FileLog.d(TAG_CG, "Failed to load the symbol id cache: $e")
        }
    }

    /** Forgets every resolved, unknown and rejected ticker: they name the coins held before a wipe. */
    fun clearIds() {
        symbolToId.clear()
        unknownSymbols.clear()
        forgetRejections()
    }

    /** Persists the symbol -> id cache. */
    private fun saveIdCacheFile() {
        val file = idCacheFile ?: return
        try {
            val json = buildJsonObject {
                symbolToId.forEach { (key, id) -> put(key, id) }
                unknownSymbols.forEach { (key, seenAt) -> put(key, "!$seenAt") }
                rejectedSymbols.forEach { (symbol, at) -> put(symbol, rejectionMark(at)) }
            }
            file.writeAtomic(json.toString())
        } catch (e: Exception) {
            FileLog.d(TAG_CG, "Failed to save the symbol id cache: $e")
        }
    }

    /** CoinGecko's coins for a typed name or ticker, the largest first; null = no answer. Blocking network. */
    fun searchCoins(query: String): List<PriceApi.CoinGeckoSearchCoin>? {
        if (cgThrottle.skipMs() > 0) return null
        return cgCall("Search for a coin", cgApi.search(query)) { it.body?.coins.orEmpty() }
    }

    private fun searchCoinGeckoId(symbol: String): IdSearchResult {
        if (cgThrottle.skipMs() > 0) {
            FileLog.d(TAG_CG, "CoinGecko cooldown/blackout active; not searching for $symbol yet.")
            return IdSearchResult.TransientError
        }
        // Only a 2xx answers about the catalog; anything else is a retry, never a cached miss.
        return cgCall("Search for $symbol", cgApi.search(symbol)) { response ->
            val found = response.body?.coins
                ?.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }
                ?.id
                ?.ifEmpty { null }
            found?.let { IdSearchResult.Found(it) } ?: IdSearchResult.NotInCatalog
        } ?: IdSearchResult.TransientError
    }

    /**
     * True while the shared CoinGecko cooldown/blackout is active (callers
     * should stop queuing further requests and retry later, e.g. on the
     * next screen visit).
     */
    fun isCoinGeckoInCooldown(): Boolean = cgThrottle.skipMs() > 0

    /**
     * The price-chain contract: while the CoinGecko cooldown / blackout
     * is active, a failed bulk fetch is a 429 rate-limit artifact (the
     * fast-fail gates answered), not a network failure - the app's
     * connectivity flag must not flip for it.
     */
    override fun isRateLimited(): Boolean = isCoinGeckoInCooldown()

    /**
     * CoinGecko daily EUR price history for [symbol] over the last [days]
     * days, ascending, one point per UTC calendar day (sub-daily replies -
     * days = 1 carries ~5-minute resolution - are reduced to the last point
     * of each day). Reuses the shared id resolution and the 429 cooldown /
     * blackout state machine of the live price path.
     *
     * @return (utcEpochDay, price) pairs, or null when the id cannot be
     *         resolved (unknown symbol), the call failed, or the cooldown
     *         / blackout is active (transient - retry later).
     */
    fun getHistory(symbol: String, days: Int): List<Pair<Long, Double>>? =
        quotedHistory(PriceUnits.quotedAs(symbol) ?: symbol, days)?.map { (day, p) -> day to PriceUnits.toHeldUnit(symbol, p) }

    private fun quotedHistory(symbol: String, days: Int): List<Pair<Long, Double>>? {
        if (days < 1) return null
        if (cgThrottle.skipMs() > 0) {
            FileLog.d(TAG_CG, "CoinGecko cooldown/blackout active; skipping history for $symbol.")
            return null
        }
        val coinId = resolveCoinGeckoId(symbol) ?: return null
        return cgCall("History for $symbol (days=$days)", cgApi.marketChart(coinId, "eur", days)) { response ->
            // One point per UTC day: the day's last.
            chartPoints(response.body?.prices, ::closeDayOf).toMap().toList()
        }?.takeIf { points -> isTheCoin(symbol, coinId, points) }
    }

    /**
     * Catch-all source for the intraday refinement: one CoinGecko `market_chart` call over
     * an ABSOLUTE window [fromDay]..[toDay] (epoch days, inclusive) - the
     * public tier answers with minute points for short windows and hourly
     * points up to 90 d. [symbol] must resolve to a CoinGecko id; the
     * window is clamped so the span stays inside the API's 90-day limit.
     */
    fun getHistoryRawHours(symbol: String, fromDay: Long, toDay: Long): List<Pair<Long, Double>>? =
        quotedHistoryRawHours(PriceUnits.quotedAs(symbol) ?: symbol, fromDay, toDay)
            ?.map { (ts, p) -> ts to PriceUnits.toHeldUnit(symbol, p) }

    private fun quotedHistoryRawHours(symbol: String, fromDay: Long, toDay: Long): List<Pair<Long, Double>>? {
        if (fromDay >= toDay) return null
        if (cgThrottle.skipMs() > 0) {
            FileLog.d(TAG_CG, "CoinGecko cooldown/blackout active; skipping raw history for $symbol.")
            return null
        }
        val clampedFrom = maxOf(fromDay, toDay - 90)
        val coinId = resolveCoinGeckoId(symbol) ?: return null
        val range = cgApi.marketChartRange(coinId, "eur", clampedFrom * DAY_SECONDS, (toDay - 1) * DAY_SECONDS + 86_399L)
        return cgCall("Raw history for $symbol", range) { response ->
            chartPoints(response.body?.prices) { ts -> (ts / 1000L).toLong() }
            // Only a window up to now compares with today's reference price.
        }?.takeIf { points -> toDay < nowMs() / 86_400_000L - 7 || isTheCoin(symbol, coinId, points) }
    }

    /**
     * The logo URLs of [symbols] from one `coins/markets` call. Only symbols
     * whose CoinGecko id the price chain already resolved take part (the
     * logo belongs to the coin the value is computed from; no search is
     * spent on it). null = skipped (cooldown) or failed.
     */
    fun fetchLogoUrls(symbols: Collection<String>): Map<String, String>? {
        if (cgThrottle.skipMs() > 0) return null
        // Two tickers can be one coin (a renamed one): both take its logo.
        val idToSymbols = LinkedHashMap<String, MutableList<String>>()
        for (symbol in symbols) {
            if (noLivePrice(symbol)) continue
            val id = curatedId(symbol.uppercase()) ?: symbolToId[symbol] ?: continue
            idToSymbols.getOrPut(id) { ArrayList() }.add(symbol)
        }
        if (idToSymbols.isEmpty()) return emptyMap()
        return cgCall("Logo urls", cgApi.markets("eur", idToSymbols.keys.joinToString(","))) { response ->
            response.body.orEmpty().flatMap { row ->
                val image = row.image?.takeIf { it.startsWith("https://") } ?: return@flatMap emptyList()
                idToSymbols[row.id].orEmpty().map { it to image }
            }.toMap()
        }
    }

    /**
     * One CoinGecko `simple/price` call for a batch of symbols.
     *
     * @return a map from symbol to price with entries only for symbols whose
     *         id could be resolved and that came back in the response
     *         (0.0 = known id without a price); null if the call failed.
     */
    private fun fetchCoinGeckoBulk(symbols: List<String>, searchBudget: AtomicInt): Map<String, Double>? {
        if (cgThrottle.skipMs() > 0) {
            FileLog.d(TAG_CG, "CoinGecko cooldown/blackout active; skipping the bulk call.")
            return null
        }
        val idToSymbols = LinkedHashMap<String, MutableList<String>>()
        val epoch = WipeEpoch.current()
        for (symbol in symbols) {
            if (WipeEpoch.current() != epoch) return null
            val coinId = resolveCoinGeckoId(symbol, searchBudget) ?: continue // unresolved: no price
            idToSymbols.getOrPut(coinId) { ArrayList() }.add(symbol)
        }
        if (idToSymbols.isEmpty()) return null
        // An id search ran into the rate limit: another call now would only lengthen it.
        if (cgThrottle.skipMs() > 0) return null
        return cgCall("Bulk prices", cgApi.simplePrice(idToSymbols.keys.joinToString(","), "eur")) { response ->
            val json = response.body?.jsonObject
            val error = (json?.get("error") as? JsonPrimitive)?.contentOrNull
            if (error != null) {
                FileLog.w(TAG_CG, "CoinGecko bulk error: $error")
                return@cgCall null
            }
            val prices = LinkedHashMap<String, Double>()
            for ((coinId, tickers) in idToSymbols) {
                val price = (json?.get(coinId) as? JsonObject)?.get("eur")?.jsonPrimitive?.doubleOrNull
                if (price == null || !isUsableQuote(price)) continue
                for (symbol in tickers) prices[symbol] = judged(symbol, coinId, price) ?: 0.0
            }
            prices
        }
    }

    /**
     * One CoinGecko call: the key-free tier's spacing, the 429 escalation,
     * success noted only on a 2xx. [onOk] reads the 2xx reply; any other
     * reply or a network error answers null.
     */
    private inline fun <T, R> cgCall(label: String, call: ApiCall<T>, onOk: (ApiResponse<T>) -> R?): R? =
        try {
            cgThrottle.space()
            call.execute().let { response ->
                when (cgReply(response.code)) {
                    CgReply.RATE_LIMITED -> {
                        cgThrottle.note429()
                        null
                    }
                    CgReply.FAILED -> {
                        FileLog.w(TAG_CG, "$label failed: HTTP ${response.code}")
                        null
                    }
                    CgReply.OK -> {
                        cgThrottle.noteSuccess()
                        onOk(response)
                    }
                }
            }
        } catch (e: Exception) {
            FileLog.d(TAG_CG, "$label failed: $e")
            null
        }

    /** The usable (key, price) points of a `market_chart` reply, in order. */
    private fun chartPoints(prices: List<List<Double>>?, keyOf: (Double) -> Long): List<Pair<Long, Double>> =
        prices.orEmpty().mapNotNull { entry ->
            if (entry.size != 2 || !entry[0].isFinite() || !isUsableQuote(entry[1])) null else keyOf(entry[0]) to entry[1]
        }

    companion object {
        /** What a CoinGecko reply means for the rate-limit state and the id cache. */
        internal enum class CgReply { OK, RATE_LIMITED, FAILED }

        /**
         * The UTC day a `market_chart` point is the close of. Over more than 90
         * days the reply holds one point per day, stamped 00:00: the close of
         * the day that ends there. The running point keeps its own day.
         */
        internal fun closeDayOf(tsMs: Double): Long {
            val ms = tsMs.toLong()
            return if (ms % 86_400_000L == 0L) ms / 86_400_000L - 1 else ms / 86_400_000L
        }

        internal fun cgReply(code: Int): CgReply = when (code) {
            429 -> CgReply.RATE_LIMITED
            in 200..299 -> CgReply.OK
            else -> CgReply.FAILED
        }

        private const val TAG_CC = "CryptoCompare"

        /** `Type` of a reply over one of the key's rate limits. */
        private const val CC_RATE_LIMITED = 99

        /** The limit hit may be the monthly one: retry hourly, not per symbol. */
        private const val CC_RATE_LIMIT_COOLDOWN_MS = 3_600_000L
        private const val TAG_CG = "CoinGecko"

        /** Max ids per bulk `simple/price` call; larger lists are chunked. */
        private const val BULK_BATCH_SIZE = 30

        /** Max `/search` calls per bulk resolution; prevents a search storm. */
        private const val BULK_SEARCH_LIMIT = 5

        /** How long a "not in CoinGecko catalog" result is remembered. */
        private const val NEGATIVE_CACHE_TTL_MS = 24L * 3_600_000

        /**
         * A price an endpoint answered: a 0 from a live symbol is a provider
         * glitch or a dead listing, never a value - it would value the
         * holding at 0 €. The known-priceless symbols get their 0.0
         * explicitly, not through a reply.
         */
        internal fun isUsableQuote(price: Double): Boolean = price.isFinite() && price > 0.0

        /**
         * The EUR price in a CryptoCompare `data/price` reply: the price,
         * 0.0 when the reply says the market does not exist (an unknown
         * symbol), null for any other error reply (rate limit, auth) -
         * a transient failure must not read as "no value".
         */
        internal fun ccPriceOf(body: PriceApi.CcPriceResponse?): Double? = when {
            body == null -> null
            body.EUR != null -> body.EUR.takeIf(::isUsableQuote)
            body.Response == "Error" && body.Message?.contains("does not exist") == true -> 0.0
            else -> null
        }

        /**
         * Uppercase tickers whose CoinGecko search match is known to be wrong
         * (ambiguous tickers / non-crypto assets; cf. the comments in the
         * tester's StaticPrices.h). They get a 0.0 price instead of a value
         * from the wrong coin. The DEEP history chain must skip exactly this
         * list, too (its plain-ticker lookups would hit same-named different
         * coins — see the 2026-10-08 BOOST incident: 471 M tokens priced at
         * the wrong BOOST, a 764 k€ phantom position; CoinGecko lists no
         * Cronos BOOST). GODL: CoinGecko's only GODL is a Solana namesake
         * worth ~750x the held token. xVVS is not listed. AAX: CoinGecko's
         * only AAX is a tokenized Alcoa share. CAM (Camino), LAI (LayerAI),
         * GPT (QnA3) and NEIRO (Neiro Ethereum, 0xee2a…2637): CoinGecko lists
         * only other coins under these tickers, some too close in price for
         * the guard. NFT and CAT left
         * the list for curated ids ([CuratedCoinIds]), XAU for a gram price
         * from PAX Gold (PriceUnits).
         */
        internal val NO_LIVE_PRICE_SYMBOLS = setOf("XVVS", "BOOST", "GODL", "AAX", "CAM", "LAI", "GPT", "NEIRO")

        /**
         * How far a searched id's price may sit from the static reference
         * price before it counts as a namesake (GODL was ~750x off; a real
         * coin rarely drifts this far from the table).
         */
        internal const val NAMESAKE_FACTOR = 100.0
        private const val REJECTED_MARK = "#namesake"

        /**
         * How long a namesake rejection holds: long enough that a real
         * namesake costs one search a week, short enough that a coin which
         * truly moved past the factor is not held at the baseline for good.
         */
        internal const val REJECTION_TTL_MS = 7L * 24 * 3_600_000

        /** The clock of the rejection expiry; a seam for JVM tests. */
        internal var now: () -> Long = ::nowMs

        /** Uppercase symbols whose searched CoinGecko id priced as a namesake, with when. */
        private val rejectedSymbols = ConcurrentMap<String, Long>()

        /** The id-cache value of a rejection made at [at]. */
        internal fun rejectionMark(at: Long): String = "$REJECTED_MARK:$at"

        /**
         * When the rejection in id-cache [value] was made; null = expired
         * or not a rejection. A mark without a time (written before
         * rejections expired) is expired: dating it on load would restart
         * its week on every start that writes nothing back.
         */
        internal fun rejectedAt(value: String, now: Long): Long? {
            if (!value.startsWith(REJECTED_MARK)) return null
            val at = value.substringAfter(':', "").toLongOrNull() ?: return null
            return at.takeIf { now - it < REJECTION_TTL_MS }
        }

        /** Whether [upper] is a rejected namesake; an expired rejection is dropped here. */
        private fun isRejected(upper: String): Boolean {
            val at = rejectedSymbols[upper] ?: return false
            if (now() - at < REJECTION_TTL_MS) return true
            rejectedSymbols.remove(upper, at)
            return false
        }

        /** The static reference price of a symbol (0.0 = none); a seam for JVM tests. */
        internal val staticReference: (String) -> Double = { AssetValue.getInstance().staticReferencePrice(it) }

        /** Symbols CoinGecko's search did not find -> when it said so (persisted, asked again after the TTL). */
        internal val unknownSymbols = ConcurrentMap<String, Long>()

        /** CoinGecko's search did not find [symbol] (remembered for the negative-cache TTL). */
        fun isSearchMiss(symbol: String): Boolean =
            unknownSymbols[symbol]?.let { nowMs() - it < NEGATIVE_CACHE_TTL_MS } == true

        /** No live price by design: the hand-kept list or a rejected namesake (never a curated id). */
        fun noLivePrice(symbol: String): Boolean =
            symbol.uppercase().let { it in NO_LIVE_PRICE_SYMBOLS || (curatedId(it) == null && isRejected(it)) }

        /** Marks [upper] as a namesake: no live price, no history, its static price stands. */
        internal fun reject(upper: String) {
            rejectedSymbols[upper] = now()
        }

        /** Forgets the rejections ("Delete price caches"): the next price pass judges again. */
        fun forgetRejections() = rejectedSymbols.clear()

        /** Whether [live] is more than [NAMESAKE_FACTOR] away from a positive [reference]. */
        internal fun isNamesake(live: Double, reference: Double): Boolean =
            reference > 0.0 && live > 0.0 && (live / reference > NAMESAKE_FACTOR || reference / live > NAMESAKE_FACTOR)

        /** Whether [price] cannot be [symbol]'s: far from its static reference, and no curated coin. */
        internal fun isOtherCoin(symbol: String, price: Double): Boolean {
            val upper = symbol.uppercase()
            return curatedId(upper) == null && isNamesake(price, AssetValue.getInstance().staticReferencePrice(upper))
        }

        /** The curated CoinGecko id of [upper]; null = resolved by search. */
        internal fun curatedId(upper: String): String? = CuratedCoinIds.of(upper)
    }
}
