package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.PARSE_BUDGET_MS
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.errorCounter
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isCoreInitialized
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isRunning
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastDuplicateSkips
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastFailedLines
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastParseBudgetCut
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastParseUnprocessedRows
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.logFilePath
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.savePath
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.app.ImportComposition
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.sync.SyncStore
import at.msd.friehs_bicha.cdcsvparser.util.FileUtil
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import com.google.firebase.Firebase
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException


private const val TAG = "CoreService"

/**
 * Lines a PDF's text may need before it names its bank: a flatex trade
 * confirmation's text starts with the page footer and the letterhead.
 */
private const val PDF_HEAD_LINES = 200

/**
 * A plain single import or a cloud restore REPLACES the live model:
 * the persisted combined-view selection and the duplicate-skip count
 * of the last combined run no longer describe what is loaded.
 * Runs on the cpp-core thread (like every model-replacing path).
 */
internal fun CoreService.replaceClearsCombinedState() {
    lastDuplicateSkips = 0L
    PreferenceHelper.setCombinedSelection(App.instance, emptyList())
    PreferenceHelper.setModelFiles(App.instance, emptyList())
}

/**
 * The type of a history file: what its content says (the core reads the
 * header), else what the user picked for it at upload; null = neither.
 */
internal fun CoreService.typeOfFile(fileName: String): AppType? {
    val head = try {
        File(App.instance.filesDir, fileName).useLines { lines -> lines.take(PDF_HEAD_LINES).toList() }
    } catch (e: IOException) {
        return null
    }
    return detectedType(head) ?: PreferenceHelper.getFileType(App.instance, fileName)
        ?: if (isCoreInitialized) MappedImport.typeOf(fileName, head.take(MappedImport.HEAD_LINES)) else null
}

/** The type the content decides (header + first data row); null = undecided. */
internal fun CoreService.detectedType(data: List<String>): AppType? {
    if (!isCoreInitialized) return null
    val head = listOfNotNull(
        data.firstOrNull(),
        data.asSequence().drop(1).firstOrNull { it.isNotBlank() },
    )
    CoreModeMapper.fromCoreMode(detectMode(head.toTypedArray()))?.let { return it }
    // Only the flatex note is read from deeper lines: every other format
    // keeps its header-only detection.
    return CoreModeMapper.fromCoreMode(detectMode(data.take(PDF_HEAD_LINES).toTypedArray()))
        .takeIf { it == AppType.Flatex }
}

/**
 * Imports one history file INTO the model: the files [ImportComposition]
 * keeps stay, so a card export next to a crypto export shows both. [mode] =
 * the fallback type for a file neither its content nor the user decided.
 */
internal fun CoreService.handleFileImport(fileName: String, mode: Int) {
    val dir = App.instance.filesDir
    val model = PreferenceHelper.getModelFiles(App.instance).filter { File(dir, it).exists() }
    val files = ImportComposition.compose(model, fileName, { a, b -> typeOfFile(a)?.let { it == typeOfFile(b) } == true }) { name ->
        // Synced sources accumulate next to the user's own imports.
        if (name.startsWith(SyncStore.FILE_PREFIX)) {
            ImportComposition.Part.BROKER
        } else {
            typeOfFile(name)?.let { ImportComposition.partOf(it) }
        }
    }
    if (files.size >= 2) {
        FileLog.i(TAG, "Import of $fileName keeps ${files.size - 1} other file(s): combined model")
        parseCombinedSelection(files, mode)
    } else {
        handleImport(null, fileName, mode)
    }
}

/**
 * Loads the data from Firebase
 */
