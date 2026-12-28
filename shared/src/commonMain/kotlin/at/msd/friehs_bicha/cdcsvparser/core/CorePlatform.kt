package at.msd.friehs_bicha.cdcsvparser.core

import kotlin.concurrent.Volatile

/** The cloud backup of the model. */
interface CloudSync {
    /**
     * Replaces the model with the signed-in user's cloud document; false =
     * the model is the one from before. [onArrived] is called once the
     * document is there, before the model changes.
     */
    suspend fun load(service: CoreService, onArrived: () -> Unit): Boolean

    /**
     * Uploads the model to the signed-in user's cloud document; [replace] =
     * also over a backup this device never loaded.
     */
    suspend fun save(service: CoreService, replace: Boolean): CloudSaveResult
}

/** The stores of a wipe that the platform app owns. */
interface WipeHooks {
    suspend fun deleteLegacyDatabase()

    /** The preference store and its legacy copy (the secrets are wiped separately); true when both are empty. */
    suspend fun clearPreferences(): Boolean

    /** The connected sources' state; true when no file is left. */
    suspend fun deleteSyncFiles(): Boolean

    /** The home-screen widget snapshots; true when none is left. */
    suspend fun clearWidgets(): Boolean

    /** What the cloud service keeps on this device (the document's copy, a queued upload). */
    suspend fun clearCloudCache() = Unit

    /** The connected sources start over: their fetched rows are gone from this device. */
    suspend fun forgetSyncProgress() = Unit

    /** Every source fetches from the beginning next time; what it still has to import stays noted. */
    fun resetSyncCursors() = Unit

    /** Other files take the place of the synced ones: a sync that runs ends and writes nothing more, until [reopenSync]. */
    fun closeSync() = Unit

    /** Syncs may run again; [startOver] = the files are other ones: every source fetches from the beginning. */
    fun reopenSync(startOver: Boolean) = Unit
}

/** The app's cloud backup, set at start; null = none on this platform. */
@Volatile
var cloudSync: CloudSync? = null

/** Set at start; null = the platform keeps no such stores. */
@Volatile
var wipeHooks: WipeHooks? = null

/** Names of the files the connected sources write next to the user's imports. */
const val SYNC_FILE_PREFIX = "sync-"
