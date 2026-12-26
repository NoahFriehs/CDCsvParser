package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.price.CryptoPricesCryptoCompare.Companion.CgReply
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A CoinGecko reply that is neither 2xx nor 429 (a 5xx, a refused key) is
 * a failed call: it must not reset the rate-limit escalation, and a
 * search that failed must not cache the coin as "not in the catalog".
 */
class CoinGeckoReplyTest {

    @Test
    fun onlyA2xxIsASuccess() {
        assertEquals(CgReply.OK, CryptoPricesCryptoCompare.cgReply(200))
        assertEquals(CgReply.RATE_LIMITED, CryptoPricesCryptoCompare.cgReply(429))
        for (code in listOf(401, 403, 500, 502, 503)) {
            assertEquals(CgReply.FAILED, CryptoPricesCryptoCompare.cgReply(code), "HTTP $code")
        }
    }

    /** A daily point is stamped at midnight and is the close of the day that ends there; the running one is today's. */
    @Test
    fun aMidnightPointIsTheCloseOfTheDayBefore() {
        val day = 86_400_000.0
        assertEquals(19_999, CryptoPricesCryptoCompare.closeDayOf(20_000 * day))
        assertEquals(20_000, CryptoPricesCryptoCompare.closeDayOf(20_000 * day + 1))
        assertEquals(20_000, CryptoPricesCryptoCompare.closeDayOf(20_001 * day - 1))
    }

    @Test
    fun anIssuersOutageIsNoAnswer() {
        for (code in listOf(429, 500, 503)) assertEquals(true, FundHoldings.isOutage("www.amundietf.de", code), "$code")
        assertEquals(false, FundHoldings.isOutage("www.amundietf.de", 404))
        // Xtrackers answers 500 for another issuer's fund.
        assertEquals(false, FundHoldings.isOutage("etf.dws.com", 500))
        assertEquals(true, FundHoldings.isOutage("etf.dws.com", 503))
    }
}
