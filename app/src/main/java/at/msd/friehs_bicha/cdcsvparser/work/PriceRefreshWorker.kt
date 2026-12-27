package at.msd.friehs_bicha.cdcsvparser.work

import kotlinx.coroutines.withTimeoutOrNull
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import at.msd.friehs_bicha.cdcsvparser.BuildConfig
import at.msd.friehs_bicha.cdcsvparser.alerting.Alerts
import at.msd.friehs_bicha.cdcsvparser.core.BackgroundPass
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.openSecurities
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.FundHoldings
import at.msd.friehs_bicha.cdcsvparser.sync.SyncRunner
import at.msd.friehs_bicha.cdcsvparser.util.stepCatching
import at.msd.friehs_bicha.cdcsvparser.widget.MonthWidgetStore
import at.msd.friehs_bicha.cdcsvparser.widget.WidgetStore
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Periodic background price refresh.
 *
 * Keeps the on-device price cache warm for users who open the app after it
 * has been closed for hours: the in-app flows (parse screen,
 * `refreshPricesIfStale`) already drive prices while the app is visible -
 * this job is the "still fresh on open" part.
 *
 * Runs through [BackgroundPass], so every store obeys exactly the
 * same rate-limit state machine as the in-app passes (429 escalation +
 * blackout = fast-fail; no sleeps ever). With the app closed (a fresh
 * process, empty cache) it prices what the persisted core holds — the core
 * is loaded from its save files, only with "Store data local" on; with no
 * stored model the tick is a no-op.
 *
 * The price pass is also the alert pass: after a pass that produced FRESH
 * values the core's alert state machine runs on the cpp-core thread (the
 * core owns the state, the math and the persistence) and every crossing
 * is delivered as a notification. A no-op pass (a 429 blackout tick, a
 * failed bulk fetch) invokes the check NOT at all - the alerts then wait
 * for the next real pass (documented; the state keeps latching in the core
 * meanwhile, so nothing is lost, at most the notification waits).
 *
 * Interval: 6 h in release (the WorkManager system job then also honors
 * charging/idle windows); the 15-minute minimum in debug builds so the
 * worker is observable on the emulator.
 */
class PriceRefreshWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ok = BackgroundPass.run { Alerts.send(it) }
        if (ok) {
            // The closes of the days the app stayed closed: without them "since yesterday" spans all of those days.
            stepCatching { withTimeoutOrNull(CLOSES_TIMEOUT_MS) { PriceHistoryPass.refreshCloses(CoreService.walletSeries()) } }
                .onFailure { FileLog.e(TAG, "Closes refresh failed: $it") }
            // Fresh prices: the home-screen widget repeats the new figures.
            stepCatching { WidgetStore.fromCore(applicationContext) }
                .onFailure { FileLog.e(TAG, "Widget snapshot failed: $it") }
        }
        // The month widget does not wait for prices: a new month or a
        // background sync changes its figures.
        stepCatching { MonthWidgetStore.fromCore(applicationContext) }
            .onFailure { FileLog.e(TAG, "Month widget snapshot failed: $it") }
        // Also without new figures: the time and the "old" mark are worked out while drawing.
        stepCatching {
            WidgetStore.redraw(applicationContext)
            MonthWidgetStore.redraw(applicationContext)
        }
        // The steps below block: a worker stopped by now must not start them.
        currentCoroutineContext().ensureActive()
        // The fund compositions of the held ETFs: each is due once a month.
        runCatching { FundHoldings.refresh(CoreService.openSecurities()) }
            .onFailure { FileLog.e(TAG, "Fund holdings refresh failed: $it") }
        // Connected sources last: their paced calls can take minutes, and
        // the prices, alerts and widget above must not wait for them. A
        // coin new from the sync is priced on the next pass.
        currentCoroutineContext().ensureActive()
        runCatching { SyncRunner.syncAll() }
            .onFailure { FileLog.e(TAG, "Source sync failed: $it") }
        // Periodic + always success: the next tick retries, and the
        // 429 fast-fail gates inside the provider make a throttled retry
        // a cheap no-op instead of a network storm (an alert-pass
        // failure above is logged and swallowed the same way - the
        // core's latch state is never corrupted by a failed delivery).
        return Result.success()
    }

    companion object {
        const val TAG = "PriceRefreshWorker"
        const val UNIQUE_ID = "cdc_price_refresh"

        /** The widget waits this long for the closes; the pass itself runs on. */
        private const val CLOSES_TIMEOUT_MS = 90_000L

        /** Enqueues (or updates in place, its interval running on) the unique periodic refresh job. */
        fun enqueue(applicationContext: Context) {
            val minutes: Long = if (BuildConfig.DEBUG) 15 else 6 * 60
            val request = PeriodicWorkRequestBuilder<PriceRefreshWorker>(
                minutes,
                TimeUnit.MINUTES
            )
                // Offline at the tick: it waits for the network, not for the next interval.
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .build()
            WorkManager.getInstance(applicationContext)
                .enqueueUniquePeriodicWork(UNIQUE_ID, ExistingPeriodicWorkPolicy.UPDATE, request)
            FileLog.i(TAG, "Enqueued price refresh periodic work (every $minutes min).")
        }

        /**
         * DEBUG builds only: runs the worker ONCE right now (a one-shot
         * beside the periodic job) so the price + alert pass is
         * testable without waiting for the interval. Release builds are
         * a no-op (the flag is also why the whole block strips).
         */
        fun runOnceNow(context: Context) {
            if (!BuildConfig.DEBUG) return
            val request = OneTimeWorkRequestBuilder<PriceRefreshWorker>().build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_ID + "_once", ExistingWorkPolicy.REPLACE, request)
            FileLog.i(TAG, "Enqueued a one-shot price refresh (debug trigger).")
        }
    }
}
