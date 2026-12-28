package at.msd.friehs_bicha.cdcsvparser.ui

import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.topHoldings
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.investedLine
import at.msd.friehs_bicha.cdcsvparser.ui.display.investedStepIndexes
import at.msd.friehs_bicha.cdcsvparser.ui.display.markerIndexes
import at.msd.friehs_bicha.cdcsvparser.ui.display.positionFacts
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The position detail's facts row, Invested line and trade markers. */
class PositionFactsTest {

    private fun row(amount: Double, value: Double, cost: Double, costUnknown: Boolean = false, unpriced: Boolean = false) =
        WalletRow(
            walletId = 1, name = "ETH", currencyType = "ETH", isFiatBuffer = false,
            amountText = "", assetValueText = "", percentText = null,
            trend = at.msd.friehs_bicha.cdcsvparser.ui.display.ProfitTrend.NEUTRAL,
            transactionCount = 1, amountValue = amount, assetValue = value, percentProfit = 0.0,
            isOutside = false, costEur = cost, costUnknown = costUnknown, unpriced = unpriced,
        )

    private val today = LocalDate.parse("2026-12-10")

    @Test
    fun priceAverageCostAndTodaysChange() {
        val closes = listOf(today.toEpochDays() - 2 to 2000.0, today.toEpochDays() - 1 to 2500.0)
        val facts = positionFacts(row(0.1, 300.0, 200.0), closes, today)
        assertEquals(3000.0, facts.priceEur!!, 1e-9)
        assertEquals(2000.0, facts.avgCostEur!!, 1e-9)
        assertEquals(0.2, facts.dayChange!!, 1e-9)
    }

    @Test
    fun unknownCostAndMissingPricesStayEmpty() {
        val facts = positionFacts(row(0.1, 0.0, 200.0, costUnknown = true, unpriced = true), emptyList(), today)
        assertNull(facts.priceEur)
        assertNull(facts.avgCostEur)
        assertNull(facts.dayChange)
        // Nothing held: no per-unit figures.
        assertNull(positionFacts(row(0.0, 0.0, 50.0), emptyList(), today).avgCostEur)
    }

    @Test
    fun investedRunsUpToEachDayAndMarkersHitTradeDays() {
        val d = { s: String -> LocalDate.parse(s) }
        val points = listOf(d("2026-03-15") to 50.0, d("2026-03-16") to 52.0, d("2026-03-20") to 300.0)
        val flows = listOf(d("2026-03-20") to 200.0, d("2026-03-01") to 10.0, d("2026-03-15") to 40.0)
        assertEquals(listOf(50.0, 50.0, 250.0), investedLine(points, flows))
        assertEquals(listOf(0, 2), markerIndexes(points, listOf(d("2026-03-15"), d("2026-03-20"), d("2026-04-01"))))
    }

    @Test
    fun investedStepsKeepOnlyTheChangesAndTheEnds() {
        // A flat year draws as one long segment, not one per day.
        assertEquals(listOf(0, 364), investedStepIndexes(List(365) { 185.59 }))
        assertEquals(listOf(0, 2, 3, 5), investedStepIndexes(listOf(10.0, 10.0, 30.0, 25.0, 25.0, 25.0)))
        assertEquals(listOf(0), investedStepIndexes(listOf(7.0)))
        assertEquals(emptyList<Int>(), investedStepIndexes(emptyList()))
    }

    @Test
    fun todaysChangeNeedsARecentClose() {
        val day = today.toEpochDays()
        // A coin's last close a week ago: no "today" figure.
        assertNull(positionFacts(row(0.1, 300.0, 200.0), listOf(day - 7 to 2500.0), today).dayChange)
        // A security closes on weekdays: Friday's close still counts on Monday.
        val monday = LocalDate.parse("2026-12-14")
        val security = row(1.0, 110.0, 100.0).copy(part = WalletPart.SECURITIES)
        assertEquals(0.1, positionFacts(security, listOf(monday.toEpochDays() - 3 to 100.0), monday).dayChange!!, 1e-9)
        assertNull(positionFacts(security, listOf(monday.toEpochDays() - 10 to 100.0), monday).dayChange)
    }

    @Test
    fun topHoldingsKeepAHeldPositionWithoutAPrice() {
        val priced = row(1.0, 500.0, 100.0)
        val waiting = row(2.0, 0.0, 50.0, unpriced = true).copy(walletId = 2, name = "NEW")
        val outside = row(1.0, 900.0, 0.0).copy(walletId = 3, isOutside = true)
        assertEquals(listOf(1, 2), topHoldings(listOf(waiting, outside, priced)).map { it.walletId })
    }
}
