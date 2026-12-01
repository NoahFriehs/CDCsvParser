package at.msd.friehs_bicha.cdcsvparser.ui.nav

import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.app.FireOverview
import at.msd.friehs_bicha.cdcsvparser.app.FireSettings
import at.msd.friehs_bicha.cdcsvparser.app.GoalLine
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.app.NonFinancialAssetLine
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyInputs
import at.msd.friehs_bicha.cdcsvparser.ui.display.cashOnExchange
import at.msd.friehs_bicha.cdcsvparser.wallet.CroCardWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import at.msd.friehs_bicha.cdcsvparser.app.GoalProgress
import at.msd.friehs_bicha.cdcsvparser.app.GoalProgressRow
import at.msd.friehs_bicha.cdcsvparser.app.NetWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.app.StockHoldingLine
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnSeriesBuilder
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.app.networth.StockValueSeries
import at.msd.friehs_bicha.cdcsvparser.core.ChartSeries
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import kotlinx.coroutines.CoroutineDispatcher
import at.msd.friehs_bicha.cdcsvparser.core.SheetSource
import at.msd.friehs_bicha.cdcsvparser.core.CoreSheet
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.ui.compose.ChartPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.FireScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.HoldingsSection
import at.msd.friehs_bicha.cdcsvparser.ui.compose.NetWorthScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.benchmarkPrices
import at.msd.friehs_bicha.cdcsvparser.ui.compose.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Net-worth screen state. The figures come from the core's snapshot
 * contract (cpp-core thread) and are re-read on every core data post (the
 * fast-start readiness + the price-refresh rhythm) and on every resume (a
 * goal edit in settings mutates the sheet without a post) — the screen
 * holds only the remembered values, the core stays the source.
 */
