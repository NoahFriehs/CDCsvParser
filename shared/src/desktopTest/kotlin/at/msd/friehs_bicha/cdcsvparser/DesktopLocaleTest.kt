package at.msd.friehs_bicha.cdcsvparser

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

/** The language chosen for the app on a PC. */
class DesktopLocaleTest {

    @Test
    fun theSystemsRegionStaysWhereItSpeaksTheLanguage() {
        assertEquals(Locale.GERMANY, DesktopApp.localeFor("", Locale.GERMANY))
        assertEquals(Locale.GERMANY, DesktopApp.localeFor("de", Locale.GERMANY))
        assertEquals("de-AT", DesktopApp.localeFor("de", Locale.US).toLanguageTag())
        assertEquals("en", DesktopApp.localeFor("en", Locale.GERMANY).toLanguageTag())
    }

    /** An English Windows set to the formats of Austria. */
    @Test
    fun theSystemsFormatStaysUnderAnotherLanguage() {
        val mixed = DesktopApp.localeOf(Locale.US, Locale("de", "AT"))
        assertEquals("en-AT", mixed.toLanguageTag())
        assertEquals("1234,50", String.format(mixed, "%.2f", 1234.5))
        assertEquals(Locale.US, DesktopApp.localeOf(Locale.US, Locale.US))
        assertEquals(Locale.US, DesktopApp.localeOf(Locale.US, Locale.ENGLISH))
    }
}
