package at.msd.friehs_bicha.cdcsvparser.sync

import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.core.orBusy
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.core.CoreModeMapper
import at.msd.friehs_bicha.cdcsvparser.core.CloudBackup
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.JobOrigin
import at.msd.friehs_bicha.cdcsvparser.core.cloudSignedIn
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException

/**
 * Syncs the connected sources (the settings' "Sync now" and every worker
 * tick): each source fetches on the calling (IO) thread, then each history
 * file that gained rows is imported into the model on the cpp-core thread.
 * A failing source never stops the others; its error stays on its row.
 */
object SyncRunner {
    private const val TAG = "SyncRunner"

    private val _running = MutableStateFlow<List<String>>(emptyList())

    /** The ids of the sources a sync runs or waits for, whoever started it (an id twice = two syncs). */
    val running: StateFlow<List<String>> = _running.asStateFlow()

    /** Syncs [only] (an id) or every source; returns the rows added. */
    fun syncAll(only: String? = null): Int {
        // Its rows live in stored files: nothing to add them to.
        if (!LocalData.keeps) return 0
        // Before the first read: a wipe during the sync drops all it brings.
        val origin = JobOrigin.now()
        val ids = SyncStore.sources().map { it.id }.filter { only == null || it == only }
        _running.update { it + ids }
        val left = ids.toMutableList()
        fun done(id: String) {
            if (left.remove(id)) _running.update { it - id }
        }
        return try {
            syncEach(ids, origin, ::done)
        } finally {
            ids.forEach(::done)
        }
    }

    @Synchronized
    private fun syncEach(ids: List<String>, origin: JobOrigin, done: (String) -> Unit): Int {
        var total = 0
        for (id in ids) {
            // Read now: a sync before this one moved its cursor, or it is gone.
            val source = SyncStore.sources().firstOrNull { it.id == id } ?: continue
            val result = runCatching { syncOne(source) }.getOrElse {
                // Its files belong to an opened copy (or are gone): neither to be written nor deleted here.
                if (it is SyncStore.ReplacedException) null else Outcome(0, if (it is IOException) "network" else it.javaClass.simpleName)
            }
            if (result == null) {
                FileLog.i(TAG, "Sync: the history files were replaced, the sync of ${source.kind} ended")
                continue
            }
            if (origin.wiped || SyncStore.sources().none { it.id == source.id }) {
                // Removed or wiped while it synced (the worker's pass): what it wrote must not come back.
                SyncStore.deleteFiles(source)
                continue
            }
            SyncStore.update(id) {
                it.copy(lastSyncMs = System.currentTimeMillis(), lastAdded = result.added, error = result.error, partial = result.partial)
            }
            for (file in SyncStore.sources().firstOrNull { it.id == id }?.toImport.orEmpty()) {
                val type = typeOf(source.kind)
                ImportPrefs.setFileType(file, type)
                val mode = importModeOf(source.kind) ?: continue
                // A busy core (a long import) must not fail the whole sync: the import is
                // queued behind the long one. The file stays marked until an import is
                // known to have read it, so a process that ends first loses nothing.
                val imported = orBusy { CoreService.importFileBlocking(file, mode, origin) { SyncStore.isCurrent(source) } }
                if (imported == true) SyncStore.update(id) { it.copy(toImport = it.toImport - file) }
                if (imported == null && !origin.wiped && SyncStore.isCurrent(source)) {
                    FileLog.w(TAG, "Sync: core busy, $file import queued")
                    CoreService.importFile(file, mode)
                }
                if (imported != false && cloudSignedIn()) CloudBackup.changedHere()
            }
            total += result.added
            done(id)
        }
        if (total > 0) FileLog.i(TAG, "Sync: $total new row(s)")
        return total
    }

    private data class Outcome(val added: Int, val error: String?, val partial: String? = null)

    private fun syncOne(source: SyncStore.Source): Outcome = when (source.kind) {
        SyncStore.Kind.KRAKEN -> KrakenSync.sync(source).let { Outcome(it.added, it.error, it.partial) }
        else -> ChainSync.sync(source).let { Outcome(it.added, it.error, it.partial) }
    }

    /**
     * The mode a source's history file is imported with: the AppType
     * ordinal the import entry points read (not the core's mode number);
     * null = the core cannot read the type.
     */
    internal fun importModeOf(kind: SyncStore.Kind): Int? =
        typeOf(kind).takeIf { CoreModeMapper.toCoreMode(it) != null }?.ordinal

    /** The import type of a source's history files. */
    fun typeOf(kind: SyncStore.Kind): AppType = when (kind) {
        SyncStore.Kind.KRAKEN -> AppType.Kraken
        else -> AppType.Custom
    }
}
