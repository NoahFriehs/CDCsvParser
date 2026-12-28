package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyKind
import at.msd.friehs_bicha.cdcsvparser.core.depotCashWallets
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotHolding
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotPosition
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.depotExcessEur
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

    /** Two depots with an entered balance each, joined by name: one sum, and an edit replaces both. */
    @Test
    fun aJoinedDepotShowsTheSumOfItsEntries() {
        val a = "DC;bk-1;depot:flatex;2026-03-13;10;232;1"
        val line = DepotCashLine.parse(listOf(a, "DC;bk-2;depot:manual;2026-04-01;500;200;0"))!!
        assertEquals(BankBalanceLine("bk-1", "depot:flatex", LocalDate(2026, 4, 1), 510.0), line.entry)
        assertEquals(432.0 to true, line.thenEur to line.counted)
        assertEquals(listOf("bk-2"), line.others.map { it.id })
        // One of them says nothing about that month: neither does the sum.
        assertNull(DepotCashLine.parse(listOf(a, "DC;bk-2;depot:manual;2026-04-01;500;-;1"))!!.thenEur)
        assertEquals(emptyList(), DepotCashLine.parse(listOf(a))!!.others)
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
    fun anOverdrawnBrokerCountsAsTheNetWorthCountsIt() {
        val bank = BankSummary.parse(listOf("BANK;depot:flatex;-200;0;0;0;1;2026-12-27", "CARDROWS;0"))!!
        val cash = depotCashWallets(bank, names).map { walletRow(it) }
        val place = depotRows(emptyList(), cash) { 0.0 }
        assertEquals(-200.0, place.single().valueEur)
        assertEquals(false, place.single().closed)
        // No rows are missing there, and nothing is listed twice.
        assertEquals(listOf(false), place.single().positions.map { it.incomplete })
        assertEquals(0.0, depotExcessEur(place))
        val giro = DepotRow("Giro", listOf(DepotPosition(9, "Giro", "Giro", 500.0, 500.0)), isBank = true)
        val labels = ClassFlow.Labels("Cash", "missing", "overdrawn", { it.depot }, { "Other ($it)" })
        val right = ClassFlow.build(SankeyKind.CASH, place + giro, labels)!!.nodes.filter { it.column == 2 }
        assertEquals(mapOf("EUR" to 300.0, "overdrawn" to 200.0), right.associate { it.label to it.value })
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
