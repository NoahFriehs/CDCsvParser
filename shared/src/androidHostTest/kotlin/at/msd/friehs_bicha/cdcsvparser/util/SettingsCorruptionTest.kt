package at.msd.friehs_bicha.cdcsvparser.util

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A settings file that cannot be parsed is replaced: later settings persist again. */
class SettingsCorruptionTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun aDamagedSettingsFileIsReplacedOnTheNextWrite() = runBlocking {
        val file = tmp.root.resolve(PreferenceStore.DATASTORE_FILE).apply { writeBytes(ByteArray(64) { 0x7f }) }
        val store = PreferenceDataStoreFactory.create(PreferenceStore.onCorruption) { file }
        val key = stringPreferencesKey("model_files")
        store.edit { it[key] = "a.csv" }
        assertEquals("a.csv", store.data.first()[key])
    }
}
