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

    @Test
    fun aUtf16ExportIsReadByItsByteOrderMark() {
        val text = "\uFEFF\"Buchungsdatum\";\"Währung\";\"Empfänger-Überprüfung\"\n\"02.01.2023\";\"EUR\";\"\"\n"
        for (name in listOf("UTF-16LE", "UTF-16BE")) {
            val bytes = text.toByteArray(Charset.forName(name))
            assertEquals(name, detectCharset(bytes))
            val lines = bytes.inputStream().bufferedReader(Charset.forName(detectCharset(bytes))).readLines()
            assertEquals("\"Buchungsdatum\";\"Währung\";\"Empfänger-Überprüfung\"", lines[0].removePrefix("\uFEFF"))
            assertEquals(2, lines.size)
        }
    }

    @Test
    fun aTruncatedUtf16ExportStillDecodes() {
        val bytes = "\uFEFFa;b\n".toByteArray(Charsets.UTF_16LE) + byteArrayOf(0x41)
        assertEquals("UTF-16LE", detectCharset(bytes))
        val lines = bytes.inputStream().bufferedReader(Charset.forName(detectCharset(bytes))).readLines()
        assertEquals("a;b", lines[0].removePrefix("\uFEFF"))
    }

    @Test
    fun aUtf8ExportWithByteOrderMarkStaysUtf8() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Datum;Betrag\n".toByteArray()
        assertEquals("UTF-8", detectCharset(bytes))
    }
}
