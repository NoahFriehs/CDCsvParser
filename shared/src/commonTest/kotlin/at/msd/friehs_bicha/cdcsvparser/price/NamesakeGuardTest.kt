package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.ui.display.walletRow
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A searched CoinGecko id far from the coin's static price is a namesake: the static price stands. */
class NamesakeGuardTest {

    private val clock = CryptoPricesCryptoCompare.now

    @AfterTest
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
        assertFalse(CryptoPricesCryptoCompare.isNamesake(1e6, 0.0), "no static price: nothing to judge")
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
        assertTrue(CryptoPricesCryptoCompare.noLivePrice("GODL"), "the hand list stays")
    }

    @Test
    fun heldTickersWhoseSearchHitsANamesakeAreCurated() {
        // The search's first exact hit for each is another coin (XFI: Xfinance
        // at ~32 EUR); the user's export dates and trade prices name these.
        mapOf(
            "XFI" to "crossfi-2", "TREE" to "treehouse", "MPC" to "partisia-blockchain",
            "BLAZE" to "storyfire", "HAI" to "hackenai", "LL" to "lightlink",
            // Bitpanda's own list names these coins, and its price agrees.
            "AI" to "sleepless-ai", "NIGHT" to "midnight-3", "NPC" to "non-playable-coin", "TAI" to "tars-protocol",
            // ADS was swapped 1:1 into ALKIMI; the search finds Adshares.
            "ADS" to "alkimi-2", "EMT" to "email-token",
        ).forEach { (symbol, id) -> assertEquals(id, CryptoPricesCryptoCompare.curatedId(symbol), symbol) }
        // AAX's only hit is a tokenized Alcoa share, never a Bitpanda airdrop.
        assertTrue(CryptoPricesCryptoCompare.noLivePrice("AAX"))
        // Camino, LayerAI, QnA3 and Neiro Ethereum are not on CoinGecko; its CAM, LAI, GPT and NEIRO are other coins.
        for (symbol in listOf("CAM", "LAI", "GPT", "NEIRO")) {
            assertNull(CryptoPricesCryptoCompare.curatedId(symbol), symbol)
            assertTrue(CryptoPricesCryptoCompare.noLivePrice(symbol), symbol)
        }
    }

    @Test
    fun aRejectionExpiresSoTheIdIsJudgedAgain() {
        var t = 1_000_000_000L
        CryptoPricesCryptoCompare.now = { t }
        CryptoPricesCryptoCompare.reject("ZZY")
        t += CryptoPricesCryptoCompare.REJECTION_TTL_MS - 1
        assertTrue(CryptoPricesCryptoCompare.noLivePrice("ZZY"))
        t += 1
        assertFalse(CryptoPricesCryptoCompare.noLivePrice("ZZY"), "a week later the next pass searches and judges again")
    }

    @Test
    fun theIdCacheKeepsWhenARejectionWasMade() {
        val ttl = CryptoPricesCryptoCompare.REJECTION_TTL_MS
        val now = 5 * ttl
        val mark = CryptoPricesCryptoCompare.rejectionMark(now - 10)
        assertEquals(now - 10, CryptoPricesCryptoCompare.rejectedAt(mark, now))
        assertNull(CryptoPricesCryptoCompare.rejectedAt(CryptoPricesCryptoCompare.rejectionMark(now - ttl), now), "expired")
        assertNull(CryptoPricesCryptoCompare.rejectedAt("#namesake", now), "a mark from before expiry is judged again")
        assertNull(CryptoPricesCryptoCompare.rejectedAt("#namesake:x", now))
        assertNull(CryptoPricesCryptoCompare.rejectedAt("bitcoin", now), "an id, not a rejection")
    }

    @Test
    fun aHeldNamesakeIsMarkedAsValuedAtTheBaselinePrice() {
        val assetValue = AssetValue.getInstance()
        assetValue.staticLookup = { if (it == "ZZX") 0.5 else 0.0 }
        fun held(symbol: String) = Wallet(0, symbol, 10.0)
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
        listOf("BOOST", "GODL", "XVVS").forEach { assertTrue(CryptoPricesCryptoCompare.noLivePrice(it), it) }
        // Gold in grams is priced from PAX Gold (PriceUnits).
        assertFalse(CryptoPricesCryptoCompare.noLivePrice("XAU"))
        assertEquals("pax-gold", CryptoPricesCryptoCompare.curatedId("PAXG"))
    }
}
