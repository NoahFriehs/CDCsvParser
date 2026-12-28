package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreFx
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.ImportProblem
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.AssetLogos
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.duplicates_skipped
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_while_parsing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_copy_unfinished
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_file_left_out
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_file_not_read_again
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_model_file_unreadable
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_split_unclear
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_two_own_exports
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_file_missing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_updated_existing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.parsing_timeout
import at.msd.friehs_bicha.cdcsvparser.shared.resources.unparsable_lines_skipped
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.BenchmarkChoice
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SpendScope
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardColumns
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pageCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.trendDownColor
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.trendUpColor
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.HoldingsSection
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.AllocationCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.HeroCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.OverviewEmptyScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.ParseScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.PerformanceSection
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.SpendingSummaryCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.TopHoldingsCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.topHoldings
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.withTransferCost
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.WalletsViewModel
import at.msd.friehs_bicha.cdcsvparser.util.Benchmarker
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.minusMonths
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/** A one-shot UI note of the overview. */
class OverviewNote(val text: StringResource, val arg: Any? = null, val long: Boolean = false)

/** How long a model post must stand before the card-spending glance queries the core. */
private const val GLANCE_SETTLE_MS = 250L

/**
 * Overview state: the typed cards, the chart rows, the scope selections
 * and the one-shot notes. The overview is the Overview tab's root and
 * outlives single imports, so the parsing state and the notes key on the
 * [ImportRun]s of [ImportDispatch] (each claimed once), not on a visit.
 */
class OverviewViewModel(private val core: CoreSource = Core) : ViewModel() {

    private val events = Channel<OverviewNote>(Channel.BUFFERED)
    val eventFlow = events.receiveAsFlow()

    var isParsing by mutableStateOf(false)
        private set
    var data by mutableStateOf<ParseData?>(null)
        private set
    /** The first number of the P/L card (null = none) — the route maps it to the trend color. */
    var profitLossValue by mutableStateOf<Double?>(null)
        private set
    var attributionVisible by mutableStateOf(true)
        private set
    var dailySeries by mutableStateOf<List<String>>(emptyList())
        private set
    var walletSeries by mutableStateOf<List<String>>(emptyList())
        private set
    var uncostedSeries by mutableStateOf<List<String>>(emptyList())
    var spendingDays by mutableStateOf<List<String>>(emptyList())
    var netWorthSeries by mutableStateOf<Pair<List<String>, List<String>>>(emptyList<String>() to emptyList())
        private set
    var currentPrices by mutableStateOf<Map<String, Double>>(emptyMap())
        private set
    /** Set once per import: a no-internet card keeps the flag until the next run. */
    var noInternet by mutableStateOf(false)
        private set
    /** The combined-view badge (file count, null = hidden); source of truth = the persisted selection. */
    var combinedFileCount by mutableStateOf<Int?>(null)
        private set
    /** ISIN -> fund name of the securities wallets (the chart chips show the name). */
    var walletNames by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    /** The chart panel's wallet scope (currency); null = the aggregate view. Remembered per device. */
    var chartWalletScope by mutableStateOf(UiPrefs.chartScope.ifEmpty { null })
        private set

    /** An opened copy brought its own choice. */
    fun readChartScope() { chartWalletScope = UiPrefs.chartScope.ifEmpty { null } }

    fun showInChart(currency: String?) {
        chartWalletScope = currency
        UiPrefs.chartScope = currency.orEmpty()
    }
    /** The money-spent card's scope chip (a mixed model only); null = the model's default scope. */
    var spendScope by mutableStateOf<SpendScope?>(null)

    /** The cards as the core posted them; [data] adds the priced transfers. */
    private var posted: ParseData? = null
    private var transferCost = TransferCost.Cost(0.0)

    /** The current run's notes, collected from its posts until they are shown. */
    private var notes: RunNotes? = null
    private var runNumber = 0L
    private var noteJob: Job? = null
    private var watchdog: Job? = null

    // The counter is cumulative across runs: only a value newer than the
    // one at the run's start counts as an error of this run.
    private var initialErrors = core.errorCounter.value ?: 0

    init {
        refreshCombinedBadge()
        viewModelScope.launch {
            ImportDispatch.runs.collect { run ->
                if (run != null && ImportDispatch.claim(run)) onRunStarted(run)
            }
        }
        viewModelScope.launch { core.endedWithoutPost.collect(::onEndedWithoutPost) }
    }

