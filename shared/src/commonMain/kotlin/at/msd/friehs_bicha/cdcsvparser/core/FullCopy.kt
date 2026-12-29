package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.CcDeepLedger
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.PasswordCipher
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import at.msd.friehs_bicha.cdcsvparser.util.TEMP_SUFFIX
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.deleteRecursively
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.isFile
import at.msd.friehs_bicha.cdcsvparser.util.lastModified
import at.msd.friehs_bicha.cdcsvparser.util.listFiles
import at.msd.friehs_bicha.cdcsvparser.util.mkdirs
import at.msd.friehs_bicha.cdcsvparser.util.moveTo
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import at.msd.friehs_bicha.cdcsvparser.util.readBytes
import at.msd.friehs_bicha.cdcsvparser.util.readText
import at.msd.friehs_bicha.cdcsvparser.util.setLastModified
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import at.msd.friehs_bicha.cdcsvparser.util.writeBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.time.Duration.Companion.minutes

/**
 * "Save everything to a file" and "Open a saved file": the core's save, the
 * imported files, the price caches and the settings in one encrypted file
 * ([FullCopyFile]). Opening one replaces what is on the device, as a whole or
 * not at all: the present files wait in a folder until the core has loaded
 * the new ones, and a process that ends in between is put right by the first
 * job of the next one ([finishInterrupted]).
 */
object FullCopy {
    private const val TAG = "FullCopy"
    private const val SAVE = "save"
    private const val OLD = "copy_old"
    private const val NEW = "copy_new"
    private const val STATE = "STATE"
    private const val SETTINGS = "SETTINGS"

    /** Files from before move between their places and [OLD]: nothing new is in place, nothing may be deleted. */
    private const val ASIDE = "aside"

    /** All of them wait in [OLD]: what stands in their places is new. */
    private const val SWAP = "swap"

    /** The new files are loaded: they are the truth. */
    private const val DONE = "done"

    private const val SETTINGS_WAIT_MS = 5_000L
    private val EXCHANGE_LIMIT = 9.minutes

    private val saveFiles = setOf("wallets", "cardWallets", "state")
    // The month's count of paid calls belongs to this device's key.
    private val priceFiles = DataWipe.PRICE_CACHE_FILE_NAMES.toSet() - CcDeepLedger.FILE_NAME
    private val importFile = Regex("""[^/\\.][^/\\]*\.csv""")

    /** The settings a copy carries. What names an account, a key or this device's protection is not among them ([KEPT_SETTINGS]). */
    internal val COPIED_SETTINGS = setOf(
        PreferenceHelper.TYPE_KEY, PreferenceHelper.USE_STRICT_TYPE_KEY, PreferenceHelper.IS_APPMODEL_SAVED_LOCAL,
        PreferenceHelper.CHART_BENCHMARK, PreferenceHelper.CHART_BENCHMARK_KIND, PreferenceHelper.CHART_BENCHMARK_NAME,
        PreferenceHelper.CHART_INTERVAL, PreferenceHelper.CHART_PART, PreferenceHelper.CHART_VIEW, PreferenceHelper.CHART_SCOPE,
        PreferenceHelper.CHART_NET_WORTH_FROM, PreferenceHelper.WRAPUP_HIDE_SMALL, PreferenceHelper.WRAPUP_MIN_PERCENT,
        PreferenceHelper.DISPLAY_CURRENCY, PreferenceHelper.DELTA_BASIS_30D, PreferenceHelper.ALLOCATION_EXPANDED, PreferenceHelper.RAISE_ALERTS,
        PreferenceHelper.LLM_PROVIDER, PreferenceHelper.LLM_BASE_URL, PreferenceHelper.LLM_MODEL, PreferenceHelper.LLM_CONTEXT,
        PreferenceHelper.COMBINED_SELECTION, PreferenceHelper.MODEL_FILES, PreferenceHelper.FILE_TYPES, PreferenceHelper.FILE_PROFILES,
        PreferenceHelper.PARTIAL_IMPORT_FILES,
    ) + ServicePrefs.llmTextKeys

