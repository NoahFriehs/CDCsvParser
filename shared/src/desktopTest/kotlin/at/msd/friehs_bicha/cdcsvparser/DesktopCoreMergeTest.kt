package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.EntryMerge
import at.msd.friehs_bicha.cdcsvparser.core.FullCopy
import at.msd.friehs_bicha.cdcsvparser.core.FullCopyFile
import at.msd.friehs_bicha.cdcsvparser.core.SaveHistory
import at.msd.friehs_bicha.cdcsvparser.core.manualUpsert
import at.msd.friehs_bicha.cdcsvparser.core.sheetDeleteEntry
import at.msd.friehs_bicha.cdcsvparser.core.sheetLines
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.util.passwordCipher
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** Two devices edited apart: the copy of one brings its entries to the other, over the real core. */
class DesktopCoreMergeTest {

    @Test
    fun theEntriesOfACopyJoinTheOnesHere() = runBlocking {
        val app = RealCore()
        app.import("2026-01-01-08-00-00.csv", RealCore.blockPit("Deposit;;;ETH;1"), RealCore.BLOCKPIT)
        // The other device.
        listOf("L;l1;Home;150000;3.5;2019-02-01;-;-", "G;same;Same;1;-;ASSETS", "G;old;Older there;1;-;ASSETS").forEach { assertTrue(CoreService.sheetUpsert(it)) }
        assertTrue(CoreService.manualUpsert("T;t1;2023-06-01T12:00:00;BUY;BTC;0.5;40;dca"))
        delay(5)
        assertTrue(CoreService.sheetUpsert("G;new;Newer there;2;-;ASSETS"))
        val header = (FullCopyFile.look(FullCopy.create("password", passwordCipher!!)!!) as FullCopyFile.Look.Ok).header
        val copy = FullCopyFile.open(header, "password", passwordCipher!!)!!
        assertTrue(FullCopy.compareEntries(copy)!!.isEmpty, "a copy of this very state")

        // This one: two gone, one changed later, one changed before the times were kept.
        assertTrue(CoreService.sheetDeleteEntry("Tt1") && CoreService.sheetDeleteEntry("Ll1"))
        assertTrue(CoreService.sheetUpsert("G;old;Newer here;9;-;ASSETS"))
        assertEquals(listOf("1"), CoreService.query("SHEETPUT;5;G;new;Older here;9;-;ASSETS"))
        assertEquals(listOf("1"), CoreService.query("SHEETPUT;0;G;same;Unknown here;9;-;ASSETS"))
        app.settle()
        val rows = CoreService.onCoreThread { CoreService.codec.transactions()!!.size }

        val plan = FullCopy.compareEntries(copy)!!
        assertEquals(setOf("L", "T"), plan.added.map { it.fields[0] }.toSet())
        assertEquals(listOf("Newer there"), plan.newer.map { it.fields[2] })
        assertEquals(listOf("Unknown here" to "Same"), plan.asked.map { it.mine.fields[2] to it.file.fields[2] })
        assertEquals(1, plan.kept)

        assertEquals(0, FullCopy.takeEntries(plan.added + plan.newer + plan.asked.map(EntryMerge.Conflict::file)))
        app.settle()
        assertEquals(setOf("Same", "Newer here", "Newer there"), CoreService.sheetLines("G").map { it.split(';')[2] }.toSet())
        assertEquals(1, CoreService.sheetLines("L").size)
        assertEquals(rows + 1, CoreService.onCoreThread { CoreService.codec.transactions()!!.size }, "the manual transaction is a row again")
        // Its time came along: the next comparison has nothing to ask, but for the one that is newer here.
        assertEquals(EntryMerge.Plan(emptyList(), emptyList(), emptyList(), 1), FullCopy.compareEntries(copy))
        assertEquals(1, SaveHistory.states().size, "the state before is kept")
        assertTrue(app.folder.list()!!.none { it.startsWith("merge") })
        DesktopApp.finish()
    }

    /** The core keeps one answer per merchant, whatever its spelling: the older one of a copy must not take the place of the later one here. */
    @Test
    fun aLaterAnswerHereSurvivesAnotherSpellingInTheCopy() = runBlocking {
        RealCore()
        assertEquals(listOf("1"), CoreService.query("SHEETPUT;10;CM;c2;Amazon.de;GROCERIES"))
        assertEquals(listOf("1"), CoreService.query("SHEETPUT;10;MA;m2;Billa Plus;Billa Shop"))
        val theirs = CoreService.query("SHEETOF")!!
        assertTrue(CoreService.sheetDeleteEntry("CMc2") && CoreService.sheetDeleteEntry("MAm2"))
        assertEquals(listOf("1"), CoreService.query("SHEETPUT;20;CM;c1;Amazon;SHOPPING"))
        assertEquals(listOf("1"), CoreService.query("SHEETPUT;20;MA;m1;Billa Shop;Billa Plus"))

        val plan = EntryMerge.plan(CoreService.query("SHEETOF")!!, theirs)
        FullCopy.takeEntries(plan.added + plan.newer)
        assertEquals(listOf("CM;c1;Amazon;SHOPPING"), CoreService.sheetLines("CM"), "plan $plan")
        assertEquals(EntryMerge.Plan(emptyList(), emptyList(), emptyList(), 1), plan)
        DesktopApp.finish()
    }
}
