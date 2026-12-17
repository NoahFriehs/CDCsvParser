package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.App

import at.msd.friehs_bicha.cdcsvparser.BuildConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Call
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/**
 * Typed Retrofit clients for the two price APIs.
 *
 * Replaces the hand-built OkHttp request/response code while keeping the
 * exact endpoint shapes:
 *
 * - CryptoCompare `data/price?fsym=..&tsyms=EUR` (keyless public tier; the
 *   free endpoint now 401s, which the circuit breaker in
 *   [CryptoPricesCryptoCompare] turns into a CoinGecko fallback).
 * - CoinGecko `simple/price` (bulk, ids as a comma list) + `search`
 *   (symbol -> id resolution).
 *
 * One shared [OkHttpClient] carries the existing timeouts (10 s
 * connect/write, 15 s read, 30 s call) - no new network behavior, only a
 * typed surface.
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

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        // A network interceptor runs per hop: a redirect away from
        // coingecko.com goes out without the key.
        .addNetworkInterceptor { chain ->
            // Runtime user key (Settings) > build-time debug key
            // (gitignored root local.properties; release always "") >
            // keyless. Read per request so a changed key applies without a
            // restart; the header is only ever set for *.coingecko.com.
            val request = chain.request()
            val appContext = runCatching { App.instance }.getOrNull()
            val key = if (appContext != null) {
                PriceApiKey.coinGeckoKey(appContext)
            } else {
                BuildConfig.CG_API_KEY // pre-init fallback (never logged)
            }
            chain.proceed(keyedForHost(request, key))
        }
        .build()

    private fun isHostOf(host: String, domain: String) = host == domain || host.endsWith(".$domain")

    /**
     * [request] as it may leave for its host: the CoinGecko key header only
     * to coingecko.com, the CryptoCompare `api_key` query only to
     * cryptocompare.com and its successor coindesk.com (a redirect elsewhere
     * that echoes it loses it).
     */
    internal fun keyedForHost(request: Request, cgKey: String): Request {
        val host = request.url.host
        var out = request
        val ccHost = isHostOf(host, "cryptocompare.com") || isHostOf(host, "coindesk.com")
        if (request.url.queryParameter("api_key") != null && !ccHost) {
            out = out.newBuilder().url(request.url.newBuilder().removeAllQueryParameters("api_key").build()).build()
        }
        if (cgKey.isNotEmpty() && isHostOf(host, "coingecko.com")) {
            out = out.newBuilder().header("x-cg-demo-api-key", cgKey).build()
        }
        return out
    }

    private val json: Json = Json { ignoreUnknownKeys = true }

    private fun retrofitOf(baseUrl: String): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    /** CryptoCompare (current price keyless or keyed, the deep history keyed). */
    private val ccRetrofit: Retrofit = retrofitOf(CC_BASE)
    private val cgRetrofit: Retrofit = retrofitOf(CG_BASE)

    val cryptoCompare: CryptoCompareApi = ccRetrofit.create(CryptoCompareApi::class.java)
    val coinGecko: CoinGeckoApi = cgRetrofit.create(CoinGeckoApi::class.java)
    val cryptoCompareDeep: CryptoCompareDeepApi =
        retrofitOf(CD_BASE).create(CryptoCompareDeepApi::class.java)
    val bitstamp: BitstampApi = retrofitOf(BS_BASE).create(BitstampApi::class.java)
    val kraken: KrakenApi = retrofitOf(KR_BASE).create(KrakenApi::class.java)
    val binance: BinanceApi = retrofitOf(BN_BASE).create(BinanceApi::class.java)
    val cryptoCom: CryptoComApi = retrofitOf(CDC_BASE).create(CryptoComApi::class.java)
    val yahoo: YahooApi = retrofitOf(YH_BASE).create(YahooApi::class.java)
    val onvista: OnvistaApi = retrofitOf(OV_BASE).create(OnvistaApi::class.java)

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
        @GET("price")
        fun price(
            @Query("fsym") fsym: String,
            @Query("tsyms") tsyms: String,
            // null = keyless (Retrofit omits the parameter)
            @Query("api_key") apiKey: String? = null,
        ): Call<CcPriceResponse>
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
        @GET("simple/price")
        fun simplePrice(
            @Query("ids") ids: String,
            @Query("vs_currencies") vsCurrencies: String,
        ): Call<JsonElement>

        /**
         * Catalog search: `search?query=BTC` -> `{"coins":[{"id":"bitcoin",
         * "symbol":"BTC", ...}]}`.
         */
        @GET("search")
        fun search(@Query("query") query: String): Call<CoinGeckoSearchResponse>

        /**
         * Market rows of known coins: `coins/markets?vs_currency=eur&ids=a,b`
         * -> `[{"id":"bitcoin","image":"https://…/bitcoin.png", ...}]` (the
         * logo URLs).
         */
        @GET("coins/markets")
        fun markets(
            @Query("vs_currency") vsCurrency: String,
            @Query("ids") ids: String,
        ): Call<List<CoinGeckoMarket>>

        /**
         * Daily price history: `coins/{id}/market_chart?vs_currency=eur&days=N`
         * -> `{"prices": [[<ts ms>, <price>], ...]}` ascending. days = 1
         * replies with ~5-minute points, days > 90 with one point per day
         * (free/demo tier).
         */
        @GET("coins/{id}/market_chart")
        fun marketChart(
            @Path("id") id: String,
            @Query("vs_currency") vsCurrency: String,
            @Query("days") days: Int,
        ): Call<MarketChartResponse>

        /**
         * Intraday refinement: the same endpoint with an ABSOLUTE window (unix
         * seconds) so the intraday refinement can be anchored to the
         * export's last transaction day instead of "now".
         */
        @GET("coins/{id}/market_chart/range")
        fun marketChartRange(
            @Path("id") id: String,
            @Query("vs_currency") vsCurrency: String,
            @Query("from") fromSec: Long,
            @Query("to") toSec: Long,
        ): Call<MarketChartResponse>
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
        @GET("index/cc/v1/historical/days")
        fun historicalDays(
            @Query("market") market: String,
            @Query("instrument") instrument: String,
            @Query("limit") limit: Int,
            @Query("to_ts") toTs: Long,
            @Query("api_key") apiKey: String,
        ): Call<JsonElement>
    }

    /**
     * Bitstamp daily OHLC, keyless: `api/v2/ohlc/{pair}/?step=86400&limit`
     * (limit ≥1, **max 1000**) with optional `end` (unix seconds) as the upper
     * cursor → `{"data":{"pair":"BTC/EUR","ohlc":[{"timestamp":"17..",
     * "close":"76..", …}]}}` ascending, timestamps at midnight UTC. Unknown
     * pairs: HTTP 404.
     */
    interface BitstampApi {
        @GET("api/v2/ohlc/{pair}/")
        fun ohlc(
            @Path("pair") pair: String,
            @Query("step") step: Int,
            @Query("limit") limit: Int,
            @Query("end") end: Long?,
        ): Call<JsonElement>
    }

    /**
     * onvista, keyless (the stock fallback while Yahoo fails):
     * `api/v1/instruments/query?searchValue=` → `{"list":[{"entityType":
     * "STOCK"|"FUND",…,"isin"}]}`; `api/v1/{stocks|funds}/ISIN:{isin}/snapshot`
     * → `{"quote":{…},"quoteList":{"list":[{"last","isoCurrency","market":
     * {"name"}}]}}` (one quote per venue, several in EUR).
     */
    interface OnvistaApi {
        @GET("api/v1/instruments/query")
        fun search(
            @Query("searchValue") value: String,
            @Query("limit") limit: Int = 5,
            @Header("User-Agent") userAgent: String = YAHOO_USER_AGENT,
        ): Call<JsonElement>

        @GET("api/v1/{kind}/ISIN:{isin}/snapshot")
        fun snapshot(
            @Path("kind") kind: String,
            @Path("isin") isin: String,
            @Header("User-Agent") userAgent: String = YAHOO_USER_AGENT,
        ): Call<JsonElement>
    }

    /**
     * Yahoo Finance chart, keyless: `v8/finance/chart/{symbol}?period1&period2
     * &interval=1d` (UNIX seconds) → `{"chart":{"result":[{"meta":{"currency",
     * "regularMarketPrice",…},"timestamp":[…],"indicators":{"quote":[{"close":
     * […]}]}}]}}`. `range=max` is down-sampled, hence the explicit period.
     * A bare client User-Agent is answered with 429; an unknown symbol 404s.
     */
    interface YahooApi {
        @GET("v8/finance/chart/{symbol}")
        fun chart(
            @Path("symbol") symbol: String,
            @Query("period1") period1: Long,
            @Query("period2") period2: Long,
            @Query("interval") interval: String = "1d",
            @Header("User-Agent") userAgent: String = YAHOO_USER_AGENT,
        ): Call<JsonElement>

        /** Symbol search: `{"quotes":[{"symbol":"WEBN.DE","exchange":"GER","quoteType":"ETF",…}]}`. */
        @GET("v1/finance/search")
        fun search(
            @Query("q") query: String,
            @Query("quotesCount") count: Int = 10,
            @Query("newsCount") newsCount: Int = 0,
            @Header("User-Agent") userAgent: String = YAHOO_USER_AGENT,
        ): Call<JsonElement>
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
        @GET("0/public/OHLC")
        fun ohlc(
            @Query("pair") pair: String,
            @Query("interval") interval: Int,
            @Query("since") since: Long?,
        ): Call<JsonElement>
    }

    /**
     * Binance public market data, keyless: `api/v3/klines?symbol=BNBEUR
     * &interval=1d&startTime&endTime&limit` (ms, limit max 1000, ascending
     * from `startTime`) → `[[openTimeMs, "open", "high", "low", "close", …], …]`.
     * Unknown symbol: HTTP 400 `{"code":-1121}`; rate wall 418 / 429.
     */
    interface BinanceApi {
        @GET("api/v3/klines")
        fun klines(
            @Query("symbol") symbol: String,
            @Query("interval") interval: String,
            @Query("startTime") startMs: Long,
            @Query("endTime") endMs: Long,
            @Query("limit") limit: Int,
        ): Call<JsonElement>
    }

    /**
     * Crypto.com Exchange, keyless: `exchange/v1/public/get-candlestick
     * ?instrument_name=CRO_USD&timeframe=1D&count&start_ts&end_ts` (ms;
     * count max 300, the NEWEST candles of the range) →
     * `{"code":0,"result":{"data":[{"t":ms,"c":"0.0778",…}]}}` ascending; an
     * unknown instrument answers an empty `data`.
     */
    interface CryptoComApi {
        @GET("exchange/v1/public/get-candlestick")
        fun candles(
            @Query("instrument_name") instrument: String,
            @Query("timeframe") timeframe: String,
            @Query("count") count: Int,
            @Query("start_ts") startMs: Long,
            @Query("end_ts") endMs: Long,
        ): Call<JsonElement>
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
