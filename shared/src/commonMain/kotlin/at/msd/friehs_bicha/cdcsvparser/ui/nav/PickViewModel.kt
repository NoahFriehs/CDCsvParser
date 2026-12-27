package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.core.CoreBusy
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.platform.PickedFile
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path

/** A picked file whose type neither its content nor an earlier pick decides. */
data class PickQuestion(
    val file: Path,
    val dedup: Boolean,
    /** Which dialog asks: the type list, else the mapping editor (an unknown file is most likely a new format). */
    val askType: Boolean = false,
    val draftId: String = "u${nowMs()}",
)

/** Where the open question outlives the process: Android may end it while the dialog waits. */
interface OpenPick {
    fun load(): PickQuestion?
    fun save(question: PickQuestion?)
}

/** What a pick came to: files that could not be read, files of an unknown type, and whether an import started. */
data class PickResult(val failed: Int, val unknown: Int, val started: Boolean, /** Full copies among them: Settings opens those. */ val copies: Int = 0)

/**
 * A pick from the file picker to its import. In a view model: a
 * language switch in between recreates the activity, and the files were
 * stored but never imported, or the open question was gone.
 */
class PickViewModel(
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val store: (PickedFile) -> Pair<Path, Boolean> = ImportDispatch::storePicked,
    private val undecided: (Path) -> Boolean = ImportDispatch::typeUndecided,
    private val discard: (Path, Boolean) -> Unit = ImportDispatch::discardPick,
    private val importAll: (List<Pair<Path, Boolean>>) -> Unit = ImportDispatch::importStoredAll,
    private val open: OpenPick = StoredOpenPick,
) : ViewModel() {

    /** The picked files are read and checked. */
    var reading by mutableStateOf(false)
        private set
    var question by mutableStateOf<PickQuestion?>(null)
        private set

    /** The question kept from before a kill, while another one or a read goes first. */
    private var waiting: PickQuestion? = null

    /** Shown once, then [consumed]. */
    var result by mutableStateOf<PickResult?>(null)
        private set

    init {
        viewModelScope.launch {
            val left = withContext(io) {
                val stored = open.load() ?: return@withContext null
                // Busy or unreadable: asking once more loses nothing.
                val ask = runCatching { undecided(stored.file) }.getOrDefault(true)
                stored to ask
            } ?: return@launch
            val (stored, ask) = left
            when {
                // A new pick made meanwhile goes first.
                ask && (question != null || reading) -> waiting = stored
                ask -> question = stored
                question == null -> open.save(null)
            }
        }
    }

    /** Shows [next], else the question that waited. */
    private fun ask(next: PickQuestion?) {
        question = next ?: waiting.also { waiting = null }
        open.save(question)
    }

    fun picked(files: List<PickedFile>) {
        if (files.isEmpty()) return
        reading = true
        viewModelScope.launch {
            var failed = 0
            var copies = 0
            // Reading a PDF's text and the type check (it joins the core
            // thread, busy during an import) run off the main thread.
            val stored = withContext(io) {
                files.mapNotNull { file ->
                    when (val outcome = checkPick({ store(file) }, undecided, discard)) {
                        is PickOutcome.Stored -> outcome
                        PickOutcome.Busy -> {
                            CoreBusy.report()
                            null
                        }
                        is PickOutcome.Failed -> {
                            FileLog.e("PickViewModel", "Error handling selected file: ${outcome.message}")
                            if (outcome.message == ImportDispatch.WHOLE_COPY) copies++ else failed++
                            null
                        }
                    }
                }
            }
            reading = false
            val single = stored.singleOrNull()
            if (files.size == 1 && single != null && single.undecided) {
                ask(PickQuestion(single.file, single.dedup))
                return@launch
            }
            ImportDispatch.forgetOriginal()
            // An unknown file needs the mapping editor, which maps one file at a time.
            val (unknown, known) = stored.partition { it.undecided }
            unknown.forEach { discard(it.file, it.dedup) }
            if (known.isNotEmpty()) importAll(known.map { it.file to it.dedup })
            result = PickResult(failed, unknown.size, started = known.isNotEmpty(), copies)
            if (waiting != null) ask(null)
        }
    }

    fun consumed() {
        result = null
    }

    /** The user says the file is one of the known exports. */
    fun askType() {
        ask(question?.copy(askType = true))
    }

    fun answered() {
        ask(null)
        ImportDispatch.forgetOriginal()
    }

    fun cancel() {
        question?.let { discard(it.file, it.dedup) }
        ask(null)
        ImportDispatch.forgetOriginal()
    }

    fun pickType(type: AppType) {
        question?.let { ImportDispatch.importStored(it.file, it.dedup, type) }
        ask(null)
        ImportDispatch.forgetOriginal()
    }
}