    private fun onRunStarted(run: ImportRun) {
        FileLog.d(TAG, "Import run ${run.seq} started (dedup ${run.dedupNote})")
        initialErrors = run.errorsBefore
        noInternet = false
        runNumber = run.importNumber
        notes = RunNotes(run)
        isParsing = true
        armWatchdog()
        // It may have failed before this screen took it over.
        core.errorCounter.value?.let(::onErrorCount)
        onEndedWithoutPost(core.endedWithoutPost.value)
    }

    /** The run changed nothing (its reason was a message of its own): the screen shows the model from before. */
    private fun onEndedWithoutPost(number: Long) {
        if (number == 0L || number != runNumber || !isParsing) return
        FileLog.i(TAG, "Import run ended without a change")
        watchdog?.cancel()
        isParsing = false
        notes?.drop()
    }

    val dataCursor = CoreFeed.Cursor()
    val seriesCursor = CoreFeed.Cursor()
    val walletsCursor = CoreFeed.Cursor()
    val errorCursor = CoreFeed.Cursor()

    fun onSeries(series: at.msd.friehs_bicha.cdcsvparser.core.ChartSeries) {
        // The rows are the truth for the current file: a genuinely empty
        // series hides the panel again on file switches.
        dailySeries = series.daily
        walletSeries = series.wallet
        uncostedSeries = series.uncosted
        netWorthSeries = series.netWorth
        spendingDays = series.spending
        FileLog.d(TAG, "chartSeriesFeed changed: ${series.daily.size} daily, ${series.wallet.size} wallet rows")
        attachHistoryPass()
    }

    fun onWallets(wallets: List<Wallet>) {
        walletNames = Securities.fundNames(wallets)
    }

    fun onErrorCount(count: Int) {
        if (count <= initialErrors) return
        initialErrors = count
        watchdog?.cancel()
        FileLog.w(TAG, "errorCounter changed: $count")
        isParsing = false
        notes?.drop()
        // The feeds keep the last posted model: every tab keeps showing it.
        val note = when (val problem = core.importProblemAt(count)) {
            ImportProblem.TwoOwnExports -> OverviewNote(Res.string.import_two_own_exports, long = true)
            is ImportProblem.UnreadableModelFile ->
                OverviewNote(Res.string.import_model_file_unreadable, ImportDispatch.displayName(problem.fileName), long = true)
            is ImportProblem.FileLeftOut ->
                OverviewNote(Res.string.import_file_left_out, ImportDispatch.displayName(problem.fileName), long = true)
            is ImportProblem.NotReadAgain ->
                OverviewNote(Res.string.import_file_not_read_again, ImportDispatch.displayName(problem.fileName), long = true)
            ImportProblem.CopyUnfinished -> OverviewNote(Res.string.import_copy_unfinished, long = true)
            null -> OverviewNote(Res.string.error_while_parsing, long = true)
        }
        events.trySend(note)
    }

    private fun armWatchdog() {
        watchdog?.cancel()
        watchdog = viewModelScope.launch {
            delay(PARSE_TIMEOUT_MS)
            // Gate on the live state: a settled parse never shows the warning.
            // Nor does one that ended while the screen was covered: its post waits there and ends the run.
            if (!isParsing || core.startedImports >= runNumber && core.parsedDataFeed.hasNewerThan(dataCursor)) return@launch
            FileLog.w(TAG, "Parsing did not finish within $PARSE_TIMEOUT_MS ms; staying on the screen with the data we have.")
            isParsing = false
            events.send(OverviewNote(Res.string.parsing_timeout, long = true))
        }
    }

    fun onData(posted: ParseData) {
        // A price pass re-posts the old model while the import still waits: show it, the run goes on.
        val running = isParsing && core.startedImports < runNumber
        if (running) {
            this.posted = posted
            showCards()
            return
        }
        watchdog?.cancel()
        Benchmarker.stop()
        FileLog.d(TAG, "parsedDataFeed changed")
        attributionVisible = posted.attributionVisible
        if (posted.assets == "no internet connection") noInternet = true
        this.posted = posted
        showCards()
        isParsing = false
        // The pipeline updates the selection right before its post.
        refreshCombinedBadge()
        // Price passes re-post the same model: only a run's posts carry notes.
        val run = notes ?: return
        val failed = run.onPost(core.lastFailedLines, core.lastDuplicateSkips)
        if (failed > 0) events.trySend(OverviewNote(Res.string.unparsable_lines_skipped, failed, long = true))
        // Snackbars replace, they don't queue, and the skip note holds the
        // slot for SnackbarDuration.Long: debounce the one-shot notes off
        // the LAST post of the run so they land in a free slot.
        if (run.waiting) {
            noteJob?.cancel()
            noteJob = viewModelScope.launch {
                delay(NOTE_DELAY_MS)
                val (reUpload, duplicates) = run.take()
                if (reUpload) events.send(OverviewNote(Res.string.history_updated_existing))
                if (duplicates > 0L) events.send(OverviewNote(Res.string.duplicates_skipped, duplicates, long = true))
            }
        }
        if (!run.splitsAsked) {
            run.splitsAsked = true
            viewModelScope.launch {
                val assets = coreAnswer { CoreService.query("SPLITCHECK") }.mapNotNull(::unclearSplit).distinct()
                if (assets.isNotEmpty()) events.send(OverviewNote(Res.string.import_split_unclear, assets.joinToString(), long = true))
            }
        }
    }

