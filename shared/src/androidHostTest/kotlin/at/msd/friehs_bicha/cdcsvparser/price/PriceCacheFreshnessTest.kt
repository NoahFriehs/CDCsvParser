package at.msd.friehs_bicha.cdcsvparser.price

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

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
}
