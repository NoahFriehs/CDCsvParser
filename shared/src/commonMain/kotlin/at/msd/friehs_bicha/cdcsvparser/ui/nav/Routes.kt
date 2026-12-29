package at.msd.friehs_bicha.cdcsvparser.ui.nav

import kotlinx.serialization.Serializable

/** The app's navigation destinations (type-safe routes for the one NavHost). */
/** The Overview tab's root: the import-first empty state, then the live model's overview. */
@Serializable
object OverviewRoute

@Serializable
object TransactionsRoute

@Serializable
data class TransactionDetailRoute(val transactionId: Int)

/** The rows behind one Tax / Income figure, pushed in the stack that opened it. */
@Serializable
data class DrillRowsRoute(val label: String, val ids: List<Int>)

/** The Holdings tab's root: the wallets + the balance-sheet sections. */
@Serializable
object HoldingsRoute

@Serializable
object AlertsRoute

/** The manual transactions; [entryId] = the one whose dialog opens with the page, "" = none. */
@Serializable
data class ManualRoute(val entryId: String = "")

/** The import history (shared: the empty Overview and More open it). */
@Serializable
object HistoryRoute

@Serializable
object SpendingRoute

@Serializable
object WrapUpRoute

@Serializable
object TaxRoute

@Serializable
object IncomeRoute

@Serializable
object FlowsRoute

@Serializable
object AssistantRoute

/** One wallet's aggregates + transactions; -1 = the first wallet. [depot] = only what lies at that place, "" = everywhere. */
@Serializable
data class AssetsFilterRoute(val walletId: Int = -1, val depot: String = "")

@Serializable
object NetWorthRoute

@Serializable
object FireRoute

@Serializable
object SettingsRoute

/** One settings category ([SettingsPage] name). */
@Serializable
data class SettingsPageRoute(val page: String)

@Serializable
object AboutRoute

@Serializable
object LoginRoute

@Serializable
object SignUpRoute

@Serializable
object MoreRoute

/** The bottom-bar tab graphs; each nests its own back stack. */
@Serializable
object OverviewTab

@Serializable
object HoldingsTab

@Serializable
object ActivityTab

@Serializable
object MoreTab
