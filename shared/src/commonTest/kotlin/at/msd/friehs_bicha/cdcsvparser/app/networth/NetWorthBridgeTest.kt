package at.msd.friehs_bicha.cdcsvparser.app.networth

import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthBridge.Kind
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthBridge.Period
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class NetWorthBridgeTest {

    private val today = LocalDate(2026, 3, 15)

    private fun month(m: String, income: Double, spend: Double, fees: Double = 0.0, cash: Double = 0.0, invest: Double = 0.0, bank: Boolean = true) =
        FlowLines.Month(YearMonth.parse(m), income, spend, fees, cash, invest, 0.0, income - spend - fees - cash - invest, bank)

    private fun assertAddsUp(b: NetWorthBridge.Bridge) {
        val steps = (b.incomeEur ?: 0.0) + (b.spendingEur ?: 0.0) + b.marketEur + (b.sheetEur ?: 0.0) + b.otherEur
        assertEquals(b.endEur - b.startEur, steps, 1e-9)
    }

    @Test
    fun investingMovesMoneyWithoutAStep() {
        val priced = listOf("R;2026-01-31;1000;0", "R;2026-02-10;1500;500", "R;2026-02-28;1600;0")
        val bank = listOf(LocalDate(2026, 1, 31) to 2000.0, LocalDate(2026, 2, 28) to 3500.0)
        val feb = LocalDate(2026, 2, 28)
        val b = NetWorthBridge.build(
            Period(Kind.THIS_MONTH), feb, priced, bank, emptyList(), true,
            listOf(month("2026-01", 0.0, 0.0), month("2026-02", 3000.0, 1000.0, invest = 500.0)),
        )!!
        assertEquals(LocalDate(2026, 2, 1), b.from)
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
        val bank = listOf(LocalDate(2026, 2, 28) to 50.0, LocalDate(2026, 3, 5) to 80.0)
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
        assertEquals(LocalDate(2025, 4, 1), b.from)
        assertEquals(YearMonth(2025, 10), b.bankFrom)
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
            NetWorthBridge.periods(LocalDate(2024, 6, 1), today),
        )
        // In December the last twelve months are this year: one chip, not two with the same figures.
        assertEquals(
            listOf(Period(Kind.THIS_YEAR), Period(Kind.THIS_MONTH), Period(Kind.YEAR, 2025)),
            NetWorthBridge.periods(LocalDate(2025, 6, 1), LocalDate(2026, 12, 26)),
        )
        assertEquals(LocalDate(2026, 1, 1) to today, NetWorthBridge.range(Period(Kind.THIS_YEAR), today))
        assertEquals(LocalDate(2025, 1, 1) to LocalDate(2025, 12, 31), NetWorthBridge.range(Period(Kind.YEAR, 2025), today))
    }

    /** Bought for 10,000 before the first known close of 60,000: no figure of that year is real. */
    @Test
    fun aPeriodOnEstimatedPricesIsLeftOut() {
        val priced = listOf("R;2024-05-01;60000;60000", "R;2024-12-31;60000;0", "R;2025-06-01;61000;0", "R;2026-03-15;62000;0")
        fun of(p: Period, until: LocalDate?) =
            NetWorthBridge.build(p, today, priced, emptyList(), emptyList(), true, emptyList(), estimatedUntil = until)
        val until = LocalDate(2025, 5, 31)
        assertNull(of(Period(Kind.YEAR, 2024), until))
        assertNull(of(Period(Kind.YEAR, 2025), until))
        assertNotNull(of(Period(Kind.THIS_YEAR), until))
        assertNotNull(of(Period(Kind.YEAR, 2025), null))
    }

    /** A coin with a live price and no history appears on the last day only: no gain of the market. */
    @Test
    fun aHoldingWithoutHistoryIsNoMarketGain() {
        val priced = listOf("R;2026-02-28;1000;0", "R;2026-03-15;6078;0")
        val b = NetWorthBridge.build(
            Period(Kind.THIS_MONTH), today, priced, emptyList(), emptyList(), true, emptyList(), liveOnlyEur = 4978.0,
        )!!
        assertEquals(100.0, b.marketEur, 1e-9)
        assertEquals(6078.0, b.endEur, 1e-9)
        assertEquals(4978.0, b.otherEur, 1e-9)
        assertAddsUp(b)
    }

    @Test
    fun aSheetEmptiedInThePeriodKeepsItsRecordedStart() {
        val priced = listOf("R;2026-02-28;1000;0", "R;2026-03-10;1000;0")
        val bank = listOf(LocalDate(2026, 2, 28) to 5000.0, LocalDate(2026, 3, 5) to 0.0)
        // The loan of 5,000 was paid off: nothing is on the sheet today.
        val b = NetWorthBridge.build(Period(Kind.THIS_MONTH), today, priced, bank, listOf("SV;2026-02-01;-5000", "SV;2026-03-05;0"), true, emptyList())!!
        assertEquals(1000.0, b.startEur, 1e-9)
        assertEquals(5000.0, b.sheetEur!!, 1e-9)
        assertEquals(1000.0, b.endEur, 1e-9)
        assertAddsUp(b)
    }
}
