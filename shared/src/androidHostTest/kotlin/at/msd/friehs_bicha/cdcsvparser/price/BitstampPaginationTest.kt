package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.util.DAY_SECONDS
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Bitstamp's backwards pagination against a fake that answers like the
 * live `ohlc` endpoint (probed 2026-12-17): `limit=1000` counts the 1000
 * days ending at `end` (inclusive), so the first page - `end` = tomorrow -
 * holds only 999 candles; the next one a full 1000.
 */
class BitstampPaginationTest {

    private val today = 20_439L

    private fun fakeApi(listedDay: Long, pages: MutableList<Long>): (Long) -> List<Candle> = { end ->
        val endDay = end / DAY_SECONDS
        pages.add(endDay)
        (endDay - 999..endDay).filter { it in listedDay..today }.map { Candle(it, it.toDouble()) }
    }

    @Test
    fun `a first page of 999 candles keeps paginating back to the window`() {
        val pages = ArrayList<Long>()
        val from = today - 2390
        val series = BitstampHistorySource.paginate("btceur", from, today, fakeApi(listedDay = 0, pages))!!
        assertEquals(from, series.first().first)
        assertEquals(today, series.last().first)
        assertEquals(2391, series.size)
        assertEquals(3, pages.size)
    }

    @Test
    fun `a coin listed inside the window ends at its listing day`() {
        val pages = ArrayList<Long>()
        val listed = today - 1500
        val series = BitstampHistorySource.paginate("bnbeur", today - 2390, today, fakeApi(listed, pages))!!
        assertEquals(listed, series.first().first)
        assertEquals(1501, series.size)
    }

    @Test
    fun `a coin listed after the first page's start stops after one page`() {
        val pages = ArrayList<Long>()
        val listed = today - 366
        val series = BitstampHistorySource.paginate("bnbeur", today - 2390, today, fakeApi(listed, pages))!!
        assertEquals(listed, series.first().first)
        assertEquals(367, series.size)
    }

    @Test
    fun `an empty page after the listing keeps what was collected`() {
        val pages = ArrayList<Long>()
        val listed = today - 998   // the first page (999 candles) starts at the listing
        val series = BitstampHistorySource.paginate("xyzeur", today - 2390, today, fakeApi(listed, pages))!!
        assertEquals(listed, series.first().first)
        assertEquals(999, series.size)
    }
}
