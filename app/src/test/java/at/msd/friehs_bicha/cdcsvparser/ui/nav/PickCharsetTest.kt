package at.msd.friehs_bicha.cdcsvparser.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.Charset

class PickCharsetTest {

    @Test
    fun aWindows1252ExportKeepsItsUmlautsWhenStored() {
        val cp1252 = Charset.forName("windows-1252")
        val bytes = "Buchungstag;Stück;Betrag\n".toByteArray(cp1252)
        val charset = Charset.forName(detectCharset(bytes))
        assertEquals("Buchungstag;Stück;Betrag", bytes.inputStream().bufferedReader(charset).readLines().single())
        val utf8 = "Buchungstag;Stück;Betrag\n".toByteArray(Charsets.UTF_8)
        assertEquals(Charsets.UTF_8, Charset.forName(detectCharset(utf8)))
    }
}
