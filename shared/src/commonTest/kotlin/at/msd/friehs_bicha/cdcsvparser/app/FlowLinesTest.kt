package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The core's FLOWS / FLOWCAND lines, the year fold and the FL / OA sheet lines. */
class FlowLinesTest {

    private val lines = listOf(
        "FM;2024-12;0;42.5;0;0;0;0;-42.5;0",
        "FM;2025-01;3000.12;1097.49;4.9;100;750;0;1047.73;1",
        "FM;2025-02;3000.11;21.99;0;0;500;0;2478.12;1",
        "FM;2026-01;100;20;0;0;0;10;80;1",
        "FD;INVEST;tr;1650;5;2025-01-05;2025-03-11",
        "FD;INCOME;Employer GmbH;15300;5;2025-01-02;2025-05-02",
        "FK;mp:stmk:WITHDRAWAL:B02|2025-01-05|-50000;INVEST;EXACT;2025-01-05;-500;Trade Republic;" +
            "trc:f01|2025-01-07|50000|Transfer;2025-01-07;500;tr;-",
        "FK;k2;SPEND;TAUGHT;2025-01-05;-500;Trade Republic;-;-;0;-;t2",
        "FU;k3;2025-01-12;-1000;Me Savings;Sparen;0;Me Savings",
        "FU;k4;2025-01-15;-9.99;Streaming AG;-;1;Streaming AG",
        "FA;CR1;MD1;Streaming AG;4;12.99;9.99;2025-01-15;2025-04-15;1",
        "FA;-;MD2;Gym;1;30;30;2025-04-01;2025-04-01;0",
        "FP;AT11;Employer GmbH;5;15300;3150;2025-05-02",
        "FJ;AT11;2025-04-02;3000;3150",
        "FE;2025;4.9;1",
        "FF;bank;2025-05-06;26",
        "FR;2886.75;1879.91;12",
        "FW;FOREIGN;1",
    )

    @Test
    fun readsTheFlowsQuery() {
        val d = FlowLines.parse(lines)
        assertEquals(4, d.months.size)
        val jan = d.months[1]
        assertEquals(YearMonth(2025, 1), jan.month)
        assertEquals(3000.12, jan.incomeEur, 1e-9)
        assertEquals(1097.49, jan.spendEur, 1e-9)
        assertEquals(750.0, jan.investEur, 1e-9)
        assertEquals(1047.73, jan.saveEur, 1e-9)
        assertTrue(jan.bank)
        assertFalse(d.months[0].bank)

        assertEquals(FlowLines.Kind.INVEST, d.destinations[0].kind)
        assertEquals("tr", d.destinations[0].name)
        assertEquals(LocalDate(2025, 3, 11), d.destinations[0].lastDay)
        // The employer pays in: listed as a source, not as a place the money goes.
        assertEquals(listOf("Employer GmbH"), d.sources.map { it.name })

        val exact = d.links[0]
        assertEquals("mp:stmk:WITHDRAWAL:B02|2025-01-05|-50000", exact.bankKey)
        assertEquals(FlowLines.How.EXACT, exact.how)
        assertEquals("trc:f01|2025-01-07|50000|Transfer", exact.otherKey)
        assertEquals(500.0, exact.otherEur, 1e-9)
        assertNull(exact.taughtId)
        val taught = d.links[1]
        assertEquals("t2", taught.taughtId)
        assertNull(taught.otherKey)
        assertNull(taught.otherDay)

        assertEquals(listOf("Me Savings", "Streaming AG"), d.unmatched.map { it.partner })
        assertEquals("", d.unmatched[1].purpose)   // "-" = empty
        assertTrue(d.unmatched[1].recurring)

        assertEquals(2, d.subscriptions.size)
        assertTrue(d.subscriptions[0].raised)
        assertEquals("", d.subscriptions[1].creditor)
        assertEquals("Employer GmbH", d.salaries.single().partner)
        assertEquals(3150.0, d.salaries.single().typicalEur, 1e-9)
        assertEquals(LocalDate(2025, 4, 2), d.jumps.single().day)
        assertEquals(4.9, d.fees.single().eur, 1e-9)
        assertEquals("bank", d.fresh.single().source)
        assertEquals(1879.91, d.measured!!.savingsMonthlyEur, 1e-9)
        assertEquals(1, d.foreign)
        assertFalse(d.noBank)
        assertFalse(d.isEmpty)
    }

