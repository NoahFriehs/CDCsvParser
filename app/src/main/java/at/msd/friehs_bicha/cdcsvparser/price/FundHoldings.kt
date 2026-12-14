package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.FundSources.Fund
import at.msd.friehs_bicha.cdcsvparser.price.FundSources.Issuer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The fund compositions of the held ETFs, fetched from their issuers and
 * cached in [CACHE_FILE_NAME] (ISINs are the only thing sent). A composition
 * is refreshed after [TTL_DAYS]; a failed refresh keeps the last good one,
 * and a fund is tried at most once a day. Blocking: call off the main and
 * cpp-core threads.
 */
object FundHoldings {
    private const val TAG = "FundHoldings"
    const val CACHE_FILE_NAME = "fund_holdings.json"
    const val TTL_DAYS = 30L

    /** Failed refreshes in a row after which the tab calls the source broken. */
    const val BROKEN_AFTER = 3

    private const val AMUNDI_URL = "https://www.amundietf.de/mapi/ProductAPI/getProductsData"
    private const val VANGUARD_URL = "https://www.de.vanguard/gpx/graphql"
    private val JSON_TYPE = "application/json".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), Fund.serializer())
    private val lock = Any()
    private val refreshLock = Any()

    private fun file() = File(App.instance.filesDir, CACHE_FILE_NAME)

    /** Every cached fund (ISIN -> summary). */
    fun cached(): Map<String, Fund> = synchronized(lock) {
        val f = file()
        if (!f.exists()) return emptyMap()
        runCatching { json.decodeFromString(serializer, f.readText()) }
            .onFailure { FileLog.w(TAG, "Unreadable fund cache, starting over: $it") }
            .getOrDefault(emptyMap())
    }

    private fun save(all: Map<String, Fund>) = synchronized(lock) {
        val target = file()
        val tmp = File(target.parentFile, "$CACHE_FILE_NAME.tmp")
        tmp.writeText(json.encodeToString(serializer, all))
        if (!tmp.renameTo(target)) tmp.delete()
    }

    /** Whether [fund] should be fetched again on [today] (pure, JVM-tested). */
    fun isDue(fund: Fund?, today: Long): Boolean {
        if (fund == null) return true
        if (fund.lastTryDay >= today) return false
        if (fund.failures > 0) return true
        return today - fund.fetchedDay >= TTL_DAYS
    }

    /**
     * Refreshes the due funds among [isins] (IE/LU ISINs; others are stocks).
     * Returns true when a composition changed.
     */
    fun refresh(isins: Collection<String>, today: Long = PriceHistoryProvider.todayUtcDay()): Boolean = synchronized(refreshLock) {
        // The worker and the tab may refresh at once: the second waits and finds today's tries done.
        val funds = isins.filter { it.startsWith("IE") || it.startsWith("LU") }.distinct()
        if (funds.isEmpty()) return false
        val epoch = WipeEpoch.current()
        val all = cached().toMutableMap()
        var changed = false
        for (isin in funds) {
            val old = all[isin]
            if (!isDue(old, today)) continue
            val fresh = runCatching { fetch(isin, old?.issuer, today) }
                .onFailure { FileLog.w(TAG, "$isin: fetch failed: $it") }
                .getOrNull()
            all[isin] = if (fresh != null) {
                changed = true
                FileLog.i(TAG, "$isin: ${fresh.issuer} composition, ${fresh.top.size} top holdings, swap=${fresh.swap}")
                fresh.copy(lastTryDay = today)
            } else {
                (old ?: Fund(isin)).copy(failures = (old?.failures ?: 0) + 1, lastTryDay = today)
            }
        }
        // A wipe during the fetches: the compositions belong to the wiped state.
        if (WipeEpoch.current() != epoch) {
            FileLog.i(TAG, "A wipe ran during the refresh; the fund cache is not saved.")
            return false
        }
        save(all)
        return changed
    }

    /** The fund's composition from its issuer ([known] first, then each in turn); null = none. */
    private fun fetch(isin: String, known: Issuer?, today: Long): Fund? {
        val order = listOfNotNull(known) + Issuer.entries.filter { it != known }
        var error: Throwable? = null
        for (issuer in order) {
            // One issuer's dropped call must not keep the others from being asked.
            val fund = runCatching {
                when (issuer) {
                    Issuer.VANGUARD -> vanguard(isin, today)
                    Issuer.AMUNDI -> amundi(isin, today)
                    Issuer.XTRACKERS -> xtrackers(isin, today)
                }
            }.onFailure { error = it }.getOrNull()
            if (fund != null) return fund
        }
        error?.let { throw it }
        return null
    }

    private fun amundi(isin: String, today: Long): Fund? {
        val body = post(AMUNDI_URL, FundSources.amundiRequest(isin)) ?: return null
        val (swap, holdings) = FundSources.parseAmundi(body) ?: return null
        if (holdings.isEmpty() && !swap) return null
        return FundSources.summarize(isin, Issuer.AMUNDI, today, swap, holdings)
    }

    private fun xtrackers(isin: String, today: Long): Fund? {
        val body = get(FundSources.xtrackersUrl(isin)) ?: return null
        val holdings = FundSources.parseXtrackers(body)
        if (holdings.isEmpty()) return null
        return FundSources.summarize(isin, Issuer.XTRACKERS, today, false, holdings)
    }

    private fun vanguard(isin: String, today: Long): Fund? {
        val portId = FundSources.VANGUARD_PORT_IDS[isin] ?: return null
        val holdings = ArrayList<FundSources.Holding>()
        var key: String? = null
        // Pages of 1500; an all-world fund has a few thousand holdings.
        repeat(MAX_VANGUARD_PAGES) {
            val body = post(VANGUARD_URL, FundSources.vanguardRequest(portId, key), vanguardHeaders) ?: return null
            val (page, next) = FundSources.parseVanguard(body) ?: return null
            holdings += page
            key = next ?: return FundSources.summarize(isin, Issuer.VANGUARD, today, false, holdings)
        }
        return FundSources.summarize(isin, Issuer.VANGUARD, today, false, holdings)
    }

    private const val MAX_VANGUARD_PAGES = 6
    private val vanguardHeaders = mapOf("x-consumer-id" to "de0", "apollographql-client-name" to "gpx")

    private fun get(url: String): String? =
        call(Request.Builder().url(url).get().build())

    private fun post(url: String, body: String, headers: Map<String, String> = emptyMap()): String? {
        val request = Request.Builder().url(url).post(body.toRequestBody(JSON_TYPE))
        headers.forEach { (k, v) -> request.header(k, v) }
        return call(request.build())
    }

    private fun call(request: Request): String? =
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                FileLog.d(TAG, "${request.url.host}: HTTP ${response.code}")
                null
            } else {
                response.body.string()
            }
        }
}
