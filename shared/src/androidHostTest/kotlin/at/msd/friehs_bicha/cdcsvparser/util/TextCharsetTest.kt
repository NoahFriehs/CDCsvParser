package at.msd.friehs_bicha.cdcsvparser.util

import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Test

class TextCharsetTest {

    /** The lines an import stores for [bytes]. */
    private fun linesOf(bytes: ByteArray) = textLines(decodeText(bytes, detectCharset(bytes)))

    @Test
    fun aWindows1252ExportKeepsItsUmlautsWhenStored() {
        val bytes = "Buchungstag;Stück;Betrag\n".toByteArray(Charset.forName("windows-1252"))
        assertEquals(CP1252, detectCharset(bytes))
        assertEquals("Buchungstag;Stück;Betrag", linesOf(bytes).single())
        assertEquals(UTF8, detectCharset("Buchungstag;Stück;Betrag\n".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun aUtf16ExportIsReadByItsByteOrderMark() {
        val text = "\uFEFF\"Buchungsdatum\";\"Währung\";\"Empfänger-Überprüfung\"\n\"02.01.2023\";\"EUR\";\"\"\n"
        for (name in listOf(UTF16LE, UTF16BE)) {
            val bytes = text.toByteArray(Charset.forName(name))
            assertEquals(name, detectCharset(bytes))
            val lines = linesOf(bytes)
            assertEquals("\"Buchungsdatum\";\"Währung\";\"Empfänger-Überprüfung\"", lines[0].removePrefix("\uFEFF"))
            assertEquals(2, lines.size)
        }
    }

    @Test
    fun aTruncatedUtf16ExportStillDecodes() {
        val bytes = "\uFEFFa;b\n".toByteArray(Charsets.UTF_16LE) + byteArrayOf(0x41)
        assertEquals(UTF16LE, detectCharset(bytes))
        assertEquals("a;b", linesOf(bytes)[0].removePrefix("\uFEFF"))
    }

    @Test
    fun aUtf8ExportWithByteOrderMarkStaysUtf8() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Datum;Betrag\n".toByteArray()
        assertEquals(UTF8, detectCharset(bytes))
    }

    @Test
    fun everyDecoderAgreesWithTheJdk() {
        val everyByte = ByteArray(256) { it.toByte() }
        assertEquals(String(everyByte, Charset.forName(CP1252)), decodeText(everyByte, CP1252))
        // Umlauts, a surrogate pair, the mark itself.
        val text = "\uFEFFÄÖÜß€;😀;\r\nx"
        for (name in TEXT_CHARSETS - CP1252) {
            val bytes = text.toByteArray(Charset.forName(name))
            assertEquals(name, String(bytes, Charset.forName(name)), decodeText(bytes, name))
        }
    }

    @Test
    fun linesSplitLikeAReader() {
        for (text in listOf("", "\n", "a", "a\n", "a\n\n", "a\r\nb\rc\n", "\r\n\r\n")) {
            assertEquals(text.reader().buffered().readLines(), textLines(text))
        }
    }

    @Test
    fun randomIdsAreDistinctUuids() {
        val ids = List(100) { randomId() }
        assertEquals(100, ids.toSet().size)
        assertEquals(ids[0], java.util.UUID.fromString(ids[0]).toString())
    }

    @Test
    fun utf16IsSeenWithoutItsByteOrderMark() {
        val text = "Datum;Betrag;Empfänger\r\n01.02.2026;-5,00;Müller\r\n"
        for (name in listOf(UTF16LE, UTF16BE)) assertEquals(name, detectCharset(text.toByteArray(Charset.forName(name))))
        assertEquals(UTF8, detectCharset(text.toByteArray()))
        assertEquals(CP1252, detectCharset(text.toByteArray(Charset.forName(CP1252))))
        assertEquals(UTF8, detectCharset(ByteArray(0)))
    }
}
