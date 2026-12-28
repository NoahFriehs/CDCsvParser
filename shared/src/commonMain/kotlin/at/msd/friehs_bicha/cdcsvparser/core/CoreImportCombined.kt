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
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs

private const val TAG = "CoreService"

/**
 * Combined import of a multi-file selection (the union view), parsed in
 * [ImportComposition.parseOrder]: file 1 goes through the normal init path (REPLACE, the C++ side), files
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
 * [selection] are file names in [filesDir] (the history entries' stable
 * names); [settingsMode] is the AppType ordinal the settings currently
 * carry - the fallback for files without a distinctive header, exactly
 * as for a single import. False = the live model is the one from before.
 *
 * [savedModel] = this re-reads the files of a model the save holds whole
 * (a start, new rates): all of them land, or the saved model stays.
 */
internal fun CoreService.parseCombinedSelection(
    selection: List<String>,
    settingsMode: Int,
    savedModel: Boolean = false,
): Boolean {
    if (refusedByUnfinishedCopy()) return false
    if (!isCoreInitialized) {
        FileLog.w(TAG, "Combined selection needs the C++ core path; refusing ${selection.size} file(s).")
        errorCounter.post(errorCounter.value?.plus(1) ?: 1)
        return false
    }
    if (selection.size < 2) {
        FileLog.w(TAG, "Combined selection needs at least 2 files, got ${selection.size}.")
        return false
    }
    FileLog.i(TAG, "Parsing combined selection: ${selection.size} file(s) -> one union model")
    val appTypeFromSettings = AppType.safeFromOrdinal(settingsMode)

    val contents = HashMap<String, List<String>>(selection.size)
    for (name in selection) {
        val data = try {
            FileUtil.getFileContent(Path(AppDirs.filesDir, name))
        } catch (e: IOException) {
            FileLog.e(TAG, "Combined selection: reading $name from storage failed: $e")
            errorCounter.post(errorCounter.value?.plus(1) ?: 1)
            return false
        }
        contents[name] = data
    }

    // The saved mapping profiles decide some of the types.
    keepStoredSheet()
    val before = ImportPrefs.modelFiles
    if (refuseUnreadable(before.filter { it in contents }, null) { typeOfFile(it) }) return false
    val types = selection.associateWith { name ->
        detectAppType(contents.getValue(name), ImportPrefs.fileType(name) ?: appTypeFromSettings, name)
    }
    val fileNames = ImportComposition.parseOrder(selection) { types[it] }
    if (fileNames == null) {
        FileLog.w(TAG, "Combined selection: more than one own export, each a whole model; refused.")
        importFailed(ImportProblem.TwoOwnExports)
        return false
    }

    // File 1: the normal init path (REPLACE semantics).
    val firstType = types.getValue(fileNames[0])
    val firstMode = CoreModeMapper.toCoreMode(firstType)
    if (firstMode == null) {
        FileLog.e(TAG, "Combined selection: the first file has no supported core mode.")
        errorCounter.post(errorCounter.value?.plus(1) ?: 1)
        return false
    }
    CoreFx.handCachedRates()
    val firstArray = coreInput(firstType, fileNames[0], contents.getValue(fileNames[0]), withSheet = !savedModel)
    if (!initWithData(firstArray, firstMode, logFilePath, PARSE_BUDGET_MS)) {
        FileLog.w(TAG, "Combined selection: initialization with the first file failed; aborting.")
        errorCounter.post(errorCounter.value?.plus(1) ?: 1)
        return false
    }
    // Live from here on: reading the next file's profile must not load and post the half-built union.
    isRunning = true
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
    val skippedFiles = mutableListOf<String>()
    for (i in 1 until fileNames.size) {
        val data = contents.getValue(fileNames[i])
        val type = types.getValue(fileNames[i])
        val coreMode = CoreModeMapper.toCoreMode(type)
        if (coreMode == null) {
            FileLog.e(TAG, "Combined selection: ${fileNames[i]} has no supported core mode, skipped.")
            skippedFiles += fileNames[i]
            continue
        }
        val array = coreInput(type, fileNames[i], data)
        if (appendWithData(array, coreMode, logFilePath, PARSE_BUDGET_MS)) {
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
            skippedFiles += fileNames[i]
        }
    }

    if (savedModel && (skippedFiles.isNotEmpty() || cutAny)) {
        backToSavedModel()
        skippedFiles.firstOrNull()?.let { importFailed(ImportProblem.NotReadAgain(it)) }
        return false
    }

    val duplicateSkips = getDuplicateSkips()
    if (totalFailedLines > 0) {
        FileLog.w(TAG, "Combined selection skipped $totalFailedLines unparsable line(s) altogether.")
    }
    FileLog.i(TAG,
        "Combined selection done: ${fileNames.size} file(s), ${skippedFiles.size} skipped, " +
            "$totalFailedLines failed line(s), $duplicateSkips duplicate row(s) skipped.")

    // The success state, readable by the UI: the skip count for the
    // one-shot parse-screen note, and the selection for the badge +
    // the pre-checked re-open after a restart.
    lastDuplicateSkips = duplicateSkips
    lastFailedLines = totalFailedLines
    lastParseBudgetCut = cutAny
    lastParseUnprocessedRows = totalUnprocessed
    if (cutAny) {
        FileLog.w(TAG, "Combined selection cut by the budget: $totalUnprocessed row(s) unprocessed in total.")
    }
    ImportPrefs.combinedSelection = fileNames
    ImportPrefs.modelFiles = ImportComposition.modelAfter(before, fileNames, parsedFileNames)
    if (!savedModel) JobOrigin.modelReplaced()
    if (cutFileNames.isNotEmpty()) {
        ImportPrefs.recordPartialImport(cutFileNames)
    }
    val completeNames = parsedFileNames - cutFileNames
    if (completeNames.isNotEmpty()) {
        ImportPrefs.clearPartialImport(completeNames)
    }

    isRunning = true
    checkAndSetModes()
    if (!save(savePath)) {
        FileLog.w(TAG, "Saving the combined C++ state for fast start failed; the next fast start will fall back to the local model.")
    }
    provideDataToActivity()
    followUpNativeFx()
    skippedFiles.firstOrNull()?.let { importFailed(ImportProblem.FileLeftOut(it)) }
    return true
}
