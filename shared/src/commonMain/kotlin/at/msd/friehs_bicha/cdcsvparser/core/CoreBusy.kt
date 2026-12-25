package at.msd.friehs_bicha.cdcsvparser.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.IO

/** The core thread did not answer in time: a long import holds it. */
class CoreBusyException(cause: Throwable) : RuntimeException("core thread busy", cause)

/** The "busy, try again" signal the app shell shows as a snackbar. */
object CoreBusy {
    private val _events = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val events: SharedFlow<Unit> = _events.asSharedFlow()

    fun report() {
        _events.tryEmit(Unit)
    }
}

/** [block]; null when the core thread was busy, after the busy snackbar was asked for. */
inline fun <T> orBusy(block: () -> T): T? =
    try {
        block()
    } catch (_: CoreBusyException) {
        CoreBusy.report()
        null
    }

/** [orBusy] off the main thread, for what the user can tap again (a save, a delete). */
suspend fun <T> coreOrBusy(block: suspend () -> T): T? = withContext(Dispatchers.IO) { orBusy { block() } }

/**
 * [block], repeated until the core answers; the busy snackbar is asked for once.
 * For a figure that follows the core's posts: the rest of a long post can outlast
 * one read's limit, and no later post would correct the old figure.
 */
suspend fun <T> untilCoreAnswers(block: suspend () -> T): T {
    var reported = false
    while (true) {
        try {
            return block()
        } catch (_: CoreBusyException) {
            if (!reported) CoreBusy.report()
            reported = true
        }
        delay(BUSY_RETRY_MS)
    }
}

/** [untilCoreAnswers] off the main thread: what an effect reads through, as it runs once per key. */
suspend fun <T> coreAnswer(block: suspend () -> T): T = withContext(Dispatchers.IO) { untilCoreAnswers(block) }

private const val BUSY_RETRY_MS = 1_000L
