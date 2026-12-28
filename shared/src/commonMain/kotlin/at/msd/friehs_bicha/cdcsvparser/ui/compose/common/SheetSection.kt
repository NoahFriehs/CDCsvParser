package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.core.sheetDeleteEntry
import at.msd.friehs_bicha.cdcsvparser.core.sheetLines
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost

/**
 * One core sheet kind as an editable list section: the lines, their parsed
 * rows and the core writes. Every core hop (a blocking join, an upsert is a
 * full state file write) runs off the main thread; a busy core keeps the
 * shown state. [onChanged] runs after each landed write; the core host posts
 * again itself when a posted figure reads the kind.
 */
@Stable
class SheetSection<T : Any>(
    private val kind: String,
    private val parse: (String) -> T?,
    private val idOf: (T) -> String,
    private val read: () -> List<String> = { CoreService.sheetLines(kind) },
    private val write: (String) -> Boolean = { CoreService.sheetUpsert(it) },
    private val onChanged: () -> Unit,
) {
    var lines by mutableStateOf<List<String>>(emptyList())

    /** The core answered once: until then an empty list says nothing about the entries. */
    var loaded by mutableStateOf(false)
        private set

    /** The core validator refused the dialog's last line: the dialog stays open, flagged. */
    var coreRejected by mutableStateOf(false)

    private val parsed: List<Pair<T, String>> by derivedStateOf {
        lines.mapNotNull { line -> parse(line)?.let { it to line } }
    }
    private val lineById: Map<String, String> by derivedStateOf {
        buildMap { parsed.forEach { (row, line) -> getOrPut(idOf(row)) { line } } }
    }

    val rows: List<T> by derivedStateOf { parsed.map { it.first } }

    /** The entry's own line: an undo writes it back unchanged. */
    fun lineOf(row: T): String? = lineById[idOf(row)]

    suspend fun load() {
        lines = coreAnswer { read() }
        loaded = true
    }

    /** Takes lines the caller read itself. */
    fun show(read: List<String>) {
        lines = read
        loaded = true
    }

    private suspend fun reload() {
        load()
        onChanged()
    }

    /** Stores [line]: true = landed, false = refused by the core ([coreRejected]), null = busy. */
    suspend fun upsert(line: String): Boolean? {
        val ok = coreOrBusy { write(line) } ?: return null
        coreRejected = !ok
        if (ok) reload()
        return ok
    }

    /** Stores [lines] and reloads once: false = the core refused one ([coreRejected]; the others landed), null = busy at the first. */
    suspend fun upsertAll(lines: List<String>): Boolean? {
        val ok = coreOrBusy { lines.map { write(it) } } ?: return null
        coreRejected = ok.any { !it }
        if (ok.any { it }) reload()
        return ok.all { it }
    }

    /** true = deleted, false = refused, null = busy. */
    suspend fun delete(row: T): Boolean? {
        val ok = coreOrBusy { CoreService.sheetDeleteEntry(kind + idOf(row)) }
        if (ok == true) reload()
        return ok
    }

    /** The undo of a delete: writes [line] back. */
    fun undoOf(line: String): suspend () -> Boolean? = {
        val ok = coreOrBusy { write(line) }
        if (ok == true) reload()
        ok
    }
}

/** A [SheetSection] of [kind], loaded when it enters the screen and after each model post ([load] false = the caller loads). */
@Composable
fun <T : Any> rememberSheetSection(
    kind: String,
    parse: (String) -> T?,
    idOf: (T) -> String,
    onChanged: () -> Unit = {},
    load: Boolean = true,
): SheetSection<T> {
    val currentOnChanged by rememberUpdatedState(onChanged)
    val section = remember(kind) { SheetSection(kind, parse, idOf) { currentOnChanged() } }
    // A new model brings its entries.
    if (load) {
        val post = rememberModelPost()
        LaunchedEffect(section, post) { section.load() }
    }
    return section
}

/**
 * What the add / edit dialog of a [section] asks of it. A refused line keeps
 * the dialog open with the input intact; [close] takes it off the screen.
 */
class EntryDialogCalls(
    private val section: SheetSection<*>,
    private val once: SaveOnce,
    private val close: () -> Unit,
) {
    val coreRejected: Boolean get() = section.coreRejected
    val saving: Boolean get() = once.saving

    /** The input changed: the refusal was about the old one. */
    fun edited() {
        section.coreRejected = false
    }

    fun dismiss() {
        close()
        section.coreRejected = false
    }

    fun save(line: String) = once { if (section.upsert(line) == true) close() }
}
