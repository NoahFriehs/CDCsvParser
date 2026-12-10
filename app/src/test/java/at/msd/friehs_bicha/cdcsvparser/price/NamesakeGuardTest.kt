package at.msd.friehs_bicha.cdcsvparser.price

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A searched CoinGecko id far from the coin's static price is a namesake: the static price stands. */
class NamesakeGuardTest {

    @After
    fun tearDown() {
        CryptoPricesCryptoCompare.forgetRejections()
        AssetValue.clearPriceCache()
    }

    @Test
    fun moreThanAHundredTimesApartIsANamesake() {
        // GODL: the Solana namesake at 0.1585 vs the held token's 0.000211 (~750x).
        assertTrue(CryptoPricesCryptoCompare.isNamesake(0.1585, 0.000211))
        assertTrue(CryptoPricesCryptoCompare.isNamesake(0.001, 1.0))
        assertFalse(CryptoPricesCryptoCompare.isNamesake(50.0, 1.0))   // a big move, still the coin
        assertFalse(CryptoPricesCryptoCompare.isNamesake(0.02, 1.0))
        assertFalse("no static price: nothing to judge", CryptoPricesCryptoCompare.isNamesake(1e6, 0.0))
    }

    @Test
    fun aRejectedSymbolHasNoLivePriceAndKeepsItsStaticPrice() {
        assertFalse(CryptoPricesCryptoCompare.noLivePrice("ZZZ"))
        CryptoPricesCryptoCompare.reject("ZZZ")
        assertTrue(CryptoPricesCryptoCompare.noLivePrice("zzz"))
        val assetValue = AssetValue.getInstance()
        assetValue.staticLookup = { if (it == "ZZZ") 0.5 else 0.0 }
        // The namesake's answer reaches the cache as 0.0; the static price is kept instead.
        assetValue.cache.addPrice("ZZZ", 0.0)
        assertEquals(0.5, assetValue.getPricesFromCache(listOf("ZZZ"))["ZZZ"]!!, 0.0)
        // "Delete price caches" forgets it: the next pass judges again.
        CryptoPricesCryptoCompare.forgetRejections()
        assertFalse(CryptoPricesCryptoCompare.noLivePrice("ZZZ"))
        assertTrue("the hand list stays", CryptoPricesCryptoCompare.noLivePrice("GODL"))
    }
}
