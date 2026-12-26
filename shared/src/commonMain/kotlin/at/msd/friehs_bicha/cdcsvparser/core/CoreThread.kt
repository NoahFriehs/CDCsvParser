package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.PlatformThread
import at.msd.friehs_bicha.cdcsvparser.util.awaitBlocking
import at.msd.friehs_bicha.cdcsvparser.util.serialDispatcher
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** The single thread all core work runs on. */
internal object CoreThread {

    /**
     * All core work - and in particular every JNI call into the C++
     * core - runs on this single "cpp-core" thread. The C++
     * TransactionManager is not thread-safe, so the whole JNI surface
     * must stay on one thread; heavy Kotlin-core work (parsing, DB
     * saves) uses it as well.
     *
     * APP-LIFETIME INVARIANT: created once per process and NEVER
     * closed. The C++ state lives for the process lifetime on this
     * thread; a mid-process close would silently wedge every later
     * import (jobs queue on a dead dispatcher, never run, no error,
     * no log). The thread is a daemon, so it costs nothing at
     * process exit.
     */
    val dispatcher: CoroutineDispatcher = serialDispatcher("cpp-core")

    // Compared by identity, not by name: coroutine debug mode renames a
    // thread while it runs a coroutine ("cpp-core @coroutine#7").
    private val thread: Any = runBlocking(dispatcher) { PlatformThread.current() }

    /** Fire-and-forget core work (a re-post); a failure is logged, never thrown. */
    private val jobs = coreScope(dispatcher) { e ->
        FileLog.e("CoreService", "Core task failed: ${e::class.qualifiedName}: ${e.message}")
    }

    private val BUSY_TIMEOUT = 30.seconds

    /** Queues [block] on the core thread without waiting for it. */
    fun submit(block: () -> Unit) {
        jobs.launch { block() }
    }

    /**
     * Runs [block] on the core thread, blocking the caller until it
     * returns. Passes through when already on the core thread.
     *
     * @throws CoreBusyException when the core thread did not answer
     *   within [limit] (a long import holds it; the limit covers the wait and the run); a block that had not
     *   started yet is dropped. Screens read through [coreAnswer] and
     *   write through [coreOrBusy].
     */
    fun <T> run(limit: Duration = BUSY_TIMEOUT, block: () -> T): T {
        if (PlatformThread.current() === thread) return block()
        return awaitBlocking(
            jobs,
            limit,
            onTimeout = { CoreBusyException(IllegalStateException("no answer in $limit")) },
            block = block,
        )
    }
}
