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
}
