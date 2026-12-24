package at.msd.friehs_bicha.cdcsvparser.core

import android.content.Context
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.sync.SyncStore
import at.msd.friehs_bicha.cdcsvparser.util.AndroidPreferences
import at.msd.friehs_bicha.cdcsvparser.widget.MonthWidgetStore
import at.msd.friehs_bicha.cdcsvparser.widget.WidgetStore
import java.io.File

/** The app's own stores in a wipe: the legacy DB, the DataStore, the sync state, the widgets. */
class AndroidWipeHooks(private val context: Context) : WipeHooks {
    override suspend fun deleteLegacyDatabase() {
        App.deleteLegacyDatabase(context)
    }

    override suspend fun clearPreferences() = AndroidPreferences.clearAll(context)

    override suspend fun deleteSyncFiles(): Int =
        listOf(SyncStore.STATE_FILE, SyncStore.SECRET_FILE).count { File(context.filesDir, it).delete() }

    override suspend fun clearWidgets(): Int =
        listOf(WidgetStore.clear(context), MonthWidgetStore.clear(context)).count { it }

    override suspend fun forgetSyncProgress() = SyncStore.forgetProgress()
}