    fun refreshCombinedBadge() {
        // The files in the model: a picked file that parsed nothing is not in it.
        val inModel = ImportPrefs.modelFiles.toSet()
        val count = ImportPrefs.combinedSelection.count { it in inModel }
        combinedFileCount = count.takeIf { it > 1 }
    }

    /**
     * Combined import from the badge; badge re-imports skip the cloud copy.
     * False = fewer than 2 of the files still exist.
     */
    fun importCombinedFromBadge(fileNames: List<String>): Boolean {
        if (ImportDispatch.importCombined(fileNames, cloudSync = false)) return true
        refreshCombinedBadge()
        return false
    }

    /** A plain single re-import from the badge's dialog (row tap). */
    fun importSingleFromBadge(fileName: String): Boolean =
        ImportDispatch.importHistoryFile(fileName, cloudSync = false)

    /**
     * Attaches to the single process-wide price-history pass (zero new work
     * when the same request already runs / finished today). The intraday
     * frames end NOW for every export, and the intraday refinement runs only
     * for symbols the ledger still holds (a zero position is pure network
     * cost).
     */
    private fun attachHistoryPass() {
        attachJob?.cancel()
        // Off the main thread: a large export has tens of thousands of rows.
        attachJob = viewModelScope.launch(Dispatchers.Default) { attachTo(walletSeries) }
    }

    private var attachJob: Job? = null

    private suspend fun attachTo(walletSeries: List<String>) {
        val walletData = parseWalletSeries(walletSeries)
        val currencies = walletData.keys.toList()
        if (currencies.isEmpty()) return
        val startDay = walletData.values.flatten().minOf { it.date.toEpochDays() }
        val rangeDays = ((LocalDate.now().toEpochDays() - startDay).coerceAtLeast(0) + 1).toInt()
        val heldSymbols = walletData
            .filter { entry -> entry.value.last().balance != 0.0 || entry.value.last().bonus != 0.0 }
            .keys
            .toList()
        // The live prices the cards were valued with (pin for today's bucket).
        currentPrices = HeldPrices.fromCache(currencies)
        currentCoroutineContext().ensureActive()
        PriceHistoryPass.ensureAll(currencies, rangeDays, LocalDate.now(), intradaySymbols = heldSymbols)
        // The held coins' logos ride the same pass (cached for 30 days).
        viewModelScope.launch { AssetLogos.refresh(heldSymbols) }
    }

    /** Prices the model's zero-cost movements with [history] (a newer pass re-prices them). */
    suspend fun priceTransfers(history: Map<String, PriceHistoryProvider.DailyPrices>, historyLoading: Boolean) {
        val lines = uncostedSeries
        val costs = withContext(Dispatchers.Default) {
            val legs = TransferCost.parse(lines)
            TransferCost.price(
                legs = legs,
                history = history.mapValues { it.value.points },
                historyLoading = historyLoading,
                todayPrices = HeldPrices.fromCache(legs.map { it.currency }.distinct()),
            )
        }
        TransferCost.describe(costs)?.takeIf { it != lastTransferNote }?.let {
            lastTransferNote = it
            FileLog.i(TAG, it)
        }
        transferCost = TransferCost.total(costs.values)
        showCards()
    }

    private var lastTransferNote: String? = null

    private fun showCards() {
        val cards = posted?.let { withTransferCost(it, transferCost) } ?: return
        profitLossValue = cards.profitLoss?.let { firstNumber(it) }
        data = cards
    }

    /** The amount in a card text, read back in the locale it was formatted in ("-0,45 €" is -0.45). */
    private fun firstNumber(formatted: String): Double? {
        val match = Regex("-?\\d[\\d.,\u00A0\u202F\u2019']*").find(formatted) ?: return null
        return Fmt.parseNumber(match.value)
    }

