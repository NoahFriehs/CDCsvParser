package at.msd.friehs_bicha.cdcsvparser.alerting

import at.msd.friehs_bicha.cdcsvparser.app.AlertDirection
import at.msd.friehs_bicha.cdcsvparser.app.FiredLine
import at.msd.friehs_bicha.cdcsvparser.ui.nav.RequestedScreen
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScreenRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a fired alert says and where a tap on it leads; the texts themselves are stubbed. */
class AlertMessageTest {

    private fun message(fired: FiredLine) = alertMessage(fired) { _, args -> args.joinToString("/") }

    @Test
    fun aPriceAlertNamesTheCoinAndStaysOnTheOverview() {
        val m = message(FiredLine.Price("a1", "BTC", AlertDirection.Above, 60_000.0, 65_432.1))!!
        assertEquals("BTC", m.title)
        assertTrue(m.body.startsWith("BTC/"), m.body)
        assertNull(m.screen)
    }

    @Test
    fun aBudgetsSecondStepReplacesItsFirst() {
        val near = message(FiredLine.Budget("b1", "GROCERIES", 80, 80.0, 100.0))!!
        val over = message(FiredLine.Budget("b1", "GROCERIES", 100, 101.0, 100.0))!!
        assertEquals(near.kind to near.alertId, over.kind to over.alertId)
        assertNotEquals(near.body, over.body)
        assertEquals(RequestedScreen.SPENDING, over.screen)
    }

    @Test
    fun aRequestedScreenWaitsUntilItIsShown() {
        ScreenRequest.open(RequestedScreen.FLOWS)
        // Another one is still wanted: a late answer to it must not drop this one.
        ScreenRequest.done(RequestedScreen.SPENDING)
        assertEquals(RequestedScreen.FLOWS, ScreenRequest.screen.value)
        ScreenRequest.done(RequestedScreen.FLOWS)
        assertNull(ScreenRequest.screen.value)
    }
}
