package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.BuildConfig
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * Typed clients for the price APIs: one endpoint per function, each an
 * [ApiCall] the caller executes on its own (background) thread.
 *
 * - CryptoCompare `data/price?fsym=..&tsyms=EUR` (keyless public tier; the
 *   free endpoint now 401s, which the circuit breaker in
 *   [CryptoPricesCryptoCompare] turns into a CoinGecko fallback).
 * - CoinGecko `simple/price` (bulk, ids as a comma list) + `search`
 *   (symbol -> id resolution).
 *
 * One shared [KeyedHttp] carries the timeouts (10 s connect, 15 s per
 * read / write, 30 s per call).
 */
object PriceApi {
    private const val CC_BASE = "https://min-api.cryptocompare.com/data/"
    private const val CD_BASE = "https://data-api.coindesk.com/"
    private const val CG_BASE = "https://api.coingecko.com/api/v3/"
    private const val BS_BASE = "https://www.bitstamp.net/"
    private const val KR_BASE = "https://api.kraken.com/"
    private const val BN_BASE = "https://data-api.binance.vision/"
    private const val CDC_BASE = "https://api.crypto.com/"
    private const val YH_BASE = "https://query1.finance.yahoo.com/"
    private const val OV_BASE = "https://api.onvista.de/"

    // Runtime user key (Settings) > build-time debug key (gitignored root
    // local.properties; release always "") > keyless. Read per request so a
    // changed key applies without a restart; never logged.
    private val http = KeyedHttp(OkHttp.create(), HttpTimeouts(10_000, 15_000, 30_000)) {
        val appContext = runCatching { App.instance }.getOrNull()
        if (appContext != null) PriceApiKey.coinGeckoKey(appContext) else BuildConfig.CG_API_KEY
    }

    private fun isHostOf(host: String, domain: String) = host == domain || host.endsWith(".$domain")

    /** A request as it may leave for its host. */
    data class Keyed(val url: Url, val headers: Map<String, String>)

    /**
     * [url] as it may leave for its host: the CoinGecko key header only to
     * coingecko.com, the CryptoCompare `api_key` query only to
     * cryptocompare.com and its successor coindesk.com (a redirect elsewhere
     * that echoes it loses it).
     */
    internal fun keyedForHost(url: Url, cgKey: String): Keyed {
        val host = url.host
        val ccHost = isHostOf(host, "cryptocompare.com") || isHostOf(host, "coindesk.com")
        val out = if (url.parameters.contains("api_key") && !ccHost) {
            URLBuilder(url).apply { parameters.remove("api_key") }.build()
        } else {
            url
        }
        val headers = if (cgKey.isNotEmpty() && isHostOf(host, "coingecko.com")) {
            mapOf("x-cg-demo-api-key" to cgKey)
        } else {
            emptyMap()
        }
        return Keyed(out, headers)
    }

    private val json: Json = Json { ignoreUnknownKeys = true }

    /**
     * A GET of [base] + [path] with [query] (null values left out), the
     * 2xx body decoded by [serializer]; a decode failure throws from
     * [ApiCall.execute].
     */
    private fun <T> get(
        base: String,
        path: String,
        serializer: KSerializer<T>,
        vararg query: Pair<String, Any?>,
        headers: Map<String, String> = emptyMap(),
    ): ApiCall<T> = ApiCall {
        val url = URLBuilder(base + path).apply {
            query.forEach { (k, v) -> if (v != null) parameters.append(k, v.toString()) }
        }.build()
        val (code, text) = http.get(url, headers)
        if (code in 200..299) {
            ApiResponse(code, if (code == 204 || code == 205) null else json.decodeFromString(serializer, text))
        } else {
            ApiResponse(code, null, text)
        }
    }

    private fun seg(value: String) = value.encodeURLPathPart()

    private val element = JsonElement.serializer()
    private fun ua(userAgent: String) = mapOf("User-Agent" to userAgent)

    val cryptoCompare: CryptoCompareApi = object : CryptoCompareApi {
        override fun price(fsym: String, tsyms: String, apiKey: String?) =
            get(CC_BASE, "price", CcPriceResponse.serializer(), "fsym" to fsym, "tsyms" to tsyms, "api_key" to apiKey)
    }

