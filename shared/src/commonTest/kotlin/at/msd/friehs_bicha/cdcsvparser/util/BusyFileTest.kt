package at.msd.friehs_bicha.cdcsvparser.util

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

/** A file another program holds for a moment (Windows) costs a wait, not the write. */
class BusyFileTest {

    @AfterTest
    fun tearDown() = PreferenceStore.resetForTest()

    @Test
    fun aMoveIsTriedAgainWhileThePlatformSaysSo() {
        var tries = 0
        whileBusy({ it <= 5 }) { if (++tries < 3) throw kotlinx.io.IOException("held") }
        assertEquals(3, tries)
        tries = 0
        assertFailsWith<kotlinx.io.IOException> { whileBusy({ it <= 5 }) { tries++; throw kotlinx.io.IOException("held") } }
        assertEquals(6, tries)
    }

    @Test
    fun aSettingIsStoredOnceTheFileIsFree() = runBlocking {
        val stored = MutableStateFlow<Preferences>(emptyPreferences())
        var refusals = 2
        val store = object : DataStore<Preferences> {
            override val data = stored
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                if (refusals-- > 0) throw IOException("held", null)
                return transform(stored.value).also { stored.value = it }
            }
        }
        PreferenceStore.resetForTest()
        PreferenceStore.applyLoaded(emptyMap())
        PreferenceStore.withStoreForTest(store) {
            PreferenceStore.replace(mapOf("a" to "b")).join()
        }
        assertEquals("b", stored.value[stringPreferencesKey("a")])
    }
}
