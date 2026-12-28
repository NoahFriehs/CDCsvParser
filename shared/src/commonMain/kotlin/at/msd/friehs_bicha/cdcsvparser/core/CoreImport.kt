package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.PARSE_BUDGET_MS
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.errorCounter
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.importFailed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isCoreInitialized
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isRunning
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastDuplicateSkips
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastFailedLines
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastParseBudgetCut
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastParseUnprocessedRows
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.logFilePath
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.savePath
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.app.ImportComposition
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.FileUtil
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import kotlinx.io.files.Path
import kotlinx.io.IOException
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs

private const val TAG = "CoreService"

/**
 * A plain single import or a cloud restore REPLACES the live model:
 * the persisted combined-view selection and the duplicate-skip count
 * of the last combined run no longer describe what is loaded.
 * Runs on the cpp-core thread (like every model-replacing path).
 */
fun CoreService.replaceClearsCombinedState() {
    lastDuplicateSkips = 0L
    ImportPrefs.combinedSelection = emptyList()
    ImportPrefs.modelFiles = emptyList()
    JobOrigin.modelReplaced()
}

/**
 * Imports one history file INTO the model: the files [ImportComposition]
 * keeps stay, so a card export next to a crypto export shows both. [mode] =
 * the fallback type for a file neither its content nor the user decided.
 * False = refused or failed; the live model is the one from before.
 */
internal fun CoreService.handleFileImport(fileName: String, mode: Int): Boolean {
    if (refusedByUnfinishedCopy()) return false
    val dir = AppDirs.filesDir
    val model = ImportPrefs.modelFiles.filter { Path(dir, it).exists() }
    val types = (model + fileName).filterNot { it.startsWith(SYNC_FILE_PREFIX) }.associateWith { typeOfFile(it) }
    if (refuseUnreadable(model, fileName) { types[it] }) return false
    val files = ImportComposition.compose(model, fileName, { a, b -> types[a]?.let { it == types[b] } == true }) { name ->
        // Synced sources accumulate next to the user's own imports.
        if (name.startsWith(SYNC_FILE_PREFIX)) {
            ImportComposition.Part.BROKER
        } else {
            types[name]?.let { ImportComposition.partOf(it) }
        }
    }
    if (files.size < 2) return handleImport(null, fileName, mode)
    FileLog.i(TAG, "Import of $fileName keeps ${files.size - 1} other file(s): combined model")
    return parseCombinedSelection(files, mode)
}

/** The files from before a failed opening still wait to be put back, which would undo an import: true = said so, no import. */
internal fun CoreService.refusedByUnfinishedCopy(): Boolean {
    if (FullCopy.finishInterrupted()) return false
    importFailed(ImportProblem.CopyUnfinished)
    return true
}

/** Reports a model file no import can read any more; true = refuse, the live model stays. */
internal fun refuseUnreadable(model: List<String>, importing: String?, typeOfFile: (String) -> AppType?): Boolean {
    val lost = ImportComposition.unreadable(
        model.filterNot { it.startsWith(SYNC_FILE_PREFIX) }, importing, typeOfFile,
    ) ?: return false
    FileLog.w(TAG, "The model file $lost has no mapping any more; the import is refused, the model stays.")
    importFailed(ImportProblem.UnreadableModelFile(lost))
    return true
}

