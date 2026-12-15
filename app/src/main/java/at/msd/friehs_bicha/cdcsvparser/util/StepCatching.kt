package at.msd.friehs_bicha.cdcsvparser.util

import kotlin.coroutines.cancellation.CancellationException

/**
 * [runCatching] for a suspend step whose failure is logged and skipped. A
 * cancellation is not a failure: it is rethrown so a stopped coroutine (a
 * worker the system stopped) stops instead of running its next steps.
 */
suspend inline fun <T> stepCatching(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }
