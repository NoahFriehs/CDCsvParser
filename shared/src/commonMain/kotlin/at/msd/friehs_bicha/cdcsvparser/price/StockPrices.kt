package at.msd.friehs_bicha.cdcsvparser.price

import kotlinx.datetime.TimeZoneContext
import at.msd.friehs_bicha.cdcsvparser.app.Instrument
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.DAY_SECONDS
import at.msd.friehs_bicha.cdcsvparser.util.FileUtil
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import at.msd.friehs_bicha.cdcsvparser.util.readText
import at.msd.friehs_bicha.cdcsvparser.util.sortedByKey
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import kotlin.concurrent.Volatile
import kotlin.time.Instant
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** One parsed Yahoo chart reply: the quote currency, the live price and the daily closes. */
data class YahooChart(
    val currency: String,
    val price: Double,
    /** (epoch day at the exchange, close) ascending, in [currency]. */
    val closes: List<Pair<Long, Double>>,
    /** Split day -> new shares per old one; [closes] are divided by the later ones. */
    val splits: Map<Long, Double> = emptyMap(),
)

/**
 * The pure half of the stock pricing (JVM-tested): the Yahoo chart reply
 * parser and the EUR conversion.
 */
object StockPriceMath {

    /**
     * Parses a `v8/finance/chart` reply. null = no usable result (an error
     * object, no price, or a malformed body). Null closes (halted days)
     * are skipped; two timestamps on the same day keep the later. A bar is
     * stamped with its session's start, so its day is the EXCHANGE's: the
     * rate bars start at London midnight, 23:00 UTC of the day before in summer.
     */
    fun parseChart(json: JsonElement): YahooChart? = runCatching {
        val result = json.jsonObject["chart"]!!.jsonObject["result"]!!.jsonArray.first().jsonObject
        val meta = result["meta"]!!.jsonObject
        val currency = meta["currency"]!!.jsonPrimitive.content
        val price = meta["regularMarketPrice"]!!.jsonPrimitive.double
        val zone = meta["exchangeTimezoneName"]?.jsonPrimitive?.contentOrNull
            ?.let { TimeZoneContext.System.getOrNull(it) } ?: TimeZone.UTC
        fun dayOf(stamp: Long): Long = Instant.fromEpochSeconds(stamp).toLocalDateTime(zone).date.toEpochDays()
        val stamps = result["timestamp"]?.jsonArray?.map { it.jsonPrimitive.long } ?: emptyList()
        val closes = result["indicators"]?.jsonObject?.get("quote")?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("close")?.jsonArray?.map { it.jsonPrimitive.doubleOrNull }
            ?: emptyList()
        val byDay = HashMap<Long, Double>()
        for (i in 0 until minOf(stamps.size, closes.size)) {
            val close = closes[i] ?: continue
            if (close.isFinite() && close > 0.0) byDay[dayOf(stamps[i])] = close
        }
        if (!price.isFinite() || price <= 0.0 || currency.isEmpty()) return null
        val splits = HashMap<Long, Double>()
        for (split in result["events"]?.jsonObject?.get("splits")?.jsonObject?.values.orEmpty()) {
            val o = split.jsonObject
            val day = o["date"]?.jsonPrimitive?.doubleOrNull?.toLong()?.let(::dayOf) ?: continue
            val ratio = (o["numerator"]?.jsonPrimitive?.doubleOrNull ?: continue) / (o["denominator"]?.jsonPrimitive?.doubleOrNull ?: continue)
            if (ratio.isFinite() && ratio > 0.0) splits[day] = ratio
        }
        YahooChart(currency, price, byDay.sortedByKey().map { it.key to it.value }, splits)
    }.getOrNull()

    /** [closes] as they were quoted on their day: Yahoo divides a close by every later split. */
    fun asQuoted(closes: List<Pair<Long, Double>>, splits: Map<Long, Double>): List<Pair<Long, Double>> =
        if (splits.isEmpty()) closes else closes.map { (day, close) -> day to close * laterSplits(day, splits) }

    /** [quoted] closes made comparable over their [splits]: the reverse of [asQuoted]. */
    fun splitAdjusted(quoted: List<Pair<Long, Double>>, splits: Map<Long, Double>): List<Pair<Long, Double>> =
        if (splits.isEmpty()) quoted else quoted.map { (day, close) -> day to close / laterSplits(day, splits) }

