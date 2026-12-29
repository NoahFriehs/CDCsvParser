package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.runtime.rememberUpdatedState
import at.msd.friehs_bicha.cdcsvparser.core.sheetLines
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.title_transaction
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parsePartSpent
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.ListDetail
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.NoDataHint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.OpenRow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.AlertsScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.AssetsFilterScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.DepotList
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.DepotScope
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.HoldingsOrder
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.HoldingsScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.HoldingsSection
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.PositionAlertButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.WalletViewScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.AboutScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.MoreScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.ReceivedSection
import at.msd.friehs_bicha.cdcsvparser.ui.compose.transactions.ManualAddDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.transactions.TransactionDetailScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.transactions.TransactionList
import at.msd.friehs_bicha.cdcsvparser.ui.compose.transactions.TransactionsScreen
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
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
import at.msd.friehs_bicha.cdcsvparser.core.cloudSignedIn
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberMailSender
import org.jetbrains.compose.resources.stringResource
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
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.ui.display.labelRes
import at.msd.friehs_bicha.cdcsvparser.ui.display.RowSource
import at.msd.friehs_bicha.cdcsvparser.ui.display.UNKNOWN_VALUE
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletSortKey
import at.msd.friehs_bicha.cdcsvparser.ui.display.assetLabel
import at.msd.friehs_bicha.cdcsvparser.ui.display.formatTransactionDate
import at.msd.friehs_bicha.cdcsvparser.ui.display.positionFacts
import at.msd.friehs_bicha.cdcsvparser.ui.display.rowKindLabel
import at.msd.friehs_bicha.cdcsvparser.ui.display.atDepot
import at.msd.friehs_bicha.cdcsvparser.ui.display.placesOf
import at.msd.friehs_bicha.cdcsvparser.ui.display.rowSourceOf
import at.msd.friehs_bicha.cdcsvparser.ui.display.shownTransactionHash
import at.msd.friehs_bicha.cdcsvparser.ui.display.titleCaseKind
import at.msd.friehs_bicha.cdcsvparser.ui.display.pageAmount
import at.msd.friehs_bicha.cdcsvparser.ui.display.sourceText
import at.msd.friehs_bicha.cdcsvparser.ui.display.toSideLabel
import at.msd.friehs_bicha.cdcsvparser.ui.display.transactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletDailyValues
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.TransactionDetailState
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.TransactionDetailViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.TransactionsViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.WalletsViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.pricedRows
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

private const val EMAIL_ADDRESS = "cdcsvparser@gmail.com"

@Composable
fun AboutDestination() {
    val sendMail = rememberMailSender()
    AboutScreen(onMailClick = { sendMail(EMAIL_ADDRESS) })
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
    onTransactionClick: (Int) -> Unit,
    /** A position in the list by depot, with the depot ("" = a bank account). */
    onDepotPositionClick: (Int, String) -> Unit,
    onOpenSpending: () -> Unit,
    onImport: () -> Unit,
) {
    var section by rememberSaveable { mutableStateOf(HoldingsSection.WALLETS) }
    LaunchedEffect(request) {
        if (request != null) {
            section = request
            onRequestHandled()
        }
    }
    HoldingsScreen(selected = section, onSelected = { section = it }) {
        // The position beside the list (a wide PC window) and the depot it was picked in.
        var openId by rememberSaveable { mutableStateOf<Int?>(null) }
        var openDepot by rememberSaveable { mutableStateOf("") }
        // What the pane shows by now: its picker chose another one, or an import gave it a new id.
        var shownId by rememberSaveable { mutableStateOf<Int?>(null) }
        // Counts the clicks that open something: the row the pane was opened with opens again after it moved on.
        var opening by rememberSaveable { mutableIntStateOf(0) }
        var title by remember { mutableStateOf<String?>(null) }
        ListDetail(
            open = openId?.let { Triple(it, openDepot, opening) },
            rowOf = { OpenRow(shownId ?: it.first, it.second) },
            onNarrow = { (id, depot, _) ->
                openId = null
                onDepotPositionClick(shownId ?: id, depot)
            },
            onClose = { openId = null },
            title = title,
            list = { beside ->
                val open = { id: Int, depot: String ->
                    if (openId == null || shownId != id || openDepot != depot) opening++
                    openDepot = depot
                    openId = id
                    shownId = id
                }
                WalletViewDestination(
                    if (beside) ({ open(it, "") }) else onWalletClick,
                    if (beside) open else onDepotPositionClick,
                    onOpenSpending,
                    onImport,
                )
            },
        ) { (id, depot, _) ->
            AssetsFilterDestination(id, depot, onTransactionClick, onTitle = { title = it }, onGone = { openId = null }, onShown = { shownId = it })
        }
    }
}

