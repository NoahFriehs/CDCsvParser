package at.msd.friehs_bicha.cdcsvparser.price

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * Tests the two-phase price pass on [AssetValue]: the synchronous
 * cache read ([AssetValue.getPricesFromCache]) is what the parse price
 * pass posts first on the core thread, and
 * [AssetValue.fetchPricesBulkAsync] drives the background fetch whose
 * completion re-posts the fresh values.
 */
class AssetValuePricePassTest {

    private class RecordingProvider : BaseCryptoPrices() {
        val bulkCalls = AtomicInteger(0)
        val requested = Collections.synchronizedList(mutableListOf<String>())

        @Volatile
        var result: Map<String, Double> = emptyMap()

        /** When non-null, [getPricesBulk] blocks on it (holds a fetch in flight). */
        @Volatile
        var block: (() -> Unit)? = null

        override fun getPrice(symbol: String): Double? = result[symbol]

        override fun getPricesBulk(symbols: List<String>): Map<String, Double> {
            bulkCalls.incrementAndGet()
            requested.addAll(symbols)
            block?.invoke()
            return result
        }
    }

    private val assetValue = AssetValue.getInstance()
    private val provider = RecordingProvider()

    @Before
    fun setUp() {
        // AssetValue is a process-wide singleton: reset everything the
        // previous test could have left behind.
        AssetValue.clearPriceCache()
        assetValue.priceProvider = provider
        // No static baseline table in these tests: a fake that prices
        // every symbol at 0.0 keeps the pass-1 "unseen stays missing"
        // contract under test (the real one is the JNI canon lookup).
        assetValue.staticLookup = { 0.0 }
        assetValue.isConnected = true
        assetValue.isRunning = true
        provider.result = mapOf("BTC" to 100_000.0)
        provider.block = null
    }

    // -- the worker refresh ------------------------------------------------

    @Test
    fun `the worker refresh caches like the in-app pass, a 0 answer included`() {
        assetValue.cache.addPrice("JUNK", 5.0, Clock.System.now() - 3_600.seconds)
        provider.result = mapOf("BTC" to 100_000.0, "JUNK" to 0.0)
        assertTrue(assetValue.refreshSync(listOf("BTC", "JUNK")))
        val prices = assetValue.getPricesFromCache(listOf("BTC", "JUNK"))
        assertEquals(100_000.0, prices["BTC"]!!, 0.0)
        assertEquals("a known-priceless answer replaces the old price", 0.0, prices["JUNK"]!!, 0.0)
    }

    // -- phase 1: getPricesFromCache ------------------------------------

    @Test
    fun `cache read pins EUR and serves fresh entries`() {
        assetValue.cache.addPrice("BTC", 50_000.0)
        val prices = assetValue.getPricesFromCache(listOf("EUR", "BTC", "UNSEEN"))
        assertEquals(1.0, prices["EUR"]!!, 0.0)
        assertEquals(50_000.0, prices["BTC"]!!, 0.0)
        assertFalse("unseen symbols must be absent, not 0.0", prices.containsKey("UNSEEN"))
    }

    @Test
    fun `stale entries are still served as known prices`() {
        assetValue.cache.addPrice("BTC", 50_000.0, Clock.System.now() - 301.seconds)
        val prices = assetValue.getPricesFromCache(listOf("BTC"))
        assertEquals(50_000.0, prices["BTC"]!!, 0.0)
    }

    @Test
    fun `a zero entry is a known price`() {
        assetValue.cache.addPrice("ZED", 0.0)
        val prices = assetValue.getPricesFromCache(listOf("ZED"))
        assertEquals(0.0, prices["ZED"]!!, 0.0)
    }

    // -- phase 2: fetchPricesBulkAsync ----------------------------------

    @Test
    fun `all fresh symbols neither call the provider nor fire the callback`() {
        assetValue.cache.addPrice("BTC", 100_000.0)
        var completed = 0
        assetValue.fetchPricesBulkAsync(listOf("EUR", "BTC")) { completed++ }
        assertEquals(0, provider.bulkCalls.get())
        assertEquals(0, completed)
    }