class NetWorthViewModel(
    private val core: CoreSource = Core,
    private val sheet: SheetSource = CoreSheet,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val wallets: () -> List<Wallet> = { core.walletsFeed.value.orEmpty() },
) : ViewModel() {

    /** The returns block: the core metric lines parsed + the priced series' first day + the compared benchmark ("" = none). */
    data class ReturnsState(val metrics: ReturnsMetrics, val firstDay: LocalDate, val benchmark: String = "")

    var snapshot by mutableStateOf<NetWorthSnapshot?>(null)
        private set
    var goalRows by mutableStateOf<List<GoalProgressRow>>(emptyList())
        private set
    var returns by mutableStateOf<ReturnsState?>(null)
        private set
    /** The stock holdings' daily EUR value (the stocks chart). */
    var stockPoints by mutableStateOf<List<ChartPoint>>(emptyList())
        private set
    /** The composition Sankey's figures; null before the first read. */
    var sankeyInputs by mutableStateOf<SankeyInputs?>(null)
        private set
    /** The last chart-series post (the returns builder's input). */
    var chartSeries by mutableStateOf<ChartSeries?>(null)
        private set
    /** The FIRE tracker; null before the first read (or without a live core). */
    var fire by mutableStateOf<FireOverview?>(null)
        private set

    // The priced returns lines the FIRE query reads its saving and history from.
    private var fireSeries: List<String> = emptyList()

    val seriesCursor = CoreFeed.Cursor()

    init {
        refreshSnapshot()
    }

    fun onChartSeries(series: ChartSeries) {
        chartSeries = series
        refreshSnapshot()
        attachReturnsPass(series)
    }

    fun onResume() {
        refreshSnapshot()
        // Outdated prices (TTL lapsed, or newer values from the background
        // worker): the re-post lands through the chart-series collector.
        core.refreshPricesIfStale()
    }

    /**
     * The snapshot lines off the core, parsed thin; goals joined with the
     * GP lines; the stocks chart. The reads join the cpp-core thread
     * (busy for seconds during an import): IO, never the main thread.
     */
    fun refreshSnapshot() {
        viewModelScope.launch {
            val lines = withContext(io) { sheet.netWorthSnapshot() }
            val goals = withContext(io) {
                sheet.sheetLines(GoalLine.KIND).mapNotNull { GoalLine.parse(it) }
            }
            val stockHoldings = withContext(io) {
                sheet.sheetLines(StockHoldingLine.KIND).mapNotNull { StockHoldingLine.parse(it) }
            }
            val inputs = withContext(io) {
                val wallets = wallets()
                val held = wallets
                    .filter { it !is CroCardWallet && !it.isOutsideWallet && it.currencyType != "EUR" }
                    .groupBy { it.currencyType }
                // Cache only (fresh, stale or static): a resume must not fetch per coin.
                val prices = HeldPrices.fromCache(held.keys.toList())
                val (securities, crypto) = held.entries.partition { Securities.isIsin(it.key) }
                fun valueOf(cur: String, ws: List<Wallet>) = (prices[cur] ?: 0.0) * ws.sumOf { it.amount.toDouble() }
                SankeyInputs(
                    cryptoValues = crypto.associate { (cur, ws) -> cur to valueOf(cur, ws) },
                    cashEur = cashOnExchange(wallets),
                    // Securities held as wallets join the stock holdings, by fund name.
                    stocks = stockHoldings.mapNotNull { h -> h.valueEur?.let { (h.label ?: h.symbol) to it } } +
                        securities.map { (isin, ws) ->
                            val name = Securities.nameFrom(ws.flatMap { w -> w.transactions.mapNotNull { it?.description } })
                            (name ?: isin) to valueOf(isin, ws)
                        },
                    otherAssets = sheet.sheetLines(NonFinancialAssetLine.KIND)
                        .mapNotNull { NonFinancialAssetLine.parse(it) }
                        .map { it.label to it.valueEur },
                    liabilities = sheet.sheetLines(LiabilityLine.KIND)
                        .mapNotNull { LiabilityLine.parse(it) }
                        .map { it.label to (it.balanceEur ?: 0.0) },
                )
            }
            val points = withContext(io) {
                StockValueSeries.build(
                    holdings = stockHoldings,
                    history = StockPriceStore.history(),
                    livePrices = StockPriceStore.currentPrices(),
                    today = LocalDate.now(),
                )
            }
            snapshot = lines.firstOrNull()?.let { NetWorthSnapshot.parse(it) }
            goalRows = GoalProgressRow.from(goals, lines.mapNotNull { GoalProgress.parse(it) })
            stockPoints = points
            sankeyInputs = inputs
            refreshFire()
        }
    }

    /** Re-reads the FIRE lines (prices, spending or the series moved). */
    fun refreshFire() {
        viewModelScope.launch {
            val series = fireSeries
            fire = withContext(io) { FireOverview.parse(sheet.fire(series)) }
        }
    }

    /** Stores the FIRE inputs; null resets them to the defaults. false = rejected. */
    suspend fun saveFire(settings: FireSettings?): Boolean {
        val ok = withContext(io) {
            if (settings == null) sheet.delete(FireSettings.KIND) else sheet.upsert(settings.toLine())
        }
        refreshFire()
        return ok
    }

    /**
     * Joins the process-wide deep-history pass for the held currencies (the
     * EUR buffer is fiat-skipped by the pass; daily granularity, no intraday).
     */
    private fun attachReturnsPass(series: ChartSeries) {
        val walletDays = parseWalletSeries(series.wallet)
        val currencies = walletDays.keys.toList()
        if (currencies.isEmpty()) return
        val startDay = walletDays.values.flatten().minOf { it.date }
        val rangeDays = ((LocalDate.now().toEpochDay() - startDay.toEpochDay()).coerceAtLeast(0) + 1).toInt()
        PriceHistoryPass.ensureAll(currencies, rangeDays, null)
    }

    /**
     * Rebuilds the returns block: the builder prices the core's unpriced
     * per-wallet series with the pass's published cache (no network), the
     * core computes the metric lines on the cpp-core thread. With a
     * [benchmark] (the value chart's pick) the lines carry its closes, and
     * the core adds the same money's returns in it.
     */
    suspend fun rebuildReturns(
        series: ChartSeries?,
        history: Map<String, at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider.DailyPrices>,
        benchmark: String = "",
    ) {
        if (series == null) {
            returns = null
            return
        }
        val currencies = parseWalletSeries(series.wallet).keys.toList()
        if (currencies.isEmpty()) {
            returns = null
            fireSeries = emptyList()
            refreshFire()
            return
        }
        // The same source the core's price push uses, so the last V equals the tracked-assets figure.
        val livePrices = HeldPrices.fromCache(currencies)
        val priced = ReturnSeriesBuilder.build(
            walletSeries = series.wallet,
            history = history.mapValues { it.value.points },
            livePrices = livePrices,
            today = LocalDate.now(),
        )
        val firstDay = priced.firstDay
        if (priced.lines != fireSeries) {
            fireSeries = priced.lines
            refreshFire()
        }
        val benchmarkDaily = if (benchmark.isEmpty() || firstDay == null) {
            null
        } else {
            val days = (LocalDate.now().toEpochDay() - firstDay.toEpochDay() + 1).toInt().coerceAtLeast(1)
            benchmarkPrices(benchmark, history, days)
        }
        val lines = benchmarkDaily?.let { ReturnSeriesBuilder.withBenchmark(priced.lines, it) } ?: priced.lines
        // The exact lines sent to the core metric (host re-verification); DEBUG so it never floods the log.
        if (lines.isNotEmpty()) {
            FileLog.d("NetWorthReturns", "Returns series ${lines.size} lines:\n" + lines.joinToString("\n"))
        }
        returns = firstDay?.let {
            lines.takeIf { l -> l.isNotEmpty() }
                ?.let { withContext(io) { sheet.returnMetrics(it) } }
                ?.let { ReturnsMetrics.fromLines(it) }
                ?.let { ReturnsState(it, firstDay, if (benchmarkDaily != null) benchmark else "") }
        }
    }
}