internal fun CoreService.handleImport(lines: ArrayList<String>?, fileName: String?, mode: Int) {
    // Large CSVs (e.g. BlockPit exports) are passed by file name (the
    // file always exists in private app storage) and read here.
    val pendingFile = fileName
    FileLog.i(TAG, "Parsing import: ${pendingFile ?: "${lines?.size ?: 0} lines"}, mode $mode")
    val data = when {
        fileName != null -> {
            try {
                FileUtil.getFileContent(File(App.instance.filesDir, fileName))
            } catch (e: IOException) {
                FileLog.e(TAG, "Reading $fileName from storage failed: $e")
                errorCounter.post((errorCounter.value ?: 0) + 1)
                return
            }
        }

        lines != null -> lines

        else -> {
            FileLog.e(TAG, "Initialization with data failed. Data is null.")
            return
        }
    }
    val appTypeFromSettings = fileName?.let { PreferenceHelper.getFileType(App.instance, it) }
        ?: AppType.safeFromOrdinal(mode)
    val appType = detectAppType(data, appTypeFromSettings, fileName)
    if (appType != appTypeFromSettings) {
        FileLog.i(TAG, "File content indicates $appType; using it instead of the selected type $appTypeFromSettings.")
    }
    if (appType == AppType.BlockPit && !isCoreInitialized) {
        FileLog.e(TAG, "BlockPit files can only be parsed with the C++ core.")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return
    }
    if (appType == AppType.Kraken && !isCoreInitialized) {
        FileLog.e(TAG, "Kraken files can only be parsed with the C++ core.")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return
    }
    // The standard family is core-enforced: the Kotlin island's escape
    // parse is retired from the live paths, so a standard-family file
    // without an initialized core is a guarded refusal (the BlockPit /
    // Kraken twin - no partial parse, no empty model; the localized
    // parse-screen note rides the error counter).
    if ((appType == AppType.CdCsvParser || appType == AppType.Default) && !isCoreInitialized) {
        FileLog.e(TAG, "Standard files can only be parsed with the C++ core.")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return
    }
    when (isCoreInitialized) {
        true -> {
            val coreMode = CoreModeMapper.toCoreMode(appType)
            if (coreMode == null) {
                FileLog.e(TAG, "AppType $appType is not supported by the C++ core.")
                errorCounter.post((errorCounter.value ?: 0) + 1)
                return
            }
            keepStoredSheet()
            CoreFx.handCachedRates()
            val dataArray = coreInput(appType, fileName, data)
            if (initWithData(dataArray, dataArray.size, coreMode, logFilePath, PARSE_BUDGET_MS)) {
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
                        PreferenceHelper.recordPartialImport(App.instance, setOf(pendingFile))
                    }
                } else if (pendingFile != null) {
                    // This file completed: a same-name upload that was
                    // cut before is now whole, so its marker goes with
                    // the re-import (otherwise the chip would mark a
                    // complete file as partial).
                    PreferenceHelper.clearPartialImport(App.instance, setOf(pendingFile))
                }
                if (lastFailedLines > 0) {
                    FileLog.w(TAG, "C++ core skipped $lastFailedLines unparsable CSV line(s).")
                }
            } else {
                // The C++ side already logged the reason (e.g. "JNI
                // initWithData failed: Transactions is empty") to core.log.
                FileLog.w(TAG, "Initialization with data failed (${data.size} lines, mode $coreMode, type $appType).")
                errorCounter.post(errorCounter.value?.plus(1) ?: 1)
                return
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
            PreferenceHelper.setModelFiles(App.instance, listOfNotNull(pendingFile))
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
        }
    }

    provideDataToActivity()

}

/**
 * Resolves the AppType a file's content asks for: the core reads the header
 * (and, for the header Crypto.com shares between its crypto and card
 * exports, the first data row), independent of the possibly stale type
 * selected in the settings. Undecided content: the settings decide.
 */
internal fun CoreService.detectAppType(
    data: List<String>,
    appTypeFromSettings: AppType,
    fileName: String? = null,
): AppType {
    if (!isCoreInitialized) return appTypeFromSettings
    return detectedType(data)
        ?: MappedImport.typeOf(fileName, data.take(MappedImport.HEAD_LINES))
        ?: appTypeFromSettings
}

/** The lines the core gets for [appType]: a mapped file leads with its profile line. */
internal fun coreInput(appType: AppType, fileName: String?, data: List<String>): Array<String> =
    if (appType == AppType.Custom) MappedImport.input(fileName, data) else data.toTypedArray()

/**
 * Checks which modes are available and sets the variables accordingly (cpp)
 */
/**
 * Loads the persisted core state (the fast-start leg-1 load, no CSV
 * re-parse) for a pass with no UI in this process. Checks the save
 * first: a failed init still installs an empty core, which a later
 * fast start in the same process would take as initialized.
 */
