package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.PARSE_BUDGET_MS
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.errorCounter
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isCoreInitialized
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isRunning
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastParseBudgetCut
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastParseUnprocessedRows
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.logFilePath
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.savePath
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.AppTypePrefs
import at.msd.friehs_bicha.cdcsvparser.util.FileUtil
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.launch
import kotlinx.io.files.Path
import kotlinx.io.IOException
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.listFiles
import at.msd.friehs_bicha.cdcsvparser.util.length
import at.msd.friehs_bicha.cdcsvparser.util.lastModified
import at.msd.friehs_bicha.cdcsvparser.util.isFile
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs

private const val TAG = "CoreService"

/**
 * Loads the persisted core state (the fast-start leg-1 load, no CSV
 * re-parse) for a pass with no UI in this process. Checks the save
 * first: a failed init still installs an empty core, which a later
 * fast start in the same process would take as initialized.
 */
internal fun CoreService.loadFromSaveForBackground(): Boolean {
    // The worker's process: this job can run before the one that repairs at a normal start.
    if (!FullCopy.finishInterrupted()) return false
    if (!Path(savePath, "state").exists()) return false
    if (!init(logFilePath, savePath)) return false
    isRunning = true
    checkAndSetModes()
    FileLog.i(TAG, "Core loaded from its save for a background pass.")
    return true
}

/**
 * Loads the stored state into a core that is not live in this process,
 * so the balance sheet of the last session rides the import: an import
 * replaces wallets and transactions only, and its save would otherwise
 * write an empty sheet over the stored one. init() is a no-op on a live
 * core.
 */
internal fun CoreService.keepStoredSheet() {
    if (!isRunning && FullCopy.finishInterrupted() && Path(savePath, "state").exists() && init(logFilePath, savePath)) {
        FileLog.d(TAG, "Stored state loaded before the import; its balance sheet is kept.")
    }
}

/**
 * Initializes the Core
 */
internal fun CoreService.handleStartService() {
    when (isCoreInitialized) {
        true -> {
            val loaded = init(logFilePath, savePath)
            if (loaded) {
                // Fast start (C++ mode): init() loaded the persisted
                // C++ state - the wallet balances and the per-wallet
                // transaction lists, but NOT the applied
                // per-transaction ledger series, so the daily series
                // are still empty here. Post the loaded state from the
                // core first (cash-priced from the cache, no series),
                // then re-parse the last imported CSV in the background
                // and re-post from the C++ core: the daily series and
                // the chart appear when the rebuild finishes (a few
                // seconds for normal exports). Both posts queue on the
                // single cpp-core thread, so the order is guaranteed.
                FileLog.d(TAG, "Initialization successful.")
                isRunning = true
                // The scope flags follow the loaded rows: without a CSV to
                // rebuild from nothing else would set them (the Overview
                // then showed a crypto model as card-only spending).
                checkAndSetModes()
                provideDataToActivity()
            } else {
                // A damaged save: its rows come back from the files, and the
                // balance sheet the core could still read is kept.
                FileLog.w(TAG, "No readable saved rows; rebuilding them from the model's files.")
            }
            // Obsolete once an import landed in between: it read the files itself.
            rebuildModel(savedModel = loaded, atStart = true)
        }

        false -> {
            // The C++ core is the only parse and provide path: without
            // the native library no model can be served.
            FileLog.e(TAG, "The C++ core is unavailable; fast start needs it.")
            errorCounter.post((errorCounter.value ?: 0) + 1)
        }
    }
}

/** A rebuild that lost rows gives way to the save it started from (core thread). */
internal fun CoreService.backToSavedModel() {
    if (LocalData.keeps) {
        FileLog.w(TAG, "The rebuild read less than the saved model holds; the saved one stays.")
        load(savePath)
        lastParseBudgetCut = false
        lastParseUnprocessedRows = 0
    } else {
        // Nothing is stored: a load would empty the only copy, entries included.
        FileLog.w(TAG, "The rebuild read less than before and no save holds the rest; what was read stays.")
    }
    checkAndSetModes()
    provideDataToActivity()
}

/**
 * The newest CSV in private storage (the last uploaded /
 * imported file - the history dialog lists exactly these). The fast-
 * start C++ rebuild reparses it, because the persisted C++ state
 * restores the transaction lists but not the applied
 * per-transaction ledger series behind the daily chart.
 */
internal fun CoreService.latestImportedCsv(): Path? =
    AppDirs.filesDir.listFiles()?.filter { f -> f.isFile && f.name.endsWith(".csv") }
        ?.filterNot { it.length() == 0L }
        ?.maxByOrNull { it.lastModified() }

/** The model's recorded files that still exist (core thread, or for a mere look). */
internal fun modelFilesOnDisk(): List<String> = ImportPrefs.modelFiles.filter { Path(AppDirs.filesDir, it).exists() }

/**
 * Queues a second read of the model's files, ALL of them: the newest alone
 * would drop the other part (card vs crypto). Which files those are is read
 * when the job runs. [savedModel] = the save holds the whole model, sheet
 * included. [atStart] = the rebuild of a start: an import that landed since
 * makes it obsolete, and a start with nothing to read has to say so.
 */
