package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.App

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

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
class CryptoPricesCryptoCompare : BaseCryptoPrices() {
    /** Typed Retrofit endpoints (shared client keeps the old timeouts). */
    private val ccApi = PriceApi.cryptoCompare
    private val cgApi = PriceApi.coinGecko

    /**
     * Executes a Retrofit call, runs [block] on the response and releases
     * any unconsumed body afterwards. (Retrofit 3's `Response` is no longer
     * `Closeable`: a converted body has already drained its source, and any
     * error/early-exit path exposes the unconsumed stream as `errorBody()`.)
     */
    private inline fun <T, R> executeClosed(call: retrofit2.Call<T>, block: (retrofit2.Response<T>) -> R): R {
        val response = call.execute()
        return try {
            block(response)
        } finally {
            response.errorBody()?.close()
        }
    }

    private val ccKeyCircuit = KeyCircuit()
    private val symbolToId = ConcurrentHashMap<String, String>()
    private val unknownSymbols = ConcurrentHashMap<String, Long>() // symbol -> first-seen ts
    private var nextCoinGeckoCallMs = 0L
    @Volatile
    private var coinGeckoCooldownUntilMs = 0L
    @Volatile
    private var consecutive429 = 0

    /**
     * CoinGecko rate-limit state.
     *
     * Cooldowns are fast-fail gates, never sleeps: callers (often the
     * cpp-core thread) must not be pinned waiting out a rate limit, and a
     * throttled egress IP must not keep retrying 429s in the background
     * after the user has left the screen. The app's existing
     * "no internet -> probe every 5 s" recovery loop re-checks and the
     * next probe after the cooldown runs is a no-network fast-fail until
     * the cooldown is actually over.
     */
    @Volatile
    private var cgBlackoutUntilMs = 0L

    /** App-private `symbol_id_cache.json`; null when no context is available yet. */
    private val idCacheFile: File? by lazy {
        try {
            File(App.instance.filesDir, "symbol_id_cache.json")
        } catch (e: Exception) {
            FileLog.d(TAG_CG, "No app context yet; the id cache stays in memory only.")
            null
        }
    }

    init {
        loadIdCacheFile()
    }

