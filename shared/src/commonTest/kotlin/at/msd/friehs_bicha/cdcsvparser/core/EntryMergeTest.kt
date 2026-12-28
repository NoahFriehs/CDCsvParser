package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.shared.resources.*
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.EntryPart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.chosenEntries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.entryParts
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.stateNames
import kotlinx.datetime.LocalDateTime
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

    /** Which names are one merchant is the core's rule: it says so behind the entries (`MK`). */
    @Test
    fun oneMerchantUnderTwoSpellingsIsOneEntry() {
        val mine = listOf("CM;c1;Amazon;SHOPPING", "CT;CM;c1;20", "MK;CM;c1;amazon")
        val file = listOf("CM;c2;Amazon.de;GROCERIES", "CT;CM;c2;10", "MK;CM;c2;amazon")
        assertEquals(EntryMerge.Plan(emptyList(), emptyList(), emptyList(), 1), EntryMerge.plan(mine, file))
        assertEquals(listOf(EntryMerge.Entry("CM;c2;Amazon;SHOPPING", 20)), EntryMerge.plan(file, mine).newer)
        // The same answer for both spellings leaves nothing to ask.
        assertTrue(EntryMerge.plan(mine, listOf("CM;c2;Amazon.de;SHOPPING", "MK;CM;c2;amazon")).isEmpty)
    }

    @Test
    fun oneBudgetPerCategoryAndOneWatchRowPerInstrument() {
        val budgets = EntryMerge.plan(listOf("BG;b1;GROCERIES;300", "CT;BG;b1;10"), listOf("BG;b2;GROCERIES;400", "CT;BG;b2;20", "BG;b3;DINING;50"))
        assertEquals(listOf("BG;b3;DINING;50"), budgets.added.map { it.line })
        assertEquals(listOf(EntryMerge.Entry("BG;b1;GROCERIES;400", 20)), budgets.newer)
        // The day it was added is no edit; the coin and the stock of one symbol are two.
        val watched = EntryMerge.plan(
            listOf("W;w1;BTC;2026-01-01", "W;w2;ABC;2026-01-01;COIN;Abc"),
            listOf("W;w3;BTC;2026-02-01", "W;w4;ABC;2026-02-01;COIN;Abc", "W;w5;ABC;2026-02-01;STOCK;Abc Inc"),
        )
        assertEquals(EntryMerge.Plan(listOf(EntryMerge.Entry("W;w5;ABC;2026-02-01;STOCK;Abc Inc", 0)), emptyList(), emptyList(), 0), watched)
    }

    /** The core refuses a merge of two names that are one already: such a one is no question. */
    @Test
    fun aMerchantMergeKnownHereIsNotOfferedAgain() {
        val mine = listOf("MA;m1;Billa Plus;Billa Shop", "MK;MA;m1;billa plus;billa shop", "MA;m2;Billa Shop;Billa Box", "MK;MA;m2;billa shop;billa box")
        fun file(vararg names: String) = names.flatMapIndexed { i, n ->
            val (a, b) = n.split('|')
            listOf("MA;f$i;$a;$b", "MK;MA;f$i;${a.lowercase()};${b.lowercase()}")
        }
        assertTrue(EntryMerge.plan(mine, file("Billa Plus|Billa Shop", "Billa Shop|Billa Plus", "Billa Box|Billa Plus")).isEmpty)
        assertEquals(listOf("MA;f1;Spar;Interspar"), EntryMerge.plan(mine, file("Billa Plus|Billa Box", "Spar|Interspar")).added.map { it.line })
    }

    /** The core replaces by the id: an account renamed here is no new entry of the file, whose older one would take its place. */
    @Test
    fun anEntryRenamedOnOneDeviceStaysOneEntry() {
        val old = listOf("BK;x;Giro old;2025-01-31;9000", "CT;BK;x;10")
        val renamed = listOf("BK;x;Giro new;2025-06-30;500", "CT;BK;x;20")
        assertEquals(EntryMerge.Plan(emptyList(), emptyList(), emptyList(), 1), EntryMerge.plan(renamed, old))
        assertEquals(EntryMerge.Plan(emptyList(), listOf(EntryMerge.Entry(renamed[0], 20)), emptyList(), 0), EntryMerge.plan(old, renamed))
    }

    /** The id is taken here by the budget the file has under another one: both are to stay. */
    @Test
    fun anIdTakenByAnotherEntryHereIsNotReused() {
        val mine = listOf("BG;b1;DINING;50", "CT;BG;b1;20")
        val plan = EntryMerge.plan(mine, listOf("BG;b1;GROCERIES;300", "CT;BG;b1;30", "BG;b2;DINING;40", "CT;BG;b2;10"))
        assertEquals(1, plan.kept)
        assertEquals(listOf("GROCERIES;300"), plan.added.map { it.line.substringAfter(';').substringAfter(';') })
        assertTrue(plan.newer.isEmpty() && plan.added[0].fields[1].let { it.isNotBlank() && it != "b1" })
        val note = "NW;${EntryMerge.noteOf(plan.added[0])};40"
        assertEquals(1, EntryMerge.plan(mine + note, listOf("BG;b1;GROCERIES;300", "CT;BG;b1;30", "BG;b2;DINING;40")).unwanted.size)
    }

    /** Both devices merged the same names, each under an id of its own. */
    @Test
    fun aMerchantMergeDeletedHereIsLeftOutUnderAnyId() {
        val mine = listOf("MA;m1;Billa Plus;Billa Shop", "MK;MA;m1;billa plus;billa")
        val file = listOf("MA;f1;Billa Shop;Billa Plus", "MK;MA;f1;billa;billa plus")
        val note = "NW;${EntryMerge.noteOf(EntryMerge.entryOf(mine, "MAm1")!!)};5"
        assertEquals(0 to 1, EntryMerge.plan(listOf(note), file).let { it.added.size to it.unwanted.size })
    }

    @Test
    fun theCoresOwnNotesAreNoEntries() {
        assertTrue(EntryMerge.plan(emptyList(), listOf("GA;g1;x", "SV;2026-01-01;5", "XA;AT1;tr", "BX;b;2026-01;80", "CT;G;g1;5", "ZZ;1")).isEmpty)
    }

    /** By the thing, not the id: another device made the same budget under an id of its own. */
    @Test
    fun whatIsNotWantedHereIsLeftOutUntilItChangesThere() {
        val file = listOf("BG;b2;GROCERIES;400", "CT;BG;b2;20", "G;g1;Bike;1;-;ASSETS")
        fun note(line: String, ms: Long) = EntryMerge.entryOf(listOf(line), line.split(';').let { it[0] + it[1] })!!.let { "NW;${EntryMerge.noteOf(it)};$ms" }
        val notes = listOf(note("BG;b1;GROCERIES;300", 30), note("G;g1;Bike;1;-;ASSETS", 5))
        val plan = EntryMerge.plan(notes, file)
        assertEquals(listOf("BG;b2;GROCERIES;400", "G;g1;Bike;1;-;ASSETS"), plan.unwanted.map { it.line })
        assertTrue(plan.added.isEmpty() && !plan.isEmpty)
        assertEquals(listOf("BG"), EntryMerge.plan(notes, file.map { it.replace("b2;20", "b2;31") }).added.map { it.fields[0] })
        assertEquals(listOf(plan.unwanted[1]), chosenEntries(plan, emptySet(), emptySet(), setOf(1)))
        assertTrue(notes.none { "GROCERIES" in it || "g1" in it.split(';') }, "a deleted entry leaves no text")
        assertEquals(null, EntryMerge.entryOf(file, "Gg9"))
    }

    @Test
    fun theChoiceIsWhatIsTaken() {
        val plan = EntryMerge.plan(
            listOf("G;g1;Bike;1;-;ASSETS", "G;g2;Car;1;-;ASSETS"),
            listOf("G;g1;Bike;2;-;ASSETS", "G;g2;Car;2;-;ASSETS", "G;g3;Boat;3;-;ASSETS", "G;g4;Trip;4;-;ASSETS"),
        )
        assertEquals(listOf("G;g4;Trip;4;-;ASSETS", "G;g2;Car;2;-;ASSETS"), chosenEntries(plan, dropped = setOf(0), fromFile = setOf(1)).map { it.line })
        assertEquals(
            listOf(EntryPart("Trip"), EntryPart("4"), EntryPart("ASSETS", Res.string.goal_metric_assets)),
            entryParts(plan.added[1]),
        )
    }

    /** Every word the core writes into an entry reads in the app's language; what the user typed stays. */
    @Test
    fun noWordOfTheCoreIsShown() {
        fun words(line: String) = entryParts(EntryMerge.Entry(line, 0)).mapNotNull { it.word }
        val one = listOf(
            "A;a;House;REAL_ESTATE;1;2025-06-15T14:05:09;-", "G;g;ASSETS;1;-;NET_WORTH", "AL;x;BTC;BELOW;1;0;-", "T;t;2025-01-01T00:00:00;TRANSFER_IN;BTC;1;2;-",
            "CM;c;Shop;DINING", "BG;b;CASH;300", "W;w;ABC;2026-01-01;STOCK;Abc", "OA;o;AT1;SAVINGS;INVEST", "AK;k;AT0000000001;SHARE", "FL;f;bank;-;NONE", "FL;f;bank;-;SPEND",
            "GI;g;BTC;2026-01-01 10:00;1;GIFT;-;-", "TO;n2026;2026;NEUFIRST", "TP;p;FX;USD;2026-01-01;0.9", "FS;s;AT0000000001;SECTOR;A=1",
        )
        assertEquals(one.map { it to 1 }, one.map { it to words(it).size })
        assertEquals(emptyList(), words("DP;d;ASSETS;BUY") + words("MA;m;CASH;SELL") + words("L;l;BUY;1;2;2025-01-01;-;-;bal;5"))
        assertEquals(4, entryParts(EntryMerge.Entry("L;l;Loan;1;2;2025-01-01;-;-;bal;5", 0)).size)
    }

    @Test
    fun statesOfOneMinuteAreToldApart() {
        val names = stateNames(listOf(LocalDateTime(2026, 12, 28, 17, 3, 41), LocalDateTime(2026, 12, 28, 17, 3, 5), LocalDateTime(2026, 12, 21, 9, 0, 0)), "de")
        assertEquals(3, names.toSet().size)
        assertEquals(listOf(true, true, false), names.map { it.endsWith(" s)") })
    }
}
