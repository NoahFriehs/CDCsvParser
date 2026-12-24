package at.msd.friehs_bicha.cdcsvparser.price

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The intraday cache grows across refetches instead of being replaced. */
class IntradayMergeTest {

    @Test
    fun olderPointsBeforeTheFetchedSpanStay() {
        val older = listOf(100L to 1.0, 200L to 2.0, 300L to 3.0)
        val fetched = listOf(250L to 2.5, 300L to 3.3, 400L to 4.0)
        assertEquals(
            listOf(100L to 1.0, 200L to 2.0, 250L to 2.5, 300L to 3.3, 400L to 4.0),
            IntradayHistory.mergePoints(older, fetched),
        )
    }

    @Test
    fun emptyFetchKeepsTheCache() {
        val older = listOf(1L to 1.0)
        assertEquals(older, IntradayHistory.mergePoints(older, emptyList()))
    }

    @Test
    fun noCacheIsTheFetchSortedAndDeduplicated() {
        val fetched = listOf(30L to 3.0, 10L to 1.0, 10L to 1.5)
        assertEquals(listOf(10L to 1.0, 30L to 3.0), IntradayHistory.mergePoints(emptyList(), fetched))
    }

    @Test
    fun aCacheWithARecentCandleIsFresh() {
        val now = 1_800_000_000_000L
        assertTrue(IntradayHistory.isFresh(now / 1000 - 10 * 60, null, now))
    }

    @Test
    fun aCacheFromHoursAgoIsRefetched() {
        // The reported case: candles from hours ago, no refetch this process.
        val now = 1_800_000_000_000L
        assertFalse(IntradayHistory.isFresh(now / 1000 - 3 * 3600, null, now))
    }

    @Test
    fun aRecentRefetchAttemptThrottlesALaggingSource() {
        val now = 1_800_000_000_000L
        assertTrue(IntradayHistory.isFresh(now / 1000 - 3 * 3600, now - 5 * 60_000L, now))
        assertFalse(IntradayHistory.isFresh(now / 1000 - 3 * 3600, now - 20 * 60_000L, now))
    }

    @Test
    fun aCandlesCloseStandsAtItsEnd() {
        val half = 30 * 60_000L
        // 10:00 to 10:30 closed at 5; the running one counts now.
        assertEquals(listOf(1800L to 5.0, 2000L to 6.0), IntradayHistory.atCandleEnd(listOf(0L to 5.0, 1800L to 6.0), half, nowSec = 2000L))
    }
}