    /**
     * Returns the remaining CoinGecko wait time in ms if any call must skip
     * the network right now (cooldown or blackout), else 0.
     */
    private fun coinGeckoSkipMs(): Long {
        val now = System.currentTimeMillis()
        val until = maxOf(coinGeckoCooldownUntilMs, cgBlackoutUntilMs)
        return (until - now).coerceAtLeast(0)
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
        val price = fetchCryptoCompare(quoted, cryptoCompareKey()) ?: fetchCoinGecko(quoted) ?: return null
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

    private fun quotedPricesBulk(symbols: List<String>): Map<String, Double> {
        if (symbols.isEmpty()) return emptyMap()
        // Pass 1: CryptoCompare, one call per symbol, while the circuit is closed.
        val prices = LinkedHashMap<String, Double>()
        val remaining = linkedSetOf<String>()
        val ccKey = cryptoCompareKey()
        for (symbol in symbols) {
            val ccPrice = fetchCryptoCompare(symbol, ccKey)
            if (ccPrice == null) remaining.add(symbol) else prices[symbol] = ccPrice
        }
        if (remaining.isEmpty()) return prices
        // Pass 2: everything left goes to one bulk CoinGecko call per batch;
        // the search budget covers the whole call, not just one batch.
        val searchBudget = AtomicInteger(BULK_SEARCH_LIMIT)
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
        val seenAt = unknownSymbols[symbol] ?: return false
        return System.currentTimeMillis() - seenAt < NEGATIVE_CACHE_TTL_MS
    }

    /** The effective CryptoCompare key ("" = keyless, also before the app context exists). */
    private fun cryptoCompareKey(): String =
        try {
            PriceApiKey.cryptoCompareKey(App.instance)
        } catch (e: Exception) {
            ""
        }

    private fun fetchCryptoCompare(symbol: String, apiKey: String): Double? {
        if (!ccKeyCircuit.isOpen(apiKey)) return null
        return try {
            executeClosed(ccApi.price(symbol, "EUR", apiKey.ifBlank { null })) { response ->
                if (KeyCircuit.isAuthRejection(response.code())) {
                    ccKeyCircuit.reject(apiKey)
                    if (apiKey.isBlank()) {
                        FileLog.w(TAG_CC, "CryptoCompare requires an API key now; falling back to CoinGecko.")
                    } else {
                        FileLog.w(TAG_CC, "CryptoCompare rejected the API key; falling back to CoinGecko.")
                    }
                    return null
                }
                ccPriceOf(response.body())
            }
        } catch (e: Exception) {
            FileLog.d(TAG_CC, "Failed to get price for $symbol from CryptoCompare: $e")
            null
        }
    }

    private fun fetchCoinGecko(symbol: String): Double? {
        val skip = coinGeckoSkipMs()
        if (skip > 0) {
            FileLog.d(TAG_CG, "CoinGecko cooldown/blackout active; skipping $symbol for now (${skip / 1000} s left).")
            return null
        }
        return try {
            spacing()
            // Unresolved: 0.0 only when the symbol is known to have no
            // price; a failed (rate-limited) search is a retry, not a zero.
            val coinId = resolveCoinGeckoId(symbol) ?: return if (isKnownPriceless(symbol)) 0.0 else null
            executeClosed(cgApi.simplePrice(coinId, "eur")) { response ->
                when (cgReply(response.code())) {
                    CgReply.RATE_LIMITED -> { noteCoinGecko429(); return null }
                    CgReply.FAILED -> { FileLog.d(TAG_CG, "Price call for $symbol failed: HTTP ${response.code()}"); return null }
                    CgReply.OK -> noteCoinGeckoSuccess()
                }
                val json = response.body()?.jsonObject
                val price = (json?.get(coinId) as? JsonObject)?.get("eur")?.jsonPrimitive?.doubleOrNull
                // A namesake answers 0.0 (no live price by design), not a retry.
                price?.takeIf(::isUsableQuote)?.let { judged(symbol, coinId, it) ?: 0.0 }
            }
        } catch (e: Exception) {
            FileLog.d(TAG_CG, "Failed to get price for $symbol from CoinGecko: $e")
            null
        }
    }

    /**
     * Resolves a ticker symbol to its CoinGecko id (map, disk cache, then one
     * search). [searchBudget] limits how many searches this resolution chain
     * may spend (bulk calls pass one, single lookups pass null = unlimited).
     */
    private fun resolveCoinGeckoId(symbol: String, searchBudget: AtomicInteger? = null): String? {
        val upper = symbol.uppercase()
        if (noLivePrice(upper)) {
            FileLog.d(TAG_CG, "No live price for $symbol (ambiguous ticker: NO_LIVE_PRICE_SYMBOLS or a rejected namesake).")
            return null
        }
        // A curated id beats an id cached by an earlier search.
        KEY_MAPPINGS[upper]?.let { id ->
            if (symbolToId[symbol] != id) rememberId(symbol, id)
            return id
        }
        symbolToId[symbol]?.let { return it }
        unknownSymbols[symbol]?.let { seenAt ->
            if (System.currentTimeMillis() - seenAt < NEGATIVE_CACHE_TTL_MS) return null
            unknownSymbols.remove(symbol) // stale; search again
        }
        if (searchBudget != null && searchBudget.decrementAndGet() < 0) {
            FileLog.d(TAG_CG, "Id search budget exhausted; not searching for $symbol")
            return null
        }
        return when (val result = searchCoinGeckoId(upper)) {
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
        if (KEY_MAPPINGS[upper] == coinId) return price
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

    private fun rememberId(symbol: String, id: String) {
        symbolToId[symbol] = id
        saveIdCacheFile()
    }

    private fun rememberUnknown(symbol: String) {
        unknownSymbols[symbol] = System.currentTimeMillis()
        FileLog.d(TAG_CG, "No CoinGecko id found for $symbol (remembered for ${NEGATIVE_CACHE_TTL_MS / 3_600_000} h)")
        saveIdCacheFile()
    }

    /** Loads the persisted symbol -> id cache (positive + still-fresh negative). */
    private fun loadIdCacheFile() {
        val file = idCacheFile ?: return
        if (!file.exists()) return
        try {
            val json = JSONObject(file.readText())
            for (key in json.keys()) {
                val value = json.optString(key, "")
                when {
                    value.isEmpty() -> {}

                    // A rejection saved before the symbol got a curated id no longer applies.
                    value.startsWith(REJECTED_MARK) -> if (curatedId(key.uppercase()) == null) {
                        rejectedAt(value, now())?.let { rejectedSymbols[key.uppercase()] = it }
                    }

                    value.startsWith("!") -> {
                        val seenAt = value.drop(1).toLongOrNull() ?: continue
                        if (System.currentTimeMillis() - seenAt < NEGATIVE_CACHE_TTL_MS) {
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

    /** Persists the symbol -> id cache (atomically: tmp file + rename). */
    private fun saveIdCacheFile() {
        val file = idCacheFile ?: return
        try {
            val json = JSONObject()
            symbolToId.forEach { (key, id) -> json.put(key, id) }
            unknownSymbols.forEach { (key, seenAt) -> json.put(key, "!$seenAt") }
            rejectedSymbols.forEach { (symbol, at) -> json.put(symbol, rejectionMark(at)) }
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.toString())
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) {
            FileLog.d(TAG_CG, "Failed to save the symbol id cache: $e")
        }
    }

    private fun searchCoinGeckoId(symbol: String): IdSearchResult {
        if (coinGeckoSkipMs() > 0) {
            FileLog.d(TAG_CG, "CoinGecko cooldown/blackout active; not searching for $symbol yet.")
            return IdSearchResult.TransientError
        }
        return try {
            spacing()
            executeClosed(cgApi.search(symbol)) { response ->
                when (cgReply(response.code())) {
                    CgReply.RATE_LIMITED -> { noteCoinGecko429(); return IdSearchResult.TransientError }
                    // Not an answer about the catalog: a retry, never a cached miss.
                    CgReply.FAILED -> { FileLog.d(TAG_CG, "Search for $symbol failed: HTTP ${response.code()}"); return IdSearchResult.TransientError }
                    CgReply.OK -> noteCoinGeckoSuccess()
                }
                val found = response.body()?.coins
                    ?.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }
                    ?.id
                    ?.ifEmpty { null }
                found?.let { IdSearchResult.Found(it) } ?: IdSearchResult.NotInCatalog
            }
        } catch (e: Exception) {
            FileLog.d(TAG_CG, "CoinGecko search failed for $symbol: $e")
            IdSearchResult.TransientError
        }
    }

    /**
     * True while the shared CoinGecko cooldown/blackout is active (callers
     * should stop queuing further requests and retry later, e.g. on the
     * next screen visit).
     */
    fun isCoinGeckoInCooldown(): Boolean = coinGeckoSkipMs() > 0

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
        if (coinGeckoSkipMs() > 0) {
            FileLog.d(TAG_CG, "CoinGecko cooldown/blackout active; skipping history for $symbol.")
            return null
        }
        return try {
            val coinId = resolveCoinGeckoId(symbol) ?: return null
            spacing()
            executeClosed(cgApi.marketChart(coinId, "eur", days)) { response ->
                when {
                    response.code() == 429 -> {
                        noteCoinGecko429()
                        null
                    }

                    response.isSuccessful -> {
                        noteCoinGeckoSuccess()
                        val byDay = LinkedHashMap<Long, Double>()
                        for (entry in response.body()?.prices.orEmpty()) {
                            if (entry.size != 2) continue
                            val ts = entry[0]
                            val price = entry[1]
                            if (!ts.isFinite() || !isUsableQuote(price)) continue
                            byDay[(ts / 86_400_000L).toLong()] = price
                        }
                        byDay.entries.map { it.key to it.value }
                    }

                    else -> {
                        FileLog.w(TAG_CG, "CoinGecko market_chart failed for $symbol (HTTP ${response.code()}, days=$days).")
                        null
                    }
                }
            }
        } catch (e: Exception) {
            FileLog.d(TAG_CG, "Failed to get history for $symbol: $e")
            null
        }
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
        if (coinGeckoSkipMs() > 0) {
            FileLog.d(TAG_CG, "CoinGecko cooldown/blackout active; skipping raw history for $symbol.")
            return null
        }
        val clampedFrom = maxOf(fromDay, toDay - 90)
        return try {
            val coinId = resolveCoinGeckoId(symbol) ?: return null
            spacing()
            executeClosed(cgApi.marketChartRange(coinId, "eur", clampedFrom * 86_400L, (toDay - 1) * 86_400L + 86_399L)) { response ->
                when {
                    response.code() == 429 -> {
                        noteCoinGecko429()
                        null
                    }

                    response.isSuccessful -> {
                        noteCoinGeckoSuccess()
                        val out = ArrayList<Pair<Long, Double>>()
                        for (entry in response.body()?.prices.orEmpty()) {
                            if (entry.size != 2) continue
                            val ts = entry[0]
                            val price = entry[1]
                            if (!ts.isFinite() || !isUsableQuote(price)) continue
                            out.add((ts / 1000L).toLong() to price)
                        }
                        out
                    }

                    else -> {
                        FileLog.w(TAG_CG, "CoinGecko market_chart (range) failed for $symbol (HTTP ${response.code()}).")
                        null
                    }
                }
            }
        } catch (e: Exception) {
            FileLog.d(TAG_CG, "Failed to get raw history for $symbol: $e")
            null
        }
    }

    /**
     * The logo URLs of [symbols] from one `coins/markets` call. Only symbols
     * whose CoinGecko id the price chain already resolved take part (the
     * logo belongs to the coin the value is computed from; no search is
     * spent on it). null = skipped (cooldown) or failed.
     */
    fun fetchLogoUrls(symbols: Collection<String>): Map<String, String>? {
        if (coinGeckoSkipMs() > 0) return null
        val idToSymbol = LinkedHashMap<String, String>()
        for (symbol in symbols) {
            if (noLivePrice(symbol)) continue
            val id = KEY_MAPPINGS[symbol.uppercase()] ?: symbolToId[symbol] ?: continue
            idToSymbol.putIfAbsent(id, symbol)
        }
        if (idToSymbol.isEmpty()) return emptyMap()
        return try {
            spacing()
            executeClosed(cgApi.markets("eur", idToSymbol.keys.joinToString(","))) { response ->
                if (response.code() == 429) {
                    noteCoinGecko429()
                    return null
                }
                if (!response.isSuccessful) return null
                noteCoinGeckoSuccess()
                response.body().orEmpty().mapNotNull { row ->
                    val symbol = idToSymbol[row.id] ?: return@mapNotNull null
                    row.image?.takeIf { it.startsWith("https://") }?.let { symbol to it }
                }.toMap()
            }
        } catch (e: Exception) {
            FileLog.d(TAG_CG, "Failed to get logo urls from CoinGecko: $e")
            null
        }
    }

    /**
     * One CoinGecko `simple/price` call for a batch of symbols.
     *
     * @return a map from symbol to price with entries only for symbols whose
     *         id could be resolved and that came back in the response
     *         (0.0 = known id without a price); null if the call failed.
     */
    private fun fetchCoinGeckoBulk(symbols: List<String>, searchBudget: AtomicInteger): Map<String, Double>? {
        if (coinGeckoSkipMs() > 0) {
            FileLog.d(TAG_CG, "CoinGecko cooldown/blackout active; skipping the bulk call.")
            return null
        }
        return try {
            spacing()
            val idToSymbol = LinkedHashMap<String, String>()
            val idList = StringBuilder()
            for (symbol in symbols) {
                val coinId = resolveCoinGeckoId(symbol, searchBudget) ?: continue // unresolved: no price
                idToSymbol.putIfAbsent(coinId, symbol)
                if (idList.isNotEmpty()) idList.append(',')
                idList.append(coinId)
            }
            if (idList.isEmpty()) return null
            executeClosed(cgApi.simplePrice(idList.toString(), "eur")) { response ->
                when (cgReply(response.code())) {
                    CgReply.RATE_LIMITED -> { noteCoinGecko429(); return null }
                    CgReply.FAILED -> { FileLog.d(TAG_CG, "Bulk price call failed: HTTP ${response.code()}"); return null }
                    CgReply.OK -> noteCoinGeckoSuccess()
                }
                val json = response.body()?.jsonObject
                val error = (json?.get("error") as? JsonPrimitive)?.contentOrNull
                if (error != null) {
                    FileLog.w(TAG_CG, "CoinGecko bulk error: $error")
                    return null
                }
                val prices = LinkedHashMap<String, Double>()
                for ((coinId, symbol) in idToSymbol) {
                    val price = (json?.get(coinId) as? JsonObject)?.get("eur")?.jsonPrimitive?.doubleOrNull
                    if (price != null && isUsableQuote(price)) prices[symbol] = judged(symbol, coinId, price) ?: 0.0
                }
                prices
            }
        } catch (e: Exception) {
            FileLog.d(TAG_CG, "Failed to get bulk prices from CoinGecko: $e")
            null
        }
    }

    /**
     * Escalating cooldown for CoinGecko rate limits: 45 s per consecutive 429,
     * capped at 5 min. Reset on the first 2xx response.
     */
    private fun noteCoinGecko429() {
        consecutive429++
        val cooldownMs = minOf(45_000L * consecutive429, 300_000L)
        coinGeckoCooldownUntilMs = System.currentTimeMillis() + cooldownMs
        if (consecutive429 >= BLACKOUT_AFTER_429S) {
            cgBlackoutUntilMs = System.currentTimeMillis() + BLACKOUT_MS
            FileLog.w(
                TAG_CG,
                "Rate limited (consecutive #$consecutive429); backing off for ${BLACKOUT_MS / 60_000} min instead of retrying."
            )
        } else {
            FileLog.w(TAG_CG, "Rate limited (consecutive #$consecutive429); cooling down ${cooldownMs / 1000} s.")
        }
    }

    private fun noteCoinGeckoSuccess() {
        if (consecutive429 > 0) FileLog.d(TAG_CG, "CoinGecko recovered after $consecutive429 rate limit(s).")
        if (cgBlackoutUntilMs != 0L) FileLog.d(TAG_CG, "CoinGecko blackout ended early.")
        consecutive429 = 0
        cgBlackoutUntilMs = 0L
    }

    /** Spacing for the key-free CoinGecko tier (~1 request/s). */
    private fun spacing() {
        val wait = nextCoinGeckoCallMs - System.currentTimeMillis()
        if (wait > 0) Thread.sleep(wait)
        nextCoinGeckoCallMs = System.currentTimeMillis() + 700L
    }

    companion object {
        /** What a CoinGecko reply means for the rate-limit state and the id cache. */
        internal enum class CgReply { OK, RATE_LIMITED, FAILED }

        internal fun cgReply(code: Int): CgReply = when (code) {
            429 -> CgReply.RATE_LIMITED
            in 200..299 -> CgReply.OK
            else -> CgReply.FAILED
        }

        private const val TAG_CC = "CryptoCompare"
        private const val TAG_CG = "CoinGecko"

        /** Max ids per bulk `simple/price` call; larger lists are chunked. */
        private const val BULK_BATCH_SIZE = 30

        /** Max `/search` calls per bulk resolution; prevents a search storm. */
        private const val BULK_SEARCH_LIMIT = 5

        /** How long a "not in CoinGecko catalog" result is remembered. */
        private const val NEGATIVE_CACHE_TTL_MS = 24L * 3_600_000

        /** After this many consecutive 429s, stop touching CoinGecko at all... */
        private const val BLACKOUT_AFTER_429S = 3

        /** ...for this long (mirrors the tester's "too many rate limits" abort). */
        private const val BLACKOUT_MS = 10L * 60_000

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
         * worth ~750x the held token. xVVS is not listed. NFT and CAT left
         * the list for curated ids (KEY_MAPPINGS), XAU for a gram price
         * from PAX Gold (PriceUnits).
         */
        internal val NO_LIVE_PRICE_SYMBOLS = setOf("XVVS", "BOOST", "GODL")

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
        internal var now: () -> Long = System::currentTimeMillis

        /** Uppercase symbols whose searched CoinGecko id priced as a namesake, with when. */
        private val rejectedSymbols = ConcurrentHashMap<String, Long>()

        /** The id-cache value of a rejection made at [at]. */
        internal fun rejectionMark(at: Long): String = "$REJECTED_MARK:$at"

        /**
         * When the rejection in id-cache [value] was made; null = expired
         * or not a rejection. A mark without a time (written before
         * rejections expired) counts from [now].
         */
        internal fun rejectedAt(value: String, now: Long): Long? {
            if (!value.startsWith(REJECTED_MARK)) return null
            val at = if (value == REJECTED_MARK) now else value.substringAfter(':', "").toLongOrNull() ?: return null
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
        internal var staticReference: (String) -> Double = { AssetValue.getInstance().staticReferencePrice(it) }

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
        private val KEY_MAPPINGS = mapOf(
            "BTC" to "bitcoin", "ETH" to "ethereum", "DOGE" to "dogecoin",
            "CRO" to "crypto-com-chain", "EUR" to "eur", "ETHW" to "ethereum-pow-iou",
            "LUNA2" to "terra-luna-2", "LUNC" to "terra-luna", "ALGO" to "algorand",
            "XRP" to "ripple", "SOL" to "solana", "BNB" to "binancecoin",
            "DOT" to "polkadot", "ADA" to "cardano", "LTC" to "litecoin",
            "TRX" to "tron", "SHIB" to "shiba-inu", "XMR" to "monero",
            "USDT" to "tether", "BCH" to "bitcoin-cash", "MATIC" to "polygon-ecosystem-token",
            "LINK" to "chainlink", "UNI" to "uniswap", "ATOM" to "cosmos",
            "AVAX" to "avalanche-2", "FIL" to "filecoin", "APT" to "aptos",
            "ARB" to "arbitrum", "OP" to "optimism", "SUI" to "sui",
            "PEPE" to "pepe", "WIF" to "dogwifcoin", "BONK" to "bonk",
            "CAKE" to "pancakeswap-token", "VET" to "vechain", "ICP" to "internet-computer",
            "ETC" to "ethereum-classic", "XLM" to "stellar", "NEAR" to "near",
            "FTM" to "fantom", "HBAR" to "hedera-hashgraph", "FLOW" to "flow",
            "IMX" to "immutable-x", "MANA" to "decentraland", "SAND" to "the-sandbox",
            "AAVE" to "aave", "GRT" to "the-graph", "ENJ" to "enjincoin",
            "CHZ" to "chiliz", "THETA" to "theta-token", "AXS" to "axie-infinity",
            "XTZ" to "tezos", "EGLD" to "elrond-erd-2", "ZEC" to "zcash",
            "DASH" to "dash", "RUNE" to "thorchain", "KSM" to "kusama",
            "CELO" to "celo", "MINA" to "mina-protocol", "ZIL" to "zilliqa",
            "WAVES" to "waves", "ROSE" to "oasis-network", "KLAY" to "klay-token",
            "ONE" to "harmony", "BAT" to "basic-attention-token",
            // Held small coins whose ticker CoinGecko shares with namesakes, each
            // checked against the user's exports and the coin list (2026-12-11).
            "VVS" to "vvs-finance", "AGENT" to "talos", "APP" to "rwax",
            "CAM" to "deep-live-cam", "HAPPY" to "happycat-2", "HIPPO" to "sudeng",
            "LAI" to "lead-ai", "MRSOON" to "tonstation", "OOB" to "oobit-2",
            "RVV" to "astra-nova", "SDM" to "shieldeum", "SQD" to "subsquid",
            "NFT" to "apenft", "CAT" to "simon-s-cat", "FOMO" to "fomo-3",
            // One troy ounce of gold: the quote behind XAU (grams, PriceUnits).
            "PAXG" to "pax-gold",
        )

        /** The curated CoinGecko id of [upper]; null = resolved by search. */
        internal fun curatedId(upper: String): String? = KEY_MAPPINGS[upper]
    }
}

/**
 * The auth circuit of a keyed API: once the service rejects a key, calls
 * with that key are skipped; a different key (the user entered a new one,
 * or removed it) reopens the circuit. Remembering the KEY rather than a
 * plain "broken" flag keeps a fresh key from being wedged for the session.
 */
internal class KeyCircuit {
    @Volatile
    private var rejectedKey: String? = null

    fun isOpen(key: String): Boolean = key != rejectedKey

    fun reject(key: String) {
        rejectedKey = key
    }

    companion object {
        fun isAuthRejection(code: Int): Boolean = code == 401 || code == 403
    }
}
