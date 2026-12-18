package at.msd.friehs_bicha.cdcsvparser.app.networth

import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthBridge.Kind
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthBridge.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class NetWorthBridgeTest {

    private val today = LocalDate.of(2026, 3, 15)

    private fun month(m: String, income: Double, spend: Double, fees: Double = 0.0, cash: Double = 0.0, invest: Double = 0.0, bank: Boolean = true) =
        FlowLines.Month(YearMonth.parse(m), income, spend, fees, cash, invest, 0.0, income - spend - fees - cash - invest, bank)

    private fun assertAddsUp(b: NetWorthBridge.Bridge) {
        val steps = (b.incomeEur ?: 0.0) + (b.spendingEur ?: 0.0) + b.marketEur + (b.sheetEur ?: 0.0) + b.otherEur
        assertEquals(b.endEur - b.startEur, steps, 1e-9)
    }

    @Test
    fun investingMovesMoneyWithoutAStep() {
        val priced = listOf("R;2026-01-31;1000;0", "R;2026-02-10;1500;500", "R;2026-02-28;1600;0")
        val bank = listOf(LocalDate.of(2026, 1, 31) to 2000.0, LocalDate.of(2026, 2, 28) to 3500.0)
        val feb = LocalDate.of(2026, 2, 28)
        val b = NetWorthBridge.build(
            Period(Kind.THIS_MONTH), feb, priced, bank, emptyList(), true,
            listOf(month("2026-01", 0.0, 0.0), month("2026-02", 3000.0, 1000.0, invest = 500.0)),
        )!!
        assertEquals(LocalDate.of(2026, 2, 1), b.from)
        assertEquals(3000.0, b.startEur, 1e-9)
        assertEquals(5100.0, b.endEur, 1e-9)
        assertEquals(3000.0, b.incomeEur!!, 1e-9)
        assertEquals(-1000.0, b.spendingEur!!, 1e-9)
        assertEquals(100.0, b.marketEur, 1e-9)
        assertEquals(500.0, b.putInEur, 1e-9)
        assertEquals(0.0, b.sheetEur!!, 1e-9)
        // The bank fell by the 500 it sent and the portfolio took them in: nothing left over.
        assertEquals(0.0, b.otherEur, 1e-9)
        assertNull(b.bankFrom)
        assertAddsUp(b)
    }

    @Test
    fun aMarketLossIsNegative() {
        val priced = listOf("R;2026-02-28;1000;0", "R;2026-03-10;700;0")
        val b = NetWorthBridge.build(Period(Kind.THIS_MONTH), today, priced, emptyList(), emptyList(), true, emptyList())!!
        assertEquals(-300.0, b.marketEur, 1e-9)
        assertAddsUp(b)
    }

    @Test
    fun withoutBankMonthsIncomeAndSpendingAreUnknown() {
        val priced = listOf("R;2026-02-28;1000;0", "R;2026-03-10;1200;100")
        val bank = listOf(LocalDate.of(2026, 2, 28) to 50.0, LocalDate.of(2026, 3, 5) to 80.0)
        val b = NetWorthBridge.build(
            Period(Kind.THIS_MONTH), today, priced, bank, emptyList(), true,
            listOf(month("2026-03", 0.0, 10.0, bank = false)),
        )!!
        assertNull(b.incomeEur)
        assertNull(b.spendingEur)
        assertEquals(100.0, b.marketEur, 1e-9)
        assertEquals(130.0, b.otherEur, 1e-9)   // the 100 put in from outside + the bank's 30
        assertAddsUp(b)
    }

    @Test
    fun bankDataStartingInsideThePeriodIsNamed() {
        val b = NetWorthBridge.build(
            Period(Kind.LAST_12_MONTHS), today, listOf("R;2025-03-01;10;10"), emptyList(), emptyList(), true,
            listOf(month("2025-10", 100.0, 40.0), month("2025-11", 100.0, 40.0)),
        )!!
        assertEquals(LocalDate.of(2025, 4, 1), b.from)
        assertEquals(YearMonth.of(2025, 10), b.bankFrom)
        assertEquals(200.0, b.incomeEur!!, 1e-9)
        assertEquals(-80.0, b.spendingEur!!, 1e-9)
        assertAddsUp(b)
    }

    @Test
    fun theSheetCountsOnlyWhenRecordedAtTheStart() {
        val priced = listOf("R;2026-02-28;1000;0", "R;2026-03-10;1000;0")
        val recorded = listOf("SV;2026-02-01;-500", "SV;2026-03-12;-400")
        val b = NetWorthBridge.build(Period(Kind.THIS_MONTH), today, priced, emptyList(), recorded, false, emptyList())!!
        assertEquals(100.0, b.sheetEur!!, 1e-9)
        assertEquals(500.0, b.startEur, 1e-9)
        assertEquals(600.0, b.endEur, 1e-9)
        assertAddsUp(b)
        // First recorded inside the period: left out of both ends, never a jump.
        val late = listOf("SV;2026-03-12;-400")
        val c = NetWorthBridge.build(Period(Kind.THIS_MONTH), today, priced, emptyList(), late, false, emptyList())!!
        assertNull(c.sheetEur)
        assertEquals(1000.0, c.endEur, 1e-9)
        assertAddsUp(c)
    }

    @Test
    fun nothingToBridge() {
        assertNull(NetWorthBridge.build(Period(Kind.THIS_MONTH), today, emptyList(), emptyList(), emptyList(), true, emptyList()))
        assertNotNull(NetWorthBridge.build(Period(Kind.THIS_MONTH), today, emptyList(), listOf(today to 5.0), emptyList(), true, emptyList()))
    }

    @Test
    fun periodsAndRanges() {
        assertEquals(
            listOf(Period(Kind.LAST_12_MONTHS), Period(Kind.THIS_YEAR), Period(Kind.THIS_MONTH), Period(Kind.YEAR, 2025), Period(Kind.YEAR, 2024)),
            NetWorthBridge.periods(LocalDate.of(2024, 6, 1), today),
        )
        assertEquals(LocalDate.of(2026, 1, 1) to today, NetWorthBridge.range(Period(Kind.THIS_YEAR), today))
        assertEquals(LocalDate.of(2025, 1, 1) to LocalDate.of(2025, 12, 31), NetWorthBridge.range(Period(Kind.YEAR, 2025), today))
    }
}
