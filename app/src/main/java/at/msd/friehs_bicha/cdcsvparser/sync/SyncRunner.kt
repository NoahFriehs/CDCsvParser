package at.msd.friehs_bicha.cdcsvparser.sync

import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.core.orBusy
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.core.CoreModeMapper
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import java.io.IOException

/**
 * Syncs the connected sources (the settings' "Sync now" and every worker
 * tick): each source fetches on the calling (IO) thread, then each history
 * file that gained rows is imported into the model on the cpp-core thread.
 * A failing source never stops the others; its error stays on its row.
 */
object SyncRunner {
    private const val TAG = "SyncRunner"

    /** Syncs [only] (an id) or every source; returns the rows added. */
    @Synchronized
    fun syncAll(only: String? = null): Int {
        // Its rows live in stored files: nothing to add them to.
        if (!LocalData.keeps) return 0
        var total = 0
        for (source in SyncStore.sources().filter { only == null || it.id == only }) {
            val result = runCatching { syncOne(source) }
                .getOrElse { Outcome(0, emptyList(), if (it is IOException) "network" else it.javaClass.simpleName) }
            if (SyncStore.sources().none { it.id == source.id }) {
                // Removed while it synced (the worker's pass): what it wrote must not come back.
                SyncStore.deleteFiles(source)
                continue
            }
            SyncStore.update(source.id) {
                it.copy(lastSyncMs = System.currentTimeMillis(), lastAdded = result.added, error = result.error, partial = result.partial)
            }
            for (file in result.changedFiles) {
                val type = typeOf(source.kind)
                ImportPrefs.setFileType(file, type)
                val mode = importModeOf(source.kind) ?: continue
                // A busy core (a long import) must not fail the whole sync. The file is
                // stored and the cursor moved on, so the import is queued behind the
                // long one: no later sync would bring it back.
                orBusy { CoreService.importFileBlocking(file, mode) } ?: run {
                    FileLog.w(TAG, "Sync: core busy, $file import queued")
                    CoreService.importFile(file, mode)
                }
            }
            total += result.added
        }
        if (total > 0) FileLog.i(TAG, "Sync: $total new row(s)")
        return total
    }

    private data class Outcome(val added: Int, val changedFiles: List<String>, val error: String?, val partial: String? = null)

    private fun syncOne(source: SyncStore.Source): Outcome = when (source.kind) {
        SyncStore.Kind.KRAKEN -> KrakenSync.sync(source).let { Outcome(it.added, it.changedFiles, it.error) }
        else -> ChainSync.sync(source).let { Outcome(it.added, it.changedFiles, it.error, it.partial) }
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
