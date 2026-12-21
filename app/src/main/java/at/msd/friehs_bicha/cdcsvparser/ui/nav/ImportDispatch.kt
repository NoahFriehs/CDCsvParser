package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.content.Context
import android.net.Uri
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.general.HistoryFileUtil
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.AppTypePrefs
import at.msd.friehs_bicha.cdcsvparser.util.Benchmarker
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.PdfText
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.util.plusSeconds
import at.msd.friehs_bicha.cdcsvparser.util.toFile
import at.msd.friehs_bicha.cdcsvparser.util.toKotlinxPath
import com.google.firebase.auth.FirebaseAuth
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.DateTimeFormat
import kotlinx.datetime.format.char

/** History file names are the upload time in this storage format (+ ".csv"), never a display one. */
val HISTORY_NAME: DateTimeFormat<LocalDateTime> = LocalDateTime.Format {
    date(LocalDate.Formats.ISO)
    char('-')
    hour(); char('-'); minute(); char('-'); second()
}

/** The upload time a history file name stands for; null for a name of another shape. */
fun historyTimeOf(fileName: String): LocalDateTime? =
    runCatching { LocalDateTime.parse(fileName.removeSuffix(".csv").take(19), HISTORY_NAME) }.getOrNull()

/** One dispatched import: [seq] rises per dispatch; [dedupNote] = a content-identical re-upload. */
data class ImportRun(val seq: Long, val dedupNote: Boolean = false)

/** Hands each run to exactly one consumer; a run older than a claimed one is stale. */
class RunClaims {
    private val claimedSeq = AtomicLong()

    fun claim(run: ImportRun): Boolean {
        while (true) {
            val previous = claimedSeq.get()
            if (run.seq <= previous) return false
            if (claimedSeq.compareAndSet(previous, run.seq)) return true
        }
    }
}

/**
 * The one import path (SAF pick, history file, combined selection, cloud
 * load, the fast-start restore). Every dispatch publishes a new
 * [ImportRun]; the overview outlives single imports, so it keys its
 * parsing state and one-shot notes on the run, claimed once per process.
 */
object ImportDispatch {

    private const val TAG = "ImportDispatch"

    private val core: CoreSource = Core
    private val nextSeq = AtomicLong()
    private val claims = RunClaims()

    private val _runs = MutableStateFlow<ImportRun?>(null)
    val runs: StateFlow<ImportRun?> = _runs.asStateFlow()

    private val _newestHistoryFile = MutableStateFlow<String?>(null)
    /** Display name of the newest history file, or null when there is none. */
    val newestHistoryFile: StateFlow<String?> = _newestHistoryFile.asStateFlow()

    /** True exactly once per run, for the first consumer that asks. */
    fun claim(run: ImportRun): Boolean = claims.claim(run)

    /** The fast start reloads the saved model without a dispatch: the overview waits for it like an import. */
    fun restoreStarted() = publish(dedupNote = false)

    /**
     * Rebuilds the model from its remaining files after [removed] were
     * deleted (a deleted file's rows stay in the saved model otherwise).
     * [model] = the model's files before the deletion. Blocking: call on IO.
     */
    fun rebuildWithout(context: Context, model: List<String>, removed: Collection<String>) {
        if (model.none { it in removed }) return
        val existing = historyFiles(context).mapTo(HashSet()) { it.name }
        val remaining = model.filter { it !in removed && it in existing }
        FileLog.i(TAG, "Model rebuild without ${removed.size} removed file(s): ${remaining.size} left")
        when (remaining.size) {
            0 -> {
                CoreService.clearImported()
                saveToCloudIfSignedIn()
            }
            1 -> importHistoryFile(context, remaining.single())
            else -> importCombined(context, remaining)
        }
    }

    /** Imports a history file; false = it is gone. */
    fun importHistoryFile(context: Context, fileName: String, cloudSync: Boolean = true): Boolean {
        val file = historyFiles(context).find { it.name == fileName } ?: return false
        dispatchImport(context, file, dedupNote = false, cloudSync = cloudSync)
        return true
    }

    /** Imports a combined selection; false = fewer than 2 of the files still exist. */
    fun importCombined(context: Context, fileNames: List<String>, cloudSync: Boolean = true): Boolean {
        val existing = historyFiles(context).mapTo(HashSet()) { it.name }
        val selection = fileNames.filter { it in existing }
        if (selection.size < 2) return false
        val mode = AppTypePrefs.selectedType.ordinal
        FileLog.d(TAG, "Import dispatched: combined ${selection.size} file(s) (mode $mode)")
        publish(dedupNote = false)
        Benchmarker.start()
        core.importCombined(selection, mode)
        if (cloudSync) saveToCloudIfSignedIn()
        return true
    }

