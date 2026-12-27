package at.msd.friehs_bicha.cdcsvparser.ui.nav

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.FullCopyFile
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.cloudSignedIn
import at.msd.friehs_bicha.cdcsvparser.general.HistoryFileUtil
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.platform.PickedFile
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.AppTypePrefs
import at.msd.friehs_bicha.cdcsvparser.util.Benchmarker
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.PdfText
import at.msd.friehs_bicha.cdcsvparser.util.decodeText
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.detectCharset
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.isFile
import at.msd.friehs_bicha.cdcsvparser.util.lastModified
import at.msd.friehs_bicha.cdcsvparser.util.length
import at.msd.friehs_bicha.cdcsvparser.util.listFiles
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import at.msd.friehs_bicha.cdcsvparser.util.plusSeconds
import at.msd.friehs_bicha.cdcsvparser.util.setLastModified
import at.msd.friehs_bicha.cdcsvparser.util.textLines
import at.msd.friehs_bicha.cdcsvparser.util.writeBytes
import kotlin.concurrent.Volatile
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.DateTimeFormat
import kotlinx.datetime.format.char
import kotlinx.atomicfu.atomic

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
data class ImportRun(
    val seq: Long,
    val dedupNote: Boolean = false,
    /** The start put the model back (from the save and its files): nothing the user imported, so nothing to report. */
    val restored: Boolean = false,
    /** The error count before its work was dispatched: a higher one is this run's error. */
    val errorsBefore: Int = 0,
    /** Its import's number: until that many began, a post still shows the model from before. */
    val importNumber: Long = 0,
)

/**
 * The one-shot notes of an import, collected from its posts until shown. A
 * restore re-reads the model's files on every start: rows they share are
 * no news then.
 */
class RunNotes(private val run: ImportRun) {
    private var open = !run.restored

    /** The question for shares that may be a split was sent; a restore asks none. */
    var splitsAsked = run.restored
    private var firstPost = true
    private var duplicates = 0L

    /** Takes one post in; the unparsable lines to report now (first post only), 0 = none. */
    fun onPost(failedLines: Int, duplicateSkips: Long): Int {
        if (!open) return 0
        val failed = if (firstPost) failedLines.coerceAtLeast(0) else 0
        firstPost = false
        if (duplicateSkips > 0L) duplicates = duplicateSkips
        if (!waiting) open = false
        return failed
    }

    /** Notes wait for the run's last post. */
    val waiting: Boolean get() = open && (run.dedupNote || duplicates > 0L)

    /** Closes the run: (the file was a re-upload, the duplicate rows skipped). */
    fun take(): Pair<Boolean, Long> {
        open = false
        return run.dedupNote to duplicates
    }

    fun drop() {
        open = false
    }
}

/** "AMZN (2024-02-01)" of a core "SU;<row>;<asset>;<day>" line, the day in the app's format. */
internal fun unclearSplit(line: String): String? {
    val f = line.split(';')
    if (f.size != 4 || f[0] != "SU") return null
    val day = runCatching { LocalDate.parse(f[3]) }.getOrNull() ?: return null
    return "${f[2]} (${DateFormats.day(day)})"
}

/** Hands each run to exactly one consumer; a run older than a claimed one is stale. */
class RunClaims {
    private val claimedSeq = atomic(0L)

    fun claim(run: ImportRun): Boolean {
        while (true) {
            val previous = claimedSeq.value
            if (run.seq <= previous) return false
            if (claimedSeq.compareAndSet(previous, run.seq)) return true
        }
    }
}

/**
 * The one import path (a picked file, history file, combined selection, cloud
 * load, the fast-start restore). Every dispatch publishes a new
 * [ImportRun]; the overview outlives single imports, so it keys its
 * parsing state and one-shot notes on the run, claimed once per process.
 */
object ImportDispatch {

    private const val TAG = "ImportDispatch"

    private val core: CoreSource = Core
    private val nextSeq = atomic(0L)
    private val claims = RunClaims()

    private val _runs = MutableStateFlow<ImportRun?>(null)
    val runs: StateFlow<ImportRun?> = _runs.asStateFlow()

    private val _newestHistoryFile = MutableStateFlow<String?>(null)
    /** Display name of the newest history file, or null when there is none. */
    val newestHistoryFile: StateFlow<String?> = _newestHistoryFile.asStateFlow()

