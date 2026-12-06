package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.compactEuro
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class PrivacyTest {

    @After
    fun reset() = Privacy.set(false)

    @Test
    fun amountsAndQuantitiesAreMaskedPercentagesStay() {
        Privacy.set(true)
        assertEquals(Privacy.MASK, StringHelper.formatAmountToString(1234.5))
        assertEquals(Privacy.MASK, StringHelper.formatAmountToString(0.25, 8, "BTC"))
        assertEquals("+12.50 %", StringHelper.formatAmountToString(12.5, 2, "%", true))
        assertEquals(Privacy.MASK, compactEuro(1200.0, Locale.US))
        assertEquals(Privacy.MASK, Privacy.mask("0.5"))
    }

    @Test
    fun notificationTextKeepsTheFigure() {
        Privacy.set(true)
        assertEquals("1,234.50 €", StringHelper.formatAmountToString(1234.5, respectPrivacy = false))
    }

    @Test
    fun offShowsEverything() {
        assertEquals("1,234.50 €", StringHelper.formatAmountToString(1234.5))
        assertEquals("1.2k €", compactEuro(1200.0, Locale.US))
        assertEquals("0.5", Privacy.mask("0.5"))
    }
}
