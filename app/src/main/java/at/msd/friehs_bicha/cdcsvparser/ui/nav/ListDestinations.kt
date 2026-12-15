package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.app.ReceivedMark
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnSeriesBuilder
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.WalletAssets
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.transactions.CroCardTransaction
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.ui.compose.AboutScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.AlertsScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.AssetsFilterScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.HoldingsScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.HoldingsSection
import at.msd.friehs_bicha.cdcsvparser.ui.compose.MoreScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.NoDataHint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.ReceivedSection
import at.msd.friehs_bicha.cdcsvparser.ui.compose.TransactionDetailScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.TransactionList
import at.msd.friehs_bicha.cdcsvparser.ui.compose.TransactionsScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.WalletViewScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.parsePartSpent
import at.msd.friehs_bicha.cdcsvparser.ui.compose.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.ui.display.RowSource
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.UNKNOWN_VALUE
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletSortKey
import at.msd.friehs_bicha.cdcsvparser.ui.display.assetLabel
import at.msd.friehs_bicha.cdcsvparser.ui.display.formatTransactionDate
import at.msd.friehs_bicha.cdcsvparser.ui.display.positionFacts
import at.msd.friehs_bicha.cdcsvparser.ui.display.rowKindLabel
import at.msd.friehs_bicha.cdcsvparser.ui.display.rowSourceOf
import at.msd.friehs_bicha.cdcsvparser.ui.display.shownTransactionHash
import at.msd.friehs_bicha.cdcsvparser.ui.display.titleCaseKind
import at.msd.friehs_bicha.cdcsvparser.ui.display.transactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletDailyValues
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.TransactionDetailState
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.TransactionDetailViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.TransactionsViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.WalletsViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.pricedRows
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import com.google.firebase.auth.FirebaseAuth
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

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
    onOpenSpending: () -> Unit,
) {
    var section by rememberSaveable { mutableStateOf(HoldingsSection.WALLETS) }
    LaunchedEffect(request) {
        if (request != null) {
            section = request
            onRequestHandled()
        }
    }
    HoldingsScreen(selected = section, onSelected = { section = it }) {
        WalletViewDestination(onWalletClick, onOpenSpending)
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
    onManual: () -> Unit,
    onSpending: () -> Unit,
    onWrapUp: () -> Unit,
    onTax: () -> Unit,
    onIncome: () -> Unit,
    onAssistant: () -> Unit,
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
        onManualClick = onManual,
        onSpendingClick = onSpending,
        onWrapUpClick = onWrapUp,
        onTaxClick = onTax,
        onIncomeClick = onIncome,
        onAssistantClick = onAssistant,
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
    val allRows by viewModel.rows.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val holdingValues by viewModel.holdingValues.collectAsStateWithLifecycle()
    TransactionsScreen(
        rows = rows,
        allRows = allRows,
        holdingValues = holdingValues,
        filter = filter,
        onRowClick = onTransactionClick,
        onSearchChanged = viewModel::onSearchChanged,
        onFilterChanged = viewModel::onFilterChanged,
    )
}

/** The rows behind a Tax / Income figure: its own list, Back returns to the figure. */
@Composable
fun DrillRowsDestination(ids: Set<Int>, onTransactionClick: (Int) -> Unit) {
    if (!modelLoaded()) {
        NoDataHint()
        return
    }
    val viewModel: TransactionsViewModel = viewModel()
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val shown by produceState(emptyList<TransactionRow>(), rows, ids) {
        value = withContext(Dispatchers.Default) { rows.filter { it.id in ids } }
    }
    TransactionList(rows = shown, onRowClick = onTransactionClick, modifier = Modifier.fillMaxSize())
}

@Composable
fun TransactionDetailDestination(transactionId: Int, onGone: () -> Unit, onEditManual: () -> Unit = {}) {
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
    val kindLabel = if (rawType == tx.transactionType?.name) {
        rowKindLabel(tx.transactionType, tx.currencyType, tx.amount.toDouble(), tx.description, tx is CroCardTransaction)
    } else {
        null
    }
    // The list's pricing for this one row: the detail shows the value the row showed.
    val priced by remember(tx) { pricedRows(flowOf(listOf(transactionRow(tx)))).flowOn(Dispatchers.Default) }
        .collectAsStateWithLifecycle(initialValue = null)
    TransactionDetailScreen(
        type = kindLabel?.let { stringResource(it) } ?: titleCaseKind(rawType),
        date = tx.date?.let { formatTransactionDate(it) }.orEmpty(),
        description = tx.description,
        amount = StringHelper.formatAmountToString(tx.amount, 6, assetLabel(tx)),
        toAmount = if (tx.toAmount != null && tx.toCurrency != null &&
            tx.toAmount != BigDecimal.ZERO && tx.toCurrency != ""
        ) {
            StringHelper.formatAmountToString(tx.toAmount!!, 6, tx.toCurrency!!)
        } else {
            null
        },
        txHash = shownTransactionHash(tx.transHash),
        currency = tx.currencyType,
        valueEur = priced?.firstOrNull()?.nativeAmount?.takeIf { it != UNKNOWN_VALUE },
        onEditManual = onEditManual.takeIf { rowSourceOf(tx.transHash, isCard = false) == RowSource.MANUAL },
        received = receivedSlot(tx),
    )
}

/** The sender section of an incoming transfer of a coin; null for any other row. */
@Composable
private fun receivedSlot(tx: Transaction): (@Composable () -> Unit)? {
    val incoming = (tx.transactionType == TransactionType.crypto_transfer || tx.transactionType == TransactionType.crypto_deposit) &&
        tx.amount.signum() > 0 && !FiatCash.isFiat(tx.currencyType) && tx !is CroCardTransaction
    val date = tx.date
    if (!incoming || date == null) return null
    val minute = ReceivedMark.minuteOf(date)
    val amount = tx.amount.toDouble()
    var revision by remember { mutableIntStateOf(0) }
    val mark by produceState<ReceivedMark?>(null, revision) {
        // A busy core keeps the mark on screen; only a read decides it.
        val lines = coreOrBusy { CoreService.sheetLines(ReceivedMark.KIND) } ?: return@produceState
        value = lines.mapNotNull(ReceivedMark::parse)
            .firstOrNull { it.id == ReceivedMark.idOf(tx.currencyType, minute, amount) }
    }
    return { ReceivedSection(tx.currencyType, minute, amount, mark, onChanged = { revision++ }) }
}

private fun sortKeyFor(index: Int): WalletSortKey = when (index) {
    1 -> WalletSortKey.ASSET_VALUE
    2 -> WalletSortKey.PERCENT
    3 -> WalletSortKey.TRANSACTIONS
    else -> WalletSortKey.AMOUNT
}

@Composable
fun WalletViewDestination(onWalletClick: (Int) -> Unit, onOpenSpending: () -> Unit) {
    if (!modelLoaded()) {
        NoDataHint()
        return
    }
    LaunchedEffect(Unit) { Core.refreshPricesIfStale() }
    val viewModel: WalletsViewModel = viewModel()
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val allRows by viewModel.allRows.collectAsStateWithLifecycle()
    val summaries by viewModel.summaries.collectAsStateWithLifecycle()
    val part by viewModel.part.collectAsStateWithLifecycle()
    val hasOutside by viewModel.hasOutside.collectAsStateWithLifecycle()
    val outsideShown by viewModel.outsideShown.collectAsStateWithLifecycle()
    // 0..3 (see sortKeyFor) and 0 = desc / 1 = asc; survive the back stack.
    var sortKey by rememberSaveable { mutableIntStateOf(0) }
    var sortDirection by rememberSaveable { mutableIntStateOf(0) }
    WalletViewScreen(
        rows = rows,
        allRows = allRows,
        summaries = summaries,
        part = part,
        onPartChanged = viewModel::onPartChanged,
        hasOutside = hasOutside,
        outsideShown = outsideShown,
        onOutsideShown = viewModel::onOutsideShown,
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
        onOpenSpending = onOpenSpending,
    )
}

@Composable
fun AssetsFilterDestination(initialWalletId: Int, onTransactionClick: (Int) -> Unit, onTitle: (String?) -> Unit = {}) {
    val walletsViewModel: WalletsViewModel = viewModel()
    val transactionsViewModel: TransactionsViewModel = viewModel()
    val wallets by walletsViewModel.rows.collectAsStateWithLifecycle()
    // The navigation argument picks the wallet once; later wallet re-posts
    // (price passes) keep whatever the user selected since.
    var selectedId by rememberSaveable { mutableIntStateOf(initialWalletId) }
    // The picker lists one part (crypto or card): the one the wallet is in.
    LaunchedEffect(Unit) { walletsViewModel.showPartOf(selectedId) }
    val selected = wallets.firstOrNull { it.walletId == selectedId } ?: wallets.firstOrNull()
    val selectedFlow = remember { MutableStateFlow(-1) }
    val walletTransactions by remember { transactionsViewModel.rowsForWallet(selectedFlow) }
        .collectAsStateWithLifecycle(emptyList())
    var assets by remember { mutableStateOf(WalletAssets()) }
    var returns by remember { mutableStateOf<Pair<ReturnsMetrics, LocalDate>?>(null) }
    // Read here so a publish of the shared pass re-runs the metric.
    val history = PriceHistoryPass.history.value
    LaunchedEffect(selected?.currencyType, history) {
        val currency = selected?.currencyType
        returns = if (currency == null) null else coreOrBusy { walletReturns(currency, history) } ?: returns
    }
    LaunchedEffect(selected?.walletId, wallets) {
        val id = selected?.walletId ?: return@LaunchedEffect
        selectedFlow.value = id
        // The read joins the cpp-core thread (busy during an import): off the main thread.
        assets = coreOrBusy { Core.onCoreThread { Core.getAssetMap(id) } } ?: assets
        FileLog.d("AssetsFilter", "showing aggregates for wallet $id (${selected.name})")
    }
    // The wallet's value per day: its ledger quantity at that day's close
    // (cash at face value; card and outside wallets have no chart). Parsed
    // off the main thread: every price publish re-runs it.
    val walletSeries = Core.chartSeriesFeed.value?.wallet
    val valuePoints by produceState(emptyList<Pair<LocalDate, Double>>(), selected?.walletId, history, walletSeries) {
        val wallet = selected
        value = if (wallet == null || wallet.isOutside || wallet.part == WalletPart.CARD || walletSeries == null) {
            emptyList()
        } else {
            withContext(Dispatchers.Default) {
                walletDailyValues(
                    days = parseWalletSeries(walletSeries)[wallet.currencyType].orEmpty(),
                    closes = history[wallet.currencyType]?.points.orEmpty(),
                    today = LocalDate.now(),
                    unitPrice = if (wallet.part == WalletPart.CASH) FiatCash.eurPerUnit(wallet.currencyType) else null,
                )
            }
        }
    }
    // The app bar names the position (the coin or the fund), not "Wallet".
    val title = selected?.let { it.title ?: it.name }
    DisposableEffect(title) {
        onTitle(title)
        onDispose { onTitle(null) }
    }
    val currency = selected?.currencyType
    val facts = remember(selected, history) {
        selected?.let { positionFacts(it, history[it.currencyType]?.points.orEmpty(), LocalDate.now()) }
    }
    // The running Invested: the wallet's own spent flow + its priced coin movements.
    var investedFlows by remember { mutableStateOf<List<Pair<LocalDate, Double>>>(emptyList()) }
    LaunchedEffect(currency, history) {
        val cur = currency ?: return@LaunchedEffect
        if (selected.part != WalletPart.CRYPTO && selected.part != WalletPart.SECURITIES) {
            investedFlows = emptyList()
            return@LaunchedEffect
        }
        val spent = coreOrBusy { Core.spentOf(listOf(cur), 0) } ?: return@LaunchedEffect
        val uncosted = Core.chartSeriesFeed.value?.uncosted.orEmpty()
        investedFlows = withContext(Dispatchers.Default) {
            val legs = TransferCost.parse(uncosted).filter { it.currency == cur }
            parsePartSpent(spent).map { it.date to it.value } +
                TransferCost.dailyFlows(legs, history.mapValues { it.value.points }, HeldPrices.fromCache(listOf(cur)))
        }
    }
    val hasRewards by produceState(false, currency, walletSeries) {
        value = walletSeries != null && withContext(Dispatchers.Default) {
            parseWalletSeries(walletSeries)[currency].orEmpty().any { it.bonus != 0.0 }
        }
    }
    AssetsFilterScreen(
        wallets = wallets,
        selectedWallet = selected,
        onWalletSelected = { selectedId = it },
        assets = assets,
        walletTransactions = walletTransactions,
        onRowClick = onTransactionClick,
        returns = returns,
        valuePoints = valuePoints,
        facts = facts,
        investedFlows = investedFlows,
        hasRewards = hasRewards,
    )
}

/**
 * One wallet's TWR / IRR: the builder prices the wallet's own daily series
 * with the shared history pass (a missing history joins the pass and the
 * metric follows with its next publish); the core computes the metrics.
 * null = nothing to show (fiat buffer, card wallet, no prices yet).
 */
private fun walletReturns(
    currency: String,
    history: Map<String, PriceHistoryProvider.DailyPrices>,
): Pair<ReturnsMetrics, LocalDate>? {
    val walletSeries = Core.chartSeriesFeed.value?.wallet ?: return null
    val today = LocalDate.now()
    if (currency != "EUR" && history[currency] == null) {
        val first = parseWalletSeries(walletSeries)[currency]?.firstOrNull()?.date ?: return null
        PriceHistoryPass.ensureAlso(currency, (today.toEpochDay() - first.toEpochDay() + 1).toInt())
    }
    val priced = ReturnSeriesBuilder.buildWallet(
        walletSeries = walletSeries,
        currency = currency,
        history = history.mapValues { it.value.points },
        livePrice = HeldPrices.fromCache(listOf(currency))[currency],
        today = today,
    )
    val firstDay = priced.firstDay ?: return null
    if (priced.lines.isEmpty()) return null
    val metrics = ReturnsMetrics.fromLines(CoreService.returnMetrics(priced.lines)) ?: return null
    return metrics to firstDay
}
