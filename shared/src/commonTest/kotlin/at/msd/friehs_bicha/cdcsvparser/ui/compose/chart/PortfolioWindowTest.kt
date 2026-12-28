package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Where a portfolio window starts when the price history starts inside it. */
class PortfolioWindowTest {

    private val from = LocalDate(2026, 10, 31)

    @Test
    fun aFullyPricedWindowStartsAtItsFirstDay() {
        assertEquals(from, windowStart(from, LocalDate(2026, 1, 1), requireFull = true))
        assertEquals(from, windowStart(from, from, requireFull = true))
    }

    @Test
    fun aMonthWhosePricesStartLateHasNoFigureButASinceWindowStartsAtThePrices() {
        val late = LocalDate(2026, 11, 20)
        // The wrap-up's "this month" must not cover only its last ten days.
        assertNull(windowStart(from, late, requireFull = true))
        assertEquals(late, windowStart(from, late, requireFull = false))
    }

    @Test
    fun theMonthOfTheFirstPurchaseIsCoveredWhenItsPricesAre() {
        val bought = LocalDate(2026, 11, 20)
        assertEquals(bought, windowStart(from, bought, requireFull = true, firstDay = bought))
        assertNull(windowStart(from, bought, requireFull = true, firstDay = LocalDate(2026, 11, 3)))
    }

    @Test
    fun cashIsNoPriceHistoryCode() {
        // Foreign cash is valued from the FX cache, never from the coin price pass or as a mover.
        assertEquals(listOf("BTC", "IE00B4L5Y983"), priceHistoryCodes(listOf("EUR", "BTC", "USD", "GBP", "IE00B4L5Y983", "CHF")))
    }
}
