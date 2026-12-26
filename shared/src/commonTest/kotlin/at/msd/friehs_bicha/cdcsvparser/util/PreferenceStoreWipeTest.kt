package at.msd.friehs_bicha.cdcsvparser.util

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Clearing the settings answers whether they are gone, and only once they are. */
class PreferenceStoreWipeTest {

    private val key = stringPreferencesKey("model_files")

    /** A store that takes its time, or refuses the write. */
    private inner class FakeStore(private val broken: Boolean = false) : DataStore<Preferences> {
        override val data = MutableStateFlow(preferencesOf(key to "a.csv"))

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            delay(200)
            if (broken) error("disk full")
            return transform(data.value).also { data.value = it }
        }
    }

    private class FakeLegacy(private val clears: Boolean = true) : LegacyPrefs {
        var asked = false
        override fun values(): Map<String, Any?> = emptyMap()
        override fun clear(): Boolean {
            asked = true
            return clears
        }
    }

    @BeforeTest
    fun setUp() = PreferenceStore.resetForTest()

    @AfterTest
    fun tearDown() = PreferenceStore.resetForTest()

    @Test
    fun theStoreIsEmptyWhenTheClearAnswers() = runBlocking {
        val store = FakeStore()
        assertTrue(PreferenceStore.clearAll(store, FakeLegacy()))
        assertEquals(emptyMap(), store.data.value.asMap())
    }

    @Test
    fun aStoreThatCannotBeWrittenIsReportedAndTheLegacyCopyGoesAllTheSame() = runBlocking {
        val legacy = FakeLegacy()
        assertFalse(PreferenceStore.clearAll(FakeStore(broken = true), legacy))
        assertTrue(legacy.asked)
    }

    @Test
    fun aLegacyCopyThatStaysIsReported() = runBlocking {
        assertFalse(PreferenceStore.clearAll(FakeStore(), FakeLegacy(clears = false)))
    }

    @Test
    fun valuesThatArriveAfterTheClearStayOut() = runBlocking {
        PreferenceStore.put("chart_part", "ALL")
        PreferenceStore.clearAll(FakeStore(), FakeLegacy())
        PreferenceStore.put("keep_nothing", true)
        PreferenceStore.applyLoaded(mapOf("model_files" to "a.csv", "chart_part" to "STOCK"))
        assertNull(PreferenceStore.cachedString("model_files"))
        assertNull(PreferenceStore.cachedString("chart_part"))
        assertEquals(true, PreferenceStore.cachedBoolean("keep_nothing"), "written after the clear")
    }
}
