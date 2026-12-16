package at.msd.friehs_bicha.cdcsvparser.ui

import at.msd.friehs_bicha.cdcsvparser.ui.compose.WalletDay
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.ProfitTrend
import at.msd.friehs_bicha.cdcsvparser.ui.display.partSummaries
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletDailyValues
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletPartOf
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.partOfWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class WalletPartTest {

    @Test
    fun eachWalletOpensItsPart() {
        val crypto = Wallet(900, "BTC", BigDecimal.ONE, moneySpent = BigDecimal.TEN)
        val etf = Wallet(901, "LU1681043599", BigDecimal.ONE, moneySpent = BigDecimal(500))
        val cash = Wallet(902, "EUR", BigDecimal.TEN, moneySpent = BigDecimal.TEN)
        val card = Wallet(903, "EUR", BigDecimal("12.5"), moneySpent = BigDecimal("12.5"), isCard = true, typeString = "Groceries")
        val wallets = listOf(crypto, etf, cash, card)
        assertEquals(WalletPart.CARD, partOfWallet(wallets, card.walletId))
        assertEquals(WalletPart.CRYPTO, partOfWallet(wallets, crypto.walletId))
        assertEquals(WalletPart.SECURITIES, partOfWallet(wallets, etf.walletId))
        assertEquals(WalletPart.CASH, partOfWallet(wallets, cash.walletId))
        assertNull(partOfWallet(wallets, -1))
        assertEquals(WalletPart.CRYPTO, walletPartOf("DOGE", false))
    }

    @Test
    fun aSecurityIsNamedFromItsTrades() {
        assertTrue(Securities.isIsin("IE00BK5BQT80"))
        assertTrue(!Securities.isIsin("BTC") && !Securities.isIsin("EUR -> EUR"))
        assertEquals(
            "Amundi Index Solutions - Amundi MSCI World UCITS ETF - EUR (C)",
            Securities.nameFrom(
                listOf(
                    "Trade Republic opening balance",
                    "Savings plan execution LU1681043599 Amundi Index Solutions - Amundi MSCI World UCITS ETF - EUR (C), quantity: 0.05",
                ),
            ),
        )
        assertNull(Securities.nameFrom(listOf("Private Markets Kauforder")))
    }

    @Test
    fun chipNameIsCutAtAWord() {
        assertEquals("Vanguard FTSE All-World", Securities.shortName("Vanguard FTSE All-World", max = 23))
        // The issuer before " - " is dropped: the fund itself names the chip.
        assertEquals(
            "Amundi MSCI World…",
            Securities.shortName("Amundi Index Solutions - Amundi MSCI World UCITS ETF - EUR (C)"),
        )
        // one long word: a hard cut
        assertEquals("iShares…", Securities.shortName("iSharesCoreMSCIWorld", max = 7))
    }

    private fun row(part: WalletPart, value: Double, cost: Double, outside: Boolean = false) = WalletRow(
        walletId = 0, name = "x", currencyType = "x", isFiatBuffer = false, amountText = "", assetValueText = "",
        percentText = null, trend = ProfitTrend.NEUTRAL, transactionCount = 1, amountValue = 1.0,
        assetValue = value, percentProfit = 0.0, isOutside = outside, part = part, costEur = cost,
    )

    @Test
    fun partTotalsLeaveOutTheTransferBookkeeping() {
        val summaries = partSummaries(
            listOf(
                row(WalletPart.SECURITIES, 1600.0, 1500.0),
                row(WalletPart.SECURITIES, 470.0, 400.0),
                row(WalletPart.CRYPTO, 155.0, 0.0),
                row(WalletPart.CRYPTO, -155.0, 0.0, outside = true),
                row(WalletPart.CASH, 4295.87, 4252.16),
            ),
        )
        assertEquals(listOf(WalletPart.CRYPTO, WalletPart.SECURITIES, WalletPart.CASH), summaries.map { it.part })
        val crypto = summaries[0]
        assertEquals(155.0, crypto.valueEur, 0.0)
        assertNull(crypto.pnlPercent)   // no cost: no percent, never infinity
        val securities = summaries[1]
        assertEquals(1900.0, securities.costEur!!, 1e-9)
        assertEquals(170.0, securities.pnlEur!!, 1e-9)
        assertEquals(170.0 / 1900.0 * 100.0, securities.pnlPercent!!, 1e-9)
        assertNull(summaries[2].costEur)
    }

    @Test
    fun theDailyValueFollowsTheHeldQuantityAndEachDaysClose() {
        val d = { s: String -> LocalDate.parse(s) }
        val days = listOf(WalletDay(d("2025-01-02"), 1.0, 0.0), WalletDay(d("2025-01-04"), 3.0, 0.0))
        val closes = listOf(d("2025-01-01").toEpochDay() to 10.0, d("2025-01-03").toEpochDay() to 20.0)
        assertEquals(
            listOf(d("2025-01-02") to 10.0, d("2025-01-03") to 20.0, d("2025-01-04") to 60.0, d("2025-01-05") to 60.0),
            walletDailyValues(days, closes, d("2025-01-05")),
        )
        assertEquals(listOf(d("2025-01-02") to 1.0), walletDailyValues(days.take(1), emptyList(), d("2025-01-02"), unitPrice = 1.0))
        assertTrue(walletDailyValues(days, emptyList(), d("2025-01-05")).isEmpty())
    }
}