    private fun laterSplits(day: Long, splits: Map<Long, Double>): Double =
        splits.entries.fold(1.0) { ratio, (splitDay, r) -> if (splitDay > day) ratio * r else ratio }

    /**
     * Minor-unit quote currencies → (ISO currency, factor): London quotes
     * in pence ("GBp"/"GBX"), Johannesburg in cents ("ZAc"), Tel Aviv in
     * agorot ("ILA"). Everything else is taken as-is.
     */
    fun normalizeCurrency(code: String): Pair<String, Double> = when (code) {
        "GBp", "GBX" -> "GBP" to 0.01
        "ZAc" -> "ZAR" to 0.01
        "ILA" -> "ILS" to 0.01
        else -> code.uppercase() to 1.0
    }

    /**
     * Converts [closes] (quote currency × [unit]) to EUR day by day with
     * [fx] (EUR per one unit of the currency, ascending; null = already
     * EUR): each day uses the rate valid then — the last rate at or before
     * it, the first rate before the rate history starts. Without any rate
     * nothing can be converted (empty).
     */
    fun toEur(
        closes: List<Pair<Long, Double>>,
        unit: Double,
        fx: List<Pair<Long, Double>>?,
    ): List<Pair<Long, Double>> {
        if (fx == null) return closes.map { it.first to it.second * unit }
        if (fx.isEmpty()) return emptyList()
        val rates = at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.PriceSeries(fx)
        return closes.mapNotNull { (day, close) ->
            rates.priceAt(day)?.let { day to close * unit * it }
        }
    }

    /** Yahoo exchange codes of EUR venues, in order of preference (Xetra first). */
    private val EUR_EXCHANGES = listOf("GER", "FRA", "MIL", "PAR", "AMS", "BRU", "VIE", "MCE", "STU", "MUN", "HAM", "DUS", "BER", "HAN")
    private val SEARCH_TYPES = setOf("ETF", "EQUITY", "MUTUALFUND")
    private val ISIN = Regex("[A-Z]{2}[A-Z0-9]{9}[0-9]")

    /**
     * The Yahoo symbol a bare ticker trades under, from a `v1/finance/search`
     * reply: only listings of the same base ([bare] itself or `[bare].<venue>`)
     * of a stock / ETF / fund count — a search also returns look-alikes
     * (WEBN → WEBNF, a different company). An ISIN (a Trade Republic
     * position) matches every listing: a search by ISIN returns that
     * instrument's venues under their own tickers (LU0380865021 → XESC.DE),
     * often with no `<ISIN>.<venue>` listing at all. A traded share / ETF
     * line wins over a fund line (a fund line such as `<ISIN>.SG` often has a
     * price but no daily closes, so no chart); within each, a EUR venue wins
     * (Xetra first), else the first listing. null = no listing of that base.
     */
    fun yahooSymbolFor(json: JsonElement, bare: String): String? = yahooSymbolsFor(json, bare).firstOrNull()