internal fun CoreService.rebuildModel(savedModel: Boolean = true, atStart: Boolean = false) {
    val origin = JobOrigin.now()
    launchUnlessWiped {
        if (atStart && origin.modelChanged) {
            FileLog.i(TAG, "Fast start (C++): an import landed before the rebuild; its model stays.")
            return@launchUnlessWiped
        }
        if (refusedByUnfinishedCopy()) return@launchUnlessWiped
        val files = modelFilesOnDisk()
        // Without one of its files the rebuild is a smaller model than the save.
        val missing = ImportPrefs.modelFiles - files.toSet()
        if (savedModel && files.isNotEmpty() && missing.isNotEmpty()) {
            FileLog.w(TAG, "${missing.size} file(s) of the model are gone; the saved model stays.")
            if (atStart) {
                CoreService.importFailed(ImportProblem.NotReadAgain(missing.first()))
                followUpNativeFx()
            }
            return@launchUnlessWiped
        }
        // The newest CSV only stands in when no record exists: a
        // model from no file (a cloud restore) or from a deleted file
        // must not be replaced by an unrelated history file.
        val csvFile = files.singleOrNull()?.let { Path(AppDirs.filesDir, it) }
            ?: if (!atStart || ImportPrefs.hasModelFilesRecord) null else latestImportedCsv()
        when {
            files.size >= 2 -> parseCombinedSelection(files, AppTypePrefs.selectedType.ordinal, savedModel)
            csvFile != null -> rebuildCppStateFrom(csvFile, savedModel)
            !atStart -> Unit
            savedModel -> {
                FileLog.w(TAG, "Fast start (C++): no imported CSV to rebuild from; showing the loaded values only.")
                followUpNativeFx()
            }
            else -> {
                FileLog.w(TAG, "No saved C++ state and no file; fast start has no values to show.")
                errorCounter.post((errorCounter.value ?: 0) + 1)
            }
        }
    }
}

/**
 * Reparses [csvFile] into the C++ core (core thread), persists the resulting state and re-posts
 * the overview from the C++ core: the daily chart rows only exist
 * after this re-parse. Any failure keeps the previously posted
 * leg-1 values (the loaded state) in place - nothing is zeroed.
 * [savedModel] = the save holds the whole model, sheet included: a parse
 * that was cut gives way to it, and an own export's sheet section (as old as
 * the file) stays out.
 */
private fun CoreService.rebuildCppStateFrom(csvFile: Path, savedModel: Boolean) {
    // Without a readable save nothing is on screen: the failure is the answer.
    fun failed() {
        if (!savedModel) errorCounter.post((errorCounter.value ?: 0) + 1)
    }
    val data = try {
        FileUtil.getFileContent(csvFile)
    } catch (e: IOException) {
        FileLog.e(TAG, "Fast-start rebuild: reading ${csvFile.name} failed: $e")
        failed()
        return
    }
    // Same header resolution as a single import: a distinctive header
    // decides; for the shared CDC/card header the first data line
    // decides (the plain sniffer is deliberately non-decisive for it,
    // and the saved-model fast start must still re-parse the standard
    // family, whose summary cards read the core post).
    val appTypeFromSettings = ImportPrefs.fileType(csvFile.name)
        ?: AppTypePrefs.selectedType
    val appType = detectAppType(data, appTypeFromSettings, csvFile.name)
    val coreMode = CoreModeMapper.toCoreMode(appType)
    if (coreMode == null) {
        FileLog.w(TAG, "Fast-start rebuild: $appType unsupported by the C++ core, keeping the local values.")
        failed()
        return
    }
    CoreFx.handCachedRates()
    val dataArray = coreInput(appType, csvFile.name, data, withSheet = !savedModel)
    if (initWithData(dataArray, coreMode, logFilePath, PARSE_BUDGET_MS)) {
        // Consume the cut state of THIS re-parse: the fast-start leg
        // re-derives everything from the CSV, so the note must
        // describe this parse, not the pre-restart import.
        lastParseBudgetCut = wasLastParseBudgetCut()
        lastParseUnprocessedRows = getLastParseUnprocessedRows().coerceAtLeast(0)
        if (lastParseBudgetCut) {
            FileLog.w(TAG, "Fast-start rebuild cut by the budget: $lastParseUnprocessedRows row(s) unprocessed.")
            if (savedModel) {
                backToSavedModel()
                return
            }
        }
        isRunning = true
        checkAndSetModes()
        if (!save(savePath)) {
            FileLog.w(TAG, "Saving the rebuilt C++ state failed.")
        }
        // The model now comes from this file: record it (an install from
        // before the record kept none, and the files list marks "In use"
        // from it).
        ImportPrefs.modelFiles = listOf(csvFile.name)
        FileLog.d(TAG, "Fast start (C++): background rebuild finished; re-posting from the C++ core.")
        provideDataToActivity()
        followUpNativeFx()
    } else {
        FileLog.w(TAG, "Fast start (C++): background rebuild failed, keeping the posted leg-1 values.")
        failed()
    }
}

private val damagedRebuildQueued = atomic(false)

/**
 * The saved rows cannot be read and the start did not rebuild (fast start
 * off): they come back from the model's files. Asked for by every reader until
 * the model is live, queued once. No recorded file = nothing was imported.
 */
internal fun CoreService.rebuildDamagedSave() {
    if (modelFilesOnDisk().isEmpty() || !damagedRebuildQueued.compareAndSet(false, true)) return
    FileLog.w(TAG, "No readable saved rows; rebuilding them from the model's files.")
    rebuildModel(savedModel = false)
    scope.launch { damagedRebuildQueued.value = false }
}
