package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import at.msd.friehs_bicha.cdcsvparser.R
import kotlin.reflect.KClass

/** The four bottom-bar destinations: [graph] is the tab's nested graph, [root] its first screen. */
enum class TopTab(@StringRes val label: Int, @DrawableRes val icon: Int, val graph: Any, val root: Any) {
    OVERVIEW(R.string.tab_overview, R.drawable.ic_overview_24, OverviewTab, OverviewRoute),
    HOLDINGS(R.string.tab_holdings, R.drawable.ic_holdings_24, HoldingsTab, HoldingsRoute),
    ACTIVITY(R.string.tab_activity, R.drawable.ic_activity_24, ActivityTab, TransactionsRoute),
    MORE(R.string.tab_more, R.drawable.ic_more_24, MoreTab, MoreRoute),
}

/** Per-destination chrome: the app-bar title and whether the bottom bar shows. */
object NavChrome {

    /** Every destination's route class with its app-bar title. */
    val titles: Map<KClass<*>, Int> = mapOf(
        OverviewRoute::class to R.string.tab_overview,
        NetWorthRoute::class to R.string.networth_title,
        FireRoute::class to R.string.fire_title,
        HoldingsRoute::class to R.string.tab_holdings,
        AssetsFilterRoute::class to R.string.wallet_title,
        TransactionsRoute::class to R.string.tab_activity,
        TransactionDetailRoute::class to R.string.title_transaction,
        // The figure's own label replaces it in the app bar.
        DrillRowsRoute::class to R.string.tab_activity,
        HistoryRoute::class to R.string.history_title,
        MoreRoute::class to R.string.tab_more,
        SettingsRoute::class to R.string.settings,
        // The category's own name replaces it in the app bar.
        SettingsPageRoute::class to R.string.settings,
        AlertsRoute::class to R.string.settings_page_notifications,
        ManualRoute::class to R.string.manual_title,
        SpendingRoute::class to R.string.spending_title,
        WrapUpRoute::class to R.string.wrapup_title,
        TaxRoute::class to R.string.tax_title,
        IncomeRoute::class to R.string.income_title,
        FlowsRoute::class to R.string.flows_title,
        AssistantRoute::class to R.string.assistant_title,
        AboutRoute::class to R.string.about_us,
        LoginRoute::class to R.string.login,
        SignUpRoute::class to R.string.signup,
    )

    @StringRes
    fun titleFor(route: KClass<*>?): Int = titles[route] ?: R.string.cdcsvparser

    /** Sign-in and sign-up are full-screen flows outside the tabs. */
    fun showsBottomBar(route: KClass<*>?): Boolean =
        route != LoginRoute::class && route != SignUpRoute::class

    /** The privacy eye: not on sign-in and sign-up, which show no amounts. */
    fun showsPrivacyToggle(route: KClass<*>?): Boolean = showsBottomBar(route)
}
