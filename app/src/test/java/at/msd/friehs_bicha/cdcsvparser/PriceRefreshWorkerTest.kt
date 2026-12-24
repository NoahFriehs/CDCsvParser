package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.QuoteStores
import at.msd.friehs_bicha.cdcsvparser.work.PriceRefreshWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The worker's alert-hook decision (pure): the core's alert state
 * machine evaluates ONLY on a price pass that produced fresh values.
 * A no-op pass - a 429 blackout, a failed bulk fetch, an offline probe -
 * must NOT evaluate (no fresh values means no new crossings; the state
 * keeps latching in the core until the next real pass).
 */
class PriceRefreshWorkerTest {

    @Test
    fun freshPassRunsTheAlertCheck() {
        assertTrue(PriceRefreshWorker.shouldRunAlertCheck(true) { true })
    }

    @Test
    fun noFreshValuesNeverRunsTheAlertCheck() {
        // The 429/no-op tick contract: nothing refreshed -> no check.
        assertFalse(PriceRefreshWorker.shouldRunAlertCheck(false) { true })
    }

    @Test
    fun aModelWithoutAnythingToPriceChecksItsBudgetsOnEveryTick() {
        assertTrue(PriceRefreshWorker.shouldRunAlertCheck(false) { false })
        // A busy core does not tell what the model holds: wait for the next tick.
        assertFalse(PriceRefreshWorker.shouldRunAlertCheck(false) { error("busy") })
    }

    @Test
    fun restoredPriceCacheStillLoadsTheStoredModel() {
        var loaded = false
        val symbols = QuoteStores.backgroundSymbols(listOf("BTC")) { loaded = true; listOf("ETH") }
        assertEquals(listOf("ETH"), symbols)
        assertTrue(loaded)
    }

    @Test
    fun withoutAStoredModelTheCachedSymbolsAreRefreshed() {
        assertEquals(listOf("BTC"), QuoteStores.backgroundSymbols(listOf("BTC")) { emptyList() })
    }

    @Test
    fun coldProcessPricesTheStoredModel() {
        assertEquals(listOf("ETH"), QuoteStores.backgroundSymbols(emptyList()) { listOf("ETH") })
    }

    @Test
    fun coldProcessWithoutAStoredModelIsANoOp() {
        assertTrue(QuoteStores.backgroundSymbols(emptyList()) { emptyList() }.isEmpty())
    }
}
