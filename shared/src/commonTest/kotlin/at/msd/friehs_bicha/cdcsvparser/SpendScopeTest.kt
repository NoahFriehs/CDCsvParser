package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.ui.compose.SpendCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.SpendScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The mixed-model money-spent card: which scope the parse screen's one
 * number covers. Pins the [SpendCard.resolve] contract: the chip is a
 * MIXED-model surface only, the default keeps the number the card always
 * showed (the wallet scope in a crypto model, the card scope in a
 * card-only model), and a stale chip selection (the state outlived a
 * model change) falls back to the model's scope instead of rendering an
 * absent number.
 */
class SpendScopeTest {

    // ---- the chip visibility: mixed model only -------------------------

    @Test
    fun mixedModelOffersItsLedgersAndNoSum() {
        val spend = SpendCard.resolve("-85.00 €", "-72.00 €", null)
        assertTrue(spend.chipVisible)
        assertEquals(listOf(SpendScope.WALLET, SpendScope.CARD), spend.scopes)
    }

    @Test
    fun walletOnlyModelHasNoChip() {
        val spend = SpendCard.resolve("-85.00 €", null, null)
        assertFalse(spend.chipVisible)
    }

    @Test
    fun cardOnlyModelHasNoChip() {
        val spend = SpendCard.resolve(null, "-72.00 €", null)
        assertFalse(spend.chipVisible)
    }

    @Test
    fun nothingPostedHasNoChip() {
        val spend = SpendCard.resolve(null, null, null)
        assertFalse(spend.chipVisible)
    }

    // ---- the default scope (no selection yet) ---------------------------

    @Test
    fun mixedModelDefaultKeepsTheWalletScopeNumber() {
        val spend = SpendCard.resolve("-85.00 €", "-72.00 €", null)
        assertEquals(SpendScope.WALLET, spend.scope)
        assertEquals("-85.00 €", spend.text)
    }

    @Test
    fun walletOnlyModelDefaultIsTheWalletScope() {
        val spend = SpendCard.resolve("-85.00 €", null, null)
        assertEquals(SpendScope.WALLET, spend.scope)
        assertEquals("-85.00 €", spend.text)
    }

    @Test
    fun cardOnlyModelDefaultIsTheCardScope() {
        val spend = SpendCard.resolve(null, "-72.00 €", null)
        assertEquals(SpendScope.CARD, spend.scope)
        assertEquals("-72.00 €", spend.text)
    }

    @Test
    fun nothingPostedDefaultsToAWalletScopeWithNoNumber() {
        val spend = SpendCard.resolve(null, null, null)
        assertEquals(SpendScope.WALLET, spend.scope)
        assertNull(spend.text)
    }

    // ---- an explicit selection (the chip) in the mixed model ------------

    @Test
    fun mixedModelCardSelectionShowsTheCardScopeNumber() {
        val spend = SpendCard.resolve(
            "-85.00 €", "-72.00 €", SpendScope.CARD,
        )
        assertTrue(spend.chipVisible)
        assertEquals(SpendScope.CARD, spend.scope)
        assertEquals("-72.00 €", spend.text)
    }

    @Test
    fun threeLedgersOfferEachOfThemAndNoSum() {
        val spend = SpendCard.resolve("85.00 €", "-72.00 €", SpendScope.CARD, bankText = "-915,00 €")
        assertEquals(listOf(SpendScope.WALLET, SpendScope.CARD, SpendScope.BANK), spend.scopes)
        assertEquals("-72.00 €", spend.text)
    }

    @Test
    fun mixedModelWalletSelectionShowsTheWalletScopeNumber() {
        val spend = SpendCard.resolve(
            "-85.00 €", "-72.00 €", SpendScope.WALLET,
        )
        assertEquals(SpendScope.WALLET, spend.scope)
        assertEquals("-85.00 €", spend.text)
    }

    // ---- the stale-selection fallback across a model change --------------

