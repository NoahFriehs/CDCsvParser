package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.OwnExportSheet
import kotlin.test.Test
import kotlin.test.assertEquals

/** The balance-sheet section of an own export: a cloud restore keeps the local one when both have lines. */
class OwnExportSheetTest {

    @Test
    fun readsTheSectionBetweenItsMarkers() {
        val export = "Date;Description\r\n2024-01-01;x\r\n# balance sheet\r\nL;a;Loan;100\r\n\r\nG;b;Car;5000\r\n" +
            "# exported 2026-12-12T10:00:00 by cdcsvparser\n"
        assertEquals(listOf("L;a;Loan;100", "G;b;Car;5000"), OwnExportSheet.lines(export))
    }

    /** Which accounts a file names is no entry of the user's: a backup's entries are taken over it. */
    @Test
    fun theAccountsAFileNamesAreNoEntries() {
        val head = "Date;Description\n# balance sheet\n"
        assertEquals(emptyList<String>(), OwnExportSheet.userEntries(head + "XA;AT000000000000000000;tr\n"))
        assertEquals(listOf("L;a;Loan;100"), OwnExportSheet.userEntries(head + "XA;AT000000000000000000;tr\nL;a;Loan;100\n"))
    }

    @Test
    fun anEmptyOrMissingSectionIsEmpty() {
        assertEquals(emptyList<String>(), OwnExportSheet.lines("# balance sheet\n# exported 2026-12-12T10:00:00 by cdcsvparser\n"))
        assertEquals(emptyList<String>(), OwnExportSheet.lines("Date;Description\n2024-01-01;x\n"))
    }
}
