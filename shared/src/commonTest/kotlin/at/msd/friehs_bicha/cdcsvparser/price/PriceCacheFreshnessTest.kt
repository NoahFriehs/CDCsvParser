package at.msd.friehs_bicha.cdcsvparser.price

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** testCache: one read of the concurrent map (missing, fresh, aged out). */
class PriceCacheFreshnessTest {

    @Test
    fun missingFreshAndAgedEntries() {
        val cache = PriceCache()
        assertFalse(cache.testCache("BTC"))
        cache.addPrice("BTC", 100.0)
        assertTrue(cache.testCache("BTC"))
        cache.addPrice("ETH", 50.0, Clock.System.now() - (10 * 60).seconds)
        assertFalse(cache.testCache("ETH"))
    }

    @Test
    fun aPriceFromTheFutureIsNotFresh() {
        // Cached while the phone's clock was ahead.
        val cache = PriceCache()
        cache.addPrice("BTC", 100.0, Clock.System.now() + (3 * 3600).seconds)
        assertFalse(cache.testCache("BTC"))
    }
}