    @Test
    fun walletOnlyModelRejectsAStaleCardSelection() {
        val spend = SpendCard.resolve("-85.00 €", null, SpendScope.CARD)
        assertFalse(spend.chipVisible)
        assertEquals(SpendScope.WALLET, spend.scope)
        assertEquals("-85.00 €", spend.text)
    }

    @Test
    fun walletOnlyModelRejectsAStaleBankSelection() {
        val spend = SpendCard.resolve("-85.00 €", null, SpendScope.BANK)
        assertEquals(SpendScope.WALLET, spend.scope)
        assertEquals("-85.00 €", spend.text)
    }

    @Test
    fun cardOnlyModelRejectsAStaleWalletSelection() {
        val spend = SpendCard.resolve(null, "-72.00 €", SpendScope.WALLET)
        assertFalse(spend.chipVisible)
        assertEquals(SpendScope.CARD, spend.scope)
        assertEquals("-72.00 €", spend.text)
    }

    @Test
    fun cardOnlyModelRejectsAStaleBankSelection() {
        val spend = SpendCard.resolve(null, "-72.00 €", SpendScope.BANK)
        assertEquals(SpendScope.CARD, spend.scope)
        assertEquals("-72.00 €", spend.text)
    }

    // ---- the transport contract on ParseData ----------------------------

    @Test
    fun standardPostWithoutScopeTextsHidesTheChipByConstruction() {
        // A single-scope model never posts the scope split: the screen's
        // resolver then sees one number and renders no chips.
        val data = ParseData.standard(
            moneySpentText = "-85.00 €",
            assetsText = "1.200,00 €",
            rewardsText = "2.50 €",
            profitLossText = "1.115,00 €",
        )
        assertNull(data.cardMoneySpent)
        val spend = SpendCard.resolve(
            data.moneySpent, data.cardMoneySpent, null,
        )
        assertFalse(spend.chipVisible)
        assertEquals("-85.00 €", spend.text)
    }

    @Test
    fun mixedPostCarriesBothScopeTexts() {
        val data = ParseData.standard(
            moneySpentText = "-85.00 €",
            assetsText = "1.200,00 €",
            rewardsText = "2.50 €",
            profitLossText = "1.115,00 €",
            cardMoneySpent = "-72.00 €",
        )
        assertEquals("-72.00 €", data.cardMoneySpent)
        val spend = SpendCard.resolve(
            data.moneySpent, data.cardMoneySpent, null,
        )
        assertTrue(spend.chipVisible)
    }

    @Test
    fun aBankAccountIsItsOwnScope() {
        // Bank only: no chip, the bank figure.
        val bankOnly = SpendCard.resolve(null, null, null, bankText = "200.305,01 €")
        assertFalse(bankOnly.chipVisible)
        assertEquals(SpendScope.BANK, bankOnly.scope)
        assertEquals("200.305,01 €", bankOnly.text)
        // Wallet + bank: chips, the wallet first; Konto selectable.
        val mixed = SpendCard.resolve("-85.00 €", null, null, bankText = "915,00 €")
        assertTrue(mixed.chipVisible)
        assertEquals(SpendScope.WALLET, mixed.scope)
        assertEquals(listOf(SpendScope.WALLET, SpendScope.BANK), mixed.scopes)
        assertEquals("915,00 €", SpendCard.resolve("-85.00 €", null, SpendScope.BANK, bankText = "915,00 €").text)
        // Card + bank (no wallet): the card scope leads.
        val cards = SpendCard.resolve(null, "-72.00 €", null, bankText = "915,00 €")
        assertEquals(SpendScope.CARD, cards.scope)
        assertEquals(listOf(SpendScope.CARD, SpendScope.BANK), cards.scopes)
        // A stale bank selection after the bank file is gone falls back.
        assertEquals(SpendScope.WALLET, SpendCard.resolve("-85.00 €", "-72.00 €", SpendScope.BANK).scope)
    }
}
