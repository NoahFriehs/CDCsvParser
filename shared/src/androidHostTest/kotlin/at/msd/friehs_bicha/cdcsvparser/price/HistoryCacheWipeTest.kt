package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.util.readText
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlinx.io.files.Path
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.toKotlinxPath

/**
 * "Delete all data" while the chart's history pass is on the network: the
 * pass holds the pre-wipe series in memory and must not write them back
 * into the deleted history cache.
 */
class HistoryCacheWipeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** A flat series; [during] runs while the request is "on the network". */
    private class Source(private val during: () -> Unit) : DeepHistorySource {
        override val name = "Wiping"
        override var passExhausted = false
        override fun dailyEur(symbol: String, fromDay: Long, toDay: Long): List<Pair<Long, Double>> {
            during()
            return (fromDay..toDay).map { it to 100.0 }
        }
    }

    private fun provider(dir: Path, source: DeepHistorySource): PriceHistoryProvider {
        val prices = CryptoPricesCryptoCompare()
        return PriceHistoryProvider(
            prices,
            deepChain = DeepHistoryChain(listOf(source)),
            cacheDir = { dir },
            newIntraday = { IntradayHistory(prices, cacheDir = { dir }) },
        )
    }

    @Test
    fun aPassRunningThroughAWipeLeavesTheCacheDeleted() = runTest {
        val dir = tmp.newFolder().toKotlinxPath()
        val cache = Path(dir, PriceHistoryProvider.CACHE_FILE_NAME)
        var fetches = 0
        val source = Source {
            // The wipe lands while the second symbol is fetched: the first
            // one's series is already in the pass's memory.
            if (++fetches == 2) {
                WipeEpoch.bump()
                cache.delete()
            }
        }
        provider(dir, source).ensureAll(symbols = listOf("BTC", "ETH"), days = 30, anchorDay = null)
        assertTrue(fetches >= 2)
        assertFalse("the deleted history cache stays deleted", cache.exists())
    }

    @Test
    fun aPassWithoutAWipeStillSaves() = runTest {
        val dir = tmp.newFolder().toKotlinxPath()
        provider(dir, Source {}).ensureAll(symbols = listOf("BTC"), days = 30, anchorDay = null)
        assertTrue(Path(dir, PriceHistoryProvider.CACHE_FILE_NAME).exists())
    }

    @Test
    fun yesterdaysSnapshotIsReplacedByItsClose() = runTest {
        val dir = tmp.newFolder().toKotlinxPath()
        val today = PriceHistoryProvider.todayUtcDay()
        // Fetched yesterday morning: the last point is that hour's price, not the close.
        val points = (today - 40..today - 1).map { it to if (it == today - 1) 70.0 else 100.0 }
        SeriesCacheFile.write(Path(dir, PriceHistoryProvider.CACHE_FILE_NAME), "d", mapOf("BTC" to SeriesCacheFile.Entry(today - 1, points)))
        val result = provider(dir, Source {}).ensureAll(symbols = listOf("BTC"), days = 30, anchorDay = null)
        assertTrue(result.getValue("BTC").points.first { it.first == today - 1 }.second == 100.0)
    }

    /** 2000 days of a coin only the paid source knows, ending [today]. */
    private class PaidApi : PriceApi.CryptoCompareDeepApi {
        var calls = 0
        var during: () -> Unit = {}

        override fun historicalDays(market: String, instrument: String, limit: Int, toTs: Long, apiKey: String): ApiCall<JsonElement> = ApiCall {
            calls++
            during()
            val to = toTs / 86_400
            ApiResponse.success(
                Json.parseToJsonElement(
                    (to - 1999..to).joinToString(",", "{\"Data\":[", "]}") { "{\"TIMESTAMP\":${it * 86_400},\"CLOSE\":1.0,\"VOLUME\":5.0}" },
                ),
            )
        }
    }

    private fun paid(api: PaidApi, ledger: CcDeepLedger) =
        CryptoCompareHistorySource(api = api, apiKey = "k", ledger = ledger, spacingMs = 0)

    @Test
    fun aSeriesBoughtDuringAWipeIsBoughtAgain() = runTest {
        val dir = tmp.newFolder().toKotlinxPath()
        val api = PaidApi()
        val ledger = CcDeepLedger(file = { Path(dir, CcDeepLedger.FILE_NAME) })
        api.during = { WipeEpoch.bump() }
        provider(dir, paid(api, ledger)).ensureAll(symbols = listOf("OLDCOIN"), days = 1500, anchorDay = null)
        assertEquals(1, api.calls)
        assertFalse(Path(dir, PriceHistoryProvider.CACHE_FILE_NAME).exists())

        api.during = {}
        val result = provider(dir, paid(api, ledger)).ensureAll(symbols = listOf("OLDCOIN"), days = 1500, anchorDay = null)
        assertEquals("nothing of the first purchase is on disk", 2, api.calls)
        assertTrue(result.getValue("OLDCOIN").points.size >= 1500)
    }

    @Test
    fun aSeriesThatNeverReachedTheDiskCountsAsNotServed() = runTest {
        val file = Path(tmp.newFolder().toKotlinxPath(), CcDeepLedger.FILE_NAME)
        val api = PaidApi()
        val today = PriceHistoryProvider.todayUtcDay()
        // Bought, then the process dies before the history cache is written.
        paid(api, CcDeepLedger(file = { file })).dailyEur("OLDCOIN", today - 1500, today)
        paid(api, CcDeepLedger(file = { file })).dailyEur("OLDCOIN", today - 1500, today)
        assertEquals(2, api.calls)
    }

    @Test
    fun aSavedPurchaseIsNotRepeated() = runTest {
        val dir = tmp.newFolder().toKotlinxPath()
        val api = PaidApi()
        fun ledger() = CcDeepLedger(file = { Path(dir, CcDeepLedger.FILE_NAME) })
        provider(dir, paid(api, ledger())).ensureAll(symbols = listOf("OLDCOIN"), days = 1500, anchorDay = null)
        val today = PriceHistoryProvider.todayUtcDay()
        paid(api, ledger()).dailyEur("OLDCOIN", today - 1499, today)
        assertEquals(1, api.calls)
    }

    @Test
    fun aCacheWipeKeepsTheMonthsCallCount() {
        val file = Path(kotlin.io.path.createTempDirectory("ledger").toString(), "calls.json")
        file.writeText("""{"month":"2026-12","calls":50,"served":{"OLDCOIN":{"from":1,"to":2,"day":3}}}""")
        // Not read in this process before the wipe.
        CcDeepLedger(file = { file }).keepCalls { file.delete() }
        assertTrue(file.exists())
        val text = file.readText()
        assertTrue(text, "50" in text && "OLDCOIN" !in text)
    }
}
