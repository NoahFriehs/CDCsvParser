package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.ui.display.UNKNOWN_VALUE
import at.msd.friehs_bicha.cdcsvparser.ui.display.withTransferCost
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class InvestedCardTest {

    private fun cards(spent: Double, assets: Double?, card: Double? = null) = ParseData.standard(
        moneySpentText = StringHelper.formatAmountToString(spent),
        assetsText = assets?.let { StringHelper.formatAmountToString(it) } ?: "prices loading",
        rewardsText = "0.00 €",
        profitLossText = assets?.let { StringHelper.formatAmountToString(it - spent) } ?: "prices loading",
        blendedMoneySpent = card?.let { StringHelper.formatAmountToString(spent + it) },
        moneySpentEur = spent,
        assetsEur = assets,
        cardMoneySpentEur = card,
    )

    @Test
    fun transfersJoinTheInvestedAmountAndThePnl() {
        val shown = withTransferCost(cards(spent = 100.0, assets = 133.77, card = 40.0), TransferCost.Cost(250.0))
        assertEquals(StringHelper.formatAmountToString(350.0), shown.moneySpent)
        assertEquals(StringHelper.formatAmountToString(133.77 - 350.0), shown.profitLoss)
        assertEquals(StringHelper.formatAmountToString(390.0), shown.blendedMoneySpent)
    }

    @Test
    fun noTransfersLeaveTheCardsAsPosted() {
        val posted = cards(spent = 100.0, assets = 133.77)
        assertSame(posted, withTransferCost(posted, TransferCost.Cost(0.0)))
    }

    @Test
    fun anUnknownCostBlanksInvestedAndPnlButKeepsAPricePlaceholder() {
        val unknown = withTransferCost(cards(100.0, 133.77), TransferCost.Cost(0.0, unpriced = 2))
        assertEquals(UNKNOWN_VALUE, unknown.moneySpent)
        assertEquals(UNKNOWN_VALUE, unknown.profitLoss)
        assertTrue(unknown.transferCostUnknown)

        val loading = withTransferCost(cards(100.0, null), TransferCost.Cost(0.0, pending = true))
        assertEquals("prices loading", loading.profitLoss)
        // Pending history is not a missing price: no note.
        assertFalse(loading.transferCostUnknown)
    }

    @Test
    fun theCardShapeIsUntouched() {
        val card = ParseData.card("12.00 €")
        assertSame(card, withTransferCost(card, TransferCost.Cost(0.0, unpriced = 1)))
    }
}
