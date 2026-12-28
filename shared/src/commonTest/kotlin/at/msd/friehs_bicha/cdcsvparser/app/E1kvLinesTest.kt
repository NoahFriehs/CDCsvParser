package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The E1kv lines as the app reads and exports them. */
class E1kvLinesTest {

    private val core = listOf(
        "KN;2021;NOFORM;2023",
        "KZ;2024;174;100.00;SELL:2024",
        "KZ;2024;863;40.00;DIV:2024",
        "KZ;2024;998;15.00;-",
        "KZ;2024;994;200.00;SSELL:2024",
        "KN;2024;WHT_CAPPED;20.00",
        "KN;2024;FOREIGN_WHT;-",
        "KZ;bad;1;2;3",
    )

    @Test
    fun parsesYearsInFormOrder() {
        val years = E1kvLines.parse(core)
        assertEquals(listOf(2024, 2021), years.keys.toList())
        assertEquals(listOf(863, 994, 174, 998), years.getValue(2024).kz.map { it.code })
        assertNull(years.getValue(2024).kz.first { it.code == 998 }.ref)
        assertEquals("SSELL:2024", years.getValue(2024).kz.first { it.code == 994 }.ref)
        assertEquals(
            listOf(E1kvLines.Note(2024, "FOREIGN_WHT", null), E1kvLines.Note(2024, "WHT_CAPPED", "20.00")),
            years.getValue(2024).notes,
        )
        assertTrue(years.getValue(2021).kz.isEmpty())
    }

    @Test
    fun onlyNotesAboutDoubtfulAmountsAreWarnings() {
        val warnings = listOf(
            "FORM", "FOREIGN_WHT", "INCOMPLETE", "DEEMED", "NETSALE", "LEFTOUT", "UNCOVERED", "NOTAXROW", "OLDREWARD",
        )
        val information = listOf(
            "NOFORM", "WITHHELD", "WHT_CAPPED", "CRYPTO_INCOME", "FREIGRENZE", "SPEC", "SPEC_FREI", "SPEC_LOSS", "OPT2022", "OPT2022ON",
            "WHT_LOSS", "LOSS_OFFSET", "OWN_PROOF",
        )
        fun warns(code: String) = E1kvLines.Note(2024, code, null).isWarning
        assertEquals(warnings, (warnings + information).filter(::warns))
        assertTrue(warns("A_NEW_CODE"))
    }

    @Test
    fun warningsComeFirstInTheOrderOfTheCore() {
        val notes = E1kvLines.parse(
            listOf("WITHHELD", "UNCOVERED", "CRYPTO_INCOME", "INCOMPLETE").map { "KN;2024;$it;-" },
        ).getValue(2024).notes
        assertEquals(listOf("UNCOVERED", "INCOMPLETE", "WITHHELD", "CRYPTO_INCOME"), notes.map { it.code })
    }

    @Test
    fun amountsAndEntries() {
        assertEquals("1234,50", E1kvLines.formAmount(1234.5))
        assertEquals("0,01", E1kvLines.formAmount(0.005))
        assertEquals("QW;y2025;2025;3.50", E1kvLines.foreignTaxLine(2025, 3.5))
        assertEquals("QWy2025", E1kvLines.foreignTaxKey(2025))
        assertEquals(mapOf(2025 to 3.5), E1kvLines.foreignTax(listOf("QW;y2025;2025;3.5", "DD;x;2025;IE00B4L5Y983;1")))
    }

    @Test
    fun paginatesWithoutAnOrphanHeading() {
        val lines = (1..5).map { E1kvLines.ReportLine.Text("t$it") } +
            E1kvLines.ReportLine.Heading("H") + E1kvLines.ReportLine.Text("after")
        val pages = E1kvLines.paginate(lines, 6)
        assertEquals(2, pages.size)
        assertEquals(5, pages[0].size)
        assertEquals(E1kvLines.ReportLine.Heading("H"), pages[1].first())
        assertEquals(listOf(listOf<E1kvLines.ReportLine>()).drop(1), E1kvLines.paginate(emptyList(), 4))
    }

    @Test
    fun wrapsBetweenWords() {
        assertEquals(listOf("aaa bb", "cccc d"), E1kvLines.wrap("aaa bb cccc d", 6))
        assertEquals(listOf("averyverylongword"), E1kvLines.wrap("averyverylongword", 4))
    }

