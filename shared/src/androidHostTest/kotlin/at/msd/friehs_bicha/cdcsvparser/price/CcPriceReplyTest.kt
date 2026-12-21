package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.price.CryptoPricesCryptoCompare.Companion.ccPriceOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CcPriceReplyTest {

    @Test
    fun priceReplyYieldsThePrice() {
        assertEquals(42_000.5, ccPriceOf(PriceApi.CcPriceResponse(EUR = 42_000.5))!!, 0.0)
    }

    @Test
    fun unknownMarketIsAKnownZero() {
        val reply = PriceApi.CcPriceResponse(
            Response = "Error",
            Message = "cccagg_or_exchange market does not exist for this coin pair (NOPE-EUR)",
        )
        assertEquals(0.0, ccPriceOf(reply)!!, 0.0)
    }

    @Test
    fun zeroPriceReplyIsNoAnswer() {
        assertNull(ccPriceOf(PriceApi.CcPriceResponse(EUR = 0.0)))
        assertNull(ccPriceOf(PriceApi.CcPriceResponse(EUR = -1.0)))
        assertNull(ccPriceOf(PriceApi.CcPriceResponse(EUR = Double.NaN)))
    }

    @Test
    fun rateLimitReplyIsNoAnswer() {
        val reply = PriceApi.CcPriceResponse(
            Response = "Error",
            Message = "You are over your rate limit please upgrade your account!",
        )
        assertNull(ccPriceOf(reply))
    }

    @Test
    fun emptyReplyIsNoAnswer() {
        assertNull(ccPriceOf(null))
        assertNull(ccPriceOf(PriceApi.CcPriceResponse()))
    }
}
