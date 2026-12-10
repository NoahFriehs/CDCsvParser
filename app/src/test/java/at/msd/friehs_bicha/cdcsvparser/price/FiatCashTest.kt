package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.cashOnExchange
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletPartOf
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletRow
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import java.math.BigDecimal
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A non-EUR fiat wallet (USD cash the core kept unconverted) is cash, valued at its FX rate. */
class FiatCashTest {

    private val defaultLookup = FiatCash.rateLookup

    @Before
    fun setUp() {
        FiatCash.rateLookup = { if (it == "USD") 0.9 else null }
    }

    @After
    fun tearDown() {
        FiatCash.rateLookup = defaultLookup
    }

    private fun wallet(code: String, amount: Double) = Wallet(code, BigDecimal(amount), BigDecimal.ZERO, BigDecimal.ZERO)

    @Test
    fun fiatCodesAreCashAndPricedAtTheirRate() {
        assertEquals(WalletPart.CASH, walletPartOf("USD", isCard = false))
        assertEquals(WalletPart.CRYPTO, walletPartOf("USDC", isCard = false))
        assertEquals(1.0, FiatCash.eurPerUnit("EUR")!!, 0.0)
        assertEquals(0.9, FiatCash.eurPerUnit("USD")!!, 0.0)
        assertNull("no rate cached yet", FiatCash.eurPerUnit("GBP"))
        assertNull("not fiat", FiatCash.eurPerUnit("BTC"))
        assertEquals(mapOf("USD" to 0.9), HeldPrices.fromCache(listOf("USD", "GBP")))
    }

    @Test
    fun cashOnExchangeAddsForeignCashAtItsRateEachClampedAtZero() {
        assertEquals(100.0 + 90.0, cashOnExchange(listOf(wallet("EUR", 100.0), wallet("USD", 100.0))), 1e-9)
        // An overdrawn USD wallet takes nothing from the EUR cash.
        assertEquals(100.0, cashOnExchange(listOf(wallet("EUR", 100.0), wallet("USD", -140.0))), 1e-9)
        // No rate yet: the foreign cash counts 0.
        assertEquals(0.0, cashOnExchange(listOf(wallet("GBP", 50.0))), 0.0)
    }

    @Test
    fun aUsdWalletRowIsCashWithoutProfitOrHistoryFlag() {
        val row = walletRow(wallet("USD", 100.0))
        assertEquals(WalletPart.CASH, row.part)
        assertTrue(row.isFiatBuffer)
        assertEquals(90.0, row.assetValue, 1e-9)
        assertNull(row.percentText)
        assertFalse(row.unpriced)
        assertFalse("a negative cash balance is an overdraft, not a missing ledger",
            walletRow(wallet("USD", -10.0)).incompleteHistory)
    }
}
