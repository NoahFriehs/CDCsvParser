package at.msd.friehs_bicha.cdcsvparser.ui

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.WalletDay
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.ProfitTrend
import at.msd.friehs_bicha.cdcsvparser.ui.display.partSummaries
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletDailyValues
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletPartOf
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.partOfWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WalletPartTest {

    @Test
    fun eachWalletOpensItsPart() {
        val crypto = Wallet(900, "BTC", 1.0, moneySpent = 10.0)
        val etf = Wallet(901, "LU1681043599", 1.0, moneySpent = 500.0)
        val cash = Wallet(902, "EUR", 10.0, moneySpent = 10.0)
        val card = Wallet(903, "EUR", 12.5, moneySpent = 12.5, isCard = true, typeString = "Groceries")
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
    fun aSecurityIsNamedFromItsFlatexNotes() {
        for (kind in listOf("Kauf", "Verkauf", "Thesaurierung")) {
            assertEquals(
                "AMUNDI PRIME ALL COUNTRY",
                Securities.nameFrom(listOf("flatex $kind AMUNDI PRIME ALL COUNTRY IE00B4L5Y983")),
            )
        }
        assertNull(Securities.nameFrom(listOf("flatex Kauf IE00B4L5Y983")))
        // Held at both brokers: Trade Republic's full name, whichever row comes first.
        assertEquals(
            "Amundi Prime All Country World",
            Securities.nameFrom(
                listOf(
                    "flatex Kauf AMUNDI PRIME ALL COUNTRY IE00B4L5Y983",
                    "Kauf IE00B4L5Y983 Amundi Prime All Country World, Stück: 2",
                ),
            ),
        )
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
        val closes = listOf(d("2025-01-01").toEpochDays() to 10.0, d("2025-01-03").toEpochDays() to 20.0)
        assertEquals(
            listOf(d("2025-01-02") to 10.0, d("2025-01-03") to 20.0, d("2025-01-04") to 60.0, d("2025-01-05") to 60.0),
            walletDailyValues(days, closes, d("2025-01-05")),
        )
        assertEquals(listOf(d("2025-01-02") to 1.0), walletDailyValues(days.take(1), emptyList(), d("2025-01-02"), unitPrice = 1.0))
        assertTrue(walletDailyValues(days, emptyList(), d("2025-01-05")).isEmpty())
    }

    @Test
    fun theCashTotalCountsEachCurrencyLikeTheNetWorthDoes() {
        // Euros spent that the export never shows arriving are no debt of the dollars.
        val eur = row(WalletPart.CASH, -200.0, 0.0).copy(currencyType = "EUR")
        val usd = row(WalletPart.CASH, 1000.0, 0.0).copy(currencyType = "USD")
        val cash = partSummaries(listOf(eur, usd)).single()
        assertEquals(1000.0, cash.valueEur, 1e-9)
        // The total cannot show it, so the summary says that something was left out.
        assertTrue(cash.negativeLeftOut)
        assertFalse(partSummaries(listOf(usd)).single().negativeLeftOut)
    }
}
