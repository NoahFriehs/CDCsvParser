package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SpendCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SpendScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The money-spent tile covers the cards or the bank accounts, never what
 * went into the portfolio; a selection falls back when its ledger is gone.
 */
class SpendScopeTest {

    @Test
    fun cardAndBankOfferEachOfThemAndNoSum() {
        val spend = SpendCard.resolve("72,00 €", "915,00 €", null)
        assertTrue(spend.chipVisible)
        assertEquals(listOf(SpendScope.CARD, SpendScope.BANK), spend.scopes)
    }

    @Test
    fun theCardsLeadWithoutASelection() {
        val spend = SpendCard.resolve("72,00 €", "915,00 €", null)
        assertEquals(SpendScope.CARD, spend.scope)
        assertEquals("72,00 €", spend.text)
    }

    @Test
    fun theChipPicksTheBank() {
        val spend = SpendCard.resolve("72,00 €", "915,00 €", SpendScope.BANK)
        assertEquals(SpendScope.BANK, spend.scope)
        assertEquals("915,00 €", spend.text)
    }

    @Test
    fun oneLedgerHasNoChip() {
        val card = SpendCard.resolve("72,00 €", null, null)
        assertFalse(card.chipVisible)
        assertEquals(SpendScope.CARD, card.scope)
        val bank = SpendCard.resolve(null, "200.305,01 €", null)
        assertFalse(bank.chipVisible)
        assertEquals(SpendScope.BANK, bank.scope)
        assertEquals("200.305,01 €", bank.text)
    }

    @Test
    fun aSelectionWhoseLedgerIsGoneFallsBack() {
        assertEquals("72,00 €", SpendCard.resolve("72,00 €", null, SpendScope.BANK).text)
        assertEquals("915,00 €", SpendCard.resolve(null, "915,00 €", SpendScope.CARD).text)
    }

    @Test
    fun aPortfolioAloneHasNoSpending() {
        val data = ParseData.standard(
            moneySpentText = "85,00 €",
            assetsText = "1.200,00 €",
            rewardsText = "2,50 €",
            profitLossText = "1.115,00 €",
        )
        val spend = SpendCard.resolve(data.cardMoneySpent, data.bankMoneySpent, null)
        assertNull(spend.scope)
        assertNull(spend.text)
        assertFalse(spend.chipVisible)
    }

    @Test
    fun theCardFigureTravelsBesideTheInvested() {
        val data = ParseData.standard(
            moneySpentText = "85,00 €",
            assetsText = "1.200,00 €",
            rewardsText = "2,50 €",
            profitLossText = "1.115,00 €",
            cardMoneySpent = "72,00 €",
        )
        assertEquals("85,00 €", data.moneySpent)
        assertEquals("72,00 €", SpendCard.resolve(data.cardMoneySpent, data.bankMoneySpent, null).text)
    }
}
