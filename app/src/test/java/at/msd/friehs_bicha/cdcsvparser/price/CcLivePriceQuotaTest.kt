package at.msd.friehs_bicha.cdcsvparser.price

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Timeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

/** The live CryptoCompare price path against a key over its quota. */
class CcLivePriceQuotaTest {

    /** Legacy `data/price` over quota: HTTP 200 with an error body. */
    private val overQuota = PriceApi.CcPriceResponse(
        Response = "Error",
        Message = "You are over your rate limit please upgrade your account!",
        Type = 99,
    )

    private class FakeApi(private val reply: () -> Response<PriceApi.CcPriceResponse>) : PriceApi.CryptoCompareApi {
        var calls = 0
        override fun price(fsym: String, tsyms: String, apiKey: String?): Call<PriceApi.CcPriceResponse> {
            calls++
            return FakeCall(reply())
        }
    }

    private class FakeCall(private val response: Response<PriceApi.CcPriceResponse>) : Call<PriceApi.CcPriceResponse> {
        override fun execute() = response
        override fun enqueue(callback: Callback<PriceApi.CcPriceResponse>) = callback.onResponse(this, response)
        override fun isExecuted() = true
        override fun cancel() {}
        override fun isCanceled() = false
        override fun clone(): Call<PriceApi.CcPriceResponse> = FakeCall(response)
        override fun request(): Request = Request.Builder().url("https://example.invalid/").build()
        override fun timeout(): Timeout = Timeout.NONE
    }

    private var nowMs = 1_000_000L

    @Test
    fun `a quota reply stops the calls for the other symbols`() {
        val api = FakeApi { Response.success(overQuota) }
        val prices = CryptoPricesCryptoCompare(ccApi = api, clockMs = { nowMs })

        assertNull(prices.fetchCryptoCompare("BTC", "k"))
        assertNull(prices.fetchCryptoCompare("ETH", "k"))
        assertNull(prices.fetchCryptoCompare("CRO", "k"))

        assertEquals(1, api.calls)
    }

    @Test
    fun `a 429 stops them too`() {
        val api = FakeApi { Response.error(429, "{}".toResponseBody("application/json".toMediaType())) }
        val prices = CryptoPricesCryptoCompare(ccApi = api, clockMs = { nowMs })

        prices.fetchCryptoCompare("BTC", "k")
        prices.fetchCryptoCompare("ETH", "k")

        assertEquals(1, api.calls)
    }

    @Test
    fun `CC is asked again after the cooldown`() {
        val api = FakeApi { Response.success(overQuota) }
        val prices = CryptoPricesCryptoCompare(ccApi = api, clockMs = { nowMs })
        prices.fetchCryptoCompare("BTC", "k")

        nowMs += 2 * 3_600_000L
        prices.fetchCryptoCompare("ETH", "k")

        assertEquals(2, api.calls)
    }

    @Test
    fun `a price reply keeps CC open`() {
        val api = FakeApi { Response.success(PriceApi.CcPriceResponse(EUR = 2.5)) }
        val prices = CryptoPricesCryptoCompare(ccApi = api, clockMs = { nowMs })

        assertEquals(2.5, prices.fetchCryptoCompare("BTC", "k")!!, 0.0)
        assertEquals(2.5, prices.fetchCryptoCompare("ETH", "k")!!, 0.0)
        assertEquals(2, api.calls)
    }
}