    val coinGecko: CoinGeckoApi = object : CoinGeckoApi {
        override fun simplePrice(ids: String, vsCurrencies: String) =
            get(CG_BASE, "simple/price", element, "ids" to ids, "vs_currencies" to vsCurrencies)

        override fun search(query: String) =
            get(CG_BASE, "search", CoinGeckoSearchResponse.serializer(), "query" to query)

        override fun markets(vsCurrency: String, ids: String) =
            get(CG_BASE, "coins/markets", ListSerializer(CoinGeckoMarket.serializer()), "vs_currency" to vsCurrency, "ids" to ids)

        override fun marketChart(id: String, vsCurrency: String, days: Int) =
            get(CG_BASE, "coins/${seg(id)}/market_chart", MarketChartResponse.serializer(), "vs_currency" to vsCurrency, "days" to days)

        override fun marketChartRange(id: String, vsCurrency: String, fromSec: Long, toSec: Long) =
            get(
                CG_BASE, "coins/${seg(id)}/market_chart/range", MarketChartResponse.serializer(),
                "vs_currency" to vsCurrency, "from" to fromSec, "to" to toSec,
            )
    }

    val cryptoCompareDeep: CryptoCompareDeepApi = object : CryptoCompareDeepApi {
        override fun historicalDays(market: String, instrument: String, limit: Int, toTs: Long, apiKey: String) =
            get(
                CD_BASE, "index/cc/v1/historical/days", element,
                "market" to market, "instrument" to instrument, "limit" to limit, "to_ts" to toTs, "api_key" to apiKey,
            )
    }

    val bitstamp: BitstampApi = object : BitstampApi {
        override fun ohlc(pair: String, step: Int, limit: Int, end: Long?) =
            get(BS_BASE, "api/v2/ohlc/${seg(pair)}/", element, "step" to step, "limit" to limit, "end" to end)
    }

    val kraken: KrakenApi = object : KrakenApi {
        override fun ohlc(pair: String, interval: Int, since: Long?) =
            get(KR_BASE, "0/public/OHLC", element, "pair" to pair, "interval" to interval, "since" to since)
    }

    val binance: BinanceApi = object : BinanceApi {
        override fun klines(symbol: String, interval: String, startMs: Long, endMs: Long, limit: Int) =
            get(
                BN_BASE, "api/v3/klines", element,
                "symbol" to symbol, "interval" to interval, "startTime" to startMs, "endTime" to endMs, "limit" to limit,
            )
    }

    val cryptoCom: CryptoComApi = object : CryptoComApi {
        override fun candles(instrument: String, timeframe: String, count: Int, startMs: Long, endMs: Long) =
            get(
                CDC_BASE, "exchange/v1/public/get-candlestick", element,
                "instrument_name" to instrument, "timeframe" to timeframe, "count" to count,
                "start_ts" to startMs, "end_ts" to endMs,
            )
    }

    val yahoo: YahooApi = object : YahooApi {
        override fun chart(symbol: String, period1: Long, period2: Long, interval: String, userAgent: String) =
            get(
                YH_BASE, "v8/finance/chart/${seg(symbol)}", element,
                "period1" to period1, "period2" to period2, "interval" to interval, headers = ua(userAgent),
            )

        override fun search(query: String, count: Int, newsCount: Int, userAgent: String) =
            get(
                YH_BASE, "v1/finance/search", element,
                "q" to query, "quotesCount" to count, "newsCount" to newsCount, headers = ua(userAgent),
            )
    }

    val onvista: OnvistaApi = object : OnvistaApi {
        override fun search(value: String, limit: Int, userAgent: String) =
            get(OV_BASE, "api/v1/instruments/query", element, "searchValue" to value, "limit" to limit, headers = ua(userAgent))

        override fun snapshot(kind: String, isin: String, userAgent: String) =
            get(OV_BASE, "api/v1/${seg(kind)}/ISIN:${seg(isin)}/snapshot", element, headers = ua(userAgent))
    }

    // ------------------------------------------------------------------
    // Endpoint interfaces + stable DTOs
    // ------------------------------------------------------------------

    /**
     * CryptoCompare `data/price`.
     *
     * Success: `{"EUR": 42000.5}`; errors (unknown market, rate limit)
     * carry `Response: "Error"` + a `Message` (see
     * [CryptoPricesCryptoCompare.ccPriceOf]).
     */
    interface CryptoCompareApi {
        fun price(
            fsym: String,
            tsyms: String,
            // null = keyless (the parameter is left out)
            apiKey: String? = null,
        ): ApiCall<CcPriceResponse>
    }

