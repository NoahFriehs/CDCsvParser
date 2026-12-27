package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.alerting.IosAlerts
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.platform.isDebugBuild
import kotlinx.atomicfu.atomic
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.NSNotificationCenter
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.UIKit.UIApplicationDidEnterBackgroundNotification

/**
 * The background price refresh. iOS decides when it runs, if at all: the
 * interval is the earliest time, and an app that is rarely opened gets few
 * turns. A turn lasts about 30 seconds.
 */
@OptIn(ExperimentalForeignApi::class)
internal object IosBackgroundRefresh {
    private const val TAG = "IosBackgroundRefresh"

    /** Also listed in the app's Info.plist; iOS refuses any other. */
    private const val TASK_ID = "at.msd.friehs.cdcsvparser.refresh"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** iOS takes the handler only until the app has finished launching. */
    fun start() {
        val taken = BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(TASK_ID, usingQueue = null) { task -> task?.let(::run) }
        if (!taken) {
            FileLog.w(TAG, "The background refresh was not registered.")
            return
        }
        NSNotificationCenter.defaultCenter.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, null) { schedule() }
    }

    /** One request per id: a new one replaces the waiting one. */
    private fun schedule() {
        val request = BGAppRefreshTaskRequest(TASK_ID)
        val minutes = if (isDebugBuild) 15 else 6 * 60
        request.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(minutes * 60.0)
        // Refused with the setting "Background App Refresh" off, and on a simulator.
        if (!BGTaskScheduler.sharedScheduler.submitTaskRequest(request, error = null)) FileLog.i(TAG, "No background refresh: iOS refused the request.")
    }

    private fun run(task: BGTask) {
        // First: a turn that is cut short must not be the last one.
        schedule()
        val ended = atomic(false)
        fun end(success: Boolean) {
            if (ended.compareAndSet(expect = false, update = true)) task.setTaskCompletedWithSuccess(success)
        }
        val work = scope.launch { BackgroundPass.run(send = IosAlerts::send) }
        task.expirationHandler = {
            work.cancel()
            // A network call in progress does not stop at once, and iOS ends an app that answers late.
            end(false)
        }
        work.invokeOnCompletion { end(it == null) }
    }
}