internal fun CoreService.loadFromSaveForBackground(): Boolean {
    if (!File(savePath, "state").exists()) return false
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
    if (!isRunning && File(savePath, "state").exists() && init(logFilePath, savePath)) {
        FileLog.d(TAG, "Stored state loaded before the import; its balance sheet is kept.")
    }
}

/**
 * Initializes the Core
 */
internal fun CoreService.handleStartService() {
    when (isCoreInitialized) {
        true -> {
            if (init(logFilePath, savePath)) {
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
                // A combined model rebuilds from ALL its files: the newest
                // file alone would drop the other part (card vs crypto).
                val dir = App.instance.filesDir
                val modelFiles = PreferenceHelper.getModelFiles(App.instance).filter { File(dir, it).exists() }
                // The newest CSV only stands in when no record exists: a
                // model from no file (a cloud restore) or from a deleted file
                // must not be replaced by an unrelated history file.
                val csvFile = modelFiles.singleOrNull()?.let { File(dir, it) }
                    ?: if (PreferenceHelper.hasModelFilesRecord(App.instance)) null else latestImportedCsv()
                when {
                    modelFiles.size >= 2 -> scope.launch {
                        parseCombinedSelection(modelFiles, PreferenceHelper.getSelectedType(App.instance).ordinal)
                        FileLog.d(TAG, "Fast start (C++): background rebuild finished; re-posting from the C++ core.")
                    }
                    csvFile == null -> {
                        FileLog.w(TAG, "Fast start (C++): no imported CSV to rebuild from; showing the loaded values only.")
                        followUpNativeFx()
                    }
                    else -> rebuildCppStateFrom(csvFile)
                }
            } else {
                // No usable saved C++ state (a first fast start before
                // any parse save, or a corrupt save): nothing to show -
                // re-importing the last CSV rebuilds the state.
                FileLog.w(TAG, "No saved C++ state; fast start has no values to show.")
                errorCounter.post((errorCounter.value ?: 0) + 1)
            }
        }

        false -> {
            // The C++ core is the only parse and provide path: without
            // the native library no model can be served.
            FileLog.e(TAG, "The C++ core is unavailable; fast start needs it.")
            errorCounter.post((errorCounter.value ?: 0) + 1)
        }
    }
}

/**
 * The newest CSV in private storage (the last uploaded /
 * imported file - the history dialog lists exactly these). The fast-
 * start C++ rebuild reparses it, because the persisted C++ state
 * restores the transaction lists but not the applied
 * per-transaction ledger series behind the daily chart.
 */
internal fun CoreService.latestImportedCsv(): File? =
    App.instance.filesDir.listFiles { f -> f.isFile && f.name.endsWith(".csv") }
        ?.filterNot { it.length() == 0L }
        ?.maxByOrNull { it.lastModified() }

/**
 * Reparses [csvFile] into the C++ core (background rebuild
 * behind the fast start), persists the resulting state and re-posts
 * the overview from the C++ core: the daily chart rows only exist
 * after this re-parse. Any failure keeps the previously posted
 * leg-1 values (the loaded state) in place - nothing is zeroed.
 */
