package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionData
import at.msd.friehs_bicha.cdcsvparser.ui.nav.historyNameFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Stored time stamps (history file names, the transaction XML) are written
 * and read in ASCII digits whatever the device language: one written under
 * a native-digit locale must still parse after a switch.
 */
class StorageDateFormatTest {
    private val savedLocale = Locale.getDefault()
    private val savedZone = TimeZone.getDefault()
    private val nativeDigits = Locale.forLanguageTag("th-TH-u-nu-thai")
    private val at = Date(1_767_225_600_000L) // 2026-01-01T00:00:00Z

    @Before
    fun setUp() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After
    fun tearDown() {
        Locale.setDefault(savedLocale)
        TimeZone.setDefault(savedZone)
    }

    @Test
    fun historyFileNamesUseAsciiDigits() {
        Locale.setDefault(nativeDigits)
        val name = historyNameFormat().format(at)
        assertEquals("2026-01-01-00-00-00", name)
        Locale.setDefault(Locale.GERMANY)
        assertEquals(at, historyNameFormat().parse(name))
    }

    @Test
    fun transactionDatesUseAsciiDigits() {
        Locale.setDefault(nativeDigits)
        val text = TransactionData.storageDateFormat().format(at)
        assertEquals("2026-01-01 00:00:00", text)
        Locale.setDefault(Locale.US)
        assertEquals(at, TransactionData.storageDateFormat().parse(text))
    }
}
