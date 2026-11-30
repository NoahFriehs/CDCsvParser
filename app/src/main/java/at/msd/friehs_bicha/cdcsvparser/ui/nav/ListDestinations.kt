package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.WalletAssets
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.AboutScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.AlertsScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.AssetsFilterScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.HoldingsScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.HoldingsSection
import at.msd.friehs_bicha.cdcsvparser.ui.compose.MoreScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.NoDataHint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.TransactionDetailScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.TransactionsScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.WalletViewScreen
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletSortKey
import at.msd.friehs_bicha.cdcsvparser.ui.display.formatTransactionDate
import at.msd.friehs_bicha.cdcsvparser.ui.display.titleCaseKind
import at.msd.friehs_bicha.cdcsvparser.ui.display.transactionKindLabel
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.TransactionDetailState
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.TransactionDetailViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.TransactionsViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.WalletsViewModel
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.math.BigDecimal

private const val EMAIL_ADDRESS = "cdcsvparser@gmail.com"

@Composable
fun AboutDestination() {
    val context = LocalContext.current
    AboutScreen(onMailClick = { sendMail(context) })
}

private fun sendMail(context: Context) {
    val emailIntent = Intent(Intent.ACTION_SEND).apply {
        type = "message/rfc822"
        putExtra(Intent.EXTRA_EMAIL, arrayOf(EMAIL_ADDRESS))
    }
    // No resolveActivity() gate: without a <queries> entry it returns null on
    // API 30+ even when a mail app exists; the chooser itself always resolves.
    context.startActivity(Intent.createChooser(emailIntent, null))
}

/** True once the core posted a model in this process. */
@Composable
private fun modelLoaded(): Boolean {
    val posted by Core.parsedDataFeed.values.collectAsStateWithLifecycle(initialValue = null)
    return posted != null || Core.parsedDataFeed.value != null
}

/**
 * The Holdings tab root. [request] = a section another screen asked for
 * (the net-worth rows); it is applied once, then the user's choice rules.
 */
@Composable
fun HoldingsDestination(
    request: HoldingsSection?,
    onRequestHandled: () -> Unit,
    onWalletClick: (Int) -> Unit,
) {
    var section by rememberSaveable { mutableStateOf(HoldingsSection.WALLETS) }
    LaunchedEffect(request) {
        if (request != null) {
            section = request
            onRequestHandled()
        }
    }
    HoldingsScreen(selected = section, onSelected = { section = it }) {
        WalletViewDestination(onWalletClick)
    }
}

@Composable
fun AlertsDestination() {
    AlertsScreen()
}

@Composable
fun MoreDestination(
    onHistory: () -> Unit,
    onLoadFromDb: () -> Unit,
    onAlerts: () -> Unit,
    onManual: () -> Unit,
    onSpending: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
) {
    var isSignedIn by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        isSignedIn = FirebaseAuth.getInstance().currentUser != null
        onPauseOrDispose { }
    }
    MoreScreen(
        isSignedIn = isSignedIn,
        onHistoryClick = onHistory,
        onLoadFromDbClick = onLoadFromDb,
        onAlertsClick = onAlerts,
        onManualClick = onManual,
        onSpendingClick = onSpending,
        onSettingsClick = onSettings,
        onAboutClick = onAbout,
    )
}

@Composable
fun TransactionsDestination(onTransactionClick: (Int) -> Unit) {
    if (!modelLoaded()) {
        NoDataHint()
        return
    }
    val viewModel: TransactionsViewModel = viewModel()
    val rows by viewModel.visibleRows.collectAsStateWithLifecycle()
    val holdingValues by viewModel.holdingValues.collectAsStateWithLifecycle()
    TransactionsScreen(
        rows = rows,
        holdingValues = holdingValues,
        onRowClick = onTransactionClick,
        onSearchChanged = { viewModel.onSearchChanged(it) },
        onAssetFilterChanged = { viewModel.onAssetFilterChanged(it) },
        onTypeFilterChanged = { viewModel.onTypeFilterChanged(it) },
    )
}

