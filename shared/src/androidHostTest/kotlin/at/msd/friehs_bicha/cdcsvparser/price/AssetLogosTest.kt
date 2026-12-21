package at.msd.friehs_bicha.cdcsvparser.price

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which logos a pass fetches: coins without a fresh logo; securities, EUR and odd codes never. */
class AssetLogosTest {

    @Test
    fun dueListsCoinsWithoutAFreshLogo() {
        val now = 100L * AssetLogos.REFRESH_MS
        val fetched = mapOf("BTC" to now - 1_000L, "ETH" to now - AssetLogos.REFRESH_MS)
        assertEquals(
            listOf("ETH", "CRO"),
            AssetLogos.due(listOf("BTC", "ETH", "CRO", "EUR", "IE00B4L5Y983", "A;B", "", "CRO"), fetched, now),
        )
    }
}
