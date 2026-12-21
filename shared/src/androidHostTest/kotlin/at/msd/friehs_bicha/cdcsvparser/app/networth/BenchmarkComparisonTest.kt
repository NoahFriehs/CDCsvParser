package at.msd.friehs_bicha.cdcsvparser.app.networth

import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import at.msd.friehs_bicha.cdcsvparser.util.plusDays

/**
 * The benchmark comparison's window: a benchmark whose first close comes
 * after the returns window opens (a young ETF) still compares - over the
 * shared window, with the portfolio's own metrics over that window too.
 */
class BenchmarkComparisonTest {

    /** The core's contract: the B lines only when the first line carries a close. */
    private class FakeCore {
        val calls = ArrayList<List<String>>()
        suspend fun metrics(series: List<String>): List<String> {
            calls.add(series)
            val first = series.first().split(';')
            val tag = first[1]
            val out = mutableListOf("TWR;0.1000;0.0500;${series.size - 1};0", "MWR;0.2000;0.0600;400", "PNL;10.00")
            if (first.size == 5 && first[4] != "-") {
                out += "BTWR;0.3000;0.0700;${series.size - 1};0"
                out += "BMWR;0.4000;0.0800;400"
            }
            // The day tag lets a test see which window a figure came from.
            out += "TAG;$tag"
            return out
        }
    }

    private fun series(days: Int, firstClose: Int?): List<String> {
        val start = LocalDate(2024, 1, 1)
        return (0 until days).map { i ->
            val close = if (firstClose != null && i >= firstClose) "10.000000" else "-"
            "R;${start.plusDays(i.toLong())};100.000000;0.000000;$close"
        }
    }

    private fun compare(lines: List<String>, core: FakeCore): BenchmarkComparison? = runBlocking {
        val full = ReturnsMetrics.fromLines(core.metrics(lines))!!
        BenchmarkComparison.of(lines, full) { core.metrics(it) }
    }

    @Test
    fun aBenchmarkFromTheFirstDayComparesOverTheWholeWindow() {
        val core = FakeCore()
        val c = compare(series(100, firstClose = 0), core)
        assertNotNull(c)
        assertNull(c!!.from)
        assertNull(c.you)
        assertEquals(0.30, c.benchmark.twrAbsolute!!, 1e-9)
        assertEquals(1, core.calls.size)
    }

    @Test
    fun aLaterBenchmarkComparesOverTheSharedWindow() {
        val core = FakeCore()
        val c = compare(series(100, firstClose = 40), core)
        assertNotNull("a young benchmark must still compare", c)
        assertEquals(LocalDate(2024, 2, 10), c!!.from)
        // Both sides from the benchmark's first close: the second core run
        // starts there and its own TWR / IRR are the portfolio's side.
        assertEquals(2, core.calls.size)
        assertEquals("R;2024-02-10;100.000000;0.000000;10.000000", core.calls[1].first())
        assertEquals(60, core.calls[1].size)
        assertEquals(0.30, c.benchmark.twrAbsolute!!, 1e-9)
        assertEquals(0.10, c.you!!.twrAbsolute!!, 1e-9)
        assertEquals(0.20, c.you.mwrAbsolute!!, 1e-9)
    }

    @Test
    fun noCloseInTheWindowIsNoComparison() {
        val core = FakeCore()
        assertNull(compare(series(100, firstClose = null), core))
        assertEquals(1, core.calls.size)
    }

    @Test
    fun aCloseOnlyOnTheLastDayIsNoWindow() {
        val core = FakeCore()
        assertNull(compare(series(100, firstClose = 99), core))
        assertEquals(1, core.calls.size)
    }

    @Test
    fun aBusyCoreOnTheSharedWindowIsNoComparison() = runBlocking {
        val lines = series(100, firstClose = 40)
        val full = ReturnsMetrics.fromLines(FakeCore().metrics(lines))!!
        assertNull(BenchmarkComparison.of(lines, full) { null })
    }
}