    /** What stays as it is on the device that opens a copy. */
    internal val KEPT_SETTINGS = setOf(
        PreferenceHelper.IS_DATA_LOCAL, PreferenceHelper.KEEP_NOTHING, PreferenceHelper.FAST_START_ENABLED,
        PreferenceHelper.PRIVACY_MODE, PreferenceHelper.SECURE_SCREENS, PreferenceHelper.LANGUAGE, PreferenceHelper.ASSISTANT_CONSENT_HOST,
        PreferenceHelper.LOG_FILENAME, PreferenceHelper.MAX_LOG_LEVEL, PreferenceHelper.IS_FIRST_START, PreferenceHelper.OPEN_PICK, PreferenceHelper.LAST_EDIT,
        PreferenceHelper.CG_API_KEY, PreferenceHelper.CC_API_KEY, PreferenceHelper.LLM_API_KEY,
        PreferenceHelper.CLOUD_KEY_MODEL, PreferenceHelper.CLOUD_PASSWORD, PreferenceHelper.CLOUD_REVISIONS,
        PreferenceHelper.CLOUD_BACKUP_STATE, PreferenceHelper.CLOUD_BACKUP_AT, PreferenceHelper.CLOUD_MIGRATED_ACCOUNTS,
    )

    enum class Opened {
        DONE,

        /** The core could not load the copy, or a file could not be written: everything is as before. */
        NOTHING_CHANGED,
    }

    private val home: Path get() = AppDirs.filesDir
    private val saveDir get() = Path(home, SAVE)

    /** The present model could not be written to its save: what is on the disk is older than what the app holds. */
    class NotStored : Exception("the model could not be stored")

    /** The copy of what the app holds now; null = there is nothing. @throws CoreBusyException @throws NotStored */
    suspend fun create(password: String, cipher: PasswordCipher): ByteArray? = withContext(Dispatchers.IO) {
        val content = CoreService.onCoreThread(::collect) ?: return@withContext null
        FullCopyFile.write(content, password, nowMs(), cipher)
    }

    /**
     * Puts [state] in the place of the present save, which is kept as an earlier state itself. The imported
     * files, the prices and the other settings stay as they are. @throws CoreBusyException
     */
    suspend fun goBackTo(state: SaveHistory.State): Opened = withContext(Dispatchers.IO) {
        val content = CoreService.onCoreThread {
            // An emptied model has nothing worth keeping, and is a good reason to go back.
            val present = try {
                collect()
            } catch (e: NotStored) {
                // Only in memory: the exchange would drop it for good.
                return@onCoreThread null
            }
            // Read first: the present one can push it out.
            val earlier = SaveHistory.contentOf(state, present ?: FullCopyFile.Content(0, settings(), present().map(::entryOf)))
            earlier?.takeIf { present == null || SaveHistory.keepNow(present.modes) }
        } ?: return@withContext Opened.NOTHING_CHANGED
        open(content)
    }

    /** The entries of [content] beside this device's; null = its save cannot be read. @throws CoreBusyException */
    suspend fun compareEntries(content: FullCopyFile.Content): EntryMerge.Plan? = withContext(Dispatchers.IO) {
        val state = content.files.firstOrNull { it.name == "$SAVE/state" } ?: return@withContext null
        CoreService.onCoreThread {
            if (!CoreService.isCoreInitialized) return@onCoreThread null
            CoreService.instance.ensureLiveCore()
            // Its name ends like every unfinished file: what a killed process leaves is swept.
            val file = Path(home, "merge$TEMP_SUFFIX")
            try {
                file.writeBytes(state.bytes)
                val theirs = CoreService.codec.query("SHEETOF;$file") ?: return@onCoreThread EntryMerge.plan(emptyList(), emptyList())
                if (theirs.firstOrNull() == "UNREADABLE") return@onCoreThread null
                EntryMerge.plan(CoreService.codec.query("SHEETOF").orEmpty(), theirs)
            } finally {
                file.delete()
            }
        }
    }

