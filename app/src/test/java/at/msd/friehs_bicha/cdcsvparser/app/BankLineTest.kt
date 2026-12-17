package at.msd.friehs_bicha.cdcsvparser.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The core's BANK / BANKSERIES lines and the BK sheet line. */
class BankLineTest {

    @Test
    fun readsTheBankQuery() {
        val s = BankSummary.parse(
            listOf(
                "BANK;Sparkasse Stmk;60188.28;200305.01;260493.29;200305.01;0;2023-01-02",
                "BANK;Giro;;2;-12.5;0;0;12.5;1;2024-05-01",
                "CARDROWS;7",
            ),
        )!!
        assertEquals(2, s.accounts.size)
        assertEquals("Giro;2", s.accounts[1].name)   // ';;' is a literal ';'
        assertEquals(60175.78, s.balance, 1e-9)
        assertEquals(200305.01, s.spent, 1e-9)
        assertEquals(LocalDate.of(2023, 1, 2), s.accounts[0].firstDay)
        assertFalse(s.anchored)
        assertTrue(s.accounts[1].anchored)
        assertEquals(7, s.cardRows)
        assertEquals(BankSummary(emptyList(), 0), BankSummary.parse(listOf("CARDROWS;0")))
        assertNull(BankSummary.parse(listOf("BANK;x;1;2")))
        assertNull(BankSummary.parse(listOf("NOPE;1")))
    }

    @Test
    fun readsTheBankSeries() {
        val days = BankSummary.parseSeries(listOf("BD;2023-01-02;-84.52", "BD;bad;1", "BD;2023-01-03;10"))
        assertEquals(listOf(LocalDate.of(2023, 1, 2) to -84.52, LocalDate.of(2023, 1, 3) to 10.0), days)
    }

    @Test
    fun buildsAndReadsTheKnownBalanceLine() {
        val id = BankBalanceLine.idFor("Sparkasse Stmk")
        assertEquals(id, BankBalanceLine.idFor("Sparkasse Stmk"))
        assertTrue(id.matches(Regex("[A-Za-z0-9-]{1,64}")))
        val line = BankBalanceLine(id, "A;B", LocalDate.of(2024, 12, 31), -250.5).toLine()
        assertEquals("BK;$id;A;;B;2024-12-31;-250.5", line)
        assertEquals(BankBalanceLine(id, "A;B", LocalDate.of(2024, 12, 31), -250.5), BankBalanceLine.parse(line))
        assertEquals("10000", BankBalanceLine.signedCents(10000.0))
        assertEquals("4812.33", BankBalanceLine.signedCents(4812.334))
        assertNull(BankBalanceLine.parse("BK;x;;2024-01-01;1"))
        assertNull(BankBalanceLine.parse("BK;x;A;2024-02-30;1"))
    }
}