    @Test
    fun rowsCsvListsTheYearsSales() {
        val year = E1kvLines.parse(core).getValue(2024)
        val csv = E1kvLines.rowsCsv(
            year,
            listOf(
                TaxLines.Disposal(LocalDate(2024, 3, 1), "BTC", 0.1, 5000.0, 4000.0, 1000.0, false),
                TaxLines.Disposal(LocalDate(2023, 3, 1), "BTC", 0.1, 5000.0, 4000.0, 1000.0, false),
            ),
            listOf(TaxLines.SecDisposal(LocalDate(2024, 4, 1), "IE00B4L5Y983", 4.0, 349.0, 320.4, 28.6, kennzahl = 994)),
        )
        val lines = csv.trim().lines()
        assertEquals(1 + 4 + 1 + 1, lines.size)
        assertTrue("kennzahl;994;;;;;;;200" in lines)
        assertTrue("crypto_sale;174;2024-03-01;BTC;0.1;5000;4000;1000;" in lines)
        assertTrue("security_sale;994;2024-04-01;IE00B4L5Y983;4;349;320.4;28.6;" in lines)
    }

    @Test
    fun rowsCsvMarksATaxFreeOldHolding() {
        val csv = E1kvLines.rowsCsv(
            E1kvLines.Year(2024, emptyList(), emptyList()),
            emptyList(),
            listOf(
                TaxLines.SecDisposal(LocalDate(2024, 4, 1), "US0378331005", 4.0, 1500.0, 500.0, 1000.0, taxFree = true),
                TaxLines.SecDisposal(LocalDate(2024, 4, 1), "US0378331005", 1.0, 400.0, 200.0, 200.0),
            ),
        )
        assertEquals(listOf("security_sale_taxfree", "security_sale"), csv.trim().lines().drop(1).map { it.substringBefore(';') })
    }

    @Test
    fun speculationLandsOnTheE1LineAfterTheE1kvRows() {
        val year = E1kvLines.parse(listOf("KZ;2021;801;300.00;SELL:2021", "KZ;2021;994;10.00;SSELL:2021", "KN;2021;SPEC;-"))
            .getValue(2021)
        assertEquals(listOf(994, E1kvLines.E1_SPECULATION), year.kz.map { it.code })
        val csv = E1kvLines.rowsCsv(
            year,
            listOf(TaxLines.Disposal(LocalDate(2021, 1, 15), "BTC", 1.0, 30000.0, 8000.0, 22000.0, alt = false, spec = true)),
            emptyList(),
        )
        assertTrue("crypto_sale;801;2021-01-15;BTC;1;30000;8000;22000;" in csv.trim().lines())
    }

    @Test
    fun aSaleAtAWithholdingProviderKeepsItsKennzahlInTheRows() {
        val o = TaxLines.parse(
            listOf("TD;2025-06-03;ETH;1;180;100;80;NEU;D", "TD;2025-06-04;ETH;1;50;100;-50;NEU;D", "TD;2025-06-05;ETH;1;180;100;80;NEU"),
        )
        val csv = E1kvLines.rowsCsv(E1kvLines.Year(2025, emptyList(), emptyList()), o.disposals, emptyList())
        assertEquals(listOf("173", "175", "174"), csv.lines().filter { it.startsWith("crypto_sale") }.map { it.split(';')[1] })
    }

    @Test
    fun theFormOrderPutsTheWithheldCryptoColumnFirst() {
        val year = E1kvLines.parse(listOf("KZ;2025;899;5;-", "KZ;2025;174;1;-", "KZ;2025;173;2;-", "KZ;2025;172;3;-", "KZ;2025;171;4;-")).getValue(2025)
        assertEquals(listOf(171, 172, 173, 174, 899), year.kz.map { it.code })
    }

    @Test
    fun aSaleSaysHowItIsTaxed() {
        val o = TaxLines.parse(
            listOf(
                "TD;2021-06-01;BTC;1;30;10;20;ALT",
                "TD;2021-06-02;BTC;1;30;10;20;SPEC",
                "TD;2023-06-03;BTC;1;30;10;20;NEU",
            ),
        )
        assertEquals(
            listOf(E1kvLines.SaleTax.TAX_FREE, E1kvLines.SaleTax.SPECULATION, E1kvLines.SaleTax.TAXABLE),
            o.disposals.map(E1kvLines::saleTax),
        )
    }

    @Test
    fun nothingToEnterNeedsAMappedAndCompleteYear() {
        fun nothing(vararg lines: String) = E1kvLines.nothingToEnter(E1kvLines.parse(lines.toList()).values.singleOrNull())
        assertEquals(true, nothing())
        assertEquals(true, nothing("KN;2024;FREIGRENZE;5"))
        assertEquals(false, nothing("KN;2019;NOFORM;2021"))
        assertEquals(false, nothing("KN;2024;INCOMPLETE;1"))
        // Income to declare is still missing: a fund's deemed distribution, rows left out, a sale after tax.
        assertEquals(false, nothing("KN;2022;DEEMED;0"))
        assertEquals(false, nothing("KN;2023;LEFTOUT;2"))
        assertEquals(false, nothing("KN;2024;NETSALE;1"))
        assertEquals(false, nothing("KZ;2024;174;5;SELL:2024"))
    }
}
