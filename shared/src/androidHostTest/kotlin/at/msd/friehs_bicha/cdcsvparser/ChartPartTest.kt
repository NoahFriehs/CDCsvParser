package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.ChartPart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.DailyPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chartAggregateWallets
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chartPartWallets
import at.msd.friehs_bicha.cdcsvparser.ui.compose.hasBothChartParts
import at.msd.friehs_bicha.cdcsvparser.ui.compose.parsePartSpent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.datetime.LocalDate

class ChartPartTest {

    private val wallets = mapOf("BTC" to 1, "IE00B4L5Y983" to 2, "CRO" to 3)

    @Test
    fun partsSplitIsinWalletsFromCoins() {
        assertEquals(wallets, chartPartWallets(wallets, ChartPart.ALL))
        assertEquals(setOf("BTC", "CRO"), chartPartWallets(wallets, ChartPart.CRYPTO).keys)
        assertEquals(setOf("IE00B4L5Y983"), chartPartWallets(wallets, ChartPart.SECURITIES).keys)
    }

    @Test
    fun theAggregateLeavesOutEveryCashWallet() {
        // The cards and the core's spent series leave out every fiat wallet:
        // a USD cash wallet in the value line would break the telescoping.
        val held = mapOf("BTC" to 1, "EUR" to 2, "USD" to 3, "GBP" to 4, "IE00B4L5Y983" to 5)
        assertEquals(setOf("BTC", "IE00B4L5Y983"), chartAggregateWallets(held).keys)
    }

    @Test
    fun theChoiceNeedsBothKinds() {
        assertTrue(hasBothChartParts(wallets.keys))
        assertFalse(hasBothChartParts(listOf("BTC", "CRO")))
        assertFalse(hasBothChartParts(listOf("IE00B4L5Y983")))
    }

    @Test
    fun partSpentLinesParseAndSkipJunk() {
        assertEquals(
            listOf(DailyPoint(LocalDate(2025, 2, 6), 90.0), DailyPoint(LocalDate(2025, 3, 2), -500.0)),
            parsePartSpent(listOf("2025-02-06;90.000000", "bad", "2025-13-01;1", "2025-03-02;-500.000000")),
        )
    }
}