    @Serializable
    data class CoinGeckoMarket(val id: String, val image: String? = null)

    @Serializable
    data class CcPriceResponse(
        val EUR: Double? = null,
        val Data: JsonElement? = null,
        // Error replies: {"Response":"Error","Message":"...","Data":{}}
        val Response: String? = null,
        val Message: String? = null,
        /** 99 = over one of the key's rate limits (minute .. month). */
        val Type: Int? = null,
    )

    interface CoinGeckoApi {
        /**
         * One bulk price call: `simple/price?ids=a,b&vs_currencies=eur` ->
         * `{"a":{"eur":1.0},"b":{"eur":2.0}}` or `{"error":"..."}`.
         */
        fun simplePrice(
            ids: String,
            vsCurrencies: String,
        ): ApiCall<JsonElement>

        /**
         * Catalog search: `search?query=BTC` -> `{"coins":[{"id":"bitcoin",
         * "symbol":"BTC", ...}]}`.
         */
        fun search(query: String): ApiCall<CoinGeckoSearchResponse>

        /**
         * Market rows of known coins: `coins/markets?vs_currency=eur&ids=a,b`
         * -> `[{"id":"bitcoin","image":"https://…/bitcoin.png", ...}]` (the
         * logo URLs).
         */
        fun markets(
            vsCurrency: String,
            ids: String,
        ): ApiCall<List<CoinGeckoMarket>>

        /**
         * Daily price history: `coins/{id}/market_chart?vs_currency=eur&days=N`
         * -> `{"prices": [[<ts ms>, <price>], ...]}` ascending. days = 1
         * replies with ~5-minute points, days > 90 with one point per day
         * (free/demo tier).
         */
        fun marketChart(
            id: String,
            vsCurrency: String,
            days: Int,
        ): ApiCall<MarketChartResponse>

        /**
         * Intraday refinement: the same endpoint with an ABSOLUTE window (unix
         * seconds) so the intraday refinement can be anchored to the
         * export's last transaction day instead of "now".
         */
        fun marketChartRange(
            id: String,
            vsCurrency: String,
            fromSec: Long,
            toSec: Long,
        ): ApiCall<MarketChartResponse>
    }

    @Serializable
    data class CoinGeckoSearchCoin(
        val id: String,
        val symbol: String,
    )

    @Serializable
    data class CoinGeckoSearchResponse(
        val coins: List<CoinGeckoSearchCoin> = emptyList(),
    )

    /** `market_chart` reply (only the `prices` member is used). */
    @Serializable
    data class MarketChartResponse(
        val prices: List<List<Double>> = emptyList(),
    )

    // ------------------------------------------------------------------
    // Deep-history endpoints (2026-10-08: all return raw JsonElement)
    // ------------------------------------------------------------------

    /**
     * CryptoCompare **deep** daily history on the CoinDesk Data API, KEYED
     * (100 calls/month, 1/s): `index/cc/v1/historical/days?market=cadli&
     * instrument=<SYM>-EUR&limit<=2000&to_ts=<s>` (to_ts inclusive) →
     * `{"Data":[{"TIMESTAMP":s,"CLOSE":…,"VOLUME":…,…}]}` ascending. Errors
     * carry `{"Data":[],"Err":{"type":…}}`: type 1 = unknown instrument
     * (HTTP 404), type 99 = over a rate limit; 401 without a valid `api_key`.
     */
    interface CryptoCompareDeepApi {
        fun historicalDays(
            market: String,
            instrument: String,
            limit: Int,
            toTs: Long,
            apiKey: String,
        ): ApiCall<JsonElement>
    }

    /**
     * Bitstamp daily OHLC, keyless: `api/v2/ohlc/{pair}/?step=86400&limit`
     * (limit ≥1, **max 1000**) with optional `end` (unix seconds) as the upper
     * cursor → `{"data":{"pair":"BTC/EUR","ohlc":[{"timestamp":"17..",
     * "close":"76..", …}]}}` ascending, timestamps at midnight UTC. Unknown
     * pairs: HTTP 404.
     */
    interface BitstampApi {
        fun ohlc(
            pair: String,
            step: Int,
            limit: Int,
            end: Long?,
        ): ApiCall<JsonElement>
    }