@Composable
fun AlertsDestination(onOpenData: () -> Unit = {}) {
    AlertsScreen(onOpenData)
}

@Composable
fun MoreDestination(
    onNetWorth: () -> Unit,
    onHistory: () -> Unit,
    onLoadFromDb: () -> Unit,
    onManual: () -> Unit,
    onSpending: () -> Unit,
    onWrapUp: () -> Unit,
    onTax: () -> Unit,
    onIncome: () -> Unit,
    onFlows: () -> Unit,
    onAssistant: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
) {
    var isSignedIn by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        isSignedIn = cloudSignedIn()
        onPauseOrDispose { }
    }
    MoreScreen(
        isSignedIn = isSignedIn,
        onNetWorthClick = onNetWorth,
        onHistoryClick = onHistory,
        onLoadFromDbClick = onLoadFromDb,
        onManualClick = onManual,
        onSpendingClick = onSpending,
        onWrapUpClick = onWrapUp,
        onTaxClick = onTax,
        onIncomeClick = onIncome,
        onFlowsClick = onFlows,
        onAssistantClick = onAssistant,
        onSettingsClick = onSettings,
        onAboutClick = onAbout,
    )
}

@Composable
fun TransactionsDestination(onTransactionClick: (Int) -> Unit, onImport: () -> Unit, onEditManual: (entryId: String) -> Unit = {}) {
    if (!modelLoaded()) {
        // An entry by hand needs no import: the first one makes the model.
        var adding by remember { mutableStateOf(false) }
        NoDataHint(onImport, onAddManual = { adding = true })
        if (adding) ManualAddDialog(onDone = { adding = false })
        return
    }
    val viewModel: TransactionsViewModel = viewModel { TransactionsViewModel() }
    val rows by viewModel.visibleRows.collectAsStateWithLifecycle()
    val allRows by viewModel.rows.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val holdingValues by viewModel.holdingValues.collectAsStateWithLifecycle()
    var openId by rememberSaveable { mutableStateOf<Int?>(null) }
    // The open row's id by now: an import renumbers the rows.
    var shownId by rememberSaveable { mutableStateOf<Int?>(null) }
    ListDetail(
        open = openId,
        rowOf = { OpenRow(shownId ?: it) },
        onNarrow = {
            openId = null
            onTransactionClick(shownId ?: it)
        },
        onClose = { openId = null },
        title = stringResource(Res.string.title_transaction),
        list = { beside ->
            TransactionsScreen(
                rows = rows,
                allRows = allRows,
                holdingValues = holdingValues,
                filter = filter.copy(query = viewModel.searchText),
                onRowClick = if (beside) ({ if (it != shownId || openId == null) { openId = it; shownId = it } }) else onTransactionClick,
                onSearchChanged = viewModel::onSearchChanged,
                onFilterChanged = viewModel::onFilterChanged,
            )
        },
    ) { TransactionDetailDestination(it, onGone = { openId = null }, onEditManual, onShown = { id -> shownId = id }) }
}

/** The rows behind a Tax / Income figure: its own list, Back returns to the figure. */
@Composable
fun DrillRowsDestination(ids: Set<Int>, onTransactionClick: (Int) -> Unit) {
    if (!modelLoaded()) {
        NoDataHint()
        return
    }
    val viewModel: TransactionsViewModel = viewModel { TransactionsViewModel() }
    LaunchedEffect(viewModel, ids) { viewModel.selectRows(ids) }
    val shown by viewModel.drillRows.collectAsStateWithLifecycle()
    TransactionList(rows = shown, onRowClick = onTransactionClick, modifier = Modifier.fillMaxSize())
}