@Composable
fun NetWorthDestination(
    onTrackedAssetsClick: () -> Unit,
    onHoldingsClick: (HoldingsSection) -> Unit,
    onFireClick: () -> Unit,
) {
    val viewModel: NetWorthViewModel = viewModel()
    CollectWhileStarted(Core.chartSeriesFeed, viewModel.seriesCursor, viewModel::onChartSeries)
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { }
    }
    // Reading the shared pass state here re-runs the rebuild as the pass
    // publishes symbols - the same observation rhythm as the chart panel.
    val history = PriceHistoryPass.history.value
    val series = viewModel.chartSeries
    // New stock quotes move the core's net worth and the stocks chart.
    val stockVersion by StockPriceStore.version.collectAsState()
    LaunchedEffect(stockVersion) { viewModel.refreshSnapshot() }
    // The value chart's benchmark pick (Overview tab), re-read on every composition (cached pref).
    val benchmark = PreferenceHelper.getChartBenchmark(LocalContext.current.applicationContext)
    LaunchedEffect(series, history, benchmark) { viewModel.rebuildReturns(series, history, benchmark) }
    NetWorthScreen(
        snapshot = viewModel.snapshot,
        goalRows = viewModel.goalRows,
        returns = viewModel.returns?.metrics,
        returnsFirstDay = viewModel.returns?.firstDay,
        returnsBenchmark = viewModel.returns?.benchmark.orEmpty(),
        onTrackedAssetsClick = onTrackedAssetsClick,
        onHoldingsClick = onHoldingsClick,
        onGoalsChanged = viewModel::refreshSnapshot,
        stockPoints = viewModel.stockPoints,
        sankeyInputs = viewModel.sankeyInputs,
        fire = viewModel.fire,
        onFireClick = onFireClick,
    )
}

/** The FIRE screen over the Net worth screen's view model (its returns series feeds the tracker). */
@Composable
fun FireDestination(viewModel: NetWorthViewModel) {
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshFire()
        onPauseOrDispose { }
    }
    FireScreen(fire = viewModel.fire, onSave = viewModel::saveFire)
}