    /** True exactly once per run, for the first consumer that asks. */
    fun claim(run: ImportRun): Boolean = claims.claim(run)

    /** The fast start reloads the saved model without a dispatch: the overview waits for it like an import. */
    fun restoreStarted() = publish(dedupNote = false, restored = true, errorsBefore = AppStart.errorsBefore)

    /**
     * The user deleted history files: their rows leave the model with them,
     * whichever way the app starts next.
     */
    fun filesDeleted(names: Collection<String>) {
        refreshHistory()
        ImportPrefs.forgetFileProfiles(names)
        rebuildWithout(names)
    }

    /**
     * Rebuilds the model from its remaining files after [removed] were
     * deleted (a deleted file's rows stay in the saved model otherwise).
     * Queued: an import that still runs decides first what the model holds.
     */
    fun rebuildWithout(removed: Collection<String>) {
        CoreService.removeFiles(removed.toSet(), AppTypePrefs.selectedType.ordinal, toCloud = cloudSignedIn()) {
            publish(dedupNote = false)
            Benchmarker.start()
        }
    }

    /** Imports a history file; false = it is gone. */
    fun importHistoryFile(fileName: String, cloudSync: Boolean = true): Boolean {
        val file = historyFiles().find { it.name == fileName } ?: return false
        pendingDeletes.callOff(fileName)
        dispatchImport(file, dedupNote = false, cloudSync = cloudSync)
        return true
    }

    /** Imports a combined selection; false = fewer than 2 of the files still exist. */
    fun importCombined(fileNames: List<String>, cloudSync: Boolean = true): Boolean {
        val existing = historyFiles().mapTo(HashSet()) { it.name }
        val selection = fileNames.filter { it in existing }
        if (selection.size < 2) return false
        val mode = AppTypePrefs.selectedType.ordinal
        FileLog.d(TAG, "Import dispatched: combined ${selection.size} file(s) (mode $mode)")
        publish(dedupNote = false, importNumber = CoreService.nextImport)
        Benchmarker.start()
        core.importCombined(selection, mode, toCloud = cloudSync && cloudSignedIn())
        return true
    }

    /** The last pick as it was picked: the stored copy is decoded already. */
    @Volatile
    private var original: Pair<String, ByteArray>? = null

    /** The bytes the user picked for [fileName], while this process still has them (another encoding is read from these). */
    fun originalOf(fileName: String): ByteArray? = original?.takeIf { it.first == fileName }?.second

    /** Frees the picked bytes: its question is answered. */
    fun forgetOriginal() {
        original = null
    }

    /**
     * Copies a pick into private storage (then [importStored] imports
     * it). A content-identical re-upload refreshes the existing entry
     * instead of duplicating it (the second value: the run's dedup note).
     */
    /** The failure text of a picked full copy: it is no import, Settings opens it. */
    internal const val WHOLE_COPY = "a saved copy of the whole app"

    fun storePicked(picked: PickedFile): Pair<Path, Boolean> {
        val bytes = picked.readBytes()
        require(!FullCopyFile.isCopy(bytes)) { WHOLE_COPY }
        // A PDF (a bank statement) is kept as its text: the history, the
        // fast-start re-parse and the type detection all read text lines.
        val lines = if (PdfText.isPdf(bytes)) PdfText.lines(bytes)
        // A UTF-16 export (by its byte order mark) or a file that is not
        // valid UTF-8 (a Windows-1252 export, German banks) is decoded as
        // such, or its text became NULs or U+FFFD here.
        else textLines(decodeText(bytes, detectCharset(bytes)))
        val isText = !PdfText.isPdf(bytes)
        val incomingBytes = (lines.joinToString("\n") + "\n").encodeToByteArray()
        val duplicate = HistoryFileUtil.findIdentical(historyFiles(), incomingBytes)
        val importFile = if (duplicate != null) {
            pendingDeletes.callOff(duplicate.name)
            duplicate.setLastModified(nowMs())
            FileLog.i(TAG, "Dedup: re-upload content-identical to ${duplicate.name}; refreshing the entry.")
            duplicate
        } else {
            val file = freeHistoryFile()
            try {
                file.writeBytes(if (lines.isEmpty()) ByteArray(0) else incomingBytes)
            } catch (e: IOException) {
                // A partial file must not be imported or listed: the picker reports the error.
                FileLog.e(TAG, "Error while writing to file: $e")
                file.delete()
                throw e
            }
            file
        }
        original = if (isText) importFile.name to bytes else null
        refreshHistory()
        return importFile to (duplicate != null)
    }

