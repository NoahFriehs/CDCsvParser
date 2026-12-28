package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.sync.KrakenApi
import at.msd.friehs_bicha.cdcsvparser.sync.KrakenSync
import at.msd.friehs_bicha.cdcsvparser.sync.KrakenSync.Fetched
import at.msd.friehs_bicha.cdcsvparser.sync.SyncStore.Backfill
import org.junit.Assert.assertEquals
import org.junit.Test

/** The sync cursor: a history longer than the page cap is fetched once, in slices, not again each sync. */
class KrakenSyncTest {

    private fun rows(vararg times: Double) = times.map { it to "row" }

    @Test
    fun completePassMovesTheCursorToItsNewestRow() {
        assertEquals(1_700_000_500L to null, KrakenSync.advance(1_700_000_000, null, Fetched(rows(1_700_000_500.7, 1_700_000_100.0), true, null)))
        // Nothing new: the cursor stays.
        assertEquals(1_700_000_000L to null, KrakenSync.advance(1_700_000_000, null, Fetched(emptyList(), true, null)))
    }

    @Test
    fun cappedPassContinuesBelowItsOldestRowAndKeepsTheCursor() {
        val first = KrakenSync.advance(0, null, Fetched(rows(1_700_009_000.0, 1_700_005_000.25), false, null))
        assertEquals(0L to Backfill(end = 1_700_005_001, top = 1_700_009_000), first)
        // The next slice is capped too: the end moves down, the top stays.
        val second = KrakenSync.advance(0, first.second, Fetched(rows(1_700_005_000.0, 1_700_001_000.0), false, null))
        assertEquals(0L to Backfill(end = 1_700_001_000, top = 1_700_009_000), second)
        // The last slice completes: the cursor jumps to the first pass's newest row.
        assertEquals(1_700_009_000L to null, KrakenSync.advance(0, second.second, Fetched(rows(1_600_000_000.0), true, null)))
    }

    @Test
    fun failedPassKeepsTheCursorAndContinuesBelowWhatItRead() {
        val backfill = Backfill(end = 5, top = 9)
        assertEquals(3L to Backfill(end = 4, top = 9), KrakenSync.advance(3, backfill, Fetched(rows(4.0), false, "network")))
        assertEquals(3L to backfill, KrakenSync.advance(3, backfill, Fetched(emptyList(), false, "network")))
    }

    @Test
    fun bodyCarriesTheBackfillEnd() {
        assertEquals("nonce=1&start=99&end=500&ofs=0", KrakenApi.body("1", 99, 0, false, end = 500))
    }
}
