package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionData
import at.msd.friehs_bicha.cdcsvparser.ui.nav.HISTORY_NAME
import at.msd.friehs_bicha.cdcsvparser.ui.nav.historyTimeOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone

/**
 * Stored time stamps (history file names, the transaction XML) are written
 * and read in ASCII digits whatever the device language: one written under
 * a native-digit locale must still parse after a switch.
 */
class StorageDateFormatTest {
    private val savedLocale = Locale.getDefault()
    private val savedZone = java.util.TimeZone.getDefault()
    private val nativeDigits = Locale.forLanguageTag("th-TH-u-nu-thai")
    private val at = LocalDateTime(2026, 1, 1, 0, 0)

    @Before
    fun setUp() = java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"))

    @After
    fun tearDown() {
        Locale.setDefault(savedLocale)
        java.util.TimeZone.setDefault(savedZone)
    }

    @Test
    fun historyFileNamesUseAsciiDigits() {
        Locale.setDefault(nativeDigits)
        val name = HISTORY_NAME.format(at)
        assertEquals("2026-01-01-00-00-00", name)
        Locale.setDefault(Locale.GERMANY)
        assertEquals(at, historyTimeOf("$name.csv"))
    }

    @Test
    fun transactionDatesUseAsciiDigits() {
        Locale.setDefault(nativeDigits)
        val text = TransactionData.STORAGE_DATE.format(at)
        assertEquals("2026-01-01 00:00:00", text)
        Locale.setDefault(Locale.US)
        assertEquals(at, LocalDateTime.parse(text, TransactionData.STORAGE_DATE))
    }

    @Test
    fun aHistoryNameOfAnotherShapeHasNoTime() {
        assertEquals(null, historyTimeOf("statement.csv"))
        assertEquals(null, historyTimeOf("2026-13-01-00-00-00.csv"))
        assertEquals(at, historyTimeOf("2026-01-01-00-00-00.csv"))
    }
}