    private companion object {
        const val TAG = "Overview"
        // Parsing takes well under a second; the budget covers the price
        // fetch, which can wait out CoinGecko's first (worst case 300 s)
        // rate-limit cooldown on a throttled egress IP.
        const val PARSE_TIMEOUT_MS = 300_000L
        // The long skip note (~2.7 s on screen) + margin.
        const val NOTE_DELAY_MS = 2_800L
    }
}

@Composable
fun OverviewDestination(
    snackbarHostState: SnackbarHostState,
    imports: ImportActions,
    onNetWorth: () -> Unit,
    onHoldings: (HoldingsSection) -> Unit = {},
    onWalletClick: (Int) -> Unit = {},
    onSpending: () -> Unit = {},
    /** Outlives this page: the opening of a full copy goes on when it is left. */
    shellScope: CoroutineScope = rememberCoroutineScope(),
) {
    val viewModel: OverviewViewModel = viewModel { OverviewViewModel() }
    val hero: HeroViewModel = viewModel { HeroViewModel() }
    val scope = rememberCoroutineScope()
    var badgeDialogOpen by rememberSaveable { mutableStateOf(false) }
    CollectWhileStarted(Core.parsedDataFeed, viewModel.dataCursor, viewModel::onData)
    CollectWhileStarted(Core.chartSeriesFeed, viewModel.seriesCursor, viewModel::onSeries)
    CollectWhileStarted(Core.walletsFeed, viewModel.walletsCursor, viewModel::onWallets)
    CollectWhileStarted(Core.errorCounter, viewModel.errorCursor, viewModel::onErrorCount)
    CollectWhileStarted(Core.chartSeriesFeed, hero.seriesCursor, hero::onChartSeries)
    LifecycleResumeEffect(hero) {
        hero.onResume()
        onPauseOrDispose { }
    }
    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { note ->
            val text = if (note.arg != null) getString(note.text, note.arg) else getString(note.text)
            launch {
                snackbarHostState.showSnackbar(
                    text,
                    duration = if (note.long) SnackbarDuration.Long else SnackbarDuration.Short,
                )
            }
        }
    }
    // One process-wide pass publishes these shared states; every visit
    // observes the same objects (no second pass, no jumping counts).
    val history = PriceHistoryPass.history.value
    // New stock quotes move the core's net worth: re-read the snapshot lines.
    val stockVersion by StockPriceStore.version.collectAsState()
    LaunchedEffect(stockVersion) { hero.refreshSheetLines() }
    val historyLoading = PriceHistoryPass.running.value
    // The pass's end re-runs it too: the widget takes the hero's settled state.
    LaunchedEffect(hero.chartSeries, history, hero.basis, hero.sheetLines, historyLoading) {
        hero.rebuildSummary(history)
    }
    LaunchedEffect(viewModel.walletSeries, viewModel.uncostedSeries, history, historyLoading) { viewModel.priceTransfers(history, historyLoading) }
    // The Performance card: the returns over the live series with the value chart's benchmark.
    val performance: PerformanceViewModel = viewModel { PerformanceViewModel() }
    CollectWhileStarted(Core.chartSeriesFeed, performance.seriesCursor, performance::onChartSeries)
    val benchmark = BenchmarkChoice.symbol
    LaunchedEffect(performance.chartSeries, history, benchmark, BenchmarkChoice.kind, historyLoading) {
        performance.rebuild(history, benchmark, historyLoading)
    }
    val wallets: WalletsViewModel = viewModel { WalletsViewModel() }
    val walletRows by wallets.allRows.collectAsState()
    val top = remember(walletRows) { topHoldings(walletRows) }
    // Spending at a glance: the newest month with spending vs the one before.
    var spendingGlance by remember { mutableStateOf<SpendingLines.MonthGlance?>(null) }
    // Keyed on the core's posts: a price publish re-prices the cards, spending depends on none.
    LaunchedEffect(hero.chartSeries) {
        // Posts come in bursts (a fast start posts twice within ms): the
        // next post cancels this one before it spends three core queries.
        delay(GLANCE_SETTLE_MS)
        // A model without spending clears the card.
        spendingGlance = coreAnswer {
            val withData = CoreService.query("MONTHS").mapNotNull { runCatching { YearMonth.parse(it) }.getOrNull() }
            val month = withData.maxOrNull() ?: return@coreAnswer null
            SpendingLines.glance(
                month,
                CoreService.query("SPEND;$month").mapNotNull { SpendingLines.parseCategory(it) },
                CoreService.query("SPEND;${month.minusMonths(1)}").mapNotNull { SpendingLines.parseCategory(it) },
                SpendingLines.parseDays(CoreService.query("SPENDDAYS")),
                LocalDate.now(),
            )
        }
    }
    val newestHistoryFile by ImportDispatch.newestHistoryFile.collectAsState()
    val fxUnconverted by CoreFx.unconverted.collectAsState()

    // Outside the empty page: that one is gone as soon as the opened copy's figures arrive, before the outcome is told.
    val fullCopy = rememberFullCopy(snackbarHostState, shellScope, onOpened = {
        hero.onResume()
        viewModel.readChartScope()
    })
    if (viewModel.data == null && !viewModel.isParsing) {
        OverviewEmptyScreen(
            summary = hero.summary,
            isSignedIn = hero.isSignedIn,
            newestHistoryFile = newestHistoryFile,
            onUploadClick = imports.pickFile,
            onHistoryClick = imports.openHistory,
            onLoadFromDbClick = ImportDispatch::loadFromCloud,
            onNetWorthClick = onNetWorth,
            onOpenCopyClick = fullCopy?.onOpen,
        )
        return
    }

    val positive = trendUpColor()
    val negative = trendDownColor()
    val neutral = MaterialTheme.colorScheme.onSurface
    val profitLossColor = viewModel.profitLossValue.let { v ->
        when {
            viewModel.data?.profitLoss == null -> Color.Unspecified
            v == null || v == 0.0 -> neutral
            v > 0 -> positive
            else -> negative
        }
    }
    ParseScreen(
        isParsing = viewModel.isParsing,
        data = viewModel.data,
        profitLossColor = profitLossColor,
        attributionVisible = viewModel.attributionVisible,
        dailySeries = viewModel.dailySeries,
        walletSeries = viewModel.walletSeries,
        uncostedSeries = viewModel.uncostedSeries,
        netWorthSeries = viewModel.netWorthSeries,
        spendingDays = viewModel.spendingDays,
        walletNames = viewModel.walletNames,
        history = history,
        intraday = PriceHistoryPass.intraday.value,
        historyProgress = PriceHistoryPass.progress.value,
        currentPrices = viewModel.currentPrices,
        noInternet = viewModel.noInternet,
        spendScope = viewModel.spendScope,
        onSpendScopeChanged = { viewModel.spendScope = it },
        chartWalletScope = viewModel.chartWalletScope,
        onChartWalletScopeChanged = viewModel::showInChart,
        combinedFileCount = viewModel.combinedFileCount,
        onCombinedBadgeClick = { badgeDialogOpen = true },
        fxUnconverted = fxUnconverted,
        header = {
            hero.summary?.let { summary ->
                val data = viewModel.data
                HeroCard(
                    summary, onNetWorth, Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    // The tiles show a placeholder instead of a value then.
                    unpriced = if (data != null && data.assets != null && data.assetsEur == null) null
                    else data?.unpricedSymbols.orEmpty().size,
                )
            }
        },
        footer = {
            // Each part brings its own space above.
            CardColumns(spacing = 0.dp, between = 16.dp) {
                performance.returns?.let { returns ->
                    Column(Modifier.pageCard()) {
                        PerformanceSection(
                            returns = returns,
                            selectedBenchmark = benchmark,
                            onBenchmarkPick = BenchmarkChoice::set,
                            loading = PriceHistoryPass.running.value,
                        )
                    }
                }
                if (top.isNotEmpty()) {
                    Column(Modifier.pageCard()) {
                        TopHoldingsCard(top, onRowClick = onWalletClick, onSeeAll = { onHoldings(HoldingsSection.WALLETS) })
                    }
                    Column(Modifier.pageCard()) { AllocationCard(walletRows, onOpen = { onHoldings(HoldingsSection.LOOK_THROUGH) }) }
                }
                spendingGlance?.let { Column(Modifier.pageCard()) { SpendingSummaryCard(it, onOpen = onSpending) } }
            }
        },
        core = Core,
    )
    if (badgeDialogOpen) {
        val missing = stringResource(Res.string.history_file_missing)
        HistoryDialog(
            prechecked = true,
            onDismiss = { badgeDialogOpen = false },
            onSelect = { name ->
                badgeDialogOpen = false
                if (!viewModel.importSingleFromBadge(name)) {
                    viewModel.refreshCombinedBadge()
                }
            },
            onSelectCombined = { names ->
                badgeDialogOpen = false
                if (!viewModel.importCombinedFromBadge(names)) {
                    scope.launch { snackbarHostState.showSnackbar(missing, duration = SnackbarDuration.Long) }
                }
            },
            onDeleted = { names -> scope.launch { ImportDispatch.filesDeleted(names) } },
        )
    }
}