@Composable
fun TransactionDetailDestination(transactionId: Int, onGone: () -> Unit, onEditManual: (entryId: String) -> Unit = {}, onShown: (Int) -> Unit = {}) {
    val viewModel: TransactionDetailViewModel =
        viewModel(factory = TransactionDetailViewModel.factory(transactionId))
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tellShown by rememberUpdatedState(onShown)
    val shown = (state as? TransactionDetailState.Found)?.transaction?.transactionId
    LaunchedEffect(shown) { shown?.let { tellShown(it) } }
    LaunchedEffect(state) {
        if (state is TransactionDetailState.Missing) {
            FileLog.e("TransactionDetail", "No transaction found for id $transactionId")
            onGone()
        }
    }
    val found = state as? TransactionDetailState.Found ?: return
    val tx = found.transaction
    // A known CDC kind gets its label; card rows carry their own type text.
    val rawType = tx.getTxTypeString()
    val kindLabel = if (rawType == tx.transactionType?.name) {
        rowKindLabel(tx)
    } else {
        null
    }
    // The list's pricing for this one row: the detail shows the value the row showed.
    val priced by remember(tx) { pricedRows(flowOf(listOf(transactionRow(tx)))).flowOn(Dispatchers.Default) }
        .collectAsStateWithLifecycle(initialValue = null)
    TransactionDetailScreen(
        type = kindLabel?.let { stringResource(it) } ?: titleCaseKind(rawType),
        date = tx.date?.let(::formatTransactionDate).orEmpty(),
        description = Privacy.maskFigures(tx.shownDescription),
        amount = if (tx.fundTax != 0.0) StringHelper.formatAmountToString(-tx.fundTax) else StringHelper.formatAmountToString(pageAmount(tx), 6, assetLabel(tx)),
        toAmount = tx.toAmount?.takeIf { it != 0.0 }?.let { to ->
            tx.toCurrency?.takeIf { it != "" }?.let { StringHelper.formatAmountToString(to, 6, it) }
        },
        toLabel = stringResource(toSideLabel(pageAmount(tx))),
        txHash = shownTransactionHash(tx.transHash, tx.isCard),
        currency = tx.currencyType,
        depot = tx.depot.ifEmpty { null }?.let { sourceText(it) { res -> stringResource(res) } },
        file = stringResource(rowSourceOf(tx.transHash, tx.isCard, tx.source).labelRes),
        valueEur = priced?.firstOrNull()?.nativeAmount?.takeIf { it != UNKNOWN_VALUE && tx.fundTax == 0.0 },
        onEditManual = tx.transHash?.takeIf { rowSourceOf(it, isCard = false) == RowSource.MANUAL }?.let { hash -> { onEditManual(hash.removePrefix("manual:")) } },
        received = receivedSlot(tx),
    )
}

/** The sender section of an incoming transfer of a coin; null for any other row. */
@Composable
private fun receivedSlot(tx: Transaction): (@Composable () -> Unit)? {
    val incoming = (tx.transactionType == TransactionType.crypto_transfer || tx.transactionType == TransactionType.crypto_deposit) &&
        tx.amount > 0.0 && !FiatCash.isFiat(tx.currencyType) && !tx.isCard
    val date = tx.date
    if (!incoming || date == null) return null
    val minute = ReceivedMark.minuteOf(date)
    val amount = tx.amount.toDouble()
    var revision by remember { mutableIntStateOf(0) }
    var known by remember { mutableStateOf(false) }
    val mark by produceState<ReceivedMark?>(null, revision, rememberModelPost()) {
        val lines = coreAnswer { CoreService.sheetLines(ReceivedMark.KIND) }
        value = lines.mapNotNull(ReceivedMark::parse)
            .let { ReceivedMark.on(it, tx.currencyType, minute, amount) }
        known = true
    }
    return { ReceivedSection(tx.currencyType, minute, mark?.amount ?: amount, mark, known, onChanged = { revision++ }) }
}

private fun sortKeyFor(index: Int): WalletSortKey = when (index) {
    1 -> WalletSortKey.ASSET_VALUE
    2 -> WalletSortKey.PERCENT
    3 -> WalletSortKey.TRANSACTIONS
    else -> WalletSortKey.AMOUNT
}

