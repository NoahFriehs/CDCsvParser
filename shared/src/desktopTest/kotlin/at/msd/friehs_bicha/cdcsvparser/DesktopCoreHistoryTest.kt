package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.FullCopy
import at.msd.friehs_bicha.cdcsvparser.core.SaveHistory
import at.msd.friehs_bicha.cdcsvparser.core.deleteAllData
import at.msd.friehs_bicha.cdcsvparser.core.sheetDeleteEntry
import at.msd.friehs_bicha.cdcsvparser.core.sheetLines
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Back to an earlier state and forth again, over the real core. */
class DesktopCoreHistoryTest {

    private fun rows() = CoreService.onCoreThread { CoreService.codec.transactions().orEmpty().size }
    private fun goals() = CoreService.sheetLines("G").size

    @Test
    fun anEarlierStateComesBackAndTheOneLeftIsKept() = runBlocking {
        val app = RealCore()
        val first = "2026-01-01-08-00-00.csv"
        val second = "2026-01-02-08-00-00.csv"
        app.import(first, RealCore.blockPit("Deposit;;;ETH;1"), RealCore.BLOCKPIT)
        assertTrue(CoreService.sheetUpsert("G;g1;First house;500000;2032-06-30;ASSETS"))
        assertTrue(CoreService.onCoreThread { SaveHistory.keepNow(CoreService.instance.getModes()) })
        val good = SaveHistory.states().single()

        app.import(second, RealCore.blockPit("Deposit;;;ETH;1", "Deposit;;;BTC;1"), RealCore.BLOCKPIT)
        assertTrue(CoreService.sheetDeleteEntry("Gg1"))
        val files = ImportPrefs.modelFiles
        assertEquals(2 to 0, rows() to goals())

        assertEquals(FullCopy.Opened.DONE, FullCopy.goBackTo(good))
        app.settle()
        assertEquals(1 to 1, rows() to goals())
        assertEquals(listOf(first), ImportPrefs.modelFiles)
        assertTrue(File(app.folder, second).exists(), "an imported file is not deleted")

        val left = SaveHistory.states().first()
        assertTrue(left != good)
        assertEquals(FullCopy.Opened.DONE, FullCopy.goBackTo(left))
        app.settle()
        assertEquals(2 to 0, rows() to goals())
        assertEquals(files, ImportPrefs.modelFiles)

        assertTrue(CoreService.deleteAllData().failed.isEmpty())
        assertTrue(SaveHistory.states().isEmpty())
        DesktopApp.finish()
    }
}
