package at.msd.friehs_bicha.cdcsvparser.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The number text of a platform without the JDK formatters, in both of the app's languages. */
class NumberTextTest {

    private val en = NumberSymbols(".", ",")
    private val de = NumberSymbols(",", ".", percentSuffix = "\u00A0%")

    @Test
    fun fixedRoundsHalfUpWithoutGrouping() {
        assertEquals("1234.57", NumberText.fixed(1234.565, 2, en))
        assertEquals("1234,6", NumberText.fixed(1234.565, 1, de))
        assertEquals("3", NumberText.fixed(2.5, 0, en))
        assertEquals("0.00000001", NumberText.fixed(1e-8, 8, en))
        assertEquals("-0.00", NumberText.fixed(-0.004, 2, en))
    }

    @Test
    fun numberGroupsAndRoundsHalfEven() {
        assertEquals("1,234,567.90", NumberText.number(1_234_567.9, 2, 2, true, en))
        assertEquals("-98.765,43", NumberText.number(-98765.4321, 2, 2, true, de))
        assertEquals("1.2", NumberText.number(1.25, 1, 1, true, en))
        assertEquals("1.4", NumberText.number(1.35, 1, 1, true, en))
        assertEquals("999", NumberText.number(999.0, 0, 2, true, en))
        assertEquals("1,000", NumberText.number(999.996, 0, 2, true, en))
        assertEquals("1234.50000", NumberText.number(1234.5, 5, 5, false, en))
        assertEquals("0.5", NumberText.number(0.5, 0, 8, true, en))
    }

    @Test
    fun percentShiftsWithoutBinaryNoise() {
        assertEquals("12%", NumberText.percent(0.123, 0, en))
        assertEquals("-7\u00A0%", NumberText.percent(-0.07, 0, de))
        assertEquals("28.7%", NumberText.percent(0.287, 1, en))
        assertEquals("1,234%", NumberText.percent(12.34, 0, en))
        assertEquals("0%", NumberText.percent(1e-9, 0, en))
        assertEquals("-%5", NumberText.percent(-0.05, 0, NumberSymbols(".", ",", "%", "")))
    }

    @Test
    fun significantSwitchesToAnExponent() {
        assertEquals("1234.565000", NumberText.significant(1234.565, 10))
        assertEquals("1.000000000e-05", NumberText.significant(1e-5, 10))
        assertEquals("1.000000000e+10", NumberText.significant(1e10, 10))
        assertEquals("1.000000000e+10", NumberText.significant(9_999_999_999.99, 10))
        assertEquals("0.0001000", NumberText.significant(1e-4, 4))
    }

    @Test
    fun parseReadsUpToTheFirstForeignCharacter() {
        assertEquals(1234.56, NumberText.parse("1.234,56", de))
        assertEquals(-0.45, NumberText.parse("-0,45", de))
        assertEquals(1.234, NumberText.parse("1.234,56", en))
        assertEquals(12.0, NumberText.parse("12 €", en))
        assertNull(NumberText.parse("x", en))
        assertNull(NumberText.parse("-", en))
    }
}