    /**
     * onvista, keyless (the stock fallback while Yahoo fails):
     * `api/v1/instruments/query?searchValue=` → `{"list":[{"entityType":
     * "STOCK"|"FUND",…,"isin"}]}`; `api/v1/{stocks|funds}/ISIN:{isin}/snapshot`
     * → `{"quote":{…},"quoteList":{"list":[{"last","isoCurrency","market":
     * {"name"}}]}}` (one quote per venue, several in EUR).
     */
    interface OnvistaApi {
        fun search(
            value: String,
            limit: Int = 5,
            userAgent: String = YAHOO_USER_AGENT,
        ): ApiCall<JsonElement>
        fun snapshot(
            kind: String,
            isin: String,
            userAgent: String = YAHOO_USER_AGENT,
        ): ApiCall<JsonElement>
    }

    /**
     * Yahoo Finance chart, keyless: `v8/finance/chart/{symbol}?period1&period2
     * &interval=1d` (UNIX seconds) → `{"chart":{"result":[{"meta":{"currency",
     * "regularMarketPrice",…},"timestamp":[…],"indicators":{"quote":[{"close":
     * […]}]}}]}}`. `range=max` is down-sampled, hence the explicit period.
     * A bare client User-Agent is answered with 429; an unknown symbol 404s.
     */
    interface YahooApi {
        fun chart(
            symbol: String,
            period1: Long,
            period2: Long,
            interval: String = "1d",
            userAgent: String = YAHOO_USER_AGENT,
        ): ApiCall<JsonElement>

        /** Symbol search: `{"quotes":[{"symbol":"WEBN.DE","exchange":"GER","quoteType":"ETF",…}]}`. */
        fun search(
            query: String,
            count: Int = 10,
            newsCount: Int = 0,
            userAgent: String = YAHOO_USER_AGENT,
        ): ApiCall<JsonElement>
    }

    /** Yahoo throttles non-browser agents outright (verified 2026-11-29). */
    const val YAHOO_USER_AGENT = "Mozilla/5.0 (Linux; Android 14) CDCsvParser"

    /**
     * Kraken daily OHLC, keyless: `0/public/OHLC?pair=XXBTZEUR&interval=1440`
     * with optional `since` (UNIX **SECONDS** — a ms value is a far-future
     * date and Kraken silently answers with its default newest-720 page;
     * from that instant forward, ascending) → `{"error":[],"result":{"<pair>":[[ts_s, o, h, l, c,
     * vwap, vol, count], …],"last":…}}`, max 720 candles per call.
     */
    interface KrakenApi {
        fun ohlc(
            pair: String,
            interval: Int,
            since: Long?,
        ): ApiCall<JsonElement>
    }

    /**
     * Binance public market data, keyless: `api/v3/klines?symbol=BNBEUR
     * &interval=1d&startTime&endTime&limit` (ms, limit max 1000, ascending
     * from `startTime`) → `[[openTimeMs, "open", "high", "low", "close", …], …]`.
     * Unknown symbol: HTTP 400 `{"code":-1121}`; rate wall 418 / 429.
     */
    interface BinanceApi {
        fun klines(
            symbol: String,
            interval: String,
            startMs: Long,
            endMs: Long,
            limit: Int,
        ): ApiCall<JsonElement>
    }

    /**
     * Crypto.com Exchange, keyless: `exchange/v1/public/get-candlestick
     * ?instrument_name=CRO_USD&timeframe=1D&count&start_ts&end_ts` (ms;
     * count max 300, the NEWEST candles of the range) →
     * `{"code":0,"result":{"data":[{"t":ms,"c":"0.0778",…}]}}` ascending; an
     * unknown instrument answers an empty `data`.
     */
    interface CryptoComApi {
        fun candles(
            instrument: String,
            timeframe: String,
            count: Int,
            startMs: Long,
            endMs: Long,
        ): ApiCall<JsonElement>
    }
}

/** Convenience re-exports so call sites read `PriceApi.coinGecko.simplePrice(...)`. */
typealias BitstampApi = PriceApi.BitstampApi
typealias CryptoCompareDeepApi = PriceApi.CryptoCompareDeepApi
typealias KrakenApi = PriceApi.KrakenApi
typealias BinanceApi = PriceApi.BinanceApi
typealias CryptoComApi = PriceApi.CryptoComApi
typealias CcPriceResponse = PriceApi.CcPriceResponse
typealias CoinGeckoSearchCoin = PriceApi.CoinGeckoSearchCoin
typealias CoinGeckoSearchResponse = PriceApi.CoinGeckoSearchResponse
typealias MarketChartResponse = PriceApi.MarketChartResponse
