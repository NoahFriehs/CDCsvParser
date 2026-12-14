package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * "Delete all data" while a price fetch is on the network: the answer of
 * that fetch belongs to the wiped state and must not write the deleted
 * price cache back (in memory or on disk).
 */
class AssetValueWipeTest {

    /** Answers BTC; [during] runs while the call is "on the network". */
    private class WipingProvider(private val during: () -> Unit) : BaseCryptoPrices() {
        override fun getPrice(symbol: String): Double? = null
        override fun getPricesBulk(symbols: List<String>): Map<String, Double> {
            during()
            return mapOf("BTC" to 100_000.0)
        }
    }

    private val assetValue = AssetValue.getInstance()
    private lateinit var dir: File
    private var savedFile: File? = null

    /** What the wipe does to the crypto price cache. */
    private fun wipe() {
        WipeEpoch.bump()
        assetValue.cacheFile?.delete()
        AssetValue.clearPriceCache()
    }

    @Before
    fun setUp() {
        AssetValue.clearPriceCache()
        savedFile = assetValue.cacheFile
        dir = kotlin.io.path.createTempDirectory("prices").toFile()
        assetValue.cacheFile = File(dir, AssetValue.CACHE_FILE_NAME)
        assetValue.staticLookup = { 0.0 }
        assetValue.isConnected = true
        assetValue.isRunning = true
        assetValue.priceProvider = WipingProvider(::wipe)
    }

    @After
    fun tearDown() {
        assetValue.cacheFile = savedFile
        AssetValue.clearPriceCache()
        dir.deleteRecursively()
    }

    @Test
    fun theWorkerRefreshDropsAnAnswerFromBeforeTheWipe() {
        assetValue.refreshSync(listOf("BTC"))
        assertNull("the wiped cache stays empty", assetValue.cachedPrice("BTC"))
        assertFalse("the deleted cache file stays deleted", assetValue.cacheFile!!.exists())
    }

    @Test
    fun theInAppFetchDropsAnAnswerFromBeforeTheWipe() {
        val done = CountDownLatch(1)
        assetValue.fetchPricesBulkAsync(listOf("BTC")) { done.countDown() }
        done.await(2, TimeUnit.SECONDS)
        assertNull("the wiped cache stays empty", assetValue.cachedPrice("BTC"))
        assertFalse("the deleted cache file stays deleted", assetValue.cacheFile!!.exists())
    }
}
