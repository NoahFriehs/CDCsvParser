package at.msd.friehs_bicha.cdcsvparser.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.datetime.LocalDate

class ReceivedMarkTest {

    @Test
    fun aPaymentLineCarriesNoCost() {
        val mark = ReceivedMark("ETH", "2024-02-02 10:00", 0.25, gift = false)
        assertEquals("GI;ETH-2024-02-02-10-00-0-25;ETH;2024-02-02 10:00;0.25;INCOME;-;-", mark.line())
        assertEquals(mark, ReceivedMark.parse(mark.line()))
    }

    @Test
    fun aGiftKeepsTheDonorsCostAndDayTogether() {
        val full = ReceivedMark("BTC", "2024-03-01 09:30", 0.01, true, 150.5, LocalDate(2020, 6, 1))
        assertTrue(full.line().endsWith(";GIFT;150.5;2020-06-01"))
        assertEquals(full, ReceivedMark.parse(full.line()))
        // A cost without its day is written as neither (the core takes both or none).
        assertTrue(ReceivedMark("BTC", "2024-03-01 09:30", 0.01, true, 150.5, null).line().endsWith(";GIFT;-;-"))
    }

    @Test
    fun theIdIsStableAndSheetSafe() {
        val id = ReceivedMark.idOf("BTC", "2024-03-01 09:30", 0.123456789012)
        assertTrue(id, id.matches(Regex("[A-Za-z0-9-]+")))
        assertEquals("GI$id", ReceivedMark.keyOf("BTC", "2024-03-01 09:30", 0.123456789012))
        assertNull(ReceivedMark.parse("GI;x;BTC;2024-03-01 09:30;0;GIFT;-;-"))
    }

    @Test
    fun theTaxOverviewReadsPaymentsAndMissingGiftCosts() {
        val o = TaxLines.parse(listOf("TOI;2024;2000", "TW;GIFTBASIS;BTC;2024-03-01", "TI;PAIDIN:2024;7"))
        assertEquals(2000.0, o.otherIncome[2024]!!, 1e-9)
        assertEquals(listOf("BTC 2024-03-01"), o.giftBasis)
        assertEquals(listOf(2024), o.allYears)
        assertEquals(listOf(7), o.rows["PAIDIN:2024"])
        assertFalse(TaxLines.parse(listOf("TOI;x;1")).otherIncome.isNotEmpty())
    }
}
