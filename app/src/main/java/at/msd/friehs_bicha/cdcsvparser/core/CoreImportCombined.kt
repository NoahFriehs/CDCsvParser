package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.PARSE_BUDGET_MS
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.errorCounter
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isCoreInitialized
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isRunning
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastDuplicateSkips
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastParseBudgetCut
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastParseUnprocessedRows
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.logFilePath
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.savePath
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.FileUtil
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import java.io.File
import java.io.IOException

private const val TAG = "CoreService"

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
    fun fallbackFor(name: String) = ImportPrefs.fileType(name) ?: appTypeFromSettings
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
    ImportPrefs.combinedSelection = fileNames
    ImportPrefs.modelFiles = fileNames.filter { it in parsedFileNames }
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
}
