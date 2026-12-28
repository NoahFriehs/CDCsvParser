package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpendingLinesTest {

    @Test
    fun theCategoriesStandByTheirAmount() {
        val spent = listOf(
            SpendingLines.CategorySpend("SHOPPING", 6.18, 1),
            SpendingLines.CategorySpend("INSURANCE", 13.8, 1),
            SpendingLines.CategorySpend("OTHER", 1117.94, 5),
        )
        // A budget without a payment yet stands last.
        assertEquals(listOf("OTHER", "INSURANCE", "SHOPPING", "DINING"), SpendingLines.listed(spent, setOf("DINING", "OTHER")))
        assertEquals(emptyList(), SpendingLines.listed(emptyList(), emptySet()))
    }

    @Test
    fun aMerchantsRowsAreAskedForByItsShownName() {
        assertEquals("MERCHANTROWS;A;;B", SpendingLines.merchantRowsQuery("A;B"))
        assertEquals(listOf(4, 17), SpendingLines.parseMerchantRows(listOf("MROW;4", "MROW;x", "MER;1", "MROW;17")))
    }

    @Test
    fun opensOnTheNewestMonthWithDataAndKeepsTheCurrentOne() {
        val now = YearMonth(2026, 12)
        val (months, open) = SpendingLines.months(listOf(YearMonth(2026, 2), YearMonth(2026, 3)), now)
        assertEquals(listOf(now, YearMonth(2026, 3), YearMonth(2026, 2)), months)
        assertEquals(YearMonth(2026, 3), months[open])
        assertEquals(listOf(now) to 0, SpendingLines.months(emptyList(), now))
    }

    @Test
    fun parsesTheCoreViews() {
        assertEquals(SpendingLines.CategorySpend("GROCERIES", 57.75, 2), SpendingLines.parseCategory("CAT;GROCERIES;57.75;2"))
        assertEquals(
            SpendingLines.MerchantSpend("Café;Bar", "DINING", 15.0, 1, true),
            SpendingLines.parseMerchant("MER;Café;;Bar;DINING;15;1;1"),
        )
        val rec = SpendingLines.parseRecurring("REC;Gym Club;HEALTH;9.9;WEEKLY;2026-05-22;2026-05-29;4")!!
        assertEquals(SpendingLines.Cadence.WEEKLY, rec.cadence)
        assertEquals(LocalDate(2026, 5, 29), rec.next)
        assertEquals(9.9 * 52 / 12, rec.monthlyEur, 1e-9)
        val orders = SpendingLines.parseRecurring("REC;yfood.eu;OTHER;64.2;DAYS;2026-03-06;2026-04-17;11;42;1")!!
        assertEquals(SpendingLines.Cadence.DAYS, orders.cadence)
        assertEquals(42, orders.intervalDays)
        assertTrue(orders.variable)
        assertEquals(64.2 * 30.4375 / 42, orders.monthlyEur, 1e-9)
        assertEquals(
            SpendingLines.BudgetStatus("b1", "GROCERIES", 100.0, 105.0, 105.0, 0.0),
            SpendingLines.parseBudget("BUD;b1;GROCERIES;100;105;105;0"),
        )
        // The bank's part of the spend rides last.
        assertEquals(
            SpendingLines.BudgetStatus("b2", "HOUSING", 900.0, 950.0, 105.56, 950.0),
            SpendingLines.parseBudget("BUD;b2;HOUSING;900;950;105.56;950"),
        )
    }

    @Test
    fun namesTheBudgetsCardAndBankParts() {
        fun status(spent: Double, bank: Double) = SpendingLines.BudgetStatus("b", "GROCERIES", 500.0, spent, 0.0, bank)
        assertNull(status(230.0, 0.0).splitParts())
        assertEquals(230.0 to 182.0, status(412.0, 182.0).splitParts()!!.let { it.first!! to it.second })
        assertEquals(null to 950.0, status(950.0, 950.0).splitParts())
    }

    @Test
    fun rejectsDrift() {
        assertNull(SpendingLines.parseCategory("CAT;FOOD;1;1"))
        assertNull(SpendingLines.parseMerchant("MER;x;DINING;1;1"))
        assertNull(SpendingLines.parseRecurring("REC;x;DINING;1;DAILY;2026-05-22;2026-05-29;4"))
        assertNull(SpendingLines.parseRecurring("REC;x;DINING;1;WEEKLY;2026-02-30;2026-05-29;4"))
        assertNull(SpendingLines.parseBudget("BUD;b1;GROCERIES;x;1;1;0"))
        assertNull(SpendingLines.parseBudget("BUD;b1;GROCERIES;1;1;1;x"))
    }

    @Test
    fun buildsTheSheetLines() {
        assertEquals("CM;o1;A;;B;DINING", SpendingLines.overrideLine("o1", "A;B", "DINING"))
        assertEquals("BG;b1;GROCERIES;250.5", SpendingLines.budgetLine("b1", "GROCERIES", "250,50"))
        assertNull(SpendingLines.budgetLine("b1", "GROCERIES", "0"))
        assertNull(SpendingLines.budgetLine("b1", "FOOD", "10"))
        assertTrue(SpendingLines.CATEGORIES.size == 15)
    }

    @Test
    fun buildsAndReadsTheMerchantMerge() {
        assertEquals("MA;m1;yfood labs gmbh;yfood.eu;;x", SpendingLines.mergeLine("m1", "yfood labs gmbh", "yfood.eu;x"))
        assertEquals(
            SpendingLines.Merge("m1", "yfood labs gmbh", "yfood.eu;x"),
            SpendingLines.parseMerge("MRG;m1;yfood labs gmbh;yfood.eu;;x"),
        )
        assertNull(SpendingLines.parseMerge("MRG;m1;only two"))
        assertNull(SpendingLines.parseMerge("MER;m1;a;b"))
    }

    @Test
    fun mergeCandidatesAreTheOtherMerchantsMatchingTheSearch() {
        val all = listOf("yfood.eu", "YFOOD LABS GMBH", "Billa", "yfood.eu")
        assertEquals(listOf("YFOOD LABS GMBH", "Billa"), SpendingLines.mergeCandidates("yfood.eu", all, ""))
        assertEquals(listOf("YFOOD LABS GMBH"), SpendingLines.mergeCandidates("yfood.eu", all, " yfood "))
        assertEquals(emptyList<String>(), SpendingLines.mergeCandidates("Billa", listOf("Billa"), ""))
    }

    @Test
    fun parsesTheBudgetAlert() {
        val fired = FiredLine.parse("FIRED;BUDGET;b1;GROCERIES;80;85;100") as FiredLine.Budget
        assertEquals(80, fired.level)
        assertEquals(85.0, fired.spentEur, 0.0)
        assertNull(FiredLine.parse("FIRED;BUDGET;b1;GROCERIES;90;85;100"))
        assertNull(FiredLine.parse("FIRED;BUDGET;b1;FOOD;80;85;100"))
    }

    @Test
    fun parsesTheMonthlyHistory() {
        val history = SpendingLines.parseHistory(
            listOf("HIS;2026-01;12.99", "HIS;2026-02;0", "HIS;2026-13;5", "HIS;2026-03;x", "LIM;50"),
        )
        assertEquals(listOf(YearMonth(2026, 1) to 12.99, YearMonth(2026, 2) to 0.0), history.months)
        assertEquals(50.0, history.limitEur!!, 0.0)
        assertNull(SpendingLines.parseHistory(listOf("HIS;2026-01;1", "LIM;0")).limitEur)
        assertTrue(SpendingLines.parseHistory(emptyList()).months.isEmpty())
    }

    @Test
    fun glanceSumsTheMonthAndComparesWithTheOneBefore() {
        val month = YearMonth(2026, 12)
        val now = listOf(
            SpendingLines.CategorySpend("GROCERIES", 120.0, 5),
            SpendingLines.CategorySpend("DINING", 80.0, 2),
        )
        val before = listOf(SpendingLines.CategorySpend("GROCERIES", 150.0, 6))
        val g = SpendingLines.glance(month, now, before)
        assertEquals(200.0, g.totalEur, 1e-9)
        assertEquals(50.0, g.deltaEur!!, 1e-9)
        assertEquals("GROCERIES", g.topCategory)
        // No payments the month before: no comparison; nothing spent: no top category.
        val first = SpendingLines.glance(month, emptyList(), emptyList())
        assertNull(first.deltaEur)
        assertNull(first.topCategory)
    }

    @Test
    fun aRunningMonthIsComparedWithTheSameDaysBefore() {
        val month = YearMonth(2026, 12)
        val days = SpendingLines.parseDays(listOf("DAY;2026-11-02;40", "DAY;2026-11-03;10", "DAY;2026-11-20;500", "DAY;2026-12-01;30", "DAY;2026-12-03;50", "DAY;x;1"))
        val now = listOf(SpendingLines.CategorySpend("GROCERIES", 80.0, 2))
        val before = listOf(SpendingLines.CategorySpend("GROCERIES", 550.0, 3))
        val g = SpendingLines.glance(month, now, before, days, LocalDate(2026, 12, 5))
        assertEquals(30.0, g.deltaEur!!, 1e-9)
        assertTrue(g.partial)
        // An export that stops on the 3rd is as partial weeks later; a month read to its end is not.
        assertEquals(3, SpendingLines.partialUntil(month, days, LocalDate(2027, 2, 1)))
        assertNull(SpendingLines.partialUntil(month, listOf(LocalDate(2026, 12, 29) to 1.0), LocalDate(2027, 1, 2)))
    }

    @Test
    fun theOverridesOfAMerchantAreAskedByItsShownName() {
        assertEquals("OVERRIDES;Shop;;1", SpendingLines.overridesQuery("Shop;1"))
        assertEquals(listOf("o1", "o2"), SpendingLines.parseOverrideIds(listOf("OVR;o1", "OVR;o2", "MROW;3")))
    }

    @Test
    fun aTappedMonthIsShownAlsoWithoutDataOfItsOwn() {
        val months = listOf(YearMonth(2026, 5), YearMonth(2026, 3), YearMonth(2026, 1))
        assertEquals(months to 1, SpendingLines.showMonth(months, YearMonth(2026, 3)))
        assertEquals(
            listOf(YearMonth(2026, 5), YearMonth(2026, 4), YearMonth(2026, 3), YearMonth(2026, 1)) to 1,
            SpendingLines.showMonth(months, YearMonth(2026, 4)),
        )
    }

    /** Back from a merchant's payments the screen is built anew: on the month it was left on. */
    @Test
    fun thePickedMonthIsOpenedAgain() {
        val data = listOf(YearMonth(2026, 3), YearMonth(2026, 4), YearMonth(2026, 5))
        val now = YearMonth(2026, 6)
        fun open(picked: YearMonth?) = SpendingLines.openMonth(data, now, picked).let { (all, i) -> all[i] }
        assertEquals(YearMonth(2026, 3), open(YearMonth(2026, 3)))
        assertEquals(YearMonth(2026, 5), open(null))
        // Of a model that is gone.
        assertEquals(YearMonth(2026, 5), open(YearMonth(2020, 1)))
    }
}
