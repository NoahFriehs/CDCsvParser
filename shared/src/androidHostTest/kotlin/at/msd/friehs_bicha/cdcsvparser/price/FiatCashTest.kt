package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.cashOnExchange
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletPartOf
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletRow
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnSeriesBuilder
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlinx.datetime.LocalDate

/** A non-EUR fiat wallet (USD cash the core kept unconverted) is cash, valued at its FX rate. */
class FiatCashTest {

    private val defaultLookup = FiatCash.rateLookup
    private val defaultDaily = FiatCash.dailyLookup

    @Before
    fun setUp() {
        FiatCash.rateLookup = { if (it == "USD") 0.9 else null }
        FiatCash.dailyLookup = { if (it == "USD") listOf(LocalDate(2026, 1, 1).toEpochDays() to 0.8) else null }
    }

    @After
    fun tearDown() {
        FiatCash.rateLookup = defaultLookup
        FiatCash.dailyLookup = defaultDaily
    }

    private fun wallet(code: String, amount: Double) = Wallet(0, code, amount)

    @Test
    fun theFiatCodesAreTheCoresTable() {
        // A code only the core knows would leave its cash an unpriced coin here.
        val cpp = File("../app/src/main/cpp/Transaction/BaseTransaction.cpp").readText()
        val table = Regex("""fiatCurrencies\s*=\s*\{([^}]*)}""").find(cpp)?.groupValues?.get(1)
            ?: error("BaseTransaction::isFiatCurrency table not found")
        val core = Regex("\"([A-Z]{3})\"").findAll(table).map { it.groupValues[1] }.toSet()
        assertEquals(core, FiatCash.CODES)
    }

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
        assertEquals(100.0 + 90.0, cashOnExchange(listOf(wallet("EUR", 100.0), wallet("USD", 100.0))).eur, 1e-9)
        // An overdrawn USD wallet takes nothing from the EUR cash.
        assertEquals(100.0, cashOnExchange(listOf(wallet("EUR", 100.0), wallet("USD", -140.0))).eur, 1e-9)
    }

    @Test
    fun foreignCashWithoutARateIsCarriedInItsCurrencyNotCountedAsZeroEuro() {
        val cash = cashOnExchange(listOf(wallet("EUR", 100.0), wallet("GBP", 50.0), wallet("CHF", -5.0)))
        assertEquals(100.0, cash.eur, 1e-9)
        // An overdrawn unrated wallet is no cash either.
        assertEquals(listOf("GBP" to 50.0), cash.unrated)
        assertTrue(cashOnExchange(listOf(wallet("USD", 10.0))).unrated.isEmpty())
    }

    @Test
    fun aForeignCashWalletWithoutARateIsUnpricedNotZero() {
        val row = walletRow(wallet("GBP", 50.0))
        assertEquals(WalletPart.CASH, row.part)
        assertTrue(row.unpriced)
        assertNull(row.pnlEur)
        assertNull(row.percentText)
        assertFalse("an empty wallet needs no rate", walletRow(wallet("GBP", 0.0)).unpriced)
        assertFalse("EUR is face value", walletRow(wallet("EUR", 50.0)).unpriced)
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

    @Test
    fun theHistoryPassPricesForeignCashFromTheFxTableNotTheCoinChain() {
        val split = PriceHistoryPass.sources(listOf("EUR", "USD", "BTC", "IE00B4L5Y983", "GBP"))
        assertEquals(listOf("EUR"), split.face)
        assertEquals(listOf("USD", "GBP"), split.fiatFx)
        assertEquals(listOf("IE00B4L5Y983"), split.securities)
        assertEquals(listOf("BTC"), split.coins)
        assertEquals(listOf(LocalDate(2026, 1, 1).toEpochDays() to 0.8), FiatCash.dailyEur("USD"))
        assertNull("EUR is face value", FiatCash.dailyEur("EUR"))
        assertNull("no table cached", FiatCash.dailyEur("GBP"))
        assertNull("not fiat", FiatCash.dailyEur("USDC"))
    }

    @Test
    fun aUsdWalletIsValuedAtEachDaysRateInTheReturnSeries() {
        val d0 = LocalDate(2026, 1, 1)
        val d1 = d0.plusDays(1)
        val d2 = d0.plusDays(2)
        val priced = ReturnSeriesBuilder.build(
            walletSeries = listOf("USD;$d0;100.0;0.0", "USD;$d2;200.0;0.0"),
            history = mapOf("USD" to listOf(d0.toEpochDays() to 0.8, d1.toEpochDays() to 0.85)),
            livePrices = HeldPrices.fromCache(listOf("USD")),
            today = d2,
        )
        assertEquals(
            listOf(
                "R;$d0;80.000000;80.000000",     // 100 USD x 0.80; the deposit is the flow
                "R;$d1;85.000000;0.000000",      // the rate moved, no flow
                "R;$d2;180.000000;90.000000",    // 200 USD x 0.90 (live pin); 100 more at 0.90
            ),
            priced.lines,
        )
    }

    @Test
    fun foreignCashAndSecuritiesAreNoQuestionForTheCoinProviders() {
        assertEquals(listOf("EUR", "BTC"), FiatCash.coinsOf(listOf("EUR", "USD", "BTC", "GBP", "IE00B4L5Y983")))
    }
}