internal fun CoreService.rebuildCppStateFrom(csvFile: File) {
    scope.launch {
        val data = try {
            FileUtil.getFileContent(csvFile)
        } catch (e: IOException) {
            FileLog.e(TAG, "Fast-start rebuild: reading ${csvFile.name} failed: $e")
            return@launch
        }
        // Same header resolution as a single import: a distinctive header
        // decides; for the shared CDC/card header the first data line
        // decides (the plain sniffer is deliberately non-decisive for it,
        // and the saved-model fast start must still re-parse the standard
        // family, whose summary cards read the core post).
        val appTypeFromSettings = PreferenceHelper.getFileType(App.instance, csvFile.name)
            ?: PreferenceHelper.getSelectedType(App.instance)
        val appType = detectAppType(data, appTypeFromSettings, csvFile.name)
        val coreMode = CoreModeMapper.toCoreMode(appType)
        if (coreMode == null) {
            FileLog.w(TAG, "Fast-start rebuild: $appType unsupported by the C++ core, keeping the local values.")
            return@launch
        }
        CoreFx.handCachedRates()
        val dataArray = coreInput(appType, csvFile.name, data)
        if (initWithData(dataArray, dataArray.size, coreMode, logFilePath, PARSE_BUDGET_MS)) {
            // Consume the cut state of THIS re-parse: the fast-start leg
            // re-derives everything from the CSV, so the note must
            // describe this parse, not the pre-restart import.
            lastParseBudgetCut = wasLastParseBudgetCut()
            lastParseUnprocessedRows = getLastParseUnprocessedRows().coerceAtLeast(0)
            if (lastParseBudgetCut) {
                FileLog.w(TAG, "Fast-start rebuild cut by the budget: $lastParseUnprocessedRows row(s) unprocessed.")
            }
            checkAndSetModes()
            if (!save(savePath)) {
                FileLog.w(TAG, "Saving the rebuilt C++ state failed.")
            }
            // The model now comes from this file: record it (an install from
            // before the record kept none, and the files list marks "In use"
            // from it).
            PreferenceHelper.setModelFiles(App.instance, listOf(csvFile.name))
            FileLog.d(TAG, "Fast start (C++): background rebuild finished; re-posting from the C++ core.")
            provideDataToActivity()
            followUpNativeFx()
        } else {
            FileLog.w(TAG, "Fast start (C++): background rebuild failed, keeping the posted leg-1 values.")
        }
    }
}

/**
 * Combined import of a multi-file selection (the union view): file 1
 * goes through the normal init path (REPLACE, the C++ side), files
 * 2..N are appended to the live core - the core skips and COUNTS
 * rows that are exact-tuple duplicates of rows already present (date,
 * description, amount, currency), so overlapping selections never
 * double-account. Each file's parse mode is detected from its content
 * as for a single import, so a mixed card + crypto selection lands in
 * the right buckets.
 *
 * Runs on the cpp-core thread. A file whose type the core cannot
 * parse (or that yields zero rows) is counted in the error counter
 * and the remaining files still land; a first-file failure aborts the
 * whole selection (without an init there is nothing to append). The
 * failed-line counts are accumulated per file, the duplicate count is
 * read once at the end (the manager is fresh after the init). On
 * success the normal post-parse post (prices + feeds) happens
 * exactly ONCE over the union.
 *
 * [fileNames] are file names in [filesDir] (the history entries' stable
 * names); [settingsMode] is the AppType ordinal the settings currently
 * carry - the fallback for files without a distinctive header, exactly
 * as for a single import.
 */