    /** Every listing of a search reply that is [bare], the best first: traded lines before fund lines, EUR exchanges first. */
    fun yahooSymbolsFor(json: JsonElement, bare: String): List<String> = runCatching {
        val byIsin = ISIN.matches(bare)
        val listings = json.jsonObject["quotes"]!!.jsonArray.mapNotNull { q ->
            val o = q.jsonObject
            val symbol = o["symbol"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val type = o["quoteType"]?.jsonPrimitive?.contentOrNull
            val sameBase = byIsin || symbol.equals(bare, ignoreCase = true) ||
                symbol.substringBefore('.').equals(bare, ignoreCase = true) && symbol.contains('.')
            if (!sameBase || type !in SEARCH_TYPES) return@mapNotNull null
            Triple(symbol, o["exchange"]?.jsonPrimitive?.contentOrNull, type)
        }
        val (traded, funds) = listings.partition { it.third != "MUTUALFUND" }
        fun ranked(from: List<Triple<String, String?, String?>>) =
            from.sortedBy { l -> EUR_EXCHANGES.indexOf(l.second).let { if (it < 0) EUR_EXCHANGES.size else it } }.map { it.first }
        (ranked(traded) + ranked(funds)).distinct()
    }.getOrElse { emptyList() }

    /** The onvista search term for a Yahoo ticker: the base without the exchange suffix. */
    fun onvistaSearchTerm(ticker: String): String = ticker.substringBefore('.')

    /** (snapshot path kind, ISIN) of the stock / ETF hits of an onvista search, in order. */
    fun onvistaCandidates(json: JsonElement): List<Pair<String, String>> = runCatching {
        json.jsonObject["list"]!!.jsonArray.mapNotNull { hit ->
            val o = hit.jsonObject
            val kind = when (o["entityType"]?.jsonPrimitive?.contentOrNull) {
                "STOCK" -> "stocks"
                "FUND" -> "funds"
                else -> null
            }
            val isin = o["isin"]?.jsonPrimitive?.contentOrNull
            if (kind != null && !isin.isNullOrEmpty()) kind to isin else null
        }
    }.getOrElse { emptyList() }

    /** Venues in order of preference for the EUR quote (else any EUR venue). */
    private val EUR_VENUES = listOf("Xetra", "Tradegate BSX")

    /** The EUR price of an onvista snapshot: a preferred venue, else any EUR quote; null = none. */
    fun onvistaEurQuote(json: JsonElement): Double? = runCatching {
        val root = json.jsonObject
        val quotes = (root["quoteList"]?.jsonObject?.get("list")?.jsonArray.orEmpty() +
            listOfNotNull(root["quote"]))
            .map { it.jsonObject }
            .filter { it["isoCurrency"]?.jsonPrimitive?.contentOrNull == "EUR" }
            .mapNotNull { q ->
                val last = q["last"]?.jsonPrimitive?.doubleOrNull
                    ?.takeIf { it.isFinite() && it > 0.0 } ?: return@mapNotNull null
                val venue = q["market"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                venue to last
            }
        val preferred = EUR_VENUES.firstNotNullOfOrNull { v -> quotes.firstOrNull { it.first == v } }
        (preferred ?: quotes.firstOrNull())?.second
    }.getOrNull()

    /**
     * A fallback price is only trusted near the last known one: a search
     * hit can be a different instrument, and a wrong value is worse than
     * a stale one.
     */
    fun plausible(price: Double, reference: Double): Boolean =
        reference > 0.0 && price in reference * 0.75..reference * 1.25
}

/**
 * The stock / ETF price cache: the current EUR price and the full daily
 * EUR history per ticker, from Yahoo's keyless chart endpoint; while Yahoo
 * fails, onvista refreshes the current price of tickers Yahoo priced
 * before (history stays Yahoo-only). Persisted
 * as JSON in `files/stock_prices.json`; a refetch MERGES into the stored
 * history (nothing is ever pruned). Network only via [refreshSync] (call
 * off the main and cpp-core threads); a 429 or network failure sets a
 * cooldown so the following passes fast-fail.
 */
object StockPriceStore {
    private const val TAG = "StockPrices"
    /** A quote younger than this is not refetched. */
    private const val TTL_SECONDS = 15 * 60L
    /** The re-fetch overlap: the last days settle (late closes). */
    private const val OVERLAP_DAYS = 7L
    private const val COOLDOWN_MS = 15 * 60_000L

    @Serializable
    data class Entry(
        val currentEur: Double,
        val fetchedAtSec: Long,
        /** UTC epoch day → EUR close as quoted that day (a later split changes nothing). */
        val daily: Map<Long, Double> = emptyMap(),
        /** The current price is onvista's fallback (Yahoo was unavailable), not a Yahoo quote. */
        val estimated: Boolean = false,
        /** Split day → new shares per old one. */
        val splits: Map<Long, Double> = emptyMap(),
        /**
         * [daily] is as quoted (not divided by a later split) and filed under the exchange's day;
         * false = stored by a build that did not do both, so the history is read again once.
         */
        val exchangeDays: Boolean = false,
    )

    @Serializable
    private data class FileModel(
        val stocks: Map<String, Entry> = emptyMap(),
        /** Currency → EUR per unit (the `<CUR>EUR=X` chart). */
        val fx: Map<String, Entry> = emptyMap(),
        /** Entered ticker → the Yahoo symbol it resolved to (WEBN → WEBN.DE). */
        val resolved: Map<String, String> = emptyMap(),
    )

    private val json = Json { ignoreUnknownKeys = true }

    /** Now, epoch ms; a test moves it. */
    internal var clock: () -> Long = ::nowMs

    /** The endpoints; a test sets its own. */
    internal var yahoo: PriceApi.YahooApi = PriceApi.yahoo
    internal var onvista: PriceApi.OnvistaApi = PriceApi.onvista
    private val lock = SynchronizedObject()
    /** Serializes whole passes (the worker and a resume can overlap): no lost merge. */
    private val passLock = SynchronizedObject()
    private var model: FileModel? = null
    /** Bumped by [clear]: a pass that started before it must not write its old model back. */
    private var generation = 0
    @Volatile private var cooldownUntilMs = 0L

    /** Moves with every stored quote or rate and every [clear]; a post remembers the one it was priced with. */
    @Volatile var contentGeneration = 0L
        private set

    private val _version = MutableStateFlow(0L)

    /**
     * Bumped when new prices are ready to read - after [refreshSync] the
     * caller pushes them into the core first, then calls [publish], so a
     * screen that re-reads on the bump sees the core already priced.
     */
    val version: StateFlow<Long> = _version

    /** Tells the observers that new prices are in place (see [version]). */
    fun publish() {
        _version.value++
    }

    private val file: Path
        get() = Path(AppDirs.filesDir, "stock_prices.json")

    private fun loaded(): FileModel = synchronized(lock) {
        model ?: runCatching { json.decodeFromString<FileModel>(file.readText()) }
            .getOrElse { FileModel() }
            .also { model = it }
    }

    /** The current EUR price per ticker (any age; empty before the first pass). */
    fun currentPrices(): Map<String, Double> = loaded().stocks.mapValues { it.value.currentEur }

    /** [currentPrices] with the time of each fetch. */
    fun currentQuotes(): Map<String, HeldQuote> =
        loaded().stocks.mapValues { (_, e) -> HeldQuote(e.currentEur, e.fetchedAtSec * 1000, HeldQuote.Source.LIVE) }

    /** When the rate of [currency] was fetched; null = none stored. */
    fun fxFetchedMs(currency: String): Long? = runCatching { loaded().fx[currency]?.let { it.fetchedAtSec * 1000 } }.getOrNull()

    /** True when [symbol]'s current price is onvista's fallback, not a Yahoo quote. */
    fun isEstimated(symbol: String): Boolean = loaded().stocks[symbol]?.estimated == true

    /**
     * The daily EUR closes per ticker as quoted on their day, ascending: the
     * price of one share held then. For positions valued by their quantity.
     */
    fun quotedHistory(): Map<String, List<Pair<Long, Double>>> =
        loaded().stocks.mapValues { (_, e) -> e.daily.entries.sortedBy { it.key }.map { it.key to it.value } }

    /** One ticker's closes, comparable over its splits (a benchmark's course); null = none stored. */
    fun comparableHistory(symbol: String): List<Pair<Long, Double>>? {
        val entry = loaded().stocks[symbol] ?: return null
        return StockPriceMath.splitAdjusted(entry.daily.entries.sortedBy { it.key }.map { it.key to it.value }, entry.splits)
    }

    /**
     * EUR per one unit of [currency] (the `<CUR>EUR=X` chart): the current
     * rate and the daily history, ascending; null = never fetched.
     */
    fun fxRate(currency: String): Pair<Double, List<Pair<Long, Double>>>? =
        loaded().fx[currency]?.let { e -> e.currentEur to e.daily.entries.sortedBy { it.key }.map { it.key to it.value } }

    /** Every cached currency's daily EUR history (UTC epoch day → EUR per unit). */
    fun fxTables(): Map<String, Map<Long, Double>> = loaded().fx.mapValues { it.value.daily }

    /** Refreshes the [currency] rate when older than the TTL. Blocking network; true = it changed. */
    fun refreshFxSync(currency: String): Boolean = synchronized(passLock) {
        if (clock() < cooldownUntilMs) return false
        val startGeneration = synchronized(lock) { generation }
        val current = loaded()
        val old = current.fx[currency]
        val fx = fxEntry(current, currency, clock() / 1000) ?: return false
        if (fx === old) return false
        val next = current.copy(fx = current.fx + (currency to fx))
        store(next, startGeneration)
    }

    /** Every stored entry through [edit], as a later app start would find it. */
    internal fun rewriteForTest(edit: (Entry) -> Entry) = synchronized(lock) {
        model = loaded().let { m -> m.copy(stocks = m.stocks.mapValues { edit(it.value) }, fx = m.fx.mapValues { edit(it.value) }) }
    }

    /** Drops every stored price (the settings cache-delete and the full wipe). */
    /** Other files lie in the app's folder now: the next read takes the stored quotes from there. */
    fun reread() {
        synchronized(lock) {
            generation++
            contentGeneration++
            model = null
            unknownUntilMs.clear()
        }
        _version.value++
    }

    fun clear() {
        synchronized(lock) {
            generation++
            contentGeneration++
            model = FileModel()
            file.delete()
            unknownUntilMs.clear()
        }
        _version.value++
    }

    /** Installs + writes [next] unless [clear] ran since [startGeneration]; true = stored. */
    private fun store(next: FileModel, startGeneration: Int): Boolean = synchronized(lock) {
        if (generation != startGeneration) {
            FileLog.d(TAG, "The price cache was cleared during the pass; its result is dropped")
            return false
        }
        model = next
        contentGeneration++
        runCatching { file.writeAtomic(json.encodeToString(FileModel.serializer(), next)) }
            .onFailure { FileLog.e(TAG, "Writing the stock price cache failed: $it") }
        true
    }

    /**
     * Refreshes the quotes of [symbols] that are older than the TTL.
     * Blocking network. Returns true when anything changed (the caller
     * then pushes and [publish]es).
     */
    fun refreshSync(symbols: Collection<String>): Boolean = synchronized(passLock) {
        refreshLocked(symbols)
    }

    private fun refreshLocked(symbols: Collection<String>): Boolean {
        if (symbols.isEmpty()) return false
        val nowSec = clock() / 1000
        val startGeneration = synchronized(lock) { generation }
        var current = loaded()
        var changed = false
        for (symbol in symbols.distinct()) {
            val old = current.stocks[symbol]
            if (old != null && nowSec - old.fetchedAtSec < TTL_SECONDS) continue
            if (old == null && clock() < synchronized(lock) { unknownUntilMs[symbol] ?: 0L }) continue
            // A Yahoo throttle or network failure skips Yahoo for the rest
            // of the pass; the fallback still refreshes the current price.
            val yahooCooling = clock() < cooldownUntilMs
            val listing = current.resolved[symbol] ?: symbol
            val answer = if (yahooCooling) Fetched(null) else fetch(listing, period1(old, nowSec), nowSec)
            var chart = answer.chart
            // Until the search, or the listing it finds, fails to answer: an ISIN is always unknown to the chart.
            var nobodyHasIt = answer.unknown
            // A ticker entered without its venue (WEBN for Xetra's WEBN.DE)
            // is unknown to the chart endpoint: resolve it by search. So is a
            // listing Yahoo renamed or dropped: its ISIN lives on under another.
            if (chart == null && (answer.unknown || old == null && symbol !in current.resolved) && !symbol.contains('.') &&
                clock() >= cooldownUntilMs
            ) {
                val found = listings(symbol)
                if (found == null) nobodyHasIt = false
                val yahooSymbol = found?.firstOrNull()
                if (yahooSymbol != null && yahooSymbol != listing) {
                    val other = fetch(yahooSymbol, 0L, nowSec)
                    chart = other.chart
                    nobodyHasIt = other.unknown
                    if (chart != null) {
                        current = current.copy(resolved = current.resolved + (symbol to yahooSymbol))
                        FileLog.d(TAG, "$symbol resolved to $yahooSymbol")
                    }
                }
            }
            // A pick without daily closes (a fund line) cannot draw a chart:
            // an ISIN looks once per pass for a listing that has them.
            if (chart != null && chart.closes.isEmpty() && Securities.isIsin(symbol) &&
                clock() >= cooldownUntilMs
            ) {
                val tried = current.resolved[symbol] ?: symbol
                for (better in listings(symbol).orEmpty().filter { it != tried }.take(MAX_OTHER_LISTINGS)) {
                    val alt = fetch(better, 0L, nowSec).chart ?: continue
                    if (alt.closes.isEmpty()) continue
                    chart = alt
                    current = current.copy(resolved = current.resolved + (symbol to better))
                    FileLog.d(TAG, "$symbol re-resolved to $better (daily closes)")
                    break
                }
            }
            if (chart == null) {
                if (old == null) {
                    // Asked with every price publish otherwise. A failure is no answer: it is asked again sooner.
                    val answered = nobodyHasIt && clock() >= cooldownUntilMs
                    val until = clock() + if (answered) UNKNOWN_MS else COOLDOWN_MS
                    synchronized(lock) { if (generation == startGeneration) unknownUntilMs[symbol] = until }
                    continue
                }
                val eur = fallbackEur(symbol, old.currentEur)
                if (eur == null) {
                    // Nobody quotes the listing any more: its last price is shown as the estimate it is.
                    if (answer.unknown && !old.estimated) {
                        current = current.copy(stocks = current.stocks + (symbol to old.copy(estimated = true)))
                        changed = true
                    }
                    continue
                }
                current = current.copy(stocks = current.stocks + (symbol to old.copy(currentEur = eur, fetchedAtSec = nowSec, estimated = true)))
                changed = true
                FileLog.d(TAG, "$symbol: Yahoo unavailable, onvista -> $eur EUR")
                continue
            }
            val (currency, unit) = StockPriceMath.normalizeCurrency(chart.currency)
            val fxRate: Double
            val fxDaily: List<Pair<Long, Double>>?
            if (currency == "EUR") {
                fxRate = 1.0
                fxDaily = null
            } else {
                val fx = fxEntry(current, currency, nowSec) ?: continue
                current = current.copy(fx = current.fx + (currency to fx))
                fxRate = fx.currentEur
                fxDaily = fx.daily.entries.sortedBy { it.key }.map { it.key to it.value }
            }
            val eur = StockPriceMath.toEur(StockPriceMath.asQuoted(chart.closes, chart.splits), unit, fxDaily)
            val kept = old?.takeIf { it.exchangeDays || eur.isEmpty() }
            val entry = Entry(
                currentEur = chart.price * unit * fxRate,
                fetchedAtSec = nowSec,
                daily = kept?.daily.orEmpty() + eur,
                splits = kept?.splits.orEmpty() + chart.splits,
                exchangeDays = eur.isNotEmpty() || old?.exchangeDays == true,
            )
            current = current.copy(stocks = current.stocks + (symbol to entry))
            changed = true
            FileLog.d(TAG, "$symbol: ${chart.currency} ${chart.price} -> ${entry.currentEur} EUR, ${entry.daily.size} days")
        }
        return changed && store(current, startGeneration)
    }

    /** Ticker → the onvista (kind, ISIN) that passed the plausibility check once. */
    private val onvistaIds = HashMap<String, Pair<String, String>>()

    /** Symbol without any price -> until when it is not asked for again ([lock]). */
    private val unknownUntilMs = HashMap<String, Long>()
    private const val UNKNOWN_MS = 24 * 60 * 60 * 1000L
    @Volatile private var onvistaCooldownUntilMs = 0L

    /**
     * The current EUR price from onvista for a ticker Yahoo priced before
     * ([reference] = that price): the first stock / ETF hit whose EUR quote
     * is [StockPriceMath.plausible]. null = no trusted price.
     */
    /** One request each per pass, for an ISIN without a chart. */
    private const val MAX_OTHER_LISTINGS = 3

    private fun fallbackEur(symbol: String, reference: Double): Double? {
        if (clock() < onvistaCooldownUntilMs) return null
        return try {
            val known = onvistaIds[symbol]
            val candidates = if (known != null) {
                listOf(known)
            } else {
                bodyOf(onvista.search(StockPriceMath.onvistaSearchTerm(symbol)))
                    ?.let { StockPriceMath.onvistaCandidates(it) }.orEmpty().take(3)
            }
            candidates.firstNotNullOfOrNull { id ->
                val quote = bodyOf(onvista.snapshot(id.first, id.second))
                    ?.let { StockPriceMath.onvistaEurQuote(it) }
                quote?.takeIf { StockPriceMath.plausible(it, reference) }
                    ?.also { onvistaIds[symbol] = id }
            }.also { if (it == null) FileLog.w(TAG, "$symbol: no plausible onvista quote") }
        } catch (e: Exception) {
            onvistaCooldownUntilMs = clock() + COOLDOWN_MS
            FileLog.w(TAG, "$symbol: onvista fetch failed: $e")
            null
        }
    }

    /** Yahoo's securities for a typed name, ticker or ISIN; null = no answer. Blocking network. */
    fun search(query: String): List<Instrument>? = if (clock() < cooldownUntilMs) null else try {
        bodyOf(yahoo.search(query))?.let { InstrumentSearch.securities(it) }.orEmpty()
    } catch (e: Exception) {
        FileLog.w(TAG, "Yahoo search failed: $e")
        null
    }

    /** The Yahoo listings of [symbol], the best first; empty = none, null = the search did not answer. */
    private fun listings(symbol: String): List<String>? = try {
        bodyOf(yahoo.search(symbol))?.let { StockPriceMath.yahooSymbolsFor(it, symbol) }
            .also { if (it.isNullOrEmpty()) FileLog.w(TAG, "$symbol: no Yahoo listing found") }
    } catch (e: Exception) {
        cooldownUntilMs = clock() + COOLDOWN_MS
        FileLog.w(TAG, "$symbol: Yahoo search failed: $e")
        null
    }

    /**
     * The body of a 200 reply, else null. A
     * throttle or server error throws instead: the caller's failure path
     * arms its cooldown, where a plain "no answer" would retry every pass.
     */
    private fun bodyOf(call: ApiCall<JsonElement>): JsonElement? {
        val response = call.execute()
        val code = response.code
        if (code == 429 || code >= 500) throw IOException("HTTP $code")
        return if (code == 200) response.body else null
    }

    /** The FX entry for [currency], refetched when older than the TTL; null = unavailable. */
    private fun fxEntry(model: FileModel, currency: String, nowSec: Long): Entry? {
        val old = model.fx[currency]
        if (old != null && nowSec - old.fetchedAtSec < TTL_SECONDS) return old
        val chart = fetch("${currency}EUR=X", period1(old, nowSec), nowSec).chart ?: return old
        return Entry(chart.price, nowSec, old?.takeIf { it.exchangeDays }?.daily.orEmpty() + chart.closes, exchangeDays = true)
    }

    /** Full history on the first fetch, else the last stored days again. */
    private fun period1(old: Entry?, nowSec: Long): Long {
        val lastDay = old?.takeIf { it.exchangeDays }?.daily?.keys?.maxOrNull() ?: return 0L
        return ((lastDay - OVERLAP_DAYS) * DAY_SECONDS).coerceIn(0L, nowSec)
    }

    /** A chart request's outcome; [unknown] = Yahoo has no such symbol (no throttle, no outage). */
    private class Fetched(val chart: YahooChart?, val unknown: Boolean = false)

    private fun fetch(symbol: String, period1: Long, period2: Long): Fetched {
        var unknown = false
        val chart = try {
            val response = yahoo.chart(symbol, period1, period2).execute()
            when (response.code) {
                200 -> response.body?.let { StockPriceMath.parseChart(it) }
                    .also { if (it == null) FileLog.w(TAG, "$symbol: unusable chart reply") }
                429 -> {
                    cooldownUntilMs = clock() + COOLDOWN_MS
                    FileLog.w(TAG, "Yahoo throttled (HTTP 429); stock prices cool down.")
                    null
                }
                else -> {
                    unknown = response.code == 404
                    FileLog.w(TAG, "$symbol: no quote (HTTP ${response.code})")
                    null
                }
            }
        } catch (e: Exception) {
            cooldownUntilMs = clock() + COOLDOWN_MS
            FileLog.w(TAG, "$symbol: Yahoo fetch failed: $e")
            null
        }
        return Fetched(chart, unknown)
    }
}
