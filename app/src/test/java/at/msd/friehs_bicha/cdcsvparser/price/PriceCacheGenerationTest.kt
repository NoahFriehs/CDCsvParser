package at.msd.friehs_bicha.cdcsvparser.price

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The cache generation moves on value changes only. */
class PriceCacheGenerationTest {

    @Test
    fun newSymbolAndChangedValueBump() {
        val cache = PriceCache()
        val g0 = cache.generation()
        cache.addPrice("BTC", 100.0)
        val g1 = cache.generation()
        assertNotEquals(g0, g1)
        cache.addPrice("BTC", 101.0)
        assertNotEquals(g1, cache.generation())
    }

    @Test
    fun sameValueRefreshKeepsTheGeneration() {
        val cache = PriceCache()
        cache.addPrice("ETH", 50.0)
        val g = cache.generation()
        cache.addPrice("ETH", 50.0)
        assertEquals(g, cache.generation())
    }

    @Test
    fun clearBumps() {
        val cache = PriceCache()
        cache.addPrice("ETH", 50.0)
        val g = cache.generation()
        cache.clear()
        assertNotEquals(g, cache.generation())
    }
}
