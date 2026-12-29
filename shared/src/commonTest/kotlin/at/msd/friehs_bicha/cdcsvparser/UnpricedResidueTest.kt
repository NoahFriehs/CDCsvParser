package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.networth.UnpricedResidue
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UnpricedResidueTest {

    private var nextId = 1

    private fun wallet(
        cur: String,
        amount: String,
        spent: String = "0",
        isCard: Boolean = false,
        outside: Boolean = false,
    ) = Wallet(
        walletId = nextId++,
        currencyType = cur,
        amount = amount.toDouble(),
        moneySpent = spent.toDouble(),
        isOutsideWallet = outside,
        isCard = isCard,
    )

    @Test
    fun `a held coin without a price is counted with its cost`() {
        val residue = UnpricedResidue.of(
            listOf(wallet("BTC", "1", "500"), wallet("XYZ", "10", "120"), wallet("ABC", "3", "30")),
            prices = mapOf("BTC" to 40000.0),
            unratedCash = emptyList(),
        )
        assertEquals(listOf("ABC", "XYZ"), residue.symbols)
        assertEquals(150.0, residue.costEur, 1e-9)
    }

    @Test
    fun `an answer of 0 is no price`() {
        val residue = UnpricedResidue.of(listOf(wallet("DEAD", "5", "40")), mapOf("DEAD" to 0.0), emptyList())
        assertEquals(listOf("DEAD"), residue.symbols)
        assertEquals(40.0, residue.costEur, 1e-9)
    }

    @Test
    fun `fiat and cards and outside wallets and closed positions need no price`() {
        val residue = UnpricedResidue.of(
            listOf(
                wallet("EUR", "100"),
                wallet("USD", "50"),
                wallet("CARD", "1", "10", isCard = true),
                wallet("XYZ", "2", "20", outside = true),
                wallet("OLD", "0", "70"),
            ),
            prices = emptyMap(),
            unratedCash = emptyList(),
        )
        assertTrue(residue.isEmpty)
    }

    @Test
    fun `a negative cost basis counts as 0 - one currency over several wallets once`() {
        val residue = UnpricedResidue.of(
            listOf(wallet("XYZ", "1", "-80"), wallet("ABC", "1", "30"), wallet("ABC", "2", "20")),
            prices = emptyMap(),
            unratedCash = emptyList(),
        )
        assertEquals(listOf("ABC", "XYZ"), residue.symbols)
        assertEquals(50.0, residue.costEur, 1e-9)
    }

    @Test
    fun `rateless cash alone is a residue`() {
        val residue = UnpricedResidue.of(emptyList(), emptyMap(), listOf("12,00 SEK"))
        assertEquals(listOf("12,00 SEK"), residue.unratedCash)
        assertTrue(!residue.isEmpty)
    }
}
