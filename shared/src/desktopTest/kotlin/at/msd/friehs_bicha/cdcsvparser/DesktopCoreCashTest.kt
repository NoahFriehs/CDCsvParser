package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.netWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.TimeFrame
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.netWorthInputsOf
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.netWorthSeries
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.cashOnExchange
import at.msd.friehs_bicha.cdcsvparser.ui.display.partSummaries
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletRow
import kotlinx.datetime.LocalDate
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What counts as cash, asked of every place that answers it: the core's total
 * and its values per currency, the cash tile, the part's total in Holdings and
 * the net-worth line. A currency below zero is cash no file shows arriving: it
 * counts nothing and takes nothing from another one. An overdrawn bank account
 * is a debt and counts with its sign.
 */
class DesktopCoreCashTest {

    private class Case(val name: String, val exchangeEur: Double, val bankEur: Double, val mode: Int, val text: String)

    private fun exchange(name: String, eur: Double, vararg rows: String) = Case(name, eur, 0.0, RealCore.BLOCKPIT, RealCore.blockPit(*rows))

    private fun bank(name: String, eur: Double, amount: String) = Case(name, 0.0, eur, RealCore.MAPPED, RealCore.bank("Someone" to amount))

    private val cases = listOf(
        exchange("euros", 100.0, "Deposit;;;EUR;100"),
        exchange("euros below zero", 0.0, "Withdrawal;EUR;100;;"),
        exchange("dollars", 90.0, "Deposit;;;USD;100"),
        exchange("dollars below zero", 0.0, "Withdrawal;USD;100;;"),
        exchange("both", 190.0, "Deposit;;;EUR;100", "Deposit;;;USD;100"),
        exchange("dollars below zero beside euros", 100.0, "Deposit;;;EUR;100", "Withdrawal;USD;500;;"),
        exchange("euros below zero beside dollars", 90.0, "Deposit;;;USD;100", "Withdrawal;EUR;500;;"),
        exchange("both below zero", 0.0, "Withdrawal;EUR;1;;", "Withdrawal;USD;1;;"),
        exchange("below zero and back", 40.0, "Withdrawal;EUR;60;;", "Deposit;;;EUR;100"),
        bank("a bank account", 70.0, "70,00"),
        bank("an overdrawn bank account", -20.0, "-20,00"),
    )

    @Test
    fun everyPlaceCountsTheSameCash() {
        val app = RealCore()
        val wrong = cases.flatMapIndexed { i, case ->
            app.empty()
            app.import("2026-01-01-08-00-${i.toString().padStart(2, '0')}.csv", case.text, case.mode)
            // The first post learns the currencies, the second prices them.
            CoreService.repost()
            app.settle()
            val both = case.exchangeEur + case.bankEur
            answers().mapNotNull { (place, answer) ->
                val wanted = if (place in WITHOUT_BANK) case.exchangeEur else both
                "${case.name}, $place: $answer instead of $wanted".takeIf { abs(answer - wanted) > 1e-6 }
            }
        }
        assertEquals(emptyList(), wrong)
    }

    private fun answers(): Map<String, Double> {
        val wallets = CoreService.allWalletsFeed.value.orEmpty()
        val snapshot = CoreService.netWorthSnapshot()
        val inputs = netWorthInputsOf(parseWalletSeries(CoreService.walletSeries()), CoreService.query("BANKSERIES") to snapshot)
        val line = netWorthSeries(
            emptyList(), inputs.eurCash, inputs.bank, inputs.sheetLines, inputs.sheetEmpty,
            TimeFrame.DAY, LocalDate(2026, 1, 9), foreignCash = inputs.foreignCash,
        )
        return mapOf(
            "core total" to snapshot.first { it.startsWith("NW;") }.split(';')[1].toDouble(),
            CORE_VALUES to (CoreService.query("LOOKTHROUGH;COUNTRY;").firstOrNull { it.startsWith("LT;CASH;") }?.split(';')?.get(2)?.toDouble() ?: 0.0),
            TILE to cashOnExchange(wallets).eur,
            "Holdings" to (partSummaries(wallets.map { walletRow(it) }).firstOrNull { it.part == WalletPart.CASH }?.valueEur ?: 0.0),
            "net-worth line" to (line.points.lastOrNull()?.value ?: 0.0),
        )
    }

    private companion object {
        const val CORE_VALUES = "core values"
        const val TILE = "cash tile"

        /** They speak of the money at brokers and exchanges only. */
        val WITHOUT_BANK = setOf(CORE_VALUES, TILE)
    }
}
