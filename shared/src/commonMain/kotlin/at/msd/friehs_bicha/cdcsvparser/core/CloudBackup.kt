package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What became of one cloud save. */
enum class CloudSaveResult {
    WRITTEN,

    /** The cloud holds a backup this device never loaded or wrote: nothing was written. */
    NOT_LOADED_HERE,

    /** No connection: nothing was written, the next start or import tries again. */
    OFFLINE,
    FAILED,

    /** The model does not fit one cloud document: the old backup stays, and trying again changes nothing. */
    TOO_LARGE,

    /** All data was deleted while the save waited or ran: it says nothing about the backup any more. */
    WIPED,
}

/**
 * Whether the cloud copy follows this device. Every write carries a random
 * revision; the device remembers the ones it loaded or wrote, so a backup
 * from elsewhere is never replaced without asking.
 */
object CloudBackup {

    private val documentLock = Mutex()

    /**
     * Runs [block] alone: a save reads the stored key and writes the
     * document, a key change writes the document and stores the key. Mixed,
     * the document ends under a key the device no longer has.
     */
    suspend fun <T> exclusive(block: suspend () -> T): T = documentLock.withLock { block() }

    /** [exclusive] for a save asked for at [epoch] (a [WipeEpoch] of all data); null = the data was deleted meanwhile, nothing ran. */
    suspend fun <T : Any> exclusiveUnlessWiped(epoch: Long, block: suspend () -> T): T? =
        exclusive { if (WipeEpoch.currentData() == epoch) block() else null }

    /** The state after the model changed here without an upload. */
    fun afterLocalChange(state: State): State = if (state == State.CURRENT) State.WAITING else state

    private val changeCount = atomic(0L)

    /** How often the model changed here without an upload; read when an upload takes the model. */
    val changes: Long get() = changeCount.value

    /** The model changed without an upload (a sync, an entry made by hand): the cloud copy is behind until the next one. */
    fun changedHere() {
        changeCount.incrementAndGet()
        state = afterLocalChange(state)
    }

    enum class State { CURRENT, WAITING, ASK, FAILED, TOO_LARGE }

    /** The open question; [canAdd] = the local files can be added to the loaded backup. */
    data class Question(val canAdd: Boolean)

    private val _question = MutableStateFlow<Question?>(null)
    val question: StateFlow<Question?> = _question.asStateFlow()

    private val _states by lazy { MutableStateFlow(storedState()) }
    val states: StateFlow<State> get() = _states

    var state: State
        get() = storedState()
        private set(value) {
            ServicePrefs.cloudBackupState = value.name
            _states.value = value
        }

    private val _lastBackups by lazy { MutableStateFlow(ServicePrefs.cloudBackupAt) }

    /** When this device last wrote the signed-in account's backup (epoch ms); 0 = not known. */
    val lastBackups: StateFlow<Long> get() = _lastBackups

    private fun backedUpAt(ms: Long) {
        ServicePrefs.cloudBackupAt = ms
        _lastBackups.value = ms
    }

    /** The time belongs to the account that signed out. */
    fun signedOut() = backedUpAt(0)

    /** After the settings were wiped. */
    fun refresh() {
        _states.value = storedState()
        _lastBackups.value = ServicePrefs.cloudBackupAt
    }

    private fun storedState() = State.entries.firstOrNull { it.name == ServicePrefs.cloudBackupState } ?: State.CURRENT

    /**
     * May this device replace the document? [revision] = the document's
     * ("" = one from before revisions existed), null = there is none;
     * [known] = the revisions this device loaded or wrote for the account.
     */
    fun mayReplace(revision: String?, known: List<String>): Boolean =
        revision == null || revision in known

    /** The files to import again on top of a loaded backup; null = one is a whole model itself and would replace it. */
    fun filesToAdd(model: List<String>, typeOfFile: (String) -> AppType?): List<String>? =
        model.takeIf { files -> files.none { typeOfFile(it) == AppType.OwnExport } }

    /** The state after a save; null = it says nothing about the backup. */
    fun stateAfter(result: CloudSaveResult): State? = when (result) {
        CloudSaveResult.WRITTEN -> State.CURRENT
        CloudSaveResult.NOT_LOADED_HERE -> State.ASK
        CloudSaveResult.OFFLINE -> State.WAITING
        CloudSaveResult.FAILED -> State.FAILED
        CloudSaveResult.TOO_LARGE -> State.TOO_LARGE
        CloudSaveResult.WIPED -> null
    }

    /** [changesBefore] = [changes] when the upload took the model: a change since then is not in it. */
    fun saved(result: CloudSaveResult, canAdd: Boolean, changesBefore: Long = changes) {
        val after = stateAfter(result) ?: return
        if (result == CloudSaveResult.WRITTEN) backedUpAt(nowMs())
        state = if (changes != changesBefore) afterLocalChange(after) else after
        _question.value = if (state == State.ASK) Question(canAdd) else null
    }

    fun loaded() {
        state = State.CURRENT
        _question.value = null
    }

    /** Answered or put off; [state] keeps an open question for Settings. */
    fun close() {
        _question.value = null
    }
}