    @Test
    fun badLinesAreSkippedNotFatal() {
        val d = FlowLines.parse(
            listOf(
                "FM;2025-13;1;1;1;1;1;1;1;1",
                "FM;2025-01;x;1;1;1;1;1;1;1",
                "FM;2025-02;1;1;1;1;1;1",
                "FK;k;BOGUS;EXACT;2025-01-01;1;t;-;-;0;-;-",
                "ZZ;whatever",
                "FW;NOBANK",
            ),
        )
        assertTrue(d.isEmpty)
        assertTrue(d.links.isEmpty())
        assertTrue(d.noBank)
        assertNull(d.measured)
    }

    @Test
    fun yearsAreTheSumOfTheirMonths() {
        val d = FlowLines.parse(lines)
        val years = d.years
        assertEquals(listOf(2024, 2025, 2026), years.map { it.year })
        val y2025 = years[1]
        assertEquals(6000.23, y2025.incomeEur, 1e-9)
        assertEquals(1119.48, y2025.spendEur, 1e-9)
        assertEquals(1250.0, y2025.investEur, 1e-9)
        // The year's save is the sum of the monthly saves (never clamped).
        assertEquals(1047.73 + 2478.12, y2025.saveEur, 1e-9)
        assertEquals(y2025.incomeEur - y2025.spendEur - y2025.feesEur - y2025.cashEur - y2025.investEur, y2025.saveEur, 1e-9)
        assertEquals(2, y2025.bankMonths)
        assertEquals(2, y2025.months)
        // A year without a bank month: card spend only, the bank figures unknown.
        assertTrue(years[0].needsBank)
        assertFalse(y2025.needsBank)
        assertEquals(listOf(YearMonth(2025, 1), YearMonth(2025, 2)), FlowLines.monthsOf(d.months, 2025).map { it.month })
    }

    @Test
    fun readsTheMoneyFlowParts() {
        val d = FlowLines.parse(
            listOf(
                "FS;2025-01;IN;INCOME;Employer GmbH;3000",
                "FS;2025-01;OUT;CARD;DINING;42.5",
                "FS;2025-01;OUT;SPEND;Super;;markt;45",
                "FS;2025-01;OUT;FEE;-;4.9",
                "FS;2025-06;OUT;SAVE;-;-600",
                "FS;2025-01;OWN;INTERNAL;Me Savings;1000",
                "FS;2025-01;OUT;BOGUS;x;1",
                "FS;2025-01;SIDEWAYS;SPEND;x;1",
                "FS;2025-01;OUT;SPEND;x",
            ),
        )
        assertEquals(6, d.flows.size)
        val income = d.flows[0]
        assertEquals(YearMonth(2025, 1), income.month)
        assertEquals(FlowLines.Side.IN, income.side)
        assertEquals(FlowLines.FlowKind.INCOME, income.kind)
        assertEquals("Employer GmbH", income.label)
        assertEquals("Super;markt", d.flows[2].label)   // ';;' unescaped
        assertEquals("", d.flows[3].label)               // "-" = empty
        assertEquals(-600.0, d.flows[4].eur, 1e-9)
        assertEquals(FlowLines.Side.OWN, d.flows[5].side)
        // The flow parts alone are no months: the screen still reads empty.
        assertTrue(d.isEmpty)
    }

