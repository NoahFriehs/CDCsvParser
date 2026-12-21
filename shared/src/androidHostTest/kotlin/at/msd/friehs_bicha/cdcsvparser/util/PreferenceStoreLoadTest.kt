package at.msd.friehs_bicha.cdcsvparser.util

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * The settings cache when the stored values arrive late (a slow cold
 * start: the readers stop waiting after 500 ms). A value written in the
 * meantime is newer than the stored one and must survive the load, and a
 * reader that had to take a default gets the stored value once it is in.
 */
class PreferenceStoreLoadTest {

    @Before
    fun setUp() = PreferenceStore.resetForTest()

    @After
    fun tearDown() = PreferenceStore.resetForTest()

    @Test
    fun aWriteBeforeTheLoadSurvivesIt() {
        PreferenceStore.put("privacy_mode", true)
        PreferenceStore.applyLoaded(mapOf("privacy_mode" to false, "chart_part" to "ALL"))
        assertEquals(true, PreferenceStore.cachedBoolean("privacy_mode"))
        assertEquals("the other stored values arrive", "ALL", PreferenceStore.cachedString("chart_part"))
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
        assertEquals("a second load (none happens) is not shielded", false, PreferenceStore.cachedBoolean("privacy_mode"))
    }

    @Test
    fun aReaderBeforeTheLoadIsCalledAgainOnceTheValuesAreIn() {
        var runs = 0
        PreferenceStore.whenLoaded { runs++ }
        assertEquals("nothing stored to read yet", 0, runs)
        PreferenceStore.applyLoaded(mapOf("privacy_mode" to true))
        assertEquals(1, runs)
        PreferenceStore.whenLoaded { runs++ }
        assertEquals("after the load it runs at once", 2, runs)
    }
}
