package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.DeltaBasis
import at.msd.friehs_bicha.cdcsvparser.app.ManualTxLine
import at.msd.friehs_bicha.cdcsvparser.app.ReceivedMark
import at.msd.friehs_bicha.cdcsvparser.app.SummaryDelta
import at.msd.friehs_bicha.cdcsvparser.assistant.CoreToolSource
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.walletCosts
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.noteAmount
import at.msd.friehs_bicha.cdcsvparser.ui.display.pageAmount
import at.msd.friehs_bicha.cdcsvparser.ui.nav.startCharset
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Figures a page shows against the ones its list, the core or the headline hold. */
class ShownFiguresTest {

    @Test
    fun aCurvePaymentsPageShowsTheListsSign() {
        val tx = Transaction(
            transactionId = 1, description = "Shop", walletId = 1, date = null, currencyType = "EUR",
            amount = 42.5, nativeAmount = 42.5, transactionType = null, source = "curve", isCard = true,
        )
        assertEquals(tx.shownAmount, pageAmount(tx))
    }

    @Test
    fun theTaxPagesNotesFollowThePrivacyMode() {
        Privacy.set(true)
        try {
            assertFalse('1' in noteAmount("1234.00", masked = true))
            assertTrue('1' in noteAmount("1234.00", masked = false))
        } finally {
            Privacy.set(false)
        }
    }

    private fun wallet(id: Int, amount: Double, spent: Double, outside: Boolean) =
        Wallet(walletId = id, currencyType = "BTC", amount = amount, moneySpent = spent, isOutsideWallet = outside, isCard = false)

    @Test
    fun theBookkeepingEntriesAreNoHoldings() {
        val wallets = listOf(wallet(1, 0.6, 600.0, false), wallet(2, 0.4, -400.0, true))
        assertEquals(mapOf("BTC" to 600.0), walletCosts(wallets))
        val before = Core.walletsFeed.value
        Core.walletsFeed.post(ArrayList(wallets))
        try {
            assertEquals(listOf(0.6), CoreToolSource().wallets().map { it.amount })
        } finally {
            Core.walletsFeed.post(before ?: ArrayList())
        }
    }

    @Test
    fun thePercentIsOfTheHeadlineWithABankAccountInIt() {
        val day = LocalDate(2026, 11, 21)
        val d = SummaryDelta.deltaChipSnapshot(
            walletSeries = listOf("BTC;2026-11-20;1.0;0.0"),
            history = mapOf("BTC" to listOf(day.toEpochDays() to 1000.0)),
            livePrices = mapOf("BTC" to 1100.0),
            today = LocalDate(2026, 11, 22),
            basis = DeltaBasis.DAY,
            sheetLines = listOf("NW;11100.0;0.0;0.0;11100.0"),
        )
        assertNotNull(d)
        assertEquals(100.0, d.deltaEur!!, 1e-9)
        assertEquals(100.0 / 11000.0 * 100.0, d.deltaPercent!!, 1e-9)
    }

    @Test
    fun aTypedAmountKeepsItsDigits() {
        val line = ManualTxLine.build("m1", ManualTxLine.Type.BUY, "2025-03-04 10:00", "SHIB", "1234567.12345678", "100", "")
        assertNotNull(line)
        assertEquals("1234567.12345678", line.split(';')[5])
        assertEquals("1234567.12345678", TypedNumber.editText(1234567.12345678, dotGroups = false))
        assertEquals("0.1", TypedNumber.editText(0.1, dotGroups = false))
    }

    @Test
    fun aMarkIsFoundWhenTheLastDecimalRoundedTheOtherWay() {
        val minute = ReceivedMark.minuteOf(LocalDateTime(2024, 1, 1, 10, 0))
        val marks = listOf(ReceivedMark("BTC", minute, 0.001968, gift = false), ReceivedMark("BTC", minute, 0.5, gift = true))
        assertEquals(marks[0], ReceivedMark.on(marks, "BTC", minute, 0.001969))
        assertEquals(marks[1], ReceivedMark.on(marks, "BTC", minute, 0.5))
        assertNull(ReceivedMark.on(marks, "BTC", minute, 0.0021))
        assertNull(ReceivedMark.on(marks, "ETH", minute, 0.5))
    }

    /** The process was killed: only the stored UTF-8 copy is left. */
    @Test
    fun anEncodingChosenForThePickedBytesIsNotUsedOnTheStoredCopy() {
        assertEquals("UTF-8", startCharset("windows-1252", chosenForOriginal = true, original = false, stored = "UTF-8"))
        assertEquals("windows-1252", startCharset("windows-1252", chosenForOriginal = true, original = true, stored = "UTF-8"))
        assertEquals("windows-1252", startCharset("windows-1252", chosenForOriginal = false, original = false, stored = "UTF-8"))
        assertEquals("UTF-8", startCharset(null, chosenForOriginal = true, original = true, stored = "UTF-8"))
    }
}
