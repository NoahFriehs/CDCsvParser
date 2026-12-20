package at.msd.friehs_bicha.cdcsvparser.ui.compose

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The received dialog keeps a core refusal apart from a field the user must fix. */
class ReceivedErrorsTest {

    @Test
    fun `a refused save is a refusal, not a field error`() {
        val errors = ReceivedErrors()
        errors.saved(ok = false)
        assertTrue(errors.refused)
        assertFalse(errors.invalid)
    }

    @Test
    fun `an accepted save leaves no error`() {
        val errors = ReceivedErrors()
        errors.saved(ok = true)
        assertFalse(errors.refused)
        assertFalse(errors.invalid)
    }

    @Test
    fun `another sender or an edit clears both errors`() {
        val errors = ReceivedErrors()
        errors.fieldsInvalid()
        errors.edited()
        assertFalse(errors.invalid)
        errors.saved(ok = false)
        errors.edited()
        assertFalse(errors.refused)
    }

    @Test
    fun `a field error replaces an earlier refusal`() {
        val errors = ReceivedErrors()
        errors.saved(ok = false)
        errors.fieldsInvalid()
        assertTrue(errors.invalid)
        assertFalse(errors.refused)
    }
}
