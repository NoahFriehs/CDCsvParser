package at.msd.friehs_bicha.cdcsvparser.price

import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PriceApiKeyHostTest {

    private fun get(url: String) = Request.Builder().url(url).build()

    @Test
    fun cryptoCompareKeyStaysOnCryptoCompare() {
        val out = PriceApi.keyedForHost(get("https://min-api.cryptocompare.com/data/price?fsym=BTC&api_key=k"), "")
        assertEquals("k", out.url.queryParameter("api_key"))
    }

    @Test
    fun cryptoCompareKeyReachesTheCoinDeskDataApi() {
        val out = PriceApi.keyedForHost(get("https://data-api.coindesk.com/index/cc/v1/historical/days?api_key=k"), "")
        assertEquals("k", out.url.queryParameter("api_key"))
    }

    @Test
    fun cryptoCompareKeyIsDroppedOnALookalikeHost() {
        val out = PriceApi.keyedForHost(get("https://notcoindesk.com/x?api_key=k"), "")
        assertNull(out.url.queryParameter("api_key"))
    }

    @Test
    fun cryptoCompareKeyIsDroppedOnAnotherHost() {
        val out = PriceApi.keyedForHost(get("https://evil.example/data/price?fsym=BTC&api_key=k"), "")
        assertNull(out.url.queryParameter("api_key"))
        assertEquals("BTC", out.url.queryParameter("fsym"))
    }

    @Test
    fun coinGeckoHeaderOnlyForCoinGecko() {
        assertEquals("g", PriceApi.keyedForHost(get("https://api.coingecko.com/api/v3/ping"), "g").header("x-cg-demo-api-key"))
        assertNull(PriceApi.keyedForHost(get("https://notcoingecko.com/x"), "g").header("x-cg-demo-api-key"))
        assertNull(PriceApi.keyedForHost(get("https://api.coingecko.com/api/v3/ping"), "").header("x-cg-demo-api-key"))
    }
}
