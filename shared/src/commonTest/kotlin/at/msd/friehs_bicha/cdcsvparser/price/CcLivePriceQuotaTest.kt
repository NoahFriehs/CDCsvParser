package at.msd.friehs_bicha.cdcsvparser.price

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The live CryptoCompare price path against a key over its quota. */
class CcLivePriceQuotaTest {

    /** Legacy `data/price` over quota: HTTP 200 with an error body. */
    private val overQuota = PriceApi.CcPriceResponse(
        Response = "Error",
        Message = "You are over your rate limit please upgrade your account!",
        Type = 99,
    )

    private class FakeApi(private val reply: () -> ApiResponse<PriceApi.CcPriceResponse>) : PriceApi.CryptoCompareApi {
        var calls = 0
        override fun price(fsym: String, tsyms: String, apiKey: String?): ApiCall<PriceApi.CcPriceResponse> {
            calls++
            val response = reply()
            return ApiCall { response }
        }
    }

    private var nowMs = 1_000_000L

    @Test
    fun `a quota reply stops the calls for the other symbols`() {
        val api = FakeApi { ApiResponse.success(overQuota) }
        val prices = CryptoPricesCryptoCompare(ccApi = api, clockMs = { nowMs })

        assertNull(prices.fetchCryptoCompare("BTC", "k"))
        assertNull(prices.fetchCryptoCompare("ETH", "k"))
        assertNull(prices.fetchCryptoCompare("CRO", "k"))

        assertEquals(1, api.calls)
    }

    @Test
    fun `a 429 stops them too`() {
        val api = FakeApi { ApiResponse.error(429, "{}") }
        val prices = CryptoPricesCryptoCompare(ccApi = api, clockMs = { nowMs })

        prices.fetchCryptoCompare("BTC", "k")
        prices.fetchCryptoCompare("ETH", "k")

        assertEquals(1, api.calls)
    }

    @Test
    fun `CC is asked again after the cooldown`() {
        val api = FakeApi { ApiResponse.success(overQuota) }
        val prices = CryptoPricesCryptoCompare(ccApi = api, clockMs = { nowMs })
        prices.fetchCryptoCompare("BTC", "k")

        nowMs += 2 * 3_600_000L
        prices.fetchCryptoCompare("ETH", "k")

        assertEquals(2, api.calls)
    }

    @Test
    fun `a price reply keeps CC open`() {
        val api = FakeApi { ApiResponse.success(PriceApi.CcPriceResponse(EUR = 2.5)) }
        val prices = CryptoPricesCryptoCompare(ccApi = api, clockMs = { nowMs })

        assertEquals(2.5, prices.fetchCryptoCompare("BTC", "k")!!, 0.0)
        assertEquals(2.5, prices.fetchCryptoCompare("ETH", "k")!!, 0.0)
        assertEquals(2, api.calls)
    }

    @Test
    fun `a ticker without a live price is not asked by its bare name`() {
        val api = FakeApi { ApiResponse.success(PriceApi.CcPriceResponse(EUR = 2.5)) }
        val prices = CryptoPricesCryptoCompare(ccApi = api, clockMs = { nowMs })

        assertNull(prices.fetchCryptoCompare("BOOST", "k"))
        assertEquals(0, api.calls)
    }
}
