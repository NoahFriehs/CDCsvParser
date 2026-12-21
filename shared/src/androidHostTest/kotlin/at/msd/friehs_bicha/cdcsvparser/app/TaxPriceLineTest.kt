package at.msd.friehs_bicha.cdcsvparser.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.datetime.LocalDate

/** The entered tax price: its sheet line, and how it answers the tax pass's needs. */
class TaxPriceLineTest {

    private val day = LocalDate(2021, 5, 1)

    @Test
    fun theLineRoundTripsAndItsIdIsSheetSafe() {
        val p = TaxPriceLine("PX", "BTC", day, 47000.5)
        assertEquals("TP;PX-BTC-2021-05-01;PX;BTC;2021-05-01;47000.5", p.line())
        assertEquals(p, TaxPriceLine.parse(p.line()))
        assertEquals("PX;BTC;2021-05-01", p.need)
        // A ticker with a dot still gives an id of letters, digits and '-'.
        assertEquals("PX-BRK-B-2021-05-01", TaxPriceLine.idOf("PX", "BRK.B", day))
        assertEquals("TPFX-USD-2021-05-01", TaxPriceLine.keyOf("FX", "USD", day))
        // A tiny coin price keeps its digits.
        assertEquals("TP;PX-FUN-2021-05-01;PX;FUN;2021-05-01;0.000013", TaxPriceLine("PX", "FUN", day, 1.3e-5).line())
    }

    @Test
    fun aBrokenLineIsNoPrice() {
        assertNull(TaxPriceLine.parse("TP;x;PX;BTC;2021-05-01;0"))
        assertNull(TaxPriceLine.parse("TP;x;XX;BTC;2021-05-01;1"))
        assertNull(TaxPriceLine.parse("TP;x;PX;BTC;2021-5-1;1"))
        assertNull(TaxPriceLine.parse("TP;x;PX;;2021-05-01;1"))
        assertNull(TaxPriceLine.parse("QW;y2024;2024;5"))
    }

    @Test
    fun aMissingPriceTakesItsKindFromTheTaxPassNeeds() {
        // A trade valued in a coin asks for that coin's FX rate.
        val needs = listOf("FX;OOB;2021-05-01", "PX;GODL;2021-05-01")
        assertEquals(Triple("FX", "OOB", day), TaxPriceLine.needOf("OOB 2021-05-01", needs))
        assertEquals(Triple("PX", "GODL", day), TaxPriceLine.needOf("GODL 2021-05-01", needs))
        // No matching need: a currency's rate, else a coin's price.
        assertEquals(Triple("FX", "USD", day), TaxPriceLine.needOf("USD 2021-05-01", emptyList()))
        assertEquals(Triple("PX", "CAT", day), TaxPriceLine.needOf("CAT 2021-05-01", emptyList()))
        assertNull(TaxPriceLine.needOf("GODL", needs))
    }

    @Test
    fun anEnteredPriceFillsOnlyWhatTheHistoryCannotAnswer() {
        val d = { s: String -> LocalDate.parse(s).toEpochDays() }
        val coins = mapOf("BTC" to listOf(d("2021-04-30") to 46000.0))
        val manual = TaxPriceLine.manual(
            listOf(
                TaxPriceLine("PX", "BTC", day, 47000.0).line(),           // the history has this day
                TaxPriceLine("PX", "GODL", day, 0.0002).line(),           // it has no GODL at all
                TaxPriceLine("FX", "USD", day, 0.83).line(),
                "TP;broken",
            ),
        )
        assertEquals(3, manual.size)
        val spec = TaxLines.priceSpec(
            listOf("PX;BTC;2021-05-01", "PX;GODL;2021-05-01", "FX;USD;2021-05-01", "PX;CAT;2021-05-01"),
            fx = emptyMap(),
            coins = coins,
            manual = manual,
        )
        assertEquals("PX;BTC;2021-05-01;46000.0|PX;GODL;2021-05-01;2.0E-4|FX;USD;2021-05-01;0.83", spec)
        assertNull(TaxLines.historyPrice("PX;GODL;2021-05-01", emptyMap(), coins))
    }
}
