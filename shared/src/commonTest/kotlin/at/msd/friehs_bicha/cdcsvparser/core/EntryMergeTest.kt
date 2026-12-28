package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chosenEntries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.entryText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EntryMergeTest {

    @Test
    fun onlyInTheFileIsAskedForAndOnlyHereIsLeftAlone() {
        val plan = EntryMerge.plan(listOf("G;g1;Bike;1000;-;ASSETS"), listOf("G;g2;Car;5000;-;ASSETS"))
        assertEquals(listOf("G;g2;Car;5000;-;ASSETS"), plan.added.map { it.line })
        assertTrue(plan.newer.isEmpty() && plan.asked.isEmpty() && plan.kept == 0)
    }

    @Test
    fun theLaterChangeWinsAndWithoutBothTimesTheUserIsAsked() {
        val mine = "G;g1;Bike;1000;-;ASSETS"
        val file = "G;g1;Bike;2000;-;ASSETS"
        fun plan(here: Long?, there: Long?) =
            EntryMerge.plan(listOfNotNull(mine, here?.let { "CT;G;g1;$it" }), listOfNotNull(file, there?.let { "CT;G;g1;$it" }))
        assertEquals(listOf(EntryMerge.Entry(file, 20)), plan(10, 20).newer)
        assertEquals(1, plan(20, 10).kept)
        assertTrue(plan(20, 10).isEmpty)
        for ((here, there) in listOf(null to 10L, 10L to null, null to null, 10L to 10L)) assertEquals(1, plan(here, there).asked.size, "$here $there")
    }

    @Test
    fun whatIsTheSameIsNoQuestion() {
        val same = listOf("A;a1;House;REAL_ESTATE;350000;2025-06-15T14:05:09;-", "FI;4;-;-;7.1;15;-;-;2;-;-;-;-")
        assertTrue(EntryMerge.plan(same, same).isEmpty)
        // It fired there; nobody edited it.
        assertTrue(EntryMerge.plan(listOf("AL;x;BTC;ABOVE;60000;0;-"), listOf("AL;x;BTC;ABOVE;60000;1;2026-01-01T00:00:00")).isEmpty)
        assertEquals(1, EntryMerge.plan(listOf("AL;x;BTC;ABOVE;60000;0;-"), listOf("AL;x;BTC;ABOVE;70000;0;-")).asked.size)
    }

    /** Both devices answered for one account: another random id, the same question. */
    @Test
    fun oneAccountUnderTwoIdsIsOneEntryUnderTheIdHere() {
        val plan = EntryMerge.plan(listOf("OA;o1;AT1;-", "CT;OA;o1;5"), listOf("OA;o2;at1;SAVINGS", "CT;OA;o2;9"))
        assertEquals(listOf(EntryMerge.Entry("OA;o1;at1;SAVINGS", 9)), plan.newer)
        assertTrue(EntryMerge.plan(listOf("CM;c1;Shop;DINING"), listOf("CM;c2;Shop;DINING")).isEmpty)
    }

    @Test
    fun theCoresOwnNotesAreNoEntries() {
        assertTrue(EntryMerge.plan(emptyList(), listOf("GA;g1;x", "SV;2026-01-01;5", "XA;AT1;tr", "BX;b;2026-01;80", "CT;G;g1;5", "ZZ;1")).isEmpty)
    }

    @Test
    fun theChoiceIsWhatIsTaken() {
        val plan = EntryMerge.plan(
            listOf("G;g1;Bike;1;-;ASSETS", "G;g2;Car;1;-;ASSETS"),
            listOf("G;g1;Bike;2;-;ASSETS", "G;g2;Car;2;-;ASSETS", "G;g3;Boat;3;-;ASSETS", "G;g4;Trip;4;-;ASSETS"),
        )
        assertEquals(listOf("G;g4;Trip;4;-;ASSETS", "G;g2;Car;2;-;ASSETS"), chosenEntries(plan, dropped = setOf(0), fromFile = setOf(1)).map { it.line })
        assertEquals("Trip · 4 · ASSETS", entryText(plan.added[1]))
    }
}