@Composable
fun WalletViewDestination(
    onWalletClick: (Int) -> Unit,
    onDepotPositionClick: (Int, String) -> Unit,
    onOpenSpending: () -> Unit,
    onImport: () -> Unit,
) {
    if (!modelLoaded()) {
        NoDataHint(onImport)
        return
    }
    LaunchedEffect(Unit) { Core.refreshPricesIfStale() }
    val viewModel: WalletsViewModel = viewModel { WalletsViewModel() }
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val allRows by viewModel.allRows.collectAsStateWithLifecycle()
    val summaries by viewModel.summaries.collectAsStateWithLifecycle()
    val part by viewModel.part.collectAsStateWithLifecycle()
    val hasOutside by viewModel.hasOutside.collectAsStateWithLifecycle()
    val outsideShown by viewModel.outsideShown.collectAsStateWithLifecycle()
    // 0..3 (see sortKeyFor) and 0 = desc / 1 = asc; survive the back stack.
    var sortKey by rememberSaveable { mutableIntStateOf(0) }
    var sortDirection by rememberSaveable { mutableIntStateOf(0) }
    // After a process restore the view model starts with its defaults, the chips with the saved choice.
    LaunchedEffect(viewModel) { viewModel.onSortChanged(sortKeyFor(sortKey), sortDirection == 1) }
    val depots by viewModel.depots.collectAsStateWithLifecycle()
    var byDepot by rememberSaveable { mutableStateOf(false) }
    val order: @Composable () -> Unit = { if (depots.isNotEmpty()) HoldingsOrder(byDepot) { byDepot = it } }
    if (byDepot && depots.isNotEmpty()) {
        DepotList(depots, onDepotPositionClick, header = order)
        return
    }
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
        search = viewModel.searchText,
        onSearchChanged = viewModel::onSearchChanged,
        onSortKeySelected = { index ->
            sortKey = index
            viewModel.onSortChanged(sortKeyFor(index), sortDirection == 1)
        },
        onSortDirectionSelected = { direction ->
            sortDirection = direction
            viewModel.onSortChanged(sortKeyFor(sortKey), direction == 1)
        },
        onOpenSpending = onOpenSpending,
        header = order,
    )
}

private const val NO_WALLET = -1

// An account by its name: it shares the currency with the app's cash.
private fun positionKey(row: WalletRow) = "${row.part}|${row.isOutside}|${row.currencyType}|${if (row.isCard) row.name else ""}"