/** Replaces the model with one file (or raw [lines]); false = the live model is the one from before. */
fun CoreService.handleImport(lines: ArrayList<String>?, fileName: String?, mode: Int): Boolean {
    // Large CSVs (e.g. BlockPit exports) are passed by file name (the
    // file always exists in private app storage) and read here.
    val pendingFile = fileName
    FileLog.i(TAG, "Parsing import: ${pendingFile ?: "${lines?.size ?: 0} lines"}, mode $mode")
    val data = when {
        fileName != null -> {
            try {
                FileUtil.getFileContent(Path(AppDirs.filesDir, fileName))
            } catch (e: IOException) {
                FileLog.e(TAG, "Reading $fileName from storage failed: $e")
                errorCounter.post((errorCounter.value ?: 0) + 1)
                return false
            }
        }

        lines != null -> lines

        else -> {
            FileLog.e(TAG, "Initialization with data failed. Data is null.")
            return false
        }
    }
    val appTypeFromSettings = fileName?.let { ImportPrefs.fileType(it) }
        ?: AppType.safeFromOrdinal(mode)
    val appType = detectAppType(data, appTypeFromSettings, fileName)
    if (appType != appTypeFromSettings) {
        FileLog.i(TAG, "File content indicates $appType; using it instead of the selected type $appTypeFromSettings.")
    }
    if (appType == AppType.BlockPit && !isCoreInitialized) {
        FileLog.e(TAG, "BlockPit files can only be parsed with the C++ core.")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return false
    }
    if ((appType == AppType.Kraken || appType == AppType.Bitpanda) && !isCoreInitialized) {
        FileLog.e(TAG, "$appType files can only be parsed with the C++ core.")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return false
    }
    // The standard family is core-enforced: the Kotlin island's escape
    // parse is retired from the live paths, so a standard-family file
    // without an initialized core is a guarded refusal (the BlockPit /
    // Kraken twin - no partial parse, no empty model; the localized
    // parse-screen note rides the error counter).
    if ((appType == AppType.CdCsvParser || appType == AppType.Default) && !isCoreInitialized) {
        FileLog.e(TAG, "Standard files can only be parsed with the C++ core.")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return false
    }
    when (isCoreInitialized) {
        true -> {
            val coreMode = CoreModeMapper.toCoreMode(appType)
            if (coreMode == null) {
                FileLog.e(TAG, "AppType $appType is not supported by the C++ core.")
                errorCounter.post((errorCounter.value ?: 0) + 1)
                return false
            }
            keepStoredSheet()
            CoreFx.handCachedRates()
            val dataArray = coreInput(appType, fileName, data)
            if (initWithData(dataArray, coreMode, logFilePath, PARSE_BUDGET_MS)) {
                FileLog.d(TAG, "Initialization with data successful.")
                isRunning = true
                if (appType == AppType.Custom) MappedImport.committed(fileName)
                lastFailedLines = getFailedLines().coerceAtLeast(0)
                // Read right after the parse, still on the core thread:
                // the cut state is per-thread and must be consumed
                // before any other core work (same discipline as the
                // failed-line count above).
                lastParseBudgetCut = wasLastParseBudgetCut()
                lastParseUnprocessedRows = getLastParseUnprocessedRows().coerceAtLeast(0)
                if (lastParseBudgetCut) {
                    FileLog.w(TAG, "C++ core parse cut by the budget: $lastParseUnprocessedRows row(s) unprocessed.")
                    // Persist the cut for the history list marker: the
                    // note above only lives on the parse screen, the
                    // chip must survive leaving it. A file-name import
                    // has a name to mark; a data-array import (restore)
                    // has none and stays unmarked.
                    if (pendingFile != null) {
                        ImportPrefs.recordPartialImport(setOf(pendingFile))
                    }
                } else if (pendingFile != null) {
                    // This file completed: a same-name upload that was
                    // cut before is now whole, so its marker goes with
                    // the re-import (otherwise the chip would mark a
                    // complete file as partial).
                    ImportPrefs.clearPartialImport(setOf(pendingFile))
                }
                if (lastFailedLines > 0) {
                    FileLog.w(TAG, "C++ core skipped $lastFailedLines unparsable CSV line(s).")
                }
            } else {
                // The C++ side already logged the reason (e.g. "JNI
                // initWithData failed: Transactions is empty") to core.log.
                FileLog.w(TAG, "Initialization with data failed (${data.size} lines, mode $coreMode, type $appType).")
                errorCounter.post(errorCounter.value?.plus(1) ?: 1)
                return false
            }
            checkAndSetModes()
            // Persist the parsed C++ state for the next fast start
            // - this runs on the core thread (the host scope is
            // the cpp-core dispatcher). A failed save only degrades
            // future fast starts; the parse itself succeeded.
            if (!save(savePath)) {
                FileLog.w(TAG, "Saving the C++ state for fast start failed; the next fast start will fall back to the local model.")
            }
            replaceClearsCombinedState()
            ImportPrefs.modelFiles = listOfNotNull(pendingFile)
            followUpNativeFx()
        }

        false -> {
            // The C++ core is the only parse path: without the native
            // library nothing can be parsed - the guarded refusal. The
            // standard / BlockPit / Kraken families already refused
            // above; this arm catches what they do not (card types on a
            // broken install - never an uncaught throw).
            FileLog.e(TAG, "The C++ core is unavailable; the import cannot be parsed.")
            errorCounter.post((errorCounter.value ?: 0) + 1)
            return false
        }
    }

    provideDataToActivity()
    return true
}
