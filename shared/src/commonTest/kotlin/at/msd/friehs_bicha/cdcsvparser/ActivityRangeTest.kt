package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.display.ActivityFilter
import at.msd.friehs_bicha.cdcsvparser.ui.display.ActivityOrder
import at.msd.friehs_bicha.cdcsvparser.ui.display.ActivityRange
import at.msd.friehs_bicha.cdcsvparser.ui.display.RangePreset
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionIcon
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.UNKNOWN_VALUE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** The Activity list's time spans and orders. */
class ActivityRangeTest {

    private fun row(id: Int, day: String?, eur: Double? = 0.0, currency: String = "BTC") = TransactionRow(
        id = id, date = "", monthKey = "", description = "", currency = currency,
        nativeAmount = if (eur == null) UNKNOWN_VALUE else "x", nativeSigned = eur ?: 0.0,
        assetAmount = "", icon = TransactionIcon.OTHER, day = day?.let(LocalDate::parse),
    )

    private fun span(preset: RangePreset, today: String) =
        ActivityRange.of(preset, LocalDate.parse(today)).let { "${it.from}..${it.to}" }

    @Test
    fun presetsCoverWholeMonthsAndYears() {
        assertEquals("2024-02-01..2024-02-29", span(RangePreset.THIS_MONTH, "2024-02-10"))
        assertEquals("2024-02-01..2024-02-29", span(RangePreset.LAST_MONTH, "2024-03-31"))
        assertEquals("2025-12-01..2025-12-31", span(RangePreset.LAST_MONTH, "2026-01-01"))
        assertEquals("2026-01-01..2026-12-31", span(RangePreset.THIS_YEAR, "2026-12-24"))
        assertEquals("2025-01-01..2025-12-31", span(RangePreset.LAST_YEAR, "2026-12-24"))
        assertEquals("2025-12-25..2026-12-24", span(RangePreset.LAST_12_MONTHS, "2026-12-24"))
    }

    @Test
    fun bothBorderDaysCountAndARowWithoutADateDoesNot() {
        // Picked the wrong way round.
        val range = ActivityRange.custom(LocalDate(2026, 3, 31), LocalDate(2026, 3, 1))
        val rows = listOf(row(1, "2026-04-01"), row(2, "2026-03-31"), row(3, "2026-03-01"), row(4, "2026-02-28"), row(5, null))
        assertEquals(listOf(2, 3), rows.filter(ActivityFilter(range = range)::matches).map { it.id })
        assertEquals(5, rows.count(ActivityFilter()::matches))
        assertTrue(ActivityFilter(range = range).active)
    }

    @Test
    fun theRangeCombinesWithTheOtherFilters() {
        val range = ActivityRange.of(RangePreset.LAST_YEAR, LocalDate(2026, 5, 1))
        val rows = listOf(row(1, "2025-06-01"), row(2, "2025-06-01", currency = "ETH"), row(3, "2026-01-01", currency = "ETH"))
        assertEquals(listOf(2), rows.filter(ActivityFilter(assets = setOf("ETH"), range = range)::matches).map { it.id })
    }

    @Test
    fun amountsSortWithoutTheirSignAndUnknownOnesStandLast() {
        val rows = listOf(row(1, "2026-04-04", 5.0), row(2, "2026-04-03", null), row(3, "2026-04-02", -50.0), row(4, "2026-04-01", 20.0))
        fun ids(order: ActivityOrder) = order.sort(rows).map { it.id }
        assertEquals(listOf(1, 2, 3, 4), ids(ActivityOrder.NEWEST))
        assertEquals(listOf(4, 3, 2, 1), ids(ActivityOrder.OLDEST))
        assertEquals(listOf(3, 4, 1, 2), ids(ActivityOrder.LARGEST))
        assertEquals(listOf(1, 4, 3, 2), ids(ActivityOrder.SMALLEST))
    }
}