@Composable
fun AssetsFilterDestination(
    initialWalletId: Int,
    /** The depot the page was opened from; "" = none. */
    openedDepot: String,
    onTransactionClick: (Int) -> Unit,
    onTitle: (String?) -> Unit = {},
    onGone: () -> Unit = {},
    /** The position on show, whenever it becomes another one. */
    onShown: (Int) -> Unit = {},
) {
    val walletsViewModel: WalletsViewModel = viewModel { WalletsViewModel() }
    val transactionsViewModel: TransactionsViewModel = viewModel { TransactionsViewModel() }
    val wallets by walletsViewModel.rows.collectAsStateWithLifecycle()
    // The navigation argument picks the wallet once; later wallet re-posts
    // (price passes) keep whatever the user selected since.
    var selectedId by rememberSaveable { mutableIntStateOf(initialWalletId) }
    val tellShown by rememberUpdatedState(onShown)
    LaunchedEffect(selectedId) { if (selectedId != NO_WALLET) tellShown(selectedId) }
    // The picker lists one part (crypto or cash): the one the wallet is in.
    LaunchedEffect(Unit) { walletsViewModel.showPartOf(selectedId) }
    // An import gives the wallets new ids: the position is found again by what it holds, or it is gone.
    val allWallets by walletsViewModel.allRows.collectAsStateWithLifecycle()
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(allWallets, selectedId) {
        if (allWallets.isEmpty() || selectedId == NO_WALLET) return@LaunchedEffect
        val row = allWallets.firstOrNull { it.walletId == selectedId }
        if (row != null) {
            selectedKey = positionKey(row)
            return@LaunchedEffect
        }
        val again = allWallets.firstOrNull { positionKey(it) == selectedKey }
        if (again == null) {
            onGone()
        } else {
            selectedId = again.walletId
            walletsViewModel.showPartOf(again.walletId)
        }
    }
    val selected = wallets.firstOrNull { it.walletId == selectedId }
        ?: wallets.firstOrNull().takeIf { selectedId == NO_WALLET }
    val holdings by walletsViewModel.depotHoldings.collectAsStateWithLifecycle()
    var onlyDepot by rememberSaveable { mutableStateOf(openedDepot.isNotEmpty()) }
    // An import or a new name can end the depot: the page then shows the whole position.
    val offered = selected != null && !selected.isOutside && !selected.isCard && openedDepot.isNotEmpty() &&
        (holdings.isEmpty() || holdings.any { it.depot == openedDepot && it.currency == selected.currencyType })
    val depot = openedDepot.takeIf { offered && onlyDepot }
    // Before the wallet is chosen below: its rows must not show unfiltered first.
    LaunchedEffect(selected?.currencyType, depot) { selected?.let { transactionsViewModel.selectDepot(it.currencyType, depot) } }
    val depotPart by transactionsViewModel.depotPart.collectAsStateWithLifecycle()
    val depots by walletsViewModel.depots.collectAsStateWithLifecycle()
    val shown = if (depot == null) {
        selected
    } else {
        remember(selected, depotPart, depots, depot) {
            depotPart?.takeIf { it.depot == depot && it.currency == selected?.currencyType }?.let { part ->
                val value = depots.firstOrNull { !it.isBank && it.depot == depot }?.positions?.firstOrNull { it.currency == part.currency }?.valueEur
                selected?.atDepot(part, value)
            }
        }
    }
    val walletTransactions by transactionsViewModel.walletRows.collectAsStateWithLifecycle()
    // Kept per position: another one's figures must not stand under this name while its own are missing.
    var assets by remember(selected?.walletId) { mutableStateOf(WalletAssets()) }
    var returns by remember(selected?.walletId) { mutableStateOf<Pair<ReturnsMetrics, LocalDate>?>(null) }
    // A new model post re-runs the figures too: its rows are in the value line already.
    val walletSeries = Core.chartSeriesFeed.value?.wallet
    // Read here so a publish of the shared pass re-runs the metric.
    val history = PriceHistoryPass.history.value
    LaunchedEffect(selected?.walletId, history, walletSeries) {
        // A bookkeeping entry or a bank account has no return: the series holds what is inside the app.
        val currency = selected?.takeIf { !it.isOutside && !it.isCard }?.currencyType
        returns = if (currency == null) null else coreAnswer { walletReturns(currency, history) }
    }
    LaunchedEffect(selected?.walletId, wallets) {
        val id = selected?.walletId ?: return@LaunchedEffect
        transactionsViewModel.selectWallet(id)
        // The read joins the cpp-core thread (busy during an import): off the main thread.
        assets = coreAnswer { Core.onCoreThread { Core.getAssetMap(id) } }
        FileLog.d("AssetsFilter", "showing aggregates for wallet $id (${selected.name})")
    }
    // The wallet's value per day: its ledger quantity at that day's close
    // (cash at face value; bank accounts and outside wallets have no chart). Parsed
    // off the main thread: every price publish re-runs it.
    val valuePoints by produceState(emptyList<Pair<LocalDate, Double>>(), selected?.walletId, selected?.currencyType?.let(history::get), walletSeries) {
        val wallet = selected
        value = if (wallet == null || wallet.isOutside || wallet.isCard || walletSeries == null) {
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
    val facts = remember(shown, history) {
        shown?.let { positionFacts(it, history[it.currencyType]?.points.orEmpty(), LocalDate.now()) }
    }
    // The running Invested: the wallet's own spent flow + its priced coin movements.
    var investedFlows by remember(currency) { mutableStateOf<List<Pair<LocalDate, Double>>>(emptyList()) }
    LaunchedEffect(currency, history, walletSeries) {
        val cur = currency ?: return@LaunchedEffect
        if (selected.part != WalletPart.CRYPTO && selected.part != WalletPart.SECURITIES) {
            investedFlows = emptyList()
            return@LaunchedEffect
        }
        val spent = coreAnswer { Core.spentOf(listOf(cur), 0) }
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
    val places = remember(selected, holdings) {
        selected?.takeIf { !it.isOutside && !it.isCard }?.let { placesOf(it.currencyType, holdings) }.orEmpty()
    }
    AssetsFilterScreen(
        // With a depot chosen, the picker offers what lies there.
        wallets = if (depot == null) wallets else wallets.filter { w -> holdings.any { it.depot == depot && it.currency == w.currencyType } },
        selectedWallet = shown,
        onWalletSelected = { selectedId = it },
        assets = assets,
        walletTransactions = walletTransactions,
        onRowClick = onTransactionClick,
        // The return, the chart and the rewards are the whole position's: not under one depot's name.
        returns = returns.takeIf { depot == null },
        valuePoints = if (depot == null) valuePoints else emptyList(),
        facts = facts,
        investedFlows = investedFlows,
        hasRewards = hasRewards && depot == null,
        places = if (depot == null) places else emptyList(),
        alert = selected?.takeIf { !it.isOutside && (it.part == WalletPart.CRYPTO || it.part == WalletPart.SECURITIES) }?.let { row ->
            { PositionAlertButton(row.currencyType, row.title) }
        },
        depotScope = if (offered) DepotScope(openedDepot, onlyDepot, costUnknown = depotPart?.moved == true) { onlyDepot = it } else null,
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
        PriceHistoryPass.ensureAlso(currency, (today.toEpochDays() - first.toEpochDays() + 1).toInt())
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
