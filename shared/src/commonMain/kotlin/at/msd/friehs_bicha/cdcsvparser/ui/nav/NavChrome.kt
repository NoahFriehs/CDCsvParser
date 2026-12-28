package at.msd.friehs_bicha.cdcsvparser.ui.nav

import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.about_us
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cdcsvparser
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_activity_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_holdings_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_more_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_overview_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.login
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_page_notifications
import at.msd.friehs_bicha.cdcsvparser.shared.resources.signup
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tab_activity
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tab_holdings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tab_more
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tab_overview
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.title_transaction
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_title
import kotlin.reflect.KClass
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource

/** The four bottom-bar destinations: [graph] is the tab's nested graph, [root] its first screen. */
enum class TopTab(val label: StringResource, val icon: DrawableResource, val graph: Any, val root: Any) {
    OVERVIEW(Res.string.tab_overview, Res.drawable.ic_overview_24, OverviewTab, OverviewRoute),
    HOLDINGS(Res.string.tab_holdings, Res.drawable.ic_holdings_24, HoldingsTab, HoldingsRoute),
    ACTIVITY(Res.string.tab_activity, Res.drawable.ic_activity_24, ActivityTab, TransactionsRoute),
    MORE(Res.string.tab_more, Res.drawable.ic_more_24, MoreTab, MoreRoute),
}

/** Per-destination chrome: the app-bar title and whether the bottom bar shows. */
object NavChrome {

    /** Every destination's route class with its app-bar title. */
    val titles: Map<KClass<*>, StringResource> = mapOf(
        OverviewRoute::class to Res.string.tab_overview,
        NetWorthRoute::class to Res.string.networth_title,
        FireRoute::class to Res.string.fire_title,
        HoldingsRoute::class to Res.string.tab_holdings,
        AssetsFilterRoute::class to Res.string.wallet_title,
        TransactionsRoute::class to Res.string.tab_activity,
        TransactionDetailRoute::class to Res.string.title_transaction,
        // The figure's own label replaces it in the app bar.
        DrillRowsRoute::class to Res.string.tab_activity,
        HistoryRoute::class to Res.string.history_title,
        MoreRoute::class to Res.string.tab_more,
        SettingsRoute::class to Res.string.settings,
        // The category's own name replaces it in the app bar.
        SettingsPageRoute::class to Res.string.settings,
        AlertsRoute::class to Res.string.settings_page_notifications,
        ManualRoute::class to Res.string.manual_title,
        SpendingRoute::class to Res.string.spending_title,
        WrapUpRoute::class to Res.string.wrapup_title,
        TaxRoute::class to Res.string.tax_title,
        IncomeRoute::class to Res.string.income_title,
        FlowsRoute::class to Res.string.flows_title,
        AssistantRoute::class to Res.string.assistant_title,
        AboutRoute::class to Res.string.about_us,
        LoginRoute::class to Res.string.login,
        SignUpRoute::class to Res.string.signup,
    )

    fun titleFor(route: KClass<*>?): StringResource = titles[route] ?: Res.string.cdcsvparser

    /** Sign-in and sign-up are full-screen flows outside the tabs. */
    fun showsBottomBar(route: KClass<*>?): Boolean =
        route != LoginRoute::class && route != SignUpRoute::class

    /** The privacy eye: not on sign-in and sign-up, which show no amounts. */
    fun showsPrivacyToggle(route: KClass<*>?): Boolean = showsBottomBar(route)

    /** Pages whose cards or list + detail use a wide window; a page of text or a form does not. */
    fun fillsWindow(route: KClass<*>?): Boolean = route in wide

    private val wide = setOf<KClass<*>?>(
        OverviewRoute::class, NetWorthRoute::class, HoldingsRoute::class, TransactionsRoute::class,
        SpendingRoute::class, WrapUpRoute::class, TaxRoute::class, IncomeRoute::class, FlowsRoute::class, FireRoute::class,
    )
}
