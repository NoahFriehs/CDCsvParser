package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.ui.display.walletRow
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import java.math.BigDecimal
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A searched CoinGecko id far from the coin's static price is a namesake: the static price stands. */
class NamesakeGuardTest {

    private val clock = CryptoPricesCryptoCompare.now

    @After
    fun tearDown() {
        CryptoPricesCryptoCompare.now = clock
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

    @Test
    fun heldTickersWhoseSearchHitsANamesakeAreCurated() {
        // The search's first exact hit for each is another coin (XFI: Xfinance
        // at ~32 EUR); the user's export dates and trade prices name these.
        mapOf(
            "XFI" to "crossfi-2", "TREE" to "treehouse", "MPC" to "partisia-blockchain",
            "BLAZE" to "storyfire", "HAI" to "hackenai", "LL" to "lightlink",
        ).forEach { (symbol, id) -> assertEquals(symbol, id, CryptoPricesCryptoCompare.curatedId(symbol)) }
        // AAX's only hit is a tokenized Alcoa share, never a Bitpanda airdrop.
        assertTrue(CryptoPricesCryptoCompare.noLivePrice("AAX"))
    }

    @Test
    fun aRejectionExpiresSoTheIdIsJudgedAgain() {
        var t = 1_000_000_000L
        CryptoPricesCryptoCompare.now = { t }
        CryptoPricesCryptoCompare.reject("ZZY")
        t += CryptoPricesCryptoCompare.REJECTION_TTL_MS - 1
        assertTrue(CryptoPricesCryptoCompare.noLivePrice("ZZY"))
        t += 1
        assertFalse("a week later the next pass searches and judges again", CryptoPricesCryptoCompare.noLivePrice("ZZY"))
    }

    @Test
    fun theIdCacheKeepsWhenARejectionWasMade() {
        val ttl = CryptoPricesCryptoCompare.REJECTION_TTL_MS
        val now = 5 * ttl
        val mark = CryptoPricesCryptoCompare.rejectionMark(now - 10)
        assertEquals(now - 10, CryptoPricesCryptoCompare.rejectedAt(mark, now))
        assertNull("expired", CryptoPricesCryptoCompare.rejectedAt(CryptoPricesCryptoCompare.rejectionMark(now - ttl), now))
        assertEquals("a mark from before expiry counts from now", now, CryptoPricesCryptoCompare.rejectedAt("#namesake", now))
        assertNull(CryptoPricesCryptoCompare.rejectedAt("#namesake:x", now))
        assertNull("an id, not a rejection", CryptoPricesCryptoCompare.rejectedAt("bitcoin", now))
    }

    @Test
    fun aHeldNamesakeIsMarkedAsValuedAtTheBaselinePrice() {
        val assetValue = AssetValue.getInstance()
        assetValue.staticLookup = { if (it == "ZZX") 0.5 else 0.0 }
        fun held(symbol: String) = Wallet(symbol, BigDecimal(10), BigDecimal.ZERO, BigDecimal.ZERO)
        assertFalse(walletRow(held("ZZX")).baselinePrice)
        CryptoPricesCryptoCompare.reject("ZZX")
        val row = walletRow(held("ZZX"))
        assertTrue(row.baselinePrice)
        assertEquals(5.0, row.assetValue, 1e-9)
        // Rejected without a baseline price: no price at all, not a baseline one.
        CryptoPricesCryptoCompare.reject("ZZW")
        val none = walletRow(held("ZZW"))
        assertTrue(none.unpriced)
        assertFalse(none.baselinePrice)
    }

    @Test
    fun aCuratedSymbolIsNeverHeldAtTheBaselineByAnOlderRejection() {
        // An id cache written before VVS got its curated id still carries the rejection.
        CryptoPricesCryptoCompare.reject("VVS")
        assertFalse(CryptoPricesCryptoCompare.noLivePrice("VVS"))
    }

    @Test
    fun heldNamesakeTickersAreCuratedAndLeaveTheBlocklist() {
        // Checked against the user's exports and CoinGecko's list (2026-12-11).
        assertEquals("vvs-finance", CryptoPricesCryptoCompare.curatedId("VVS"))
        assertEquals("rwax", CryptoPricesCryptoCompare.curatedId("APP"))
        assertEquals("apenft", CryptoPricesCryptoCompare.curatedId("NFT"))
        assertEquals("simon-s-cat", CryptoPricesCryptoCompare.curatedId("CAT"))
        assertEquals("fomo-3", CryptoPricesCryptoCompare.curatedId("FOMO"))
        assertFalse(CryptoPricesCryptoCompare.noLivePrice("NFT"))
        assertFalse(CryptoPricesCryptoCompare.noLivePrice("CAT"))
        // No CoinGecko coin is the held one: still no live price.
        listOf("BOOST", "GODL", "XVVS").forEach { assertTrue(it, CryptoPricesCryptoCompare.noLivePrice(it)) }
        // Gold in grams is priced from PAX Gold (PriceUnits).
        assertFalse(CryptoPricesCryptoCompare.noLivePrice("XAU"))
        assertEquals("pax-gold", CryptoPricesCryptoCompare.curatedId("PAXG"))
    }
}
