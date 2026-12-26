package at.msd.friehs_bicha.cdcsvparser.alerting

import at.msd.friehs_bicha.cdcsvparser.app.AlertDirection
import at.msd.friehs_bicha.cdcsvparser.app.FiredLine
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_budget_body
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_budget_near_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_budget_over_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_direction_above
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_direction_below
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_goal_body
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_goal_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_price_body
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_price_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_raise_body
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_raise_title
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.nav.RequestedScreen
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.blockingText
import org.jetbrains.compose.resources.StringResource

/**
 * What one FIRED line of the core says to the user. [kind] + [alertId] name
 * the alert: a later message of the same one replaces the earlier. [screen]
 * is where its figures are; null = the overview.
 */
data class AlertMessage(
    val kind: String,
    val alertId: String,
    val title: String,
    val body: String,
    val screen: RequestedScreen? = null,
)

/**
 * The message for [fired], null when the user switched its kind off. The
 * amounts are shown in the privacy mode too: an alert without its figure says
 * nothing. Reads the texts blocking: call it off the main thread.
 */
fun alertMessage(fired: FiredLine, text: (StringResource, Array<out Any>) -> String = { res, args -> blockingText(res, *args) }): AlertMessage? {
    fun say(res: StringResource, vararg args: Any) = text(res, args)
    fun amount(eur: Double) = StringHelper.formatAmountToString(eur, respectPrivacy = false)
    fun price(eur: Double) = StringHelper.formatPrice(eur, respectPrivacy = false)
    return when (fired) {
        is FiredLine.Price -> {
            val direction = say(if (fired.direction == AlertDirection.Above) Res.string.alert_direction_above else Res.string.alert_direction_below)
            AlertMessage(
                "P", fired.id,
                say(Res.string.alert_price_title, fired.symbol),
                say(Res.string.alert_price_body, fired.symbol, price(fired.priceEur), direction, price(fired.thresholdEur)),
            )
        }
        is FiredLine.Goal -> AlertMessage(
            "G", fired.id,
            say(Res.string.alert_goal_title),
            say(Res.string.alert_goal_body, fired.label, amount(fired.currentEur), amount(fired.targetEur)),
            RequestedScreen.NET_WORTH,
        )
        is FiredLine.Budget -> {
            val category = say(categoryLabelRes(fired.category))
            // One message per budget: the 100 % one replaces the 80 % one.
            AlertMessage(
                "B", fired.id,
                say(if (fired.level >= 100) Res.string.alert_budget_over_title else Res.string.alert_budget_near_title, category),
                say(Res.string.alert_budget_body, amount(fired.spentEur), amount(fired.limitEur), category),
                RequestedScreen.SPENDING,
            )
        }
        is FiredLine.Raise -> {
            // Switched off: the core latched the raise all the same, so
            // switching on later posts only the raises after it.
            if (!UiPrefs.raiseAlerts) return null
            AlertMessage(
                "R", fired.id,
                say(Res.string.alert_raise_title, fired.partner.ifEmpty { fired.creditor.ifEmpty { fired.mandate } }),
                say(Res.string.alert_raise_body, amount(fired.prevEur), amount(fired.lastEur), DateFormats.day(fired.lastDay)),
                RequestedScreen.FLOWS,
            )
        }
    }
}
