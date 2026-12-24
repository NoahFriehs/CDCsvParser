package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.PriceRepost
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PriceRepostTest {

    @Test
    fun emptyCacheNeverReposts() {
        assertFalse(PriceRepost.shouldRepost(cacheEmpty = true, hasFreshPrices = false, cacheGeneration = 5, postedGeneration = 1))
    }

    @Test
    fun staleCacheReposts() {
        assertTrue(PriceRepost.shouldRepost(cacheEmpty = false, hasFreshPrices = false, cacheGeneration = 3, postedGeneration = 3))
    }

    @Test
    fun freshCacheAlreadyPostedIsANoOp() {
        assertFalse(PriceRepost.shouldRepost(cacheEmpty = false, hasFreshPrices = true, cacheGeneration = 7, postedGeneration = 7))
    }

    @Test
    fun freshCacheNewerThanThePostReposts() {
        // The worker refreshed the cache in the background; the shown figures are older.
        assertTrue(PriceRepost.shouldRepost(cacheEmpty = false, hasFreshPrices = true, cacheGeneration = 8, postedGeneration = 7))
    }

    @Test
    fun newerStockQuotesRepostWithoutAnyCoin() {
        assertTrue(
            PriceRepost.shouldRepost(
                cacheEmpty = true, hasFreshPrices = false, cacheGeneration = 0, postedGeneration = 0,
                quotesGeneration = 4, postedQuotesGeneration = 3,
            ),
        )
    }

    @Test
    fun stockQuotesBeforeTheFirstPostWaitForIt() {
        assertFalse(
            PriceRepost.shouldRepost(
                cacheEmpty = true, hasFreshPrices = false, cacheGeneration = 0, postedGeneration = -1,
                quotesGeneration = 4, postedQuotesGeneration = -1,
            ),
        )
    }
}
