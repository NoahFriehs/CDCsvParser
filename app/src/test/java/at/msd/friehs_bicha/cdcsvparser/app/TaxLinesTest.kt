package at.msd.friehs_bicha.cdcsvparser.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TaxLinesTest {

    @Test
    fun parsesTheCoreOverview() {
        val o = TaxLines.parse(
            listOf(
                "TY;2023;0;7500;20000;-7500;0;1;1",
                "TY;2024;7800;0;0;7800;2145;2;0",
                "TD;2023-03-01;BTC;1;20000;8000;12000;ALT",
                "TD;2023-03-01;BTC;0.5;10000;17500;-7500;NEU",
                "TW;UNCOVERED;ETH;0.5",
                "TW;NOPRICE;USD;2022-01-10",
                "TW;SKIPPED;sell;2",
                "TY;broken",
            ),
        )
        assertEquals(listOf(2024, 2023), o.years.map { it.year })
        assertEquals(2145.0, o.years[0].estimateEur, 0.0)
        assertEquals(-7500.0, o.years[1].netEur, 0.0)
        assertEquals(1, o.years[1].rewards)
        assertEquals(2, o.disposals.size)
        assertTrue(o.disposals[0].alt)
        assertFalse(o.disposals[1].alt)
        assertEquals(LocalDate.of(2023, 3, 1), o.disposals[1].date)
        assertEquals(0.5, o.uncovered["ETH"]!!, 0.0)
        assertEquals(listOf("USD 2022-01-10"), o.missingPrices)
        assertEquals(mapOf("sell" to 2), o.skipped)
    }

    @Test
    fun answersEachNeedWithTheLastCloseAtOrBeforeItsDay() {
        val day = { s: String -> LocalDate.parse(s).toEpochDay() }
        val fx = mapOf("USD" to listOf(day("2022-01-07") to 0.88, day("2022-01-11") to 0.9))
        val coins = mapOf("BTC" to listOf(day("2019-12-31") to 6400.0))
        val spec = TaxLines.priceSpec(
            listOf("FX;USD;2022-01-09", "PX;BTC;2020-01-01", "PX;BTC;2020-03-01", "FX;GBP;2022-01-09", "junk"),
            fx,
            coins,
        )
        // Sunday 2022-01-09 takes Friday's close; BTC two months after its
        // last close is too far back; GBP has no series.
        assertEquals("FX;USD;2022-01-09;0.88|PX;BTC;2020-01-01;6400.0", spec)
    }
}
