package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.stepCatching
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The price + alert pass both platforms run while the app is closed. */
object BackgroundPass {
    private const val TAG = "BackgroundPass"

    /**
     * Refreshes every quote store, then lets the core check the alerts;
     * [send] delivers the fired lines and returns how many were posted.
     * Blocking network: call it off the main thread. True = new prices.
     */
    suspend fun run(
        refresh: suspend () -> Boolean = { QuoteStores.refreshAll() },
        check: () -> List<String> = { CoreService.alertPass() },
        send: suspend (List<String>) -> Int,
    ): Boolean {
        // A warm process refreshes what it already priced, a cold one (the
        // app was closed) what the persisted core holds; each store keeps
        // its own TTL + cooldown.
        val ok = refresh()
        // iOS ends a turn while the blocking refresh runs on: no check for a pass that is over.
        currentCoroutineContext().ensureActive()
        FileLog.d(TAG, "Background price refresh done, ok=$ok")
        if (shouldRunAlertCheck(ok) { CoreService.holdsPriced() }) runAlertPass(check, send)
        return ok
    }

    /**
     * Never fails the pass: a failure is logged, the state keeps latching in
     * the core.
     */
    private suspend fun runAlertPass(check: () -> List<String>, send: suspend (List<String>) -> Int) {
        stepCatching {
            val fired = check()
            // The core does not report a crossing twice: what it gave out is sent, also when the turn ends now.
            val sent = if (fired.isEmpty()) 0 else withContext(NonCancellable) { send(fired) }
            FileLog.i(TAG, "Alert pass: ${fired.size} crossing(es), $sent notification(s).")
        }.onFailure { FileLog.e(TAG, "Alert pass failed (the core's latch state stays intact): $it") }
    }

    /**
     * The alert-hook decision: the core's state machine evaluates ONLY when
     * the price pass produced fresh values - a no-op tick (a blackout, a
     * failed bulk fetch) must not evaluate (the latency ceiling is the pass
     * cadence). A model that [holdsPriced] nothing (bank or card files only)
     * has no pass to wait for: its budgets are checked on every tick.
     */
    fun shouldRunAlertCheck(passProducedFreshValues: Boolean, holdsPriced: () -> Boolean): Boolean =
        passProducedFreshValues || !runCatching(holdsPriced).getOrDefault(true)
}
