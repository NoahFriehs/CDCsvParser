package at.msd.friehs_bicha.cdcsvparser.price

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Gold held in grams (Bitpanda Metals) priced from PAX Gold, one troy ounce. */
class PriceUnitsTest {

    @Test
    fun goldInGramsIsAPaxGoldOunceDividedByItsGrams() {
        assertEquals("PAXG", PriceUnits.quotedAs("XAU"))
        assertEquals("PAXG", PriceUnits.quotedAs("xau"))
        // 3 420,74 EUR per ounce (2026-12-11) = 109,98 EUR per gram.
        assertEquals(109.98, PriceUnits.toHeldUnit("XAU", 3420.74), 0.01)
    }

    @Test
    fun everyOtherSymbolIsItsOwnQuote() {
        assertNull(PriceUnits.quotedAs("PAXG"))
        assertNull(PriceUnits.quotedAs("BTC"))
        assertEquals(43_000.0, PriceUnits.toHeldUnit("BTC", 43_000.0), 0.0)
    }
}
