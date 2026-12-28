package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.FullCopy
import at.msd.friehs_bicha.cdcsvparser.core.FullCopyFile
import at.msd.friehs_bicha.cdcsvparser.core.OwnExportSheet
import at.msd.friehs_bicha.cdcsvparser.core.deleteAllData
import at.msd.friehs_bicha.cdcsvparser.core.manualUpsert
import at.msd.friehs_bicha.cdcsvparser.core.netWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.passwordCipher
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * The full copy over the real core: what a wipe takes comes back to the last
 * digit, and so does the device after an opening that was cut off. The
 * exchange's own steps are tested over a fake core, which cannot lose a cent.
 */
class DesktopCoreCopyTest {

    @Test
    fun everythingComesBackFromTheCopyAndFromAnInterruptedOpening() = runBlocking {
        val app = RealCore()
        app.import(
            "2026-01-01-08-00-00.csv",
            RealCore.blockPit(
                "Deposit;;;EUR;1000", "Trade;EUR;333.33;BTC;0.00712345", "Deposit;;;ETH;1.234567890123456", "Trade;ETH;0.5;SOL;7.7",
                "Staking;;;SOL;0.000001", "Trade;SOL;3.3;EUR;410.07", "Withdrawal;BTC;0.001;;",
            ),
            RealCore.BLOCKPIT,
        )
        app.import("2026-01-02-08-00-00.csv", RealCore.bank("Employer" to "2.345,67", "Shop; \"Müller\"" to "-74,14", "Kraken" to "-1.000,00"), RealCore.MAPPED)
        ENTRIES.forEach { assertTrue(if (it.startsWith("T;")) CoreService.manualUpsert(it) else CoreService.sheetUpsert(it), "the core refused $it") }
        app.settle()
        val before = everything()
        val files = ImportPrefs.modelFiles
        assertEquals(kindsOfTheCore(), ENTRIES.map { it.substringBefore(';') }.toSet(), "an entry of every kind")
        assertTrue(before.getValue("rows").size >= 8 && before.getValue("bank rows").size == 3, before.toString())

        val cipher = passwordCipher!!
        val bytes = assertNotNull(FullCopy.create(PASSWORD, cipher))
        val header = (FullCopyFile.look(bytes) as FullCopyFile.Look.Ok).header
        assertNull(FullCopyFile.open(header, "another", cipher))

        assertTrue(CoreService.deleteAllData().failed.isEmpty())
        app.settle()
        assertTrue(everything().filterKeys { it in STORED }.values.all { it.isEmpty() }, "the wipe left ${everything()}")

        assertEquals(FullCopy.Opened.DONE, FullCopy.open(FullCopyFile.open(header, PASSWORD, cipher)!!))
        app.settle()
        assertSame(before, everything())
        assertEquals(files, ImportPrefs.modelFiles)

        // The process ended while the files from before waited aside and another save stood in their place.
        val old = File(app.folder, "copy_old")
        File(app.folder, "save").copyRecursively(File(old, "save"))
        files.forEach { File(app.folder, it).copyTo(File(old, it)) }
        File(app.folder, "save/wallets").writeText("half")
        File(app.folder, "save/state").writeText("half")
        File(old, "STATE").writeText("swap")
        CoreService.onCoreThread {
            assertTrue(FullCopy.finishInterrupted())
            CoreService.codec.sheetClear()
            CoreService.instance.load(CoreService.savePath)
            CoreService.repost()
        }
        app.settle()
        assertSame(before, everything())
        assertTrue(app.folder.list()!!.none { it.startsWith("copy_") })
        DesktopApp.finish()
    }

    private fun assertSame(wanted: Map<String, List<String>>, found: Map<String, List<String>>) =
        wanted.forEach { (view, lines) -> assertEquals(lines.joinToString("\n"), found.getValue(view).joinToString("\n"), view) }

