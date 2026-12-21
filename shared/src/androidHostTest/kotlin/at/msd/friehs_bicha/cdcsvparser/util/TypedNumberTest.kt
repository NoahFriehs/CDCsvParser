package at.msd.friehs_bicha.cdcsvparser.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TypedNumberTest {

    private fun de(text: String) = TypedNumber.parse(text, dotGroups = true)

    private fun en(text: String) = TypedNumber.parse(text, dotGroups = false)

    @Test
    fun `a comma is a decimal mark in every locale`() {
        assertEquals(0.5, de("0,5")!!, 0.0)
        assertEquals(0.5, en("0,5")!!, 0.0)
        assertEquals(12.5, de(" 12,50 ")!!, 0.0)
    }

    @Test
    fun `German dot groups of three are thousands`() {
        assertEquals(1500.0, de("1.500")!!, 0.0)
        assertEquals(1_234_567.0, de("1.234.567")!!, 0.0)
        assertEquals(1234.5, de("1.234,5")!!, 0.0)
        assertEquals(-2000.0, de("-2.000")!!, 0.0)
    }

    @Test
    fun `a German dot that is not a group stays a decimal`() {
        assertEquals(1.5, de("1.5")!!, 0.0)
        assertEquals(1.25, de("1.25")!!, 0.0)
        assertEquals(1.2345, de("1.2345")!!, 0.0)
        // A leading zero never starts a thousands group.
        assertEquals(0.5, de("0.500")!!, 0.0)
    }

    @Test
    fun `outside German a dot is always a decimal`() {
        assertEquals(1.5, en("1.500")!!, 0.0)
        assertNull(en("1.234,5"))
    }

    @Test
    fun `no number is null`() {
        assertNull(de(""))
        assertNull(de("abc"))
        assertNull(de("1.500.5"))
    }

    @Test
    fun `an edit field's text reads back to the same number`() {
        // "2.125" would read as 2125 in a German locale.
        assertEquals("2,125", TypedNumber.editText(2.125, dotGroups = true))
        assertEquals("2.125", TypedNumber.editText(2.125, dotGroups = false))
        for (v in listOf(2.125, 3.125, 1500.0, 1234.5, 0.000001234, -3.5, 0.0, 999.999)) {
            assertEquals(v, de(TypedNumber.editText(v, dotGroups = true))!!, 1e-12)
            assertEquals(v, en(TypedNumber.editText(v, dotGroups = false))!!, 1e-12)
        }
        assertEquals("-3,5", TypedNumber.editText(-3.5, dotGroups = true))
        assertEquals("0", TypedNumber.editText(0.0, dotGroups = true))
        assertEquals("", TypedNumber.editText(Double.NaN))
    }
}
