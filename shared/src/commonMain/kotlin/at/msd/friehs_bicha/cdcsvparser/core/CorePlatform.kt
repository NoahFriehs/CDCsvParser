package at.msd.friehs_bicha.cdcsvparser.core

import kotlin.concurrent.Volatile

/** The cloud backup of the model. */
interface CloudSync {
    /** Replaces the model with the signed-in user's cloud document; false = the model is the one from before. */
    suspend fun load(service: CoreService): Boolean

    /**
     * Uploads the model to the signed-in user's cloud document; [replace] =
     * also over a backup this device never loaded.
     */
    suspend fun save(service: CoreService, replace: Boolean): CloudSaveResult
}

/** The stores of a wipe that the platform app owns. */
interface WipeHooks {
    suspend fun deleteLegacyDatabase()

    /** The preference store and its legacy copy (the secrets are wiped separately). */
    suspend fun clearPreferences()

    /** The connected sources' state; how many files were deleted. */
    suspend fun deleteSyncFiles(): Int

    /** The home-screen widget snapshots; how many were deleted. */
    suspend fun clearWidgets(): Int

    /** What the cloud service keeps on this device (the document's copy, a queued upload). */
    suspend fun clearCloudCache() = Unit

    /** The connected sources start over: their fetched rows are gone from this device. */
    suspend fun forgetSyncProgress() = Unit
}

/** The app's cloud backup, set at start; null = none on this platform. */
@Volatile
var cloudSync: CloudSync? = null

/** Set at start; null = the platform keeps no such stores. */
@Volatile
var wipeHooks: WipeHooks? = null

/** Names of the files the connected sources write next to the user's imports. */
const val SYNC_FILE_PREFIX = "sync-"