    /**
     * Stores [entries] beside or over this device's, whose present state is kept first, and notes the [declined]
     * ones, which no copy offers again until they change there; how many the core refused,
     * null = that state could not be kept and nothing was changed. @throws CoreBusyException
     */
    suspend fun takeEntries(entries: List<EntryMerge.Entry>, declined: List<EntryMerge.Entry> = emptyList()): Int? = withContext(NonCancellable + Dispatchers.IO) {
        CoreService.onCoreThread {
            val core = CoreService.instance
            core.ensureLiveCore()
            if (entries.isEmpty()) {
                declined.forEach(CoreService::noteUnwanted)
                return@onCoreThread 0
            }
            if (!core.save(CoreService.savePath) || !SaveHistory.keepNow(core.getModes())) {
                FileLog.w(TAG, "No entry was taken over: the present state could not be kept.")
                return@onCoreThread null
            }
            val refused = entries.count { CoreService.codec.query("SHEETPUT;${it.changedMs};${it.line}")?.firstOrNull() != "1" }
            declined.forEach(CoreService::noteUnwanted)
            // Stores and posts once: manual transactions among them are rows of the model.
            core.afterManualChange()
            refused
        }
    }

    private fun entryOf(path: Path) = FullCopyFile.Entry(path.name, path.lastModified(), path.readBytes())

    private fun settings(): JsonObject = JsonObject(
        PreferenceStore.values(COPIED_SETTINGS).mapNotNull { (key, value) ->
            when (value) {
                is Boolean -> key to JsonPrimitive(value)
                is Number -> key to JsonPrimitive(value)
                is String -> key to JsonPrimitive(value)
                else -> null
            }
        }.toMap(),
    )

    /** null = the app holds nothing. @throws NotStored */
    private fun collect(): FullCopyFile.Content? {
        if (!LocalData.keeps || !CoreService.isCoreInitialized) return null
        val core = CoreService.instance
        core.ensureLiveCore()
        val modes = core.getModes()
        val entries = OwnExportSheet.userEntries(CoreService.csvExport().orEmpty())
        if (modes == 0 && entries.isEmpty()) return null
        if (!core.save(CoreService.savePath)) {
            FileLog.w(TAG, "No copy: the model could not be stored.")
            throw NotStored()
        }
        fun entry(name: String, path: Path) = FullCopyFile.Entry(name, path.lastModified(), path.readBytes())
        val files = saveFiles.map { entry("$SAVE/$it", Path(saveDir, it)) } +
            present().map(::entryOf)
        return FullCopyFile.Content(modes, settings(), files)
    }

    /** The imported files and the price caches on the device. */
    private fun present(): List<Path> =
        home.listFiles().orEmpty().filter { it.isFile && (importFile.matches(it.name) || it.name in priceFiles) }

    /** Only a name this app writes: a file must not choose where it lands. */
    private fun known(name: String): Boolean =
        name in priceFiles || importFile.matches(name) || (name.startsWith("$SAVE/") && name.removePrefix("$SAVE/") in saveFiles)

    /** Replaces everything on this device with [content]. @throws CoreBusyException when the core did not answer; nothing changed. */
    suspend fun open(content: FullCopyFile.Content): Opened = withContext(NonCancellable + Dispatchers.IO) {
        val files = content.files.filter { known(it.name) }
        if (files.size < content.files.size) FileLog.w(TAG, "${content.files.size - files.size} unknown file(s) of the copy left out.")
        if (!LocalData.keeps || saveFiles.any { name -> files.none { it.name == "$SAVE/$name" } }) return@withContext Opened.NOTHING_CHANGED
        // Not the short limit of a screen's read: given up while it runs, it would replace everything after "nothing changed".
        CoreThread.run(EXCHANGE_LIMIT) {
            // A sync beside the exchange would write its rows between the two sets of files, and its progress over the new start.
            wipeHooks?.closeSync()
            var opened = Opened.NOTHING_CHANGED
            try {
                opened = replaceWith(content, files)
            } finally {
                runCatching { wipeHooks?.reopenSync(startOver = opened == Opened.DONE) }
                    .onFailure { FileLog.w(TAG, "The connected sources did not start over: $it") }
            }
            opened
        }
    }