    private fun everything(): Map<String, List<String>> = CoreService.onCoreThread {
        val core = CoreService.codec
        val export = core.exportCsv().orEmpty()
        val ids = Ids()
        mapOf(
            "rows" to core.transactions().orEmpty().let(ids::inOrder),
            "bank rows" to core.cardTransactions().orEmpty().let(ids::inOrder),
            "wallets" to core.wallets().orEmpty().let(ids::inOrder),
            // The rows above are cut to six digits.
            "export" to OwnExportSheet.rowsOnly(export.lines()).filterNot { it.startsWith("# exported ") || it.isBlank() },
            "days" to core.dailyWalletSeries().orEmpty(),
            "entries" to OwnExportSheet.userEntries(export),
            // Assets and debts; the rest of the line follows the prices of the moment.
            "net worth" to CoreService.netWorthSnapshot().filter { it.startsWith("NW;") }.map { it.split(';').subList(2, 4).joinToString(";") },
        ) + listOf("TAX", "DEPOTS", "FLOWS", "BANK", "BANKSERIES").associateWith { core.query(it).orEmpty() }
    }

    /** A load numbers rows and wallets anew and hands them out by wallet: sorted by what they say, each id is its place of appearance, which keeps what belongs together. */
    private class Ids {
        private val rows = HashMap<String, Int>()
        private val wallets = HashMap<String, Int>()
        private val id = Regex("<(transactionId|walletId|fromWalletId)>(-?[0-9]+)<")

        fun inOrder(xml: List<String>): List<String> = xml.sortedBy { id.replace(it, "") }.map { text ->
            id.replace(text) {
                val (tag, value) = it.destructured
                val seen = if (tag == "transactionId") rows else wallets
                "<$tag>${seen.getOrPut(value) { seen.size }}<"
            }
        }
    }

    /** The kinds a user can enter, read from the core's one dispatch. */
    private fun kindsOfTheCore(): Set<String> {
        val source = File("../app/src/main/cpp/BalanceSheet.cpp").readText()
        val body = source.substringAfter("bool BalanceSheet::setLine(").substringBefore("\nbool ")
        return Regex("""kind == "([A-Z]+)"""").findAll(body).map { it.groupValues[1] }.toSet()
    }

    private companion object {
        const val PASSWORD = "Käse und Brot"

        /** The views without a line of their own for "nothing". */
        val STORED = setOf("rows", "bank rows", "wallets", "days", "entries", "TAX", "DEPOTS")

        val ENTRIES = listOf(
            "L;l1;Home;150000;3.575;2019-02-01;-;-", "A;a1;House;REAL_ESTATE;350000;2025-06-15T14:05:09;-", "G;g1;First house;500000;2032-06-30;ASSETS",
            "AL;al1;BTC;ABOVE;600000;0;-", "CM;c1;Supermarket;DINING", "MA;m1;Cafe;Food", "BG;b1;DINING;100", "FS;f1;LU1681043599;COUNTRY;US=70|DE=30",
            "GI;r1;ETH;2026-01-03 10:00;1.234567890123456;INCOME;-;-", "TP;PX-BTC-2021-05-01;PX;BTC;2021-05-01;48000.5", "BK;bk1;Girokonto;2025-12-31;10000.01",
            "FL;fl1;some row;-;NONE", "DP;dp1;kraken;My exchange", "OA;o1;DE000000000000000099;-", "QW;q1;2025;3.5", "TO;o2022;2022",
            "AK;LU1778762911;LU1778762911;SHARE", "DD;dd1;2024;LU1681043599;5",
            "MP;u-exchange;Exchange;d=,|dc=.|df=auto|hr=0|c.amount=EUR Amount|c.asset=Asset|c.date=Date|c.kind=Type|c.quantity=Quantity|k.Buy=BUY|kd=IGNORE|sg=asis|cu=EUR|t=crypto|cl=1",
            "W;w1;SUI;2026-02-02;COIN;Sui;; the coin", "T;t1;2023-06-01T12:00:00;BUY;BTC;0.5;40;dca", "FI;4;-;-;7.1;15;-;-;2;-;-;-;-",
        )
    }
}