    @Test
    fun `only symbols without a fresh entry are fetched, then the callback fires`() {
        assetValue.cache.addPrice("BTC", 100_000.0)
        provider.result = mapOf("ETH" to 3_000.0)
        val done = CountDownLatch(1)
        assetValue.fetchPricesBulkAsync(listOf("EUR", "BTC", "ETH")) { done.countDown() }
        assertTrue("fetch must complete", done.await(5, TimeUnit.SECONDS))
        assertEquals(listOf("ETH"), provider.requested.toList())
        assertEquals(3_000.0, assetValue.cachedPrice("ETH")!!, 0.0)
    }

    @Test
    fun `overlapping fires result in a single provider call`() {
        val gate = CountDownLatch(1)
        provider.block = { gate.await(10, TimeUnit.SECONDS) }
        val first = CountDownLatch(1)
        val second = CountDownLatch(1)
        assetValue.fetchPricesBulkAsync(listOf("BTC")) { first.countDown() }
        // The in-flight flag is set before the executor starts, so this
        // fire is a deterministic no-op.
        assetValue.fetchPricesBulkAsync(listOf("BTC")) { second.countDown() }
        gate.countDown()
        assertTrue("first fetch must complete", first.await(5, TimeUnit.SECONDS))
        assertFalse("overlapping fire must no-op without a callback", second.await(1, TimeUnit.SECONDS))
        assertEquals(1, provider.bulkCalls.get())
    }

    @Test
    fun `a failed bulk fetch marks isRunning false, caches nothing, still fires the callback`() {
        provider.result = emptyMap()
        val done = CountDownLatch(1)
        assetValue.fetchPricesBulkAsync(listOf("BTC")) { done.countDown() }
        assertTrue("callback must fire although the fetch failed", done.await(5, TimeUnit.SECONDS))
        assertFalse("empty bulk means the provider is unreachable", assetValue.isRunning)
        assertFalse(
            "a failed fetch must not manufacture 0.0 prices",
            assetValue.getPricesFromCache(listOf("BTC")).containsKey("BTC"),
        )
    }

    @Test
    fun `a failure while already offline skips the callback (no re-post loop)`() {
        assetValue.cache.addPrice("BTC", 100_000.0, Clock.System.now() - 301.seconds)
        assetValue.isConnected = false
        assetValue.isRunning = false
        provider.result = emptyMap()
        val done = CountDownLatch(1)
        assetValue.fetchPricesBulkAsync(listOf("BTC")) { done.countDown() }
        assertFalse("nothing changed: no re-post", done.await(1, TimeUnit.SECONDS))
        assertEquals(1, provider.bulkCalls.get())
    }

