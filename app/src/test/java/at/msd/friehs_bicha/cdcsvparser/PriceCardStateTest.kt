package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.PriceCardState
import at.msd.friehs_bicha.cdcsvparser.core.priceCardState
import org.junit.Assert.assertEquals
import org.junit.Test

class PriceCardStateTest {

    @Test
    fun anyKnownPriceShowsRealTotalsWhateverTheFlags() {
        assertEquals(PriceCardState.PRICED, priceCardState(anyKnown = true, connected = false, rateLimited = false))
        assertEquals(PriceCardState.PRICED, priceCardState(anyKnown = true, connected = true, rateLimited = true))
    }

    @Test
    fun noInternetOnlyWhenTheConnectionFlagIsDown() {
        assertEquals(PriceCardState.OFFLINE, priceCardState(anyKnown = false, connected = false, rateLimited = false))
        // A rate-limit cooldown while connected is not an outage.
        assertEquals(PriceCardState.BUSY, priceCardState(anyKnown = false, connected = true, rateLimited = true))
        assertEquals(PriceCardState.LOADING, priceCardState(anyKnown = false, connected = true, rateLimited = false))
    }
}
