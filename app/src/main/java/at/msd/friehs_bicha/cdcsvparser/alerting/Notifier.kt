package at.msd.friehs_bicha.cdcsvparser.alerting

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.AlertDirection
import at.msd.friehs_bicha.cdcsvparser.app.FiredLine
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_direction_above
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_direction_below
import at.msd.friehs_bicha.cdcsvparser.ui.activity.StartingActivity
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.blockingText

/**
 * The delivery channel of the core's alert pass: ONE notification
 * channel ("Price & goal alerts") and the rendering of the core's FIRED
 * lines. The core owns the state, the thresholds and the math - the
 * lines are the whole contract, and each line carries the values to
 * show (the app never recomputes anything). Tapping a notification
 * launches the app (the existing behavior - no deep links invented).
 *
 * Posting from a WorkManager worker is a plain local post (no network,
 * no alarm) - the always-success worker contract is unaffected.
 */
object Notifier : AlertNotifier {
    private const val TAG = "AlertNotifier"
    private const val CHANNEL_ID = "price_goal_alerts"

    override fun send(firedLines: List<String>): Int = sendAlertNotifications(App.instance, firedLines)

    /**
     * Creates the channel when it does not exist yet (idempotent; called
     * once per delivery batch).
     */
    private fun ensureChannel(context: Context) {
        val channel = NotificationChannelCompat.Builder(
            CHANNEL_ID,
            NotificationManagerCompat.IMPORTANCE_DEFAULT,
        )
            .setName(context.getString(R.string.alert_channel_name))
            .build()
        NotificationManagerCompat.from(context).createNotificationChannel(channel)
    }

    private fun launchIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, StartingActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    /**
     * A stable notification id per alert (kind + alert id): a re-fire of
     * the SAME alert after its re-arm replaces the old notification
     * instead of stacking one on top (the state is edge-triggered, so at
     * most one live notification per alert exists at a time).
     */
    private fun notificationId(kind: String, alertId: String): Int =
        (kind.hashCode() * 31 + alertId.hashCode()) and 0x7FFFFFFF

    /**
     * Renders + posts the core's FIRED lines: one notification per
     * crossing of this pass (the latched automaton is core-side, so a
     * pass never fires the same alert twice). Returns the number of
     * notifications posted. A line that does not parse is logged and
     * skipped (a contract drift, not an expected state).
     */
    fun sendAlertNotifications(context: Context, firedLines: List<String>): Int {
        val appContext = context.applicationContext
        val manager = NotificationManagerCompat.from(appContext)
        if (!manager.areNotificationsEnabled()) {
            // Delivery is blocked (permission denied or notifications
            // switched off in the system settings): the crossings stay
            // LATCHED in the core - only the notification is missed,
            // and granting later resumes delivery at the next crossing.
            FileLog.i(TAG, "Notifications blocked: ${firedLines.size} crossing(s) latched in the core; the notifications wait for the permission.")
            return 0
        }
        ensureChannel(appContext)
        var sent = 0
        for (line in firedLines) {
            val fired = FiredLine.parse(line) ?: run {
                FileLog.e(TAG, "Unparseable FIRED line (contract drift?): ${line.substringBefore(';')}, ${line.count { it == ';' } + 1} fields")
                continue
            }
            val title: String
            val body: String
            val id: Int
            when (fired) {
                is FiredLine.Price -> {
                    val directionText = blockingText(
                        if (fired.direction == AlertDirection.Above)
                            Res.string.alert_direction_above
                        else
                            Res.string.alert_direction_below,
                    )
                    title = appContext.getString(R.string.alert_price_title, fired.symbol)
                    body = appContext.getString(
                        R.string.alert_price_body,
                        fired.symbol,
                        StringHelper.formatPrice(fired.priceEur, respectPrivacy = false),
                        directionText,
                        StringHelper.formatPrice(fired.thresholdEur, respectPrivacy = false),
                    )
                    id = notificationId("P", fired.id)
                }
                is FiredLine.Goal -> {
                    title = appContext.getString(R.string.alert_goal_title)
                    body = appContext.getString(
                        R.string.alert_goal_body,
                        fired.label,
                        StringHelper.formatAmountToString(fired.currentEur, respectPrivacy = false),
                        StringHelper.formatAmountToString(fired.targetEur, respectPrivacy = false),
                    )
                    id = notificationId("G", fired.id)
                }
                is FiredLine.Budget -> {
                    val category = blockingText(categoryLabelRes(fired.category))
                    title = appContext.getString(
                        if (fired.level >= 100) R.string.alert_budget_over_title else R.string.alert_budget_near_title,
                        category,
                    )
                    body = appContext.getString(
                        R.string.alert_budget_body,
                        StringHelper.formatAmountToString(fired.spentEur, respectPrivacy = false),
                        StringHelper.formatAmountToString(fired.limitEur, respectPrivacy = false),
                        category,
                    )
                    // One notification per budget: the 100 % one replaces the 80 % one.
                    id = notificationId("B", fired.id)
                }
                is FiredLine.Raise -> {
                    // Switched off: the core latched the raise all the same,
                    // so switching on later posts only the raises after it.
                    if (!UiPrefs.raiseAlerts) continue
                    title = appContext.getString(
                        R.string.alert_raise_title,
                        fired.partner.ifEmpty { fired.creditor.ifEmpty { fired.mandate } },
                    )
                    body = appContext.getString(
                        R.string.alert_raise_body,
                        StringHelper.formatAmountToString(fired.prevEur, respectPrivacy = false),
                        StringHelper.formatAmountToString(fired.lastEur, respectPrivacy = false),
                        DateFormats.day(fired.lastDay),
                    )
                    id = notificationId("R", fired.id)
                }
            }
            val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(launchIntent(appContext, id))
                .build()
            try {
                manager.notify(id, notification)
            } catch (e: SecurityException) {
                // The permission can be revoked between the check above
                // and the post (the state keeps latching in the core).
                FileLog.w(TAG, "Posting rejected (permission revoked during the pass): $e")
                continue
            }
            FileLog.i(TAG, "Posted ${fired::class.simpleName} notification")
            sent++
        }
        return sent
    }
}