@Composable
fun TransactionDetailDestination(transactionId: Int, onGone: () -> Unit) {
    val viewModel: TransactionDetailViewModel =
        viewModel(factory = TransactionDetailViewModel.factory(transactionId))
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state) {
        if (state is TransactionDetailState.Missing) {
            FileLog.e("TransactionDetail", "No transaction found for id $transactionId")
            onGone()
        }
    }
    val found = state as? TransactionDetailState.Found ?: return
    val tx = found.transaction
    // A known CDC kind gets its label; card rows carry their own type text.
    val rawType = tx.getTxTypeString()?.toString().orEmpty()
    val kindLabel = if (rawType == tx.transactionType?.name) transactionKindLabel(tx.transactionType) else null
    TransactionDetailScreen(
        type = kindLabel?.let { stringResource(it) } ?: titleCaseKind(rawType),
        date = tx.date?.let { formatTransactionDate(it) }.orEmpty(),
        description = tx.description,
        amount = StringHelper.formatAmountToString(tx.amount, 6, tx.currencyType),
        toAmount = if (tx.toAmount != null && tx.toCurrency != null &&
            tx.toAmount != BigDecimal.ZERO && tx.toCurrency != ""
        ) {
            StringHelper.formatAmountToString(tx.toAmount!!, 6, tx.toCurrency!!)
        } else {
            null
        },
        txHash = tx.transHash,
    )
}

private fun sortKeyFor(index: Int): WalletSortKey = when (index) {
    1 -> WalletSortKey.ASSET_VALUE
    2 -> WalletSortKey.PERCENT
    3 -> WalletSortKey.TRANSACTIONS
    else -> WalletSortKey.AMOUNT
}

@Composable
fun WalletViewDestination(onWalletClick: (Int) -> Unit) {
    if (!modelLoaded()) {
        NoDataHint()
        return
    }
    LaunchedEffect(Unit) { Core.refreshPricesIfStale() }
    val viewModel: WalletsViewModel = viewModel()
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val allRows by viewModel.allRows.collectAsStateWithLifecycle()
    // 0..3 (see sortKeyFor) and 0 = desc / 1 = asc; survive the back stack.
    var sortKey by rememberSaveable { mutableIntStateOf(0) }
    var sortDirection by rememberSaveable { mutableIntStateOf(0) }
    WalletViewScreen(
        rows = rows,
        allRows = allRows,
        sortKey = sortKey,
        sortDirection = sortDirection,
        onWalletClick = onWalletClick,
        onSearchChanged = { viewModel.onSearchChanged(it) },
        onSortKeySelected = { index ->
            sortKey = index
            viewModel.onSortChanged(sortKeyFor(index), sortDirection == 1)
        },
        onSortDirectionSelected = { direction ->
            sortDirection = direction
            viewModel.onSortChanged(sortKeyFor(sortKey), direction == 1)
        },
    )
}

@Composable
fun AssetsFilterDestination(initialWalletId: Int, onTransactionClick: (Int) -> Unit) {
    val walletsViewModel: WalletsViewModel = viewModel()
    val transactionsViewModel: TransactionsViewModel = viewModel()
    val wallets by walletsViewModel.rows.collectAsStateWithLifecycle()
    // The navigation argument picks the wallet once; later wallet re-posts
    // (price passes) keep whatever the user selected since.
    var selectedId by rememberSaveable { mutableIntStateOf(initialWalletId) }
    val selected = wallets.firstOrNull { it.walletId == selectedId } ?: wallets.firstOrNull()
    val selectedFlow = remember { MutableStateFlow(-1) }
    val walletTransactions by remember { transactionsViewModel.rowsForWallet(selectedFlow) }
        .collectAsStateWithLifecycle(emptyList())
    var assets by remember { mutableStateOf(WalletAssets()) }
    LaunchedEffect(selected?.walletId, wallets) {
        val id = selected?.walletId ?: return@LaunchedEffect
        selectedFlow.value = id
        // The read joins the cpp-core thread (busy during an import): off the main thread.
        assets = withContext(Dispatchers.IO) { Core.onCoreThread { Core.getAssetMap(id) } }
        FileLog.d("AssetsFilter", "showing aggregates for wallet $id (${selected.name})")
    }
    AssetsFilterScreen(
        wallets = wallets,
        selectedWallet = selected,
        onWalletSelected = { selectedId = it },
        assets = assets,
        walletTransactions = walletTransactions,
        onRowClick = onTransactionClick,
    )
}
