package at.msd.friehs_bicha.cdcsvparser.ui.nav

import kotlinx.serialization.Serializable

/** The app's navigation destinations (type-safe routes for the one NavHost). */
@Serializable
object MainRoute

/** The overview of the live model; [dedupNote] = this import refreshed an identical history entry. */
@Serializable
data class ParseRoute(val dedupNote: Boolean = false)

@Serializable
object TransactionsRoute

@Serializable
data class TransactionDetailRoute(val transactionId: Int)

@Serializable
object WalletViewRoute

/** One wallet's aggregates + transactions; -1 = the first wallet. */
@Serializable
data class AssetsFilterRoute(val walletId: Int = -1)

@Serializable
object NetWorthRoute

@Serializable
object SettingsRoute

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