    @Test
    fun readsTheCandidates() {
        val c = FlowLines.parseCandidates(
            listOf("FO;trc:f02|2025-01-21|24900|Transfer;2025-01-21;249;tr;Transfer", "FO;bad;line"),
        )
        assertEquals(1, c.size)
        assertEquals("trc:f02|2025-01-21|24900|Transfer", c[0].otherKey)
        assertEquals(249.0, c[0].eur, 1e-9)
    }

    @Test
    fun buildsTheSheetLines() {
        assertEquals("FL;fl-1;a;;b|2025;-;INTERNAL", FlowLines.markLine("fl-1", "a;b|2025", null, FlowLines.Kind.INTERNAL))
        assertEquals("FL;fl-1;k;o;;x;INVEST", FlowLines.markLine("fl-1", "k", "o;x", FlowLines.Kind.INVEST))
        assertEquals("FL;fl-1;k;-;NONE", FlowLines.markLine("fl-1", "k", null, null))
        assertTrue(FlowLines.markId("k").matches(Regex("[A-Za-z0-9-]{1,64}")))
        assertEquals(FlowLines.markId("k"), FlowLines.markId("k"))
        assertEquals("OA;oa-1;AT000000000000000055;Savings", FlowLines.ownAccountLine("oa-1", "at00 0000 0000 0000 0055", "Savings"))
        assertEquals("OA;oa-1;AT000000000000000055;-", FlowLines.ownAccountLine("oa-1", "AT000000000000000055", " "))
        assertNull(FlowLines.normalizeIban("AT12"))
        assertNull(FlowLines.normalizeIban("12000000000000000055"))
        assertEquals("AT000000000000000055", FlowLines.normalizeIban(" at00 0000 0000 0000 0055 "))
        val acct = FlowLines.parseOwnAccount("OA;oa-1;AT000000000000000055;-")!!
        assertEquals("", acct.label)
        assertNull(FlowLines.parseOwnAccount("OA;oa-1"))
    }

    @Test
    fun anAccountKeepsWhatItIsFor() {
        val iban = "AT000000000000000055"
        assertEquals("OA;oa-1;$iban;Flatex;INVEST", FlowLines.ownAccountLine("oa-1", iban, "Flatex", FlowLines.OwnUse.INVEST))
        // The plain one stays the line an older build reads.
        assertEquals("OA;oa-1;$iban;-", FlowLines.ownAccountLine("oa-1", iban, "", FlowLines.OwnUse.OWN))
        assertEquals(FlowLines.OwnUse.OWN, FlowLines.parseOwnAccount("OA;oa-1;$iban;-")?.use)
        for (use in FlowLines.OwnUse.entries) {
            assertEquals(use, FlowLines.parseOwnAccount(FlowLines.ownAccountLine("oa-1", iban, "a;b", use))?.use)
        }
        assertNull(FlowLines.parseOwnAccount("OA;oa-1;$iban;-;SPARE"))
        assertEquals(FlowLines.ownId(iban), FlowLines.ownId("at00 0000 0000 0000 0055"))
        // An edited IBAN is another account: under the old id a later answer for the old one would replace it.
        val before = FlowLines.OwnAccount(FlowLines.ownId(iban), iban, "Giro", FlowLines.OwnUse.OWN)
        assertEquals(before.id, FlowLines.idAfterEdit(before, "at00 0000 0000 0000 0055"))
        assertEquals(FlowLines.ownId("AT000000000000000077"), FlowLines.idAfterEdit(before, "AT000000000000000077"))
        assertEquals(before.id, FlowLines.idAfterEdit(null, iban))
    }

    @Test
    fun readsTheUnexplainedRecipients() {
        val d = FlowLines.parse(
            listOf(
                "FG;Erika Muster;2;400;2025-01-05;2025-02-05;0;AT000000000000000081|AT000000000000000082",
                "FU;k;2025-01-05;-100;Erika Muster;Danke;0;Erika Muster", "FG;Kiosk;1;7;2025-03-07;2025-03-07;1;-", "FG;bad",
            ),
        )
        assertEquals(listOf("AT000000000000000081", "AT000000000000000082"), d.recipients[0].ibans)
        assertEquals(400.0, d.recipients[0].eur, 1e-9)
        assertEquals("Erika Muster", d.unmatched.single().recipient)
        assertEquals(emptyList(), d.recipients[1].ibans)
        assertTrue(d.recipients[1].recurring)
    }