internal fun CoreService.parseCombinedSelection(fileNames: List<String>, settingsMode: Int) {
    if (!isCoreInitialized) {
        FileLog.w(TAG, "Combined selection needs the C++ core path; refusing ${fileNames.size} file(s).")
        errorCounter.post(errorCounter.value?.plus(1) ?: 1)
        return
    }
    if (fileNames.size < 2) {
        FileLog.w(TAG, "Combined selection needs at least 2 files, got ${fileNames.size}.")
        return
    }
    FileLog.i(TAG, "Parsing combined selection: ${fileNames.size} file(s) -> one union model")
    val appTypeFromSettings = AppType.safeFromOrdinal(settingsMode)

    val contents = ArrayList<List<String>>(fileNames.size)
    for (name in fileNames) {
        val data = try {
            FileUtil.getFileContent(File(App.instance.filesDir, name))
        } catch (e: IOException) {
            FileLog.e(TAG, "Combined selection: reading $name from storage failed: $e")
            errorCounter.post(errorCounter.value?.plus(1) ?: 1)
            return
        }
        contents.add(data)
    }

    // File 1: the normal init path (REPLACE semantics).
    fun fallbackFor(name: String) = PreferenceHelper.getFileType(App.instance, name) ?: appTypeFromSettings
    val firstType = detectAppType(contents[0], fallbackFor(fileNames[0]), fileNames[0])
    val firstMode = CoreModeMapper.toCoreMode(firstType)
    if (firstMode == null) {
        FileLog.e(TAG, "Combined selection: the first file has no supported core mode.")
        errorCounter.post(errorCounter.value?.plus(1) ?: 1)
        return
    }
    keepStoredSheet()
    CoreFx.handCachedRates()
    val firstArray = coreInput(firstType, fileNames[0], contents[0])
    if (!initWithData(firstArray, firstArray.size, firstMode, logFilePath, PARSE_BUDGET_MS)) {
        FileLog.w(TAG, "Combined selection: initialization with the first file failed; aborting.")
        errorCounter.post(errorCounter.value?.plus(1) ?: 1)
        return
    }
    if (firstType == AppType.Custom) MappedImport.committed(fileNames[0])
    var totalFailedLines = getFailedLines().coerceAtLeast(0)
    // Per-file budget units: every entry point gets the full budget, so
    // more than one file of the selection can be cut - accumulate. The
    // CUT NAMES feed the history marker: the chip is per file, and a
    // combined cut can hit any subset of the selection.
    var cutAny = wasLastParseBudgetCut()
    var totalUnprocessed =
        if (cutAny) getLastParseUnprocessedRows().coerceAtLeast(0) else 0
    val cutFileNames = mutableSetOf<String>()
    if (cutAny) cutFileNames += fileNames[0]
    // Every file that actually parsed (replace or append): the ones
    // of these that were NOT cut are whole in the model now, so any
    // earlier same-name marker is obsolete after this selection.
    val parsedFileNames = mutableSetOf(fileNames[0])

    // Files 2..N: the dedup append. The TM carries each file's own
    // failed-line count after the call, so accumulate per success.
    var skippedFiles = 0
    for (i in 1 until fileNames.size) {
        val data = contents[i]
        val type = detectAppType(data, fallbackFor(fileNames[i]), fileNames[i])
        val coreMode = CoreModeMapper.toCoreMode(type)
        if (coreMode == null) {
            FileLog.e(TAG, "Combined selection: ${fileNames[i]} has no supported core mode, skipped.")
            skippedFiles++
            continue
        }
        val array = coreInput(type, fileNames[i], data)
        if (appendWithData(array, array.size, coreMode, logFilePath, PARSE_BUDGET_MS)) {
            if (type == AppType.Custom) MappedImport.committed(fileNames[i])
            totalFailedLines += getFailedLines().coerceAtLeast(0)
            parsedFileNames += fileNames[i]
            if (wasLastParseBudgetCut()) {
                cutAny = true
                totalUnprocessed += getLastParseUnprocessedRows().coerceAtLeast(0)
                cutFileNames += fileNames[i]
            }
        } else {
            FileLog.w(TAG, "Combined selection: ${fileNames[i]} added no rows, skipped.")
            skippedFiles++
        }
    }

    val duplicateSkips = getDuplicateSkips()
    if (totalFailedLines > 0) {
        FileLog.w(TAG, "Combined selection skipped $totalFailedLines unparsable line(s) altogether.")
    }
    FileLog.i(TAG,
        "Combined selection done: ${fileNames.size} file(s), $skippedFiles skipped, " +
            "$totalFailedLines failed line(s), $duplicateSkips duplicate row(s) skipped.")

    // The success state, readable by the UI: the skip count for the
    // one-shot parse-screen note, and the selection for the badge +
    // the pre-checked re-open after a restart.
    lastDuplicateSkips = duplicateSkips
    lastParseBudgetCut = cutAny
    lastParseUnprocessedRows = totalUnprocessed
    if (cutAny) {
        FileLog.w(TAG, "Combined selection cut by the budget: $totalUnprocessed row(s) unprocessed in total.")
    }
    PreferenceHelper.setCombinedSelection(App.instance, fileNames)
    PreferenceHelper.setModelFiles(App.instance, fileNames.filter { it in parsedFileNames })
    if (cutFileNames.isNotEmpty()) {
        PreferenceHelper.recordPartialImport(App.instance, cutFileNames)
    }
    val completeNames = parsedFileNames - cutFileNames
    if (completeNames.isNotEmpty()) {
        PreferenceHelper.clearPartialImport(App.instance, completeNames)
    }

    isRunning = true
    checkAndSetModes()
    if (!save(savePath)) {
        FileLog.w(TAG, "Saving the combined C++ state for fast start failed; the next fast start will fall back to the local model.")
    }
    provideDataToActivity()
    followUpNativeFx()
}
