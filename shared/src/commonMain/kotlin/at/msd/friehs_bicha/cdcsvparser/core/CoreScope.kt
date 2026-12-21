package at.msd.friehs_bicha.cdcsvparser.core

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

/**
 * A process-lifetime scope for the core's background work. A job that
 * throws (a malformed cloud document, a failing store) goes to [onError]:
 * without a handler the exception reaches the thread's uncaught handler,
 * which ends the app. The supervisor keeps the other jobs running.
 */
internal fun coreScope(dispatcher: CoroutineDispatcher, onError: (Throwable) -> Unit): CoroutineScope =
    CoroutineScope(SupervisorJob() + dispatcher + CoroutineExceptionHandler { _, e -> onError(e) })
