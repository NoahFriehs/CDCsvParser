package at.msd.friehs_bicha.cdcsvparser.price

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What the background pass asks the history pass for, so the widget's "since yesterday" is one day. */
class HeldClosesTest {

    private val today = 20_000L

    private fun request(held: List<String>, pass: List<String>, days: Int, completed: Long) =
        PriceHistoryPass.closesRequest(held, pass, days, completed, today)

    @Test
    fun aClosedAppAsksForTheHeldCoinsOverTheWidgetsWindow() {
        assertEquals(listOf("BTC", "CRO") to PriceHistoryPass.CLOSES_DAYS, request(listOf("BTC", "CRO"), emptyList(), 0, -1L))
    }

    @Test
    fun aPassOfAnEarlierDayRunsAgainWithItsOwnRequest() {
        assertEquals(
            listOf("BTC", "ADA", "CRO") to 900,
            request(listOf("BTC", "CRO"), listOf("BTC", "ADA"), 900, today - 1),
        )
    }

    @Test
    fun aPassOfTodayThatCoversTheHeldCoinsIsEnough() {
        assertNull(request(listOf("BTC"), listOf("BTC", "ADA"), 900, today))
        assertEquals(listOf("BTC", "CRO") to 900, request(listOf("CRO"), listOf("BTC"), 900, today))
    }

    @Test
    fun aPassWithoutAllAnswersIsNotTodays() {
        assertEquals(
            listOf("BTC") to 900,
            PriceHistoryPass.closesRequest(listOf("BTC"), listOf("BTC"), 900, today, today, retryDue = true),
        )
        assertNull(PriceHistoryPass.closesRequest(emptyList(), emptyList(), 0, -1L, today, retryDue = true))
    }

    @Test
    fun nothingHeldAsksForNothing() {
        assertNull(request(emptyList(), emptyList(), 0, -1L))
    }
}
