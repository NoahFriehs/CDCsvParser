package at.msd.friehs_bicha.cdcsvparser.price

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/** The persisted crypto price cache: the JSON round trip keeps prices and ages. */
class PriceCachePersistenceTest {

    @Test
    fun roundTripKeepsPricesAndTheirAge() {
        val old = Clock.System.now() - 3_600.seconds
        val source = PriceCache()
        source.addPrice("BTC", 50_000.0, old)
        source.addPrice("ZED", 0.0, old)

        val restored = PriceCache()
        assertEquals(2, restored.restoreJson(source.toJson()))
        assertEquals(50_000.0, restored.getStale("BTC")!!, 0.0)
        assertEquals(0.0, restored.getStale("ZED")!!, 0.0)
        // An hour old stays an hour old: stale, so the next pass refreshes it.
        assertFalse(restored.testCache("BTC"))
        assertEquals(old.toEpochMilliseconds(), restored.creationTimesFor(listOf("BTC")).single().toEpochMilliseconds())
    }

    @Test
    fun aNewerEntryInMemoryWins() {
        val file = PriceCache().apply { addPrice("BTC", 1.0, Clock.System.now() - 600.seconds) }.toJson()
        val live = PriceCache().apply { addPrice("BTC", 2.0) }
        assertEquals(0, live.restoreJson(file))
        assertEquals(2.0, live.getStale("BTC")!!, 0.0)
    }

    @Test
    fun malformedEntriesAreSkipped() {
        val restored = PriceCache()
        assertEquals(1, restored.restoreJson("""{"BTC":[1.5,1000],"BAD":["x"],"NEG":[-1,1000],"NOTIME":[2.0]}"""))
        assertEquals(1.5, restored.getStale("BTC")!!, 0.0)
    }
}