    private fun replaceWith(content: FullCopyFile.Content, files: List<FullCopyFile.Entry>): Opened {
        val core = CoreService.instance
        if (!CoreService.isCoreInitialized) return Opened.NOTHING_CHANGED
        val wasRunning = CoreService.isRunning
        if (state() != null) {
            // An earlier try could not put the files back: they wait where the next one would clean up first.
            if (!finishInterrupted()) return Opened.NOTHING_CHANGED
            reloadBefore(core, wasRunning)
        }
        try {
            stage(content, files)
        } catch (e: Exception) {
            FileLog.e(TAG, "The copy could not be written to the device: $e")
            clean()
            return Opened.NOTHING_CHANGED
        }
        val loaded = try {
            putAside()
            // A fetch on the network belongs to the files from before; so do the quotes in memory.
            WipeEpoch.bump()
            QuoteStores.rereadAll()
            // The core keeps its entries through a load.
            if (!wasRunning) core.init(CoreService.logFilePath, "")
            CoreService.codec.sheetClear()
            putInPlace()
            core.load(CoreService.savePath)
            // Also "not loaded": without the mark the next start would put the old files back under a model that is open.
            (core.getModes() == content.modes).also {
                if (it) {
                    // Before the mark: a process that ends after it never comes back to them, and rows would be skipped.
                    wipeHooks?.resetSyncCursors()
                    mark(DONE)
                }
            }
        } catch (e: Exception) {
            FileLog.e(TAG, "Exchanging the files failed: $e")
            false
        }
        if (!loaded) {
            FileLog.e(TAG, "The copy did not load; the files from before are put back.")
            try {
                // Only while every old file waits aside: one still in its place must not be stored over.
                if (state() == SWAP) CoreService.codec.sheetClear()
                putBack()
            } catch (e: Exception) {
                // The state stays: the next start tries again.
                FileLog.e(TAG, "Putting the files back failed: $e")
                return Opened.NOTHING_CHANGED
            }
            QuoteStores.rereadAll()
            reloadBefore(core, wasRunning)
            return Opened.NOTHING_CHANGED
        }
        // The copy is the truth from here on: what fails now is finished at the next start.
        runCatching { finish() }.onFailure { FileLog.e(TAG, "The opened copy was not finished: $it") }
        ModelReplaced.follow(ModelReplaced.Reason.COPY)
        CoreService.isRunning = true
        core.checkAndSetModes()
        core.provideDataToActivity()
        if (cloudSignedIn()) CloudBackup.changedHere()
        // The files are not read again: the save is the copy, to the cent. Only a currency still without a rate asks for one.
        core.resumeNativeFx()
        FileLog.i(TAG, "A saved copy was opened: ${files.size} files.")
        return Opened.DONE
    }

    /** The model of the files that were put back. */
    private fun reloadBefore(core: CoreService, wasRunning: Boolean) {
        core.load(CoreService.savePath)
        CoreService.isRunning = wasRunning
        core.checkAndSetModes()
        if (wasRunning) core.provideDataToActivity()
    }

    private fun stage(content: FullCopyFile.Content, files: List<FullCopyFile.Entry>) {
        clean()
        val new = Path(home, NEW)
        Path(new, SAVE).mkdirs()
        files.forEach {
            val path = Path(new, it.name)
            path.writeAtomic(it.bytes, durable = true)
            path.setLastModified(it.modifiedMs)
        }
        Path(new, SETTINGS).writeAtomic(content.settings.toString().encodeToByteArray(), durable = true)
    }

