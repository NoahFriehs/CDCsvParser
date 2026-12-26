package at.msd.friehs_bicha.cdcsvparser.util

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The settings cache when the stored values arrive late (a slow cold
 * start: the readers stop waiting after 500 ms). A value written in the
 * meantime is newer than the stored one and must survive the load, and a
 * reader that had to take a default gets the stored value once it is in.
 */
class PreferenceStoreLoadTest {

    @BeforeTest
    fun setUp() = PreferenceStore.resetForTest()

    @AfterTest
    fun tearDown() = PreferenceStore.resetForTest()

    @Test
    fun aWriteBeforeTheLoadSurvivesIt() {
        PreferenceStore.put("privacy_mode", true)
        PreferenceStore.applyLoaded(mapOf("privacy_mode" to false, "chart_part" to "ALL"))
        assertEquals(true, PreferenceStore.cachedBoolean("privacy_mode"))
        assertEquals("ALL", PreferenceStore.cachedString("chart_part"), "the other stored values arrive")
    }

    @Test
    fun aRemoveBeforeTheLoadSurvivesIt() {
        PreferenceStore.remove("chart_benchmark")
        PreferenceStore.applyLoaded(mapOf("chart_benchmark" to "BTC"))
        assertNull(PreferenceStore.cachedString("chart_benchmark"))
    }

    @Test
    fun aWriteAfterTheLoadIsAPlainWrite() {
        PreferenceStore.applyLoaded(mapOf("privacy_mode" to false))
        PreferenceStore.put("privacy_mode", true)
        PreferenceStore.applyLoaded(mapOf("privacy_mode" to false))
        assertEquals(false, PreferenceStore.cachedBoolean("privacy_mode"), "a second load (none happens) is not shielded")
    }

    @Test
    fun aReaderBeforeTheLoadIsCalledAgainOnceTheValuesAreIn() {
        var runs = 0
        PreferenceStore.whenLoaded { runs++ }
        assertEquals(0, runs, "nothing stored to read yet")
        PreferenceStore.applyLoaded(mapOf("privacy_mode" to true))
        assertEquals(1, runs)
        PreferenceStore.whenLoaded { runs++ }
        assertEquals(2, runs, "after the load it runs at once")
    }

    @Test
    fun aLateLoadIsAnnouncedOnceAndAnEarlyOneNotAtAll() {
        var runs = 0
        PreferenceStore.whenLoadedLate { runs++ }
        assertEquals(0, runs, "nothing stored to read yet")
        PreferenceStore.applyLoaded(mapOf("privacy_mode" to true))
        assertEquals(1, runs)
        PreferenceStore.whenLoadedLate { runs++ }
        assertEquals(1, runs, "the values were in: nothing was drawn from a default")
    }
}
