package at.msd.friehs_bicha.cdcsvparser.price

import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StockPriceEntryTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun aStoredQuoteFromBeforeTheMarkReadsAsAYahooQuote() {
        val old = json.decodeFromString<StockPriceStore.Entry>("""{"currentEur":232.1,"fetchedAtSec":1}""")
        assertFalse(old.estimated)
    }

    @Test
    fun anOnvistaFallbackKeepsItsMarkThroughTheFile() {
        val entry = StockPriceStore.Entry(currentEur = 232.1, fetchedAtSec = 1, estimated = true)
        val back = json.decodeFromString<StockPriceStore.Entry>(json.encodeToString(StockPriceStore.Entry.serializer(), entry))
        assertTrue(back.estimated)
    }
}