    @Test
    fun `a provider answer of zero is cached as a known zero`() {
        provider.result = mapOf("ZED" to 0.0)
        val done = CountDownLatch(1)
        assetValue.fetchPricesBulkAsync(listOf("ZED")) { done.countDown() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertTrue(assetValue.isRunning)
        assertEquals(0.0, assetValue.getPricesFromCache(listOf("ZED"))["ZED"]!!, 0.0)
    }

    @Test
    fun `a fire while flagged offline probes and a success clears the flag`() {
        assetValue.isConnected = false
        val done = CountDownLatch(1)
        assetValue.fetchPricesBulkAsync(listOf("BTC")) { done.countDown() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(1, provider.bulkCalls.get())
        assertTrue("a successful fetch is proof of a connection", assetValue.isConnected)
    }

    @Test
    fun `a stale-only cache still counts as missing (refresh path)`() {
        assetValue.cache.addPrice("BTC", 100_000.0, Clock.System.now() - 301.seconds)
        provider.result = mapOf("BTC" to 101_000.0)
        val done = CountDownLatch(1)
        assetValue.fetchPricesBulkAsync(listOf("BTC")) { done.countDown() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(listOf("BTC"), provider.requested.toList())
        assertEquals(101_000.0, assetValue.cachedPrice("BTC")!!, 0.0)
    }

    @Test
    fun `a partial answer keeps the fallback of the symbols it left out`() {
        assetValue.cache.addPrice("BTC", 100_000.0, Clock.System.now() - 301.seconds)
        provider.result = mapOf("ETH" to 3_000.0)
        val done = CountDownLatch(1)
        assetValue.fetchPricesBulkAsync(listOf("BTC", "ETH")) { done.countDown() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(3_000.0, assetValue.cachedPrice("ETH")!!, 0.0)
        // Not a manufactured 0.0: the stale price still values BTC.
        assertEquals(100_000.0, assetValue.getPricesFromCache(listOf("BTC"))["BTC"]!!, 0.0)
    }

    @Test
    fun `a namesake ticker keeps its static price instead of the provider's 0_0`() {
        assetValue.staticLookup = { if (it == "GODL") 0.000211 else 0.0 }
        // A 0.0 cached before (an older version stored it) reads as the static price.
        assetValue.cache.addPrice("GODL", 0.0, Clock.System.now() - 3600.seconds)
        assertEquals(0.000211, assetValue.getPricesFromCache(listOf("GODL"))["GODL"]!!, 0.0)
        assertEquals(0.000211, assetValue.cachedPrice("GODL")!!, 0.0)
        // The provider's explicit 0.0 answer is stored as the static price.
        AssetValue.clearPriceCache()
        assetValue.staticLookup = { if (it == "GODL") 0.000211 else 0.0 }
        provider.result = mapOf("GODL" to 0.0, "XVVS" to 0.0)
        val done = CountDownLatch(1)
        assetValue.fetchPricesBulkAsync(listOf("GODL", "XVVS")) { done.countDown() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        val prices = assetValue.getPricesFromCache(listOf("GODL", "XVVS"))
        assertEquals(0.000211, prices["GODL"]!!, 0.0)
        // Without a static price a blocklisted ticker stays an explicit 0.0.
        assertEquals(0.0, prices["XVVS"]!!, 0.0)
    }

    /** The cards wait on "prices loading" until something posts again. */
    @Test
    fun `an answer without a price re-posts once`() {
        // The provider answers (the probe finds BTC), but knows no price for DEAD.
        provider.result = emptyMap()
        val probing = object : BaseCryptoPrices() {
            override fun getPrice(symbol: String): Double? = if (symbol == "BTC") 100_000.0 else null
            override fun getPricesBulk(symbols: List<String>): Map<String, Double> =
                if ("BTC" in symbols) mapOf("BTC" to 100_000.0) else emptyMap()
        }
        assetValue.priceProvider = probing
        val posts = AtomicInteger(0)
        repeat(2) {
            assetValue.fetchPricesBulkAsync(listOf("DEADCOIN")) { posts.incrementAndGet() }
            Thread.sleep(400)
        }
        assertEquals("one re-post for the news, none for the same answer again", 1, posts.get())
    }

    // -- where a price is from ---------------------------------------------

    @Test
    fun `a quote says where its price is from and of when`() {
        val before = assetValue.recentCloseLookup
        try {
            val day = PriceHistoryProvider.todayUtcDay() - 1
            assetValue.staticLookup = { if (it == "OLD") 3.0 else 0.0 }
            assetValue.recentCloseLookup = { if (it == "CLOSED") RecentClose(7.0, day) else null }
            val fetched = Clock.System.now() - 600.seconds
            assetValue.cache.addPrice("BTC", 5.0, fetched)
            val quotes = assetValue.getQuotesFromCache(listOf("EUR", "BTC", "CLOSED", "OLD", "UNKNOWN"))
            assertEquals(HeldQuote(1.0, null, HeldQuote.Source.UNIT), quotes["EUR"])
            assertEquals(HeldQuote(5.0, fetched.toEpochMilliseconds(), HeldQuote.Source.LIVE), quotes["BTC"])
            assertEquals(HeldQuote(7.0, (day + 1) * 86_400_000L, HeldQuote.Source.CLOSE), quotes["CLOSED"])
            assertEquals(HeldQuote(3.0, null, HeldQuote.Source.TABLE), quotes["OLD"])
            assertNull(quotes["UNKNOWN"])
        } finally {
            assetValue.recentCloseLookup = before
        }
    }

    /** The cache holds the table's price for it: offline that read as a price fetched minutes ago. */
    @Test
    fun `a table price in the cache has no age`() {
        assetValue.staticLookup = { if (it == "GODL") 0.000211 else 0.0 }
        assetValue.cache.addPrice("GODL", 0.000211, Clock.System.now() - 600.seconds)
        assertEquals(HeldQuote.Source.TABLE, assetValue.getQuotesFromCache(listOf("GODL")).getValue("GODL").source)
        assetValue.isConnected = false
        val note = assetValue.offlinePriceNote(listOf("GODL"))!!
        assertTrue(note.usesStaticBaseline)
        assertNull(note.oldestAgeMinutes)
    }
}
