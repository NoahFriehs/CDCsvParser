package at.msd.friehs_bicha.cdcsvparser.price

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlinx.io.files.Path
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import at.msd.friehs_bicha.cdcsvparser.util.toKotlinxPath

/**
 * The history pass's phase order on disk caches + a recording deep source
 * (no network): fresh daily caches and the cached intraday refinement are
 * published before the first deep fetch, so a relaunch draws from disk at
 * once.
 */
class PriceHistoryPassOrderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val today = PriceHistoryProvider.todayUtcDay()
    private val nowSec = System.currentTimeMillis() / 1000

    /** Serves a flat series for every request and records it in [events]. */
    private class RecordingSource(private val events: MutableList<String>) : DeepHistorySource {
        override val name = "Recording"
        override var passExhausted = false
        val fromDays = HashMap<String, Long>()

        override fun dailyEur(symbol: String, fromDay: Long, toDay: Long): List<Pair<Long, Double>> {
            events += "fetch:$symbol"
            fromDays[symbol] = fromDay
            return (fromDay..toDay).map { it to 100.0 }
        }
    }

    private fun writeDaily(dir: Path, entries: Map<String, Pair<Long, LongRange>>) {
        SeriesCacheFile.write(
            Path(dir, "history_prices.json"),
            "d",
            entries.mapValues { (_, e) -> SeriesCacheFile.Entry(e.first, e.second.map { it to 100.0 }) },
        )
    }

    private fun writeIntraday(dir: Path, symbols: List<String>) {
        SeriesCacheFile.write(
            Path(dir, "history_prices_intraday.json"),
            "a",
            symbols.associateWith { SeriesCacheFile.Entry(today, listOf(nowSec - 60 to 100.0)) },
        )
    }

    private fun provider(dir: Path, source: DeepHistorySource): PriceHistoryProvider {
        val prices = CryptoPricesCryptoCompare()
        return PriceHistoryProvider(
            prices,
            deepChain = DeepHistoryChain(listOf(source)),
            cacheDir = { dir },
            newIntraday = { IntradayHistory(prices, cacheDir = { dir }) },
        )
    }

    @Test
    fun `cached daily and intraday data publish before the first deep fetch`() = runTest {
        val dir = tmp.newFolder().toKotlinxPath()
        // ETH fresh and covering the window, BTC five days stale.
        writeDaily(dir, mapOf("ETH" to (today to (today - 40..today)), "BTC" to (today - 5 to (today - 40..today - 5))))
        writeIntraday(dir, listOf("BTC", "ETH"))
        val events = ArrayList<String>()
        val source = RecordingSource(events)

        val result = provider(dir, source).ensureAll(
            symbols = listOf("BTC", "ETH"),
            days = 30,
            anchorDay = LocalDate.fromEpochDays(today),
            onSymbol = { symbol, _ -> events += "daily:$symbol" },
            onIntraday = { symbol, _ -> events += "intraday:$symbol" },
        )

        val firstFetch = events.indexOf("fetch:BTC")
        assertTrue("daily ETH before the network: $events", events.indexOf("daily:ETH") in 0 until firstFetch)
        assertTrue("cached intraday BTC before the network: $events", events.indexOf("intraday:BTC") in 0 until firstFetch)
        assertTrue("cached intraday ETH before the network: $events", events.indexOf("intraday:ETH") in 0 until firstFetch)
        assertEquals("only the stale symbol is fetched: $events", listOf("fetch:BTC"), events.filter { it.startsWith("fetch:") })
        // The stale cache refetches only its moving tail, from its fetch day.
        assertEquals(today - 5, source.fromDays["BTC"])
        assertEquals(setOf("BTC", "ETH"), result.keys)
        assertEquals(today, result.getValue("BTC").fetchedDay)
    }

    @Test
    fun `every cached series is shown before the first fetch, whatever its age or start`() = runTest {
        val dir = tmp.newFolder().toKotlinxPath()
        // OLD: not opened for weeks. YOUNG: a coin listed after the window's start, fetched today.
        writeDaily(dir, mapOf("OLD" to (today - 30 to (today - 90..today - 30)), "YOUNG" to (today to (today - 10..today))))
        val events = ArrayList<String>()
        val progress = ArrayList<Pair<Int, Int>>()

        provider(dir, RecordingSource(events)).ensureAll(
            symbols = listOf("OLD", "YOUNG"),
            days = 60,
            anchorDay = null,
            onSymbol = { symbol, _ -> events += "daily:$symbol" },
            onProgress = { done, total -> progress += done to total },
        )

        val firstFetch = events.indexOfFirst { it.startsWith("fetch:") }
        assertEquals("$events", setOf("daily:OLD", "daily:YOUNG"), events.take(firstFetch).toSet())
        // Shown early is not done: only the two finished symbols count.
        assertEquals("$progress", 2, progress.maxOf { it.first })
    }

    @Test
    fun `funds and foreign cash show the stored closes before the refresh`() {
        val events = ArrayList<String>()
        val stored = mutableMapOf("ISIN" to listOf(1L to 10.0))

        PriceHistoryPass.publishCached(
            symbols = listOf("ISIN", "NEVER"),
            cached = { stored },
            refresh = {
                events += "network"
                stored["ISIN"] = listOf(1L to 10.0, 2L to 11.0)
            },
            publish = { symbol, prices -> events += "$symbol:${prices.points.size}" },
        )

        assertEquals(listOf("ISIN:1", "network", "ISIN:2"), events)
    }

    @Test
    fun `a fresh cache that does not reach the window start is refetched from it`() = runTest {
        val dir = tmp.newFolder().toKotlinxPath()
        writeDaily(dir, mapOf("ETH" to (today to (today - 10..today))))
        val source = RecordingSource(ArrayList())

        val result = provider(dir, source).ensureAll(symbols = listOf("ETH"), days = 30, anchorDay = null)

        assertEquals(today - 29, source.fromDays["ETH"])
        assertEquals(today - 29, result.getValue("ETH").firstDay)
    }

    @Test
    fun `a merged fetch is saved and served from disk by the next pass`() = runTest {
        val dir = tmp.newFolder().toKotlinxPath()
        val first = RecordingSource(ArrayList())
        provider(dir, first).ensureAll(symbols = listOf("BTC"), days = 30, anchorDay = null)
        assertEquals(1, first.fromDays.size)

        val events = ArrayList<String>()
        val second = RecordingSource(events)
        val result = provider(dir, second).ensureAll(symbols = listOf("BTC"), days = 30, anchorDay = null)

        assertTrue("no refetch: $events", events.isEmpty())
        assertEquals(30, result.getValue("BTC").points.size)
    }

    @Test
    fun `a cache written by the old org-json code still reads`() {
        val file = Path(tmp.newFolder().toKotlinxPath(), "history_prices.json")
        // org.json's output: integral prices without a fraction, tiny ones
        // in exponent form; a broken entry and a bad point are skipped.
        file.writeText(
            "{\"BTC\":{\"d\":20400,\"p\":[[20398,61234.5],[20399,62000]]}," +
                "\"SHIB\":{\"d\":20400,\"p\":[[20399,1.2E-5],[20400]]}," +
                "\"BAD\":{\"p\":[[1,2.0]]}}",
        )

        val read = SeriesCacheFile.read(file, "d")

        assertEquals(setOf("BTC", "SHIB"), read.keys)
        assertEquals(SeriesCacheFile.Entry(20400, listOf(20398L to 61234.5, 20399L to 62000.0)), read["BTC"])
        assertEquals(listOf(20399L to 1.2E-5), read.getValue("SHIB").points)
    }

    /**
     * One source failed on the first pass: a delisted coin's old closes and the
     * newest year were stored, with nothing between. The hole is asked for again.
     */
    @Test
    fun `a hole inside a stored series is asked for again the next day`() = runTest {
        val dir = tmp.newFolder().toKotlinxPath()
        val stored = (today - 1000..today - 700).toList() + (today - 365..today - 1).toList()
        SeriesCacheFile.write(
            Path(dir, PriceHistoryProvider.CACHE_FILE_NAME), "d",
            mapOf("XMR" to SeriesCacheFile.Entry(today - 1, stored.map { it to 100.0 })),
        )
        val source = RecordingSource(ArrayList())
        val result = provider(dir, source).ensureAll(symbols = listOf("XMR"), days = 900, anchorDay = null)
        assertEquals(today - 700, source.fromDays["XMR"])
        assertTrue(result.getValue("XMR").points.any { it.first == today - 500 })
    }

    /** A weekend or a few days without a trade are no hole. */
    @Test
    fun `a short gap asks for the last days only`() = runTest {
        val dir = tmp.newFolder().toKotlinxPath()
        val stored = (today - 100..today - 50).toList() + (today - 44..today - 1).toList()
        SeriesCacheFile.write(
            Path(dir, PriceHistoryProvider.CACHE_FILE_NAME), "d",
            mapOf("XMR" to SeriesCacheFile.Entry(today - 1, stored.map { it to 100.0 })),
        )
        val source = RecordingSource(ArrayList())
        provider(dir, source).ensureAll(symbols = listOf("XMR"), days = 90, anchorDay = null)
        assertEquals(today - 1, source.fromDays["XMR"])
    }

    /** Fetched three days ago, but its closes end 20 days before that: the gap is asked for, not only the last days. */
    @Test
    fun `a series that ended early is continued from its last close`() = runTest {
        val dir = tmp.newFolder().toKotlinxPath()
        writeDaily(dir, mapOf("CUDOS" to (today - 3 to (today - 40..today - 23))))
        val source = RecordingSource(ArrayList())
        provider(dir, source).ensureAll(symbols = listOf("CUDOS"), days = 30, anchorDay = null)
        assertEquals(today - 23, source.fromDays["CUDOS"])
    }
}
