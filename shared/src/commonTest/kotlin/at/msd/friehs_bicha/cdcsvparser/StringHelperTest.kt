package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StringHelperTest {

    private val h = StringHelper

    // ---------- splitCsvLine ----------

    @Test
    fun splitCsvLineWithoutQuotesMatchesOldBehavior() {
        assertEquals(listOf("a", "b", "c"), h.splitCsvLine("a,b,c"))
        // trailing delimiter: no extra empty token (legacy splitString behavior)
        assertEquals(listOf("a", "b"), h.splitCsvLine("a,b,"))
        assertEquals(ArrayList<String>(), h.splitCsvLine(""))
        assertEquals(listOf("x"), h.splitCsvLine("x"))
    }

    @Test
    fun splitCsvLineKeepsCommasInQuotedField() {
        assertEquals(listOf("a", "b, c", "d"), h.splitCsvLine("a,\"b, c\",d"))
    }

    @Test
    fun splitCsvLineEscapedQuotes() {
        assertEquals(listOf("He said \"hi\"", "b"), h.splitCsvLine("\"He said \"\"hi\"\"\",b"))
    }

    @Test
    fun splitCsvLineQuoteMidFieldStaysLiteral() {
        assertEquals(listOf("ab\"cd", "e"), h.splitCsvLine("ab\"cd,e"))
    }

    @Test
    fun splitCsvLineCustomDelimiter() {
        assertEquals(listOf("a", "b; c"), h.splitCsvLine("a;\"b; c\"", ';'))
    }

    // ---------- compareVersions ----------

    @Test
    fun compareVersionsOrdersCorrectly() {
        assertEquals(h.compareVersions("2.0.0", "1.0.0"), true)
        assertEquals(h.compareVersions("1.0.0", "1.0.0"), false)
        assertEquals(h.compareVersions("1.0.1", "1.0.0"), true)
        assertEquals(h.compareVersions("1.0.0", "1.0.1"), false)
        // digit-tolerant: longer numbers must not compare lexicographically
        assertEquals(h.compareVersions("1.10.0", "1.9.0"), true)
        // suffixes are tolerated
        assertEquals(h.compareVersions("1.0.0-beta", "1.0.0"), false)
    }

    // ---------- formatAmountToString ----------

    @Test
    fun formatAmountToStringBasic() {
        val out = h.formatAmountToString(12.34)
        assertTrue(out.contains("12,34") || out.contains("12.34")) // locale dependent symbol/decimal
        assertTrue(h.formatAmountToString(12.0, writePlusIfPositive = true).startsWith("+"))
    }

    @Test
    fun moneyIsGroupedWithFixedCents() {
        // Locale-independent check: strip the grouping/decimal symbols.
        val digits = { v: Double -> h.formatAmountToString(v, respectPrivacy = false).replace(Regex("[.,\u00A0\u202F ]"), "") }
        assertEquals("723321€", digits(7233.21))
        assertEquals("32490€", digits(324.9))      // never "324,9"
        assertEquals("000€", digits(0.0))
        assertTrue(Regex("^7[.,\u00A0\u202F]233[.,]21 €$").matches(h.formatAmountToString(7233.21, respectPrivacy = false)))
    }

    @Test
    fun aValueRoundingToZeroHasNoSign() {
        assertTrue(!h.formatAmountToString(-0.001, respectPrivacy = false).startsWith("-"))
    }

    @Test
    fun finerQuantitiesStillDropTrailingZeros() {
        assertEquals("05BTC", h.formatAmountToString(0.5, 6, "BTC", respectPrivacy = false).replace(Regex("[.,\u00A0\u202F ]"), ""))
    }

    @Test
    fun trendPercentIsTheFractionTimesHundredWithASignOnGains() {
        val bare = { v: Double -> h.formatTrendPercent(v).replace(Regex("[.,\u00A0\u202F ]"), "") }
        assertEquals("+2100%", bare(0.21))
        assertEquals("-550%", bare(-0.055))
        assertEquals("000%", bare(0.0))
    }

    @Test
    fun aUnitPriceKeepsItsSignificantDigits() {
        fun digits(v: Double) = h.formatPrice(v).filter { it.isDigit() }.trimStart('0')
        assertEquals("1", digits(0.00001))
        assertEquals("14", digits(0.014))
        assertEquals("1234", digits(0.000012341))
        assertEquals(h.formatAmountToString(1234.5), h.formatPrice(1234.5))
        assertEquals(h.formatAmountToString(0.0), h.formatPrice(0.0))
    }
}
