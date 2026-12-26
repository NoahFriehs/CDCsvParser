package at.msd.friehs_bicha.cdcsvparser.alerting

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import at.msd.friehs_bicha.cdcsvparser.app.FiredLine
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.nav.RequestedScreen
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScreenRequest
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatus
import platform.UserNotifications.UNAuthorizationStatusDenied
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Posts the core's fired alerts as local notifications, and holds the user's answer to them. */
internal object IosAlerts {
    private const val TAG = "IosAlerts"
    private const val SCREEN_KEY = "screen"

    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    /** The center holds its delegate weakly. */
    private val delegate = AlertDelegate()

    /** The system's answer, as last read; null = not read yet. Main thread only. */
    var permission by mutableStateOf<UNAuthorizationStatus?>(null)
        private set

    /** Not known yet counts as allowed: no warning for the moment until it is. */
    val allowed: Boolean
        get() = permission.let { it == null || it != UNAuthorizationStatusDenied && it != UNAuthorizationStatusNotDetermined }

    /** Before the launch ends: a tap that starts the app is delivered right after it. */
    fun start() {
        center.delegate = delegate
        readPermission()
    }

    fun readPermission(onRead: () -> Unit = {}) = center.getNotificationSettingsWithCompletionHandler { settings ->
        val status = settings?.authorizationStatus
        dispatch_async(dispatch_get_main_queue()) {
            if (status != null) permission = status
            onRead()
        }
    }

    /** Shows the system's question; false = it was answered before, [onAnswer] does not run. */
    fun ask(onAnswer: () -> Unit): Boolean {
        val known = permission
        if (known != null && known != UNAuthorizationStatusNotDetermined) return false
        center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { _, error ->
            if (error != null) FileLog.w(TAG, "Asking for notifications failed: ${error.localizedDescription}")
            readPermission(onAnswer)
        }
        return true
    }

    /** Posts [firedLines] and waits until the system has them; returns how many it took. */
    suspend fun send(firedLines: List<String>): Int {
        var sent = 0
        for (line in firedLines) {
            val fired = FiredLine.parse(line)
            if (fired == null) {
                FileLog.e(TAG, "Unparseable FIRED line (contract drift?): ${line.substringBefore(';')}, ${line.count { it == ';' } + 1} fields")
                continue
            }
            val message = alertMessage(fired) ?: continue
            if (post(message)) sent++
        }
        return sent
    }

    /** False = refused, e.g. without the permission: the crossing stays latched in the core. */
    private suspend fun post(message: AlertMessage): Boolean {
        val content = UNMutableNotificationContent().apply {
            setTitle(message.title)
            setBody(message.body)
            setSound(UNNotificationSound.defaultSound)
            message.screen?.let { setUserInfo(mapOf<Any?, Any>(SCREEN_KEY to it.name)) }
        }
        val request = UNNotificationRequest.requestWithIdentifier("${message.kind}/${message.alertId}", content, trigger = null)
        return suspendCancellableCoroutine { waiting ->
            center.addNotificationRequest(request) { error ->
                if (error != null) FileLog.w(TAG, "Notification not posted: ${error.localizedDescription}")
                if (waiting.isActive) waiting.resume(error == null)
            }
        }
    }

    private class AlertDelegate : NSObject(), UNUserNotificationCenterDelegateProtocol {

        /** With the app open iOS shows nothing unless told to. */
        override fun userNotificationCenter(
            center: UNUserNotificationCenter,
            willPresentNotification: UNNotification,
            withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
        ) = withCompletionHandler(
            UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionList or UNNotificationPresentationOptionSound,
        )

        override fun userNotificationCenter(
            center: UNUserNotificationCenter,
            didReceiveNotificationResponse: UNNotificationResponse,
            withCompletionHandler: () -> Unit,
        ) {
            val asked = didReceiveNotificationResponse.notification.request.content.userInfo[SCREEN_KEY] as? String
            RequestedScreen.entries.firstOrNull { it.name == asked }?.let(ScreenRequest::open)
            withCompletionHandler()
        }
    }
}