    /** How far an exchange got; null = none has begun. */
    private fun state(): String? = Path(home, OLD, STATE).let { if (it.exists()) it.readText() else null }

    private fun mark(state: String) = Path(home, OLD, STATE).writeAtomic(state.encodeToByteArray(), durable = true)

    private fun putAside() {
        Path(home, OLD, SAVE).mkdirs()
        mark(ASIDE)
        move(home, Path(home, OLD))
        mark(SWAP)
    }

    private fun putInPlace() {
        saveDir.mkdirs()
        move(Path(home, NEW), home)
    }

    /** What came in goes, what was put aside returns. Can be ended anywhere and started again. */
    private fun putBack() {
        // Without a state nothing has left its place.
        val state = state() ?: return clean()
        if (state == SWAP) {
            (present() + saveDir.listFiles().orEmpty()).forEach { it.deleteRecursively() }
            mark(ASIDE)
        }
        saveDir.mkdirs()
        move(Path(home, OLD), home)
        clean()
    }

    /** Moves the save, the import files and the price caches of [from] to [to]. */
    private fun move(from: Path, to: Path) {
        Path(from, SAVE).listFiles().orEmpty().filter { it.isFile }.forEach { it.moveTo(Path(to, SAVE, it.name)) }
        from.listFiles().orEmpty().filter { it.isFile && (importFile.matches(it.name) || it.name in priceFiles) }.forEach { it.moveTo(Path(to, it.name)) }
    }

    private fun finish() {
        val stored = Path(home, NEW, SETTINGS)
        val settings = if (stored.exists()) runCatching { Json.parseToJsonElement(stored.readText()) as JsonObject }.getOrNull() else null
        if (settings != null) {
            val written = PreferenceStore.replace(COPIED_SETTINGS.associateWith { key -> (settings[key] as? JsonPrimitive)?.let(::valueOf) })
            runBlocking { withTimeoutOrNull(SETTINGS_WAIT_MS) { written.join() } }
        }
        clean()
    }

    private fun valueOf(json: JsonPrimitive): Any? = if (json.isString) json.content else json.booleanOrNull ?: json.intOrNull

    /** The state goes first: without it nothing is left to finish. */
    private fun clean() {
        Path(home, OLD, STATE).deleteRecursively()
        Path(home, OLD).deleteRecursively()
        Path(home, NEW).deleteRecursively()
    }

    /** The files from before an exchange still wait to be put back; what is stored now would be lost with that. */
    internal val waits: Boolean get() = AppDirs.ready && state().let { it != null && it != DONE }

    /** Drops what an exchange left, for a wipe; false = some of it is still there. */
    internal fun forget(): Boolean {
        runCatching { clean() }.onFailure { FileLog.w(TAG, "What an exchange left could not be deleted: $it") }
        return !Path(home, OLD).exists() && !Path(home, NEW).exists()
    }

    /**
     * Puts an exchange right that its process did not survive; false = it could not, and the save is not whole.
     * Before anything reads the save: the first job of a normal start, and every load behind a closed app.
     */
    internal fun finishInterrupted(): Boolean {
        if (!AppDirs.ready) return true
        try {
            when (state()) {
                null -> if (Path(home, NEW).exists() || Path(home, OLD).exists()) clean()
                DONE -> {
                    FileLog.w(TAG, "Finishing the opening of a copy that was interrupted.")
                    finish()
                    QuoteStores.rereadAll()
                }
                else -> {
                    FileLog.w(TAG, "The opening of a copy was interrupted; the files from before are put back.")
                    putBack()
                    QuoteStores.rereadAll()
                }
            }
        } catch (e: Exception) {
            FileLog.e(TAG, "An interrupted opening could not be put right: $e")
        }
        return state() == null
    }
}
