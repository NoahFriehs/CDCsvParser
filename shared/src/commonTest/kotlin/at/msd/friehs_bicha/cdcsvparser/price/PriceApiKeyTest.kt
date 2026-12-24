package at.msd.friehs_bicha.cdcsvparser.price

import io.ktor.http.Url
import kotlin.test.Test
import kotlin.test.assertEquals

/** JVM tests for the API key precedence. */
class PriceApiKeyTest {

    @Test
    fun `runtime key wins over the build-time key`() {
        assertEquals("user-key", PriceApiKey.resolve("user-key", "demo-key"))
    }

    @Test
    fun `blank runtime key falls back to the build-time key`() {
        assertEquals("demo-key", PriceApiKey.resolve("", "demo-key"))
        assertEquals("demo-key", PriceApiKey.resolve("   ", "demo-key"))
    }

    @Test
    fun `whitespace around the runtime key is trimmed`() {
        assertEquals("user-key", PriceApiKey.resolve("  user-key  ", ""))
    }

    @Test
    fun `both empty stays keyless`() {
        assertEquals("", PriceApiKey.resolve("", ""))
    }

    @Test
    fun `release build config is keyless - runtime key is the only channel`() {
        // BuildConfig of a release build is "" for both providers.
        assertEquals("user-key", PriceApiKey.resolve("user-key", ""))
        assertEquals("", PriceApiKey.resolve("", ""))
    }

    @Test
    fun `a redirect takes the new query and never leaves https`() {
        val from = Url("https://api.example.com/old?ids=btc&api_key=K")
        assertEquals("https://api.example.com/new?ids=btc", redirectedTo(from, "/new?ids=btc").toString())
        assertEquals("https://api.example.com/new", redirectedTo(from, "/new").toString())
        assertEquals(null, redirectedTo(from, "http://api.example.com/new"))
        assertEquals("http://home.lan/b", redirectedTo(Url("http://home.lan/a"), "/b").toString())
    }
}
