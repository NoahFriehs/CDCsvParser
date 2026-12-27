package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.core.depotCashWallets
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotHolding
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.depotRows
import at.msd.friehs_bicha.cdcsvparser.ui.display.partSummaries
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletRow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The cash a user enters at a broker: its line, its key, and its place in Holdings. */
class DepotCashLineTest {

    private val day = LocalDate(2026, 12, 27)
    private val names = listOf("DN;flatex;My broker", "DN;Old;My broker", "DN;tr;tr")

    @Test
    fun readsWhatTheCoreMakesOfTheEntry() {
        val line = DepotCashLine.parse(listOf("DC;bk-1;depot:flatex;2026-12-27;372;350.5;1"))!!
        assertEquals(BankBalanceLine("bk-1", "depot:flatex", day, 372.0), line.entry)
        assertEquals(350.5 to true, line.thenEur to line.counted)
        assertNull(DepotCashLine.parse(listOf("DC;bk-1;depot:tr;2026-12-27;372;-;0"))!!.thenEur)
        assertNull(DepotCashLine.parse(emptyList()))
        assertEquals("DEPOTCASH;2026-02;A;;B", DepotCashLine.query(YearMonth(2026, 2), "A;B"))
    }

    @Test
    fun aRenamedDepotKeepsItsKey() {
        assertEquals("depot:flatex", DepotCashLine.entryFor("My broker", names, day, 1.0).account)
        assertEquals("depot:tr", DepotCashLine.entryFor("tr", names, day, 1.0).account)
        assertEquals("depot:new", DepotCashLine.entryFor("new", names, day, 1.0).account)
        assertEquals("My broker", DepotCashLine.shownName("flatex", names))
        assertNull(DepotCashLine.depotOf("Giro"))
    }

    @Test
    fun theEnteredCashIsNoBankAccountButCountsAsCash() {
        val bank = BankSummary.parse(listOf("BANK;Giro;500;0;0;0;0;2026-01-01", "BANK;depot:flatex;372;0;0;0;1;2026-12-27", "CARDROWS;0"))!!
        assertEquals(872.0, bank.balance)
        assertEquals(listOf("Giro"), bank.banks.map { it.name })
        assertEquals(false, bank.anchored)
        val rows = depotCashWallets(bank, names).map { walletRow(it) }
        assertEquals(listOf("My broker"), rows.map { it.name })
        assertEquals(372.0, partSummaries(rows).single { it.part == WalletPart.CASH }.valueEur)
        // Under the depot it lies at, also when the files know nothing else there.
        val fund = depotRows(listOf(DepotHolding("My broker", "IE00B3XXRP09", 2.0, 1)), rows) { 0.0 }
        assertEquals(listOf("My broker" to 372.0), fund.map { it.depot to it.valueEur })
        assertEquals(listOf("EUR"), fund.single().positions.map { it.currency })
        assertEquals(false, depotRows(emptyList(), rows) { 0.0 }.single().isBank)
    }

    @Test
    fun theEnteredCashLooksLikeEurosNotLikeItsStorageKey() {
        val bank = BankSummary.parse(listOf("BANK;depot:flatex;372;0;0;0;1;2026-12-27", "CARDROWS;0"))!!
        val row = depotCashWallets(bank, names).map { walletRow(it) }.single()
        assertEquals(true, row.enteredCash)
        assertEquals("EUR" to "EUR", row.avatarSymbol to row.avatarKey)
        // A bank account of a statement keeps its own look and its count.
        val giro = row.copy(currencyType = "Giro", name = "Giro")
        assertEquals(false, giro.enteredCash)
        assertEquals("Giro" to "Giro", giro.avatarSymbol to giro.avatarKey)
    }
}