    /**
     * Copies a SAF pick into private storage (then [importStored] imports
     * it). A content-identical re-upload refreshes the existing entry
     * instead of duplicating it (the second value: the run's dedup note).
     */
    fun storePicked(context: Context, uri: Uri): Pair<File, Boolean> {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("InputStream is null for Uri: $uri")
        // A PDF (a bank statement) is kept as its text: the history, the
        // fast-start re-parse and the type detection all read text lines.
        val lines = if (PdfText.isPdf(bytes)) PdfText.lines(context, bytes)
        // A UTF-16 export (by its byte order mark) or a file that is not
        // valid UTF-8 (a Windows-1252 export, German banks) is decoded as
        // such, or its text became NULs or U+FFFD here.
        else bytes.inputStream().bufferedReader(
            java.nio.charset.Charset.forName(detectCharset(bytes)),
        ).readLines()
        val incomingBytes = (lines.joinToString("\n") + "\n").toByteArray()
        val duplicate = HistoryFileUtil.findIdentical(historyFiles(context).map { it.toKotlinxPath() }, incomingBytes)?.toFile()
        val importFile = if (duplicate != null) {
            duplicate.setLastModified(System.currentTimeMillis())
            FileLog.i(TAG, "Dedup: re-upload content-identical to ${duplicate.name}; refreshing the entry.")
            duplicate
        } else {
            val filename = freeHistoryName(context)
            try {
                context.openFileOutput(filename, Context.MODE_PRIVATE).use { fos ->
                    for (element in lines) {
                        fos.write(element.toByteArray())
                        fos.write("\n".toByteArray())
                    }
                }
            } catch (e: IOException) {
                // A partial file must not be imported or listed: the picker reports the error.
                FileLog.e(TAG, "Error while writing to file: $e")
                File(context.filesDir, filename).delete()
                throw e
            }
            File(context.filesDir, filename)
        }
        refreshHistory(context)
        return importFile to (duplicate != null)
    }

    /**
     * The upload time as a history file name; several files picked at once
     * land in the same second, so a taken name moves on to the next second.
     */
    private fun freeHistoryName(context: Context): String {
        var time = LocalDateTime.now()
        while (File(context.filesDir, HISTORY_NAME.format(time) + ".csv").exists()) time = time.plusSeconds(1)
        return HISTORY_NAME.format(time) + ".csv"
    }

    /**
     * Drops a pick the user backed out of before it was imported: an
     * undecided file left in the history could never be opened from there.
     * A dedup hit is an older entry and stays.
     */
    fun discardPick(context: Context, file: File, dedupNote: Boolean) {
        if (dedupNote) return
        if (!file.delete()) FileLog.w(TAG, "Discarding the cancelled pick ${file.name} failed")
        refreshHistory(context)
    }

    /** True when the picked file's type must be asked (content and earlier picks undecided). Blocking: off the main thread. */
    fun typeUndecided(file: File): Boolean = CoreService.fileTypeUndecided(file.name)

    /** Imports a stored pick, with [type] when the user had to choose it. */
    fun importStored(context: Context, file: File, dedupNote: Boolean, type: AppType? = null) {
        if (type != null) ImportPrefs.setFileType(file.name, type)
        dispatchImport(context, file, dedupNote = dedupNote, cloudSync = true)
    }

    fun loadFromCloud() {
        publish(dedupNote = false)
        core.loadFromCloud()
    }

    fun refreshHistory(context: Context) {
        _newestHistoryFile.value = newestHistoryDisplayName(context)
    }

    private fun dispatchImport(context: Context, file: File, dedupNote: Boolean, cloudSync: Boolean) {
        val mode = AppTypePrefs.selectedType.ordinal
        FileLog.d(TAG, "Import dispatched: ${file.name} (${file.length()} bytes, mode $mode)")
        publish(dedupNote)
        Benchmarker.start()
        core.importFile(file.name, mode)
        if (cloudSync) saveToCloudIfSignedIn()
    }

    private fun publish(dedupNote: Boolean) {
        _runs.value = ImportRun(nextSeq.incrementAndGet(), dedupNote)
    }

    /** A signed-in user's cloud copy follows every import (queued after the parse on the cpp-core thread). */
    private fun saveToCloudIfSignedIn() {
        if (FirebaseAuth.getInstance().currentUser != null) core.saveToCloud()
    }

    fun historyFiles(context: Context): List<File> =
        (context.filesDir.listFiles() ?: emptyArray()).filter { it.isFile && it.name.endsWith(".csv") }

    private fun newestHistoryDisplayName(context: Context): String? {
        val newest = historyFiles(context).maxByOrNull { it.lastModified() }?.name ?: return null
        return historyTimeOf(newest)?.let { DateFormats.dayTime(it) } ?: newest.removeSuffix(".csv")
    }
}