    /**
     * The upload time as a history file name; several files picked at once
     * land in the same second, so a taken name moves on to the next second.
     */
    private fun freeHistoryFile(): Path {
        var time = LocalDateTime.now()
        while (true) {
            val file = Path(AppDirs.filesDir, HISTORY_NAME.format(time) + ".csv")
            if (!file.exists()) return file
            time = time.plusSeconds(1)
        }
    }

    /**
     * Drops a pick the user backed out of before it was imported: an
     * undecided file left in the history could never be opened from there.
     * A dedup hit is an older entry and stays.
     */
    fun discardPick(file: Path, dedupNote: Boolean) {
        if (dedupNote) return
        if (!file.delete()) FileLog.w(TAG, "Discarding the cancelled pick ${file.name} failed")
        refreshHistory()
    }

    /** True when the picked file's type must be asked (content and earlier picks undecided). Blocking: off the main thread. */
    fun typeUndecided(file: Path): Boolean = CoreService.fileTypeUndecided(file.name)

    /** Imports a stored pick, with [type] when the user had to choose it. */
    fun importStored(file: Path, dedupNote: Boolean, type: AppType? = null) {
        dispatchImport(file, dedupNote = dedupNote, cloudSync = true, pickedType = type)
    }

    /** Imports several stored picks (file, dedup note), all of a known type: one run, one post. */
    fun importStoredAll(picks: List<Pair<Path, Boolean>>) {
        val names = picks.map { it.first.name }
        FileLog.d(TAG, "Import dispatched: ${names.size} picked file(s)")
        publish(dedupNote = picks.any { it.second }, importNumber = CoreService.nextImport)
        Benchmarker.start()
        CoreService.importPicked(names, AppTypePrefs.selectedType.ordinal, toCloud = cloudSignedIn())
    }

    fun loadFromCloud() {
        publish(dedupNote = false, importNumber = CoreService.nextImport)
        core.loadFromCloud()
    }

    /** Loads the cloud backup and adds this device's files to it. */
    fun loadCloudAndAdd() {
        publish(dedupNote = false, importNumber = CoreService.nextImport)
        CoreService.loadCloudAndAdd(AppTypePrefs.selectedType.ordinal)
    }

    fun refreshHistory() {
        _newestHistoryFile.value = newestHistoryDisplayName()
    }

    private fun dispatchImport(file: Path, dedupNote: Boolean, cloudSync: Boolean, pickedType: AppType? = null) {
        val mode = AppTypePrefs.selectedType.ordinal
        FileLog.d(TAG, "Import dispatched: ${file.name} (${file.length()} bytes, mode $mode)")
        publish(dedupNote, importNumber = CoreService.nextImport)
        Benchmarker.start()
        val toCloud = cloudSync && cloudSignedIn()
        if (pickedType == null) core.importFile(file.name, mode, toCloud)
        else CoreService.importPicked(listOf(file.name), mode, toCloud, pickedType)
    }

    private fun publish(dedupNote: Boolean, restored: Boolean = false, errorsBefore: Int = core.errorCounter.value ?: 0, importNumber: Long = 0) {
        _runs.value = ImportRun(nextSeq.incrementAndGet(), dedupNote, restored, errorsBefore, importNumber)
    }

    /** Files swiped away whose undo still runs. */
    val pendingDeletes = PendingDeletes()

    /** [historyFiles] without the ones about to be deleted: what the user sees. */
    fun listedFiles(): List<Path> = historyFiles().filter { it.name !in pendingDeletes }

    fun historyFiles(): List<Path> =
        AppDirs.filesDir.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".csv") }

    private fun newestHistoryDisplayName(): String? {
        return displayName(listedFiles().maxByOrNull { it.lastModified() }?.name ?: return null)
    }

    /** How the history lists [fileName]: its upload time, else the bare name. */
    fun displayName(fileName: String): String =
        historyTimeOf(fileName)?.let { DateFormats.dayTime(it) } ?: fileName.removeSuffix(".csv")
}
