package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.ui.display.APPROX_PREFIX
import at.msd.friehs_bicha.cdcsvparser.ui.display.UNKNOWN_VALUE
import at.msd.friehs_bicha.cdcsvparser.ui.display.withTransferCost
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class InvestedCardTest {

    private fun cards(spent: Double, assets: Double?) = ParseData.standard(
        moneySpentText = StringHelper.formatAmountToString(spent),
        assetsText = assets?.let { StringHelper.formatAmountToString(it) } ?: "prices loading",
        rewardsText = "0.00 €",
        profitLossText = assets?.let { StringHelper.formatAmountToString(it - spent) } ?: "prices loading",
        moneySpentEur = spent,
        assetsEur = assets,
    )

    private fun moved(eur: Double?) = TransferCost.Movement("ETH", LocalDate(2024, 6, 7), 1.0, eur)

    @Test
    fun aNoteCountsOnlyWhatMattersForTheInvestedAmount() {
        // 9.99 of 1,000 invested is below one percent, 10 is not.
        val small = withTransferCost(cards(1_000.0, 900.0), TransferCost.Cost(0.0, estimated = 2, open = listOf(moved(5.0), moved(-4.99))))
        assertEquals(0, small.transferEstimated)
        // The figures rest on an estimate all the same.
        assertEquals(APPROX_PREFIX + StringHelper.formatAmountToString(1_000.0), small.moneySpent)
        val large = withTransferCost(cards(1_000.0, 900.0), TransferCost.Cost(0.0, estimated = 2, open = listOf(moved(5.0), moved(-5.0))))
        assertEquals(2, large.transferEstimated)
        // Nothing invested: no share to call small.
        assertEquals(1, withTransferCost(cards(0.0, 900.0), TransferCost.Cost(0.0, estimated = 1, open = listOf(moved(1.0)))).transferEstimated)
        // Without any price nobody knows whether it matters: that note stays.
        val unknown = withTransferCost(cards(1_000.0, 900.0), TransferCost.Cost(0.0, unpriced = 1, open = listOf(moved(null))))
        assertEquals(1, unknown.transferUnpriced)
        assertEquals(listOf(moved(null)), unknown.transferOpen)
    }

    @Test
    fun transfersJoinTheInvestedAmountAndThePnl() {
        val shown = withTransferCost(cards(spent = 100.0, assets = 133.77), TransferCost.Cost(250.0))
        assertEquals(StringHelper.formatAmountToString(350.0), shown.moneySpent)
        assertEquals(StringHelper.formatAmountToString(133.77 - 350.0), shown.profitLoss)
    }

    @Test
    fun noTransfersLeaveTheCardsAsPosted() {
        val posted = cards(spent = 100.0, assets = 133.77)
        assertSame(posted, withTransferCost(posted, TransferCost.Cost(0.0)))
    }

    @Test
    fun estimatesMarkInvestedAndPnlAsApproximate() {
        val shown = withTransferCost(cards(100.0, 133.77), TransferCost.Cost(250.0, estimated = 3, open = listOf(moved(250.0))))
        assertEquals(APPROX_PREFIX + StringHelper.formatAmountToString(350.0), shown.moneySpent)
        assertEquals(APPROX_PREFIX + StringHelper.formatAmountToString(133.77 - 350.0), shown.profitLoss)
        assertEquals(3, shown.transferEstimated)
    }

    @Test
    fun aLoadingHistoryBlanksInvestedAndPnlButKeepsAPricePlaceholder() {
        val unknown = withTransferCost(cards(100.0, 133.77), TransferCost.Cost(0.0, pending = true))
        assertEquals(UNKNOWN_VALUE, unknown.moneySpent)
        assertEquals(UNKNOWN_VALUE, unknown.profitLoss)
        val loading = withTransferCost(cards(100.0, null), TransferCost.Cost(0.0, pending = true))
        assertEquals("prices loading", loading.profitLoss)
        assertEquals(0, loading.transferEstimated)
    }

    @Test
    fun theCardShapeIsUntouched() {
        val card = ParseData.card("12.00 €")
        assertSame(card, withTransferCost(card, TransferCost.Cost(0.0, pending = true)))
    }
}
