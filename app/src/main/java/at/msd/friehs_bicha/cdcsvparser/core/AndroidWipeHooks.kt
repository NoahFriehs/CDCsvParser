package at.msd.friehs_bicha.cdcsvparser.core

import android.content.Context
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.sync.SyncStore
import at.msd.friehs_bicha.cdcsvparser.util.AndroidPreferences
import at.msd.friehs_bicha.cdcsvparser.widget.MonthWidgetStore
import at.msd.friehs_bicha.cdcsvparser.widget.WidgetStore
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The app's own stores in a wipe: the legacy DB, the DataStore, the sync state, the widgets. */
class AndroidWipeHooks(private val context: Context) : WipeHooks {
    override suspend fun deleteLegacyDatabase() {
        App.deleteLegacyDatabase(context)
    }

    override suspend fun clearPreferences(): Boolean = AndroidPreferences.clearAll(context)

    override suspend fun deleteSyncFiles(): Boolean =
        listOf(SyncStore.STATE_FILE, SyncStore.SECRET_FILE).map { File(context.filesDir, it) }
            .onEach { it.delete() }.none { it.exists() }

    override suspend fun clearWidgets(): Boolean =
        listOf(WidgetStore.clear(context), MonthWidgetStore.clear(context)).all { it }

    override suspend fun clearCloudCache() = withContext(Dispatchers.IO) {
        // The cache can only be deleted while the client is down; the next call starts a new one.
        val db = Firebase.firestore
        Tasks.await(db.terminate(), CLOUD_CACHE_SECONDS, TimeUnit.SECONDS)
        Tasks.await(db.clearPersistence(), CLOUD_CACHE_SECONDS, TimeUnit.SECONDS)
        Unit
    }

    override suspend fun forgetSyncProgress() = SyncStore.forgetProgress()

    override fun resetSyncCursors() = SyncStore.resetCursors()

    override fun closeSync() = SyncStore.close()

    override fun reopenSync(startOver: Boolean) = SyncStore.reopen(startOver)

    private companion object {
        const val CLOUD_CACHE_SECONDS = 10L
    }
}
