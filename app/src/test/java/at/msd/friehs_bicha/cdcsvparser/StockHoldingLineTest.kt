package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.StockHoldingLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The JVM mirror of the core's S line (the same cases the core suite pins). */
class StockHoldingLineTest {

    @Test
    fun buildMatchesTheCoreSetForm() {
        assertEquals(
            "S;s1;AAPL;Apple;1.5;250;2024-03-01",
            StockHoldingLine.buildLine("s1", "AAPL", "Apple", 1.5, 250.0, LocalDate.of(2024, 3, 1)),
        )
        assertEquals(
            "S;s2;VWCE.DE;-;10;-;-",
            StockHoldingLine.buildLine("s2", "VWCE.DE", null, 10.0, null, null),
        )
        assertEquals(
            "S;s3;BRK-B;Berk;;shire;0.25;-;-",
            StockHoldingLine.buildLine("s3", "BRK-B", "Berk;shire", 0.25, null, null),
        )
    }

    @Test
    fun parseListFormWithAndWithoutValue() {
        val priced = StockHoldingLine.parse("S;s1;AAPL;Apple;1.5;250;2024-03-01;val;300")
        assertNotNull(priced)
        assertEquals(300.0, priced!!.valueEur!!, 0.0)
        assertEquals(LocalDate.of(2024, 3, 1), priced.since)
        assertEquals(250.0, priced.costEur!!, 0.0)
        val unpriced = StockHoldingLine.parse("S;s2;VWCE.DE;-;10;-;-;val;-")
        assertNotNull(unpriced)
        assertNull(unpriced!!.valueEur)
        assertNull(unpriced.label)
        assertNull(unpriced.costEur)
        assertNull(unpriced.since)
        assertEquals("Berk;shire", StockHoldingLine.parse("S;s3;BRK-B;Berk;;shire;0.25;-;-")!!.label)
    }

    @Test
    fun rejectsWhatTheCoreRejects() {
        assertNull(StockHoldingLine.parse("S;b1;aapl;-;1;-;-"))
        assertNull(StockHoldingLine.parse("S;b2;AA PL;-;1;-;-"))
        assertNull(StockHoldingLine.parse("S;b3;ABCDEFGHIJKLMNOPQ;-;1;-;-"))
        assertNull(StockHoldingLine.parse("S;b4;AAPL;-;0;-;-"))
        assertNull(StockHoldingLine.parse("S;b6;AAPL;-;1;-5;-"))
        assertNull(StockHoldingLine.parse("S;b7;AAPL;-;1;-;2024-02-30"))
        assertNull(StockHoldingLine.parse("S;b8;AAPL;-;1;-"))
        assertNull(StockHoldingLine.parse("S;b9;AAPL;-;1;-;-;bal;5"))
        assertNull(StockHoldingLine.parse("A;b9;AAPL;-;1;-;-"))
    }

    @Test
    fun symbolVocabulary() {
        assertTrue(StockHoldingLine.isValidSymbol("^GSPC"))
        assertTrue(StockHoldingLine.isValidSymbol("EURUSD=X"))
        assertFalse(StockHoldingLine.isValidSymbol(""))
        assertFalse(StockHoldingLine.isValidSymbol("vwce.de"))
    }
}
