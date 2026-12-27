package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WatchItemLineTest {

    private fun day(d: Int) = LocalDate(2026, 1, d)

    @Test
    fun buildsAndParsesTheSheetLine() {
        val line = WatchItemLine.buildLine("w1", Instrument("EUNL.DE"), day(15))
        assertEquals("W;w1;EUNL.DE;2026-01-15", line)
        assertEquals(WatchItemLine("w1", "EUNL.DE", day(15)), WatchItemLine.parse(line))
        assertNull(WatchItemLine.parse("W;w1;btc;2026-01-15"))
        assertNull(WatchItemLine.parse("W;w1;BTC;2026-02-30"))
        assertNull(WatchItemLine.parse("S;w1;BTC;2026-01-15"))
    }

    @Test
    fun symbolVocabulary() {
        assertTrue(WatchItemLine.isValidSymbol("^GSPC"))
        assertTrue(WatchItemLine.isValidSymbol("EURUSD=X"))
        assertFalse(WatchItemLine.isValidSymbol(""))
        assertFalse(WatchItemLine.isValidSymbol("vwce.de"))
        assertFalse(WatchItemLine.isValidSymbol("ABCDEFGHIJKLMNOPQ"))
    }

    @Test
    fun backtestBuysAtTheCloseOfTheDayOrBefore() {
        val closes = listOf(day(2).toEpochDays() to 100.0, day(5).toEpochDays() to 80.0, day(9).toEpochDays() to 120.0)
        val r = Backtest.run(1000.0, day(4), closes)!!
        assertEquals(day(2), r.buyDay)
        assertEquals(10.0, r.units, 1e-9)
        assertEquals(1200.0, r.valueEur, 1e-9)
        assertEquals(200.0, r.profitEur, 1e-9)
        assertEquals(0.2, r.change, 1e-9)
        assertEquals(day(9), r.lastDay)
        // Before the data starts, or no money: nothing to show.
        assertNull(Backtest.run(1000.0, day(1), closes))
        assertNull(Backtest.run(0.0, day(4), closes))
    }

    @Test
    fun changeSinceFallsBackToTheFirstClose() {
        val closes = listOf(day(2).toEpochDays() to 100.0, day(9).toEpochDays() to 150.0)
        assertEquals(0.5, Backtest.changeSince(day(5), closes)!!, 1e-9)
        assertEquals(0.5, Backtest.changeSince(day(1), closes)!!, 1e-9)
        assertEquals(0.0, Backtest.changeSince(day(9), closes)!!, 1e-9)
        assertNull(Backtest.changeSince(day(5), emptyList()))
        // The caption names the day the change is measured from.
        assertEquals(day(5), Backtest.changeFrom(day(5), closes))
        assertEquals(day(2), Backtest.changeFrom(day(1), closes))
        assertNull(Backtest.changeFrom(day(5), emptyList()))
    }

    @Test
    fun aPickedEntryCarriesItsKindAndName() {
        val sui = Instrument("SUI", InstrumentKind.COIN, "Sui; the coin")
        val line = WatchItemLine.buildLine("w1", sui, day(15))
        assertEquals("W;w1;SUI;2026-01-15;COIN;Sui;; the coin", line)
        assertEquals(sui, WatchItemLine.parse(line)?.instrument)
        assertNull(WatchItemLine.parse("W;w1;SUI;2026-01-15;BOND;x"))
        assertNull(WatchItemLine.parse("W;w1;SUI;2026-01-15;COIN"))
    }
}