    @Test
    fun readsTheAccountsFoundByThemselves() {
        val lines = listOf(
            "FX;Erika Muster;AT000000000000000061;tr;FILE;6;4200;2025-06-02;2026-08-10",
            "FX;Erika Muster;AT000000000000000062;Binance;LINKS;2;730.5;2024-12-02;2025-01-02",
            "FX;Erika Muster;AT000000000000000063;tr;GUESS;2;730.5;2024-12-02;2025-01-02",
        )
        val found = FlowLines.parse(lines).found
        assertEquals(listOf("tr", "Binance"), found.map { it.depot })
        assertEquals(listOf(true, false), found.map { it.inFile })
        assertEquals(730.5, found[1].outEur, 1e-9)
        assertEquals("2025-01-02", found[1].lastDay.toString())
    }

    @Test
    fun readsTheSuggestedAccounts() {
        val d = FlowLines.parse(listOf("FQ;Erika Muster;AT000000000000000061;2;450.5;2025-01-06;2025-02-07", "FQ;bad;line"))
        val s = d.suggested.single()
        assertEquals("Erika Muster", s.name)
        assertEquals("AT000000000000000061", s.iban)
        assertEquals(2, s.rows)
        assertEquals(450.5, s.outEur, 1e-9)
        assertEquals("2025-02-07", s.lastDay.toString())
    }

    /** Outside the bank data the income is unknown, not 0: card spending there is no loss. */
    @Test
    fun aPartlyCoveredYearSavesInItsBankMonthsOnly() {
        val d = FlowLines.parse(
            listOf("FM;2025-04;0;1000;0;0;0;0;-1000;0", "FM;2025-05;3000;1000;0;0;0;0;2000;1", "FM;2025-06;3000;1000;0;0;0;0;2000;1"),
        )
        val year = d.years.single()
        assertEquals(4000.0, year.saveEur, 1e-9)
        assertEquals(3000.0, year.spendEur, 1e-9)
    }

    private fun salary(name: String, lastDay: String) =
        FlowLines.Salary(name, name, 12, 30_000.0, 2_500.0, LocalDate.parse(lastDay))

    @Test
    fun anEmployerWithoutAPaymentForMoreThanTwelveMonthsIsAPastOne() {
        val list = listOf(salary("Old", "2023-03-31"), salary("Border", "2024-05-06"), salary("Gone", "2024-05-05"), salary("Now", "2025-05-02"))
        val s = FlowLines.salariesByAge(list, LocalDate(2025, 5, 6))
        assertEquals(listOf("Border", "Now"), s.current.map { it.partner })
        // The one that ended last comes first.
        assertEquals(listOf("Gone", "Old"), s.past.map { it.partner })
    }

    @Test
    fun theTwelveMonthsCountFromTheNewestBankRowNotFromToday() {
        // An export that ends in 2020: its employer still pays there.
        val s = FlowLines.salariesByAge(listOf(salary("Now", "2020-05-02")), LocalDate(2020, 5, 6))
        assertEquals(1, s.current.size)
        assertTrue(s.past.isEmpty())
        // Bank rows went on for years without a salary: only a past one is left.
        val ended = FlowLines.parse(listOf("FP;A;Employer;5;15300;3150;2020-05-02", "FF;bank;2025-05-06;26", "FF;tr;2030-01-01;1")).salariesByAge
        assertTrue(ended.current.isEmpty())
        assertEquals("Employer", ended.past.single().partner)
        assertFalse(ended.isEmpty)
        assertTrue(FlowLines.salariesByAge(emptyList(), LocalDate(2025, 5, 6)).isEmpty)
    }
}
