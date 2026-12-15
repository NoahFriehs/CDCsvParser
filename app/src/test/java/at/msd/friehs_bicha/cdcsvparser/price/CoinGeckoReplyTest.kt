package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.price.CryptoPricesCryptoCompare.Companion.CgReply
import org.junit.Assert.assertEquals
import org.junit.Test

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
            assertEquals("HTTP $code", CgReply.FAILED, CryptoPricesCryptoCompare.cgReply(code))
        }
    }
}
