package at.msd.friehs_bicha.cdcsvparser.price

import kotlinx.io.files.Path
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.datetime.LocalDate
import at.msd.friehs_bicha.cdcsvparser.util.toKotlinxPath

/**
 * The 30-minute freshness rule at its call site: a cached refinement whose
 * newest candle is fresh serves without a fetch, a stale one is fetched again.
 */
class IntradayFreshnessWiringTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val today = LocalDate.now()
    private val nowSec = System.currentTimeMillis() / 1000

    private fun history(dir: Path, symbol: String, lastPointSec: Long, fetches: MutableList<String>): IntradayHistory {
        SeriesCacheFile.write(
            Path(dir, "history_prices_intraday.json"),
            "a",
            mapOf(symbol to SeriesCacheFile.Entry(today.toEpochDays(), listOf(lastPointSec - 3600 to 99.0, lastPointSec to 100.0))),
        )
        return IntradayHistory(CryptoPricesCryptoCompare(), cacheDir = { dir }) { s, _ ->
            fetches += s
            listOf(nowSec to 101.0) to "fake"
        }
    }

    @Test
    fun aFreshCacheServesWithoutAFetch() {
        val fetches = mutableListOf<String>()
        // A symbol no other test fetched: the process-wide throttle has no entry for it.
        val h = history(tmp.newFolder().toKotlinxPath(), "WIREFRESH", nowSec - 60, fetches)
        h.ensure("WIREFRESH", emptyList(), today)
        assertEquals(emptyList<String>(), fetches)
    }

    @Test
    fun aStaleCacheIsFetchedAgain() {
        val fetches = mutableListOf<String>()
        val h = history(tmp.newFolder().toKotlinxPath(), "WIRESTALE", nowSec - 2 * 3600, fetches)
        val data = h.ensure("WIRESTALE", emptyList(), today)
        assertEquals(listOf("WIRESTALE"), fetches)
        assertEquals(101.0, data!!.points.last().second, 0.0)
    }
}
