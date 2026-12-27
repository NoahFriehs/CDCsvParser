package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaxLinesTest {

    @Test
    fun parsesTheCoreOverview() {
        val o = TaxLines.parse(
            listOf(
                "TY;2023;0;7500;20000;-7500;0;1;1",
                "TY;2024;7800;0;0;7800;2145;2;0",
                "TD;2023-03-01;BTC;1;20000;8000;12000;ALT",
                "TD;2023-03-01;BTC;0.5;10000;17500;-7500;NEU",
                "TW;UNCOVERED;ETH;0.5",
                "TW;NOPRICE;USD;2022-01-10",
                "TW;SKIPPED;sell;2",
                "TY;broken",
            ),
        )
        assertEquals(listOf(2024, 2023), o.years.map { it.year })
        assertEquals(2145.0, o.years[0].estimateEur, 0.0)
        assertEquals(-7500.0, o.years[1].netEur, 0.0)
        assertEquals(1, o.years[1].rewards)
        assertEquals(2, o.disposals.size)
        assertTrue(o.disposals[0].alt)
        assertFalse(o.disposals[1].alt)
        assertEquals(LocalDate(2023, 3, 1), o.disposals[1].date)
        assertEquals(0.5, o.uncovered["ETH"]!!, 0.0)
        assertEquals(listOf("USD 2022-01-10"), o.missingPrices)
        assertEquals(mapOf("sell" to 2), o.skipped)
    }

    @Test
    fun parsesTheOldRegimesSpeculationFields() {
        val o = TaxLines.parse(
            listOf(
                "TY;2021;0;0;40000;0;0;3;1;24190.47619;0",
                "TY;2022;5000;0;0;5000;1375;2;0;0;1500",
                "TD;2021-01-15;BTC;1;30000;8000;22000;SPEC",
                "TD;2021-12-15;BTC;1;40000;15000;25000;ALT",
                "TY;2023;1;0;0;1;0.275;1;0;x;0",
            ),
        )
        assertEquals(listOf(2022, 2021), o.years.map { it.year })
        assertEquals(24190.47619, o.years[1].specNetEur, 1e-9)
        assertTrue(o.years[1].hasSpec)
        assertEquals(-1500.0, o.years[0].specNetEur, 0.0)
        assertTrue(o.disposals[0].spec)
        assertFalse(o.disposals[0].alt)
        assertFalse(o.disposals[1].spec)
        // A 9-field line (an older core) still parses, with no speculation.
        val old = TaxLines.parse(listOf("TY;2024;7800;0;0;7800;2145;2;0"))
        assertFalse(old.years.single().hasSpec)
    }

    @Test
    fun answersEachNeedWithTheLastCloseAtOrBeforeItsDay() {
        val day = { s: String -> LocalDate.parse(s).toEpochDays() }
        val fx = mapOf("USD" to listOf(day("2022-01-07") to 0.88, day("2022-01-11") to 0.9))
        val coins = mapOf("BTC" to listOf(day("2019-12-31") to 6400.0))
        val spec = TaxLines.priceSpec(
            listOf("FX;USD;2022-01-09", "PX;BTC;2020-01-01", "PX;BTC;2020-03-01", "FX;GBP;2022-01-09", "junk"),
            fx,
            coins,
        )
        // Sunday 2022-01-09 takes Friday's close; BTC two months after its
        // last close is too far back; GBP has no series.
        assertEquals("FX;USD;2022-01-09;0.88|PX;BTC;2020-01-01;6400.0", spec)
    }

    @Test
    fun securitiesYearsSalesDeemedAndDrillRows() {
        val o = TaxLines.parse(
            listOf(
                "TY;2024;10;0;0;10;2.75;1;0",
                "TS;2025;0;50;0;2;-48;0;5.5;WITHHELD;1;0",
                "TS;2024;100;0;20;0;150;41.25;0;OWED;1;30",
                "TDF;2024;IE00B4L5Y983;30",
                "TDF;2023;LU1681043599;-",
                "TSD;2024-09-01;IE00B4L5Y983;5;650;550;100;994",
                "TW;DEEMED;2024;0",
                "TI;SSELL:2024;7,9",
                "TI;SKIPPED:Some;kind;12",
                "TS;2026;x;0;0;0;0;0;0;OWED;0;0",
                "TS;2027;0;0;0;0;0;0;0;OWED;0",
            ),
        )
        assertEquals(listOf(2025, 2024), o.secYears.map { it.year })
        val y2024 = o.secYears[1]
        assertEquals(150.0, y2024.netEur, 0.0)
        assertEquals(41.25, y2024.kestEur, 0.0)
        assertEquals(30.0, y2024.deemedEur, 0.0)
        assertFalse(y2024.withheld)
        assertTrue(o.secYears[0].withheld)
        assertEquals(5.5, o.secYears[0].withheldEur, 0.0)
        assertEquals(LocalDate(2024, 9, 1), o.secDisposals.single().date)
        assertEquals(100.0, o.secDisposals.single().gainEur, 0.0)
        assertEquals(listOf(2024), o.deemedYears)
        assertEquals(listOf(7, 9), o.rows["SSELL:2024"])
        assertEquals(listOf(12), o.rows["SKIPPED:Some;kind"])
        assertEquals(
            listOf(TaxLines.DeemedFund(2024, "IE00B4L5Y983", 30.0), TaxLines.DeemedFund(2023, "LU1681043599", null)),
            o.deemedFunds,
        )
        // A year with only a fund to enter still gets its chip.
        assertEquals(listOf(2025, 2024, 2023), o.allYears)
    }

    @Test
    fun deemedEstimatesAndCoveredEntries() {
        val o = TaxLines.parse(
            listOf(
                "TDE;2026;IE00B4L5Y983;10;20;SHARE;2;2026-06-01",
                "TDE;2025;LU0274208692;2;22;FLAT;11;-",
                "TDE;2026;IE00BK5BQT80;3;-;NONE;-;-",
                "TDC;2025;IE00B4L5Y983;30",
                "TDE;2026;IE00B4L5Y983;10;20;GUESS;2;-",
                "TDE;2026;IE00B4L5Y983;x;20;SHARE;2;-",
                "TDC;2025;IE00B4L5Y983;-",
            ),
        )
        val share = TaxLines.DeemedEstimate(10.0, 20.0, TaxLines.EstimateMethod.SHARE, 2.0, LocalDate(2026, 6, 1))
        val flat = TaxLines.DeemedEstimate(2.0, 22.0, TaxLines.EstimateMethod.FLAT, 11.0, null)
        val none = TaxLines.DeemedEstimate(3.0, null, TaxLines.EstimateMethod.NONE, null, null)
        assertEquals(
            listOf(
                TaxLines.DeemedFund(2026, "IE00B4L5Y983", null, estimate = share),
                TaxLines.DeemedFund(2025, "LU0274208692", null, estimate = flat),
                TaxLines.DeemedFund(2026, "IE00BK5BQT80", null, estimate = none),
                TaxLines.DeemedFund(2025, "IE00B4L5Y983", 30.0, covered = true),
            ),
            o.deemedFunds,
        )
        assertEquals(listOf(2026, 2025), o.allYears)
    }

    @Test
    fun deemedEntryLineAndAmount() {
        assertEquals("DD;2023-LU1681043599;2023;LU1681043599;12.5", TaxLines.deemedLine(2023, "LU1681043599", 12.5))
        assertEquals("DD2023-LU1681043599", TaxLines.deemedKey(2023, "LU1681043599"))
        assertEquals(12.5, TaxLines.parseAmount(" 12,5 ")!!, 0.0)
        assertEquals(0.0, TaxLines.parseAmount("0")!!, 0.0)
        assertNull(TaxLines.parseAmount("-1"))
        assertNull(TaxLines.parseAmount("abc"))
        assertNull(TaxLines.parseAmount("NaN"))
    }

    @Test
    fun parsesTheStatementSaleWarningPerYear() {
        val o = TaxLines.parse(listOf("TW;NETSALE;2026;1", "TW;NETSALE;2025;2", "TW;NETSALE;x;1"))
        assertEquals(mapOf(2025 to 2, 2026 to 1), o.netSales)
        assertEquals(listOf(2025, 2026), o.netSales.keys.toList())
    }

    @Test
    fun parsesTheUnpairedDepositsAndTheMoveRowsPerYear() {
        val o = TaxLines.parse(
            listOf("TW;UNPAIREDIN;2023;4", "TW;UNPAIREDIN;2022;0", "TW;UNPAIREDIN;x;1", "TI;MOVE:2023;7,8,9,10"),
        )
        assertEquals(mapOf(2023 to 4), o.unpairedIn)
        assertEquals(listOf(7, 8, 9, 10), o.rows["MOVE:2023"])
    }

    @Test
    fun parsesTheIncompleteYears() {
        val o = TaxLines.parse(listOf("TW;INCOMPLETE;2024;3", "TW;INCOMPLETE;2022;1", "TW;INCOMPLETE;x;1", "TW;INCOMPLETE;2023;0"))
        assertEquals(mapOf(2022 to 1, 2024 to 3), o.incomplete)
        assertTrue(TaxLines.parse(listOf("TW;NOPRICE;USD;2024-01-01")).incomplete.isEmpty())
    }

    @Test
    fun parsesTheLendingIncomeOfAYearAndOlderLinesWithoutIt() {
        val o = TaxLines.parse(
            listOf(
                "TY;2023;0;0;0;1000;275;0;1;0;0;1000",
                "TY;2022;5000;0;0;5000;1375;2;0;0;1500",
                "TY;2024;1;0;0;1;0.275;1;0;0;0;x",
            ),
        )
        assertEquals(listOf(2023, 2022), o.years.map { it.year })
        assertEquals(1000.0, o.years.first { it.year == 2023 }.incomeEur, 0.0)
        assertEquals(0.0, o.years.first { it.year == 2022 }.incomeEur, 0.0)
    }

    @Test
    fun parsesTheCombinedEstimatePerYear() {
        val o = TaxLines.parse(listOf("TC;2024;2500;100;712.5;0", "TC;2023;-7350;0;0;0", "TC;x;1;1;1;1", "TC;2022;1;1"))
        assertEquals(setOf(2023, 2024), o.combined.keys)
        val y = o.combined.getValue(2024)
        assertEquals(2500.0, y.baseEur, 0.0)
        assertEquals(100.0, y.interestEur, 0.0)
        assertEquals(712.5, y.estimateEur, 0.0)
        assertEquals(0.0, y.withheldEur, 0.0)
    }

    @Test
    fun theNeuFirstChoiceIsATaxOptionLineOfItsYear() {
        assertEquals("TO;n2023;2023;NEUFIRST", TaxLines.neuFirstLine(2023))
        assertEquals("TOn2023", TaxLines.neuFirstKey(2023))
        assertEquals(
            setOf(2023),
            TaxLines.neuFirstYears(listOf("TO;o2022;2022", TaxLines.neuFirstLine(2023), "TO;x;y;NEUFIRST", "TO;n1;2024;OTHER")),
        )
    }

    @Test
    fun aYearWithOnlyLeftOutSalesIsStillShown() {
        val o = TaxLines.parse(listOf("TW;LEFTOUT;2023;2", "TI;LEFTOUT:2023;4,9"))
        assertEquals(listOf(2023), o.allYears)
        assertEquals(mapOf(2023 to 2), o.leftOut)
        assertEquals(listOf(4, 9), o.rows["LEFTOUT:2023"])
    }

    @Test
    fun aSaleAtAWithholdingProviderIsRead() {
        val o = TaxLines.parse(listOf("TD;2025-06-03;ETH;1;180;100;80;NEU;D", "TD;2025-06-04;ETH;1;180;100;80;NEU"))
        assertEquals(2, o.disposals.size)
    }

    /** Its only entry is a deposit valued on arrival: without the year's chip that note is nowhere. */
    @Test
    fun aYearWithOnlyUnpairedDepositsIsOffered() {
        val o = TaxLines.parse(listOf("TW;UNPAIREDIN;2021;1"))
        assertEquals(listOf(2021), o.allYears)
    }

    /** The year alone does not say it: an Austrian bank withheld before 2025, a foreign broker does not today. */
    @Test
    fun theSettlementFollowsTheScopesNotTheYear() {
        fun settlement(vararg lines: String) = TaxLines.parse(lines.toList()).secYears.single().settlement
        val old = "TS;2023;100;0;0;0;100;27.5;27.5;OWED;1;0"
        val new = "TS;2025;100;0;0;0;100;27.5;0;WITHHELD;1;0"
        assertEquals(TaxLines.Settlement.WITHHELD, settlement(old, "TK;2023;D;100;0;0;0;0;0;27.5"))
        assertEquals(TaxLines.Settlement.OWED, settlement(new, "TK;2025;F;100;0;0;0;0;0;0"))
        assertEquals(TaxLines.Settlement.MIXED, settlement(new, "TK;2025;F;40;0;0;0;0;0;0", "TK;2025;D;60;0;0;0;0;0;16.5"))
        // A scope with a tax row only has nothing to declare.
        assertEquals(TaxLines.Settlement.WITHHELD, settlement(new, "TK;2025;F;0;0;0;0;0;0;3", "TK;2025;D;100;0;0;0;0;0;27.5"))
        // Without scope lines the year's flag stands.
        assertEquals(TaxLines.Settlement.OWED, settlement(old))
    }

    @Test
    fun theFilingNamesWhatTheFormNotesLeaveOut() {
        val o = TaxLines.parse(
            listOf(
                "TY;2024;1;0;0;1;0.275;1;0",
                "TW;GIFTBASIS;BTC;2023-05-01",
                "TW;GIFTBASIS;ETH;2025-05-01",
                "TW;UNPAIREDIN;2024;2",
                "TW;UNPAIREDIN;2025;1",
                "TW;UNCOVERED;SOL;0.5",
                "TW;UNCOVEREDIN;2024;1",
                "TW;SKIPPED;lockup;3",
            ),
        )
        assertEquals(
            listOf(
                // A gift of a later year is in no sale of this one.
                TaxLines.Check.GiftBasis("BTC", "2023-05-01"),
                TaxLines.Check.UnpairedIn(2),
                TaxLines.Check.Uncovered("SOL", 0.5),
                TaxLines.Check.Skipped("lockup", 3),
            ),
            TaxLines.filingChecks(o, 2024),
        )
        // The coins were sold without a purchase in 2024: nothing in 2025 rests on it.
        assertEquals(emptyList(), TaxLines.filingChecks(o, 2025).filterIsInstance<TaxLines.Check.Uncovered>())
    }

    /** Deposits alone list the year, but nothing in it is taxed: the page says so instead of showing notes only. */
    @Test
    fun aYearWithOnlyUnmatchedDepositsHasNoFigures() {
        val o = TaxLines.Overview(
            emptyList(), emptyList(), emptyMap(), emptyList(), emptyMap(),
            unpairedIn = mapOf(2026 to 9), otherIncome = mapOf(2025 to 1.0),
        )
        assertEquals(listOf(2026, 2025), o.allYears)
        assertEquals(listOf(false, true), o.allYears.map(o::hasFigures))
    }

    @Test
    fun aFundsDayAndASecuritysKind() {
        val o = TaxLines.parse(
            listOf(
                "TDF;2023;IE00B4L5Y983;50;2023-05-02",
                "TDF;2024;IE00B4L5Y983;50;-;NOTHELD",
                "TSK;IE000S9YS762;SHARE;SET",
                "TSK;DE000HD0AB12;BOND;AUTO",
                "TSD;2024-01-10;US0378331005;10;1000;100;900;ALT",
                "TSD;2024-01-10;US0378331005;5;500;250;250;994",
                "TSD;2020-01-10;US0378331005;5;500;250;250;-",
            ),
        )
        assertEquals(LocalDate(2023, 5, 2), o.deemedFunds[0].day)
        assertEquals(listOf(false, true), o.deemedFunds.map { it.notHeld })
        assertEquals(listOf(TaxLines.SecurityKind("IE000S9YS762", TaxLines.AssetKind.SHARE, entered = true)), o.securityKinds)
        assertEquals(listOf(true, false, false), o.secDisposals.map { it.taxFree })
        assertEquals(listOf(null, 994, null), o.secDisposals.map { it.kennzahl })
        assertEquals(
            "DD;2023-IE00B4L5Y983;2023;IE00B4L5Y983;50;2023-05-02",
            TaxLines.deemedLine(2023, "IE00B4L5Y983", 50.0, LocalDate(2023, 5, 2)),
        )
        assertEquals("AK;IE000S9YS762;IE000S9YS762;FUND", TaxLines.assetKindLine("IE000S9YS762", TaxLines.AssetKind.FUND))
    }
}
