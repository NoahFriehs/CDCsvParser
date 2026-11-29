package at.msd.friehs_bicha.cdcsvparser.price

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** testCache: one read of the concurrent map (missing, fresh, aged out). */
class PriceCacheFreshnessTest {

    @Test
    fun missingFreshAndAgedEntries() {
        val cache = PriceCache()
        assertFalse(cache.testCache("BTC"))
        cache.addPrice("BTC", 100.0)
        assertTrue(cache.testCache("BTC"))
        cache.addPrice("ETH", 50.0, Instant.now().minusSeconds(10 * 60))
        assertFalse(cache.testCache("ETH"))
    }
}
