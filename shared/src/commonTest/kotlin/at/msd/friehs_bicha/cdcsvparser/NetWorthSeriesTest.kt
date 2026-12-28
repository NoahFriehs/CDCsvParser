package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.TimeFrame
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.WalletDay
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.ForeignCash
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.intradayNetWorthSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.netWorthSeries
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** The chart's net-worth line: portfolio + EUR cash + bank + the recorded sheet value per bucket. */
class NetWorthSeriesTest {

    private val d = { m: Int, day: Int -> LocalDate(2026, m, day) }

    @Test
    fun sumsEveryPartPerBucketAndDashesTheDaysBeforeTheSheetRecords() {
        val line = netWorthSeries(
            value = listOf(ChartPoint("2026-03", 100.0), ChartPoint("2026-04", 120.0), ChartPoint("2026-05", 90.0)),
            eurCash = listOf(WalletDay(d(3, 10), 50.0, 0.0), WalletDay(d(5, 2), -20.0, 0.0)),
            bank = listOf(d(2, 1) to 1000.0, d(4, 15) to 1500.0),
            sheetLines = listOf("NW;1;2;3;4", "SV;2026-04-20;-300"),
            sheetEmpty = false,
            frame = TimeFrame.MONTH,
            today = d(5, 31),
        )
        assertEquals(
            listOf(
                ChartPoint("2026-02", 1000.0),                 // bank only, before any holding
                ChartPoint("2026-03", 100.0 + 50.0 + 1000.0),
                ChartPoint("2026-04", 120.0 + 50.0 + 1500.0 - 300.0),
                ChartPoint("2026-05", 90.0 + 0.0 + 1500.0 - 300.0),   // a negative buffer counts 0
            ),
            line.points,
        )
        assertEquals(2, line.withoutSheetCount)
    }

    @Test
    fun noSheetEntriesMeansARealZeroAndNoDashes() {
        val line = netWorthSeries(
            value = listOf(ChartPoint("2026-05-01", 10.0)),
            eurCash = emptyList(),
            bank = emptyList(),
            sheetLines = emptyList(),
            sheetEmpty = true,
            frame = TimeFrame.DAY,
            today = d(5, 3),
        )
        assertEquals(listOf(10.0, 0.0, 0.0), line.points.map { it.value })
        assertEquals(0, line.withoutSheetCount)
    }

    @Test
    fun nothingToDraw() {
        val line = netWorthSeries(emptyList(), emptyList(), emptyList(), emptyList(), true, TimeFrame.DAY, d(5, 3))
        assertEquals(0, line.points.size)
    }

    @Test
    fun anIntradayFrameAddsEachSlotsDayStateToItsPortfolioValue() {
        val line = intradayNetWorthSeries(
            value = listOf(
                ChartPoint("2026-05-01 23:30", 100.0),
                ChartPoint("2026-05-01 23:45", 110.0),
                ChartPoint("2026-05-02 00:00", 105.0),
            ),
            eurCash = listOf(WalletDay(d(4, 1), 20.0, 0.0), WalletDay(d(5, 2), 30.0, 0.0)),
            bank = listOf(d(4, 1) to 1000.0, d(5, 2) to 900.0),
            sheetLines = listOf("NW;1;2;3;4", "SV;2026-05-02;-50"),
            sheetEmpty = false,
        )
        assertEquals(
            listOf(
                ChartPoint("2026-05-01 23:30", 100.0 + 20.0 + 1000.0),
                ChartPoint("2026-05-01 23:45", 110.0 + 20.0 + 1000.0),
                ChartPoint("2026-05-02 00:00", 105.0 + 30.0 + 900.0 - 50.0),
            ),
            line.points,
        )
        assertEquals(2, line.withoutSheetCount)
    }

    @Test
    fun cashInOtherCurrenciesIsInTheLineAtItsDaysRate() {
        val foreign = ForeignCash(
            mapOf("USD" to listOf(WalletDay(d(5, 1), 1000.0, 0.0), WalletDay(d(5, 3), 500.0, 0.0)), "CHF" to listOf(WalletDay(d(5, 1), 7.0, 0.0))),
            mapOf("USD" to listOf(d(5, 1).toEpochDays() to 0.9, d(5, 2).toEpochDays() to 0.8)),
        )
        val line = netWorthSeries(
            value = listOf(ChartPoint("2026-05-02", 10.0), ChartPoint("2026-05-03", 10.0)),
            eurCash = emptyList(), bank = emptyList(), sheetLines = emptyList(), sheetEmpty = true,
            frame = TimeFrame.DAY, today = d(5, 3), foreignCash = foreign,
        )
        assertEquals(listOf(900.0, 810.0, 410.0), line.points.map { it.value })
    }

    /** A coin bought with dollars whose deposit no file holds. */
    @Test
    fun foreignCashBelowZeroCountsNothing() {
        val foreign = ForeignCash(
            mapOf("USD" to listOf(WalletDay(d(5, 1), -100.0, 0.0), WalletDay(d(5, 2), 50.0, 0.0))),
            mapOf("USD" to listOf(d(5, 1).toEpochDays() to 0.9)),
        )
        assertEquals(listOf(0.0, 45.0), listOf(foreign.eurAt(d(5, 1)), foreign.eurAt(d(5, 2))))
    }
}
