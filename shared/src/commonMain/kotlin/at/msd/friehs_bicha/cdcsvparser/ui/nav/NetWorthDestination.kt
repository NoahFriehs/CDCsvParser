package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.core.orBusy
import at.msd.friehs_bicha.cdcsvparser.core.untilCoreAnswers
import at.msd.friehs_bicha.cdcsvparser.app.BankSummary
import at.msd.friehs_bicha.cdcsvparser.app.FireOverview
import at.msd.friehs_bicha.cdcsvparser.app.FireSettings
import at.msd.friehs_bicha.cdcsvparser.app.GoalLine
import at.msd.friehs_bicha.cdcsvparser.app.GoalProgress
import at.msd.friehs_bicha.cdcsvparser.app.GoalProgressRow
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.IncomeLines
import at.msd.friehs_bicha.cdcsvparser.app.NetWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.app.NonFinancialAssetLine
import at.msd.friehs_bicha.cdcsvparser.app.networth.BenchmarkComparison
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthBridge
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthOrigin
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnSeriesBuilder
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyInputs
import at.msd.friehs_bicha.cdcsvparser.app.networth.UnpricedResidue
import at.msd.friehs_bicha.cdcsvparser.core.ChartSeries
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreSheet
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.SheetSource
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.BenchmarkChoice
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.benchmarkPrices
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.pricedPortfolio
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.FireScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.NetWorthScreen
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.cashOnExchange
import at.msd.friehs_bicha.cdcsvparser.ui.display.depotRows
import at.msd.friehs_bicha.cdcsvparser.ui.display.parseDepotHoldings
import at.msd.friehs_bicha.cdcsvparser.ui.display.unitPriceEur
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletRow
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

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
    private val wallets: () -> List<Wallet> = { core.heldWallets },
    private val throttle: RebuildThrottle = RebuildThrottle(),
) : ViewModel() {

    /** The returns block: the core metric lines parsed + the priced series' first day + the compared benchmark ("" = none). */
    /** [estimatedBefore] = the window starts later than the first activity:
     *  the earlier days rode estimated prices and are left out. */
    data class ReturnsState(
        val metrics: ReturnsMetrics,
        val firstDay: LocalDate,
        val benchmark: String = "",
        val estimatedBefore: Boolean = false,
        /** The benchmark's TWR / IRR next to the portfolio's; null = none (yet). */
        val comparison: BenchmarkComparison? = null,
        /** The picked name of [benchmark], "" = none: a newer pick must not name these figures. */
        val benchmarkName: String = "",
    )

    var snapshot by mutableStateOf<NetWorthSnapshot?>(null)
        private set
    var goalRows by mutableStateOf<List<GoalProgressRow>>(emptyList())
        private set
    var returns by mutableStateOf<ReturnsState?>(null)
        private set
    /** The composition Sankey's figures; null before the first read. */
    var sankeyInputs by mutableStateOf<SankeyInputs?>(null)

    /** What the tracked total leaves out (no price / no rate); empty = nothing. */
    var residue by mutableStateOf(UnpricedResidue.EMPTY)
        private set

    /** The bank accounts (their balances sit inside the tracked assets). */
    var bank by mutableStateOf(BankSummary.EMPTY)
        private set
    /** The last chart-series post (the returns builder's input). */
    var chartSeries by mutableStateOf<ChartSeries?>(null)
        private set
    /** The FIRE tracker; null before the first read (or without a live core). */
    var fire by mutableStateOf<FireOverview?>(null)
        private set

    /** The "What changed" bridges per period, the first the default; null before the first build. */
    var bridges by mutableStateOf<List<NetWorthBridge.Bridge>?>(null)
        private set

    /** Where the net worth came from; null before the first build, or nothing to draw. */
    var origin by mutableStateOf<NetWorthOrigin.Origin?>(null)
        private set

    /** The price history still loads: the figures of [origin] will move. */
    var originPreliminary by mutableStateOf(false)
        private set

    // The priced returns lines the FIRE query reads its saving and history from.
    private var fireSeries: List<String> = emptyList()

    private var bridgesFor: Pair<ChartSeries?, List<String>>? = null

    // The FLOWS months, read once per chart-series post (not per price publish).
    private var flowMonths: Pair<ChartSeries, List<FlowLines.Month>>? = null

    val seriesCursor = CoreFeed.Cursor()

    private var snapshotJob: Job? = null
    private var fireJob: Job? = null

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
     * GP lines. The reads join the cpp-core thread
     * (busy for seconds during an import): IO, never the main thread.
     * The newest call replaces one still waiting.
     */
    fun refreshSnapshot() {
        snapshotJob?.cancel()
        snapshotJob = viewModelScope.launch {
            untilCoreAnswers { readSnapshot() }
        }
    }

    private suspend fun readSnapshot() {
        val lines = withContext(io) { sheet.netWorthSnapshot() }
        val goals = withContext(io) {
            sheet.sheetLines(GoalLine.KIND).mapNotNull { GoalLine.parse(it) }
        }
        val bankNow = withContext(io) { BankSummary.parse(sheet.bank()) ?: BankSummary.EMPTY }
        val (inputs, left) = withContext(io) {
            val wallets = wallets()
            val held = wallets
                .filter { !it.isCard && !it.isOutsideWallet && !FiatCash.isFiat(it.currencyType) }
                .groupBy { it.currencyType }
            // Cache only (fresh, stale or static): a resume must not fetch per coin.
            val prices = HeldPrices.fromCache(held.keys.toList())
            val (securities, crypto) = held.entries.partition { Securities.isIsin(it.key) }
            fun valueOf(cur: String, ws: List<Wallet>) = (prices[cur] ?: 0.0) * ws.sumOf { it.amount.toDouble() }
            val cash = cashOnExchange(wallets)
            val unratedCash = cash.unrated.map { (code, amount) -> StringHelper.formatAmountToString(amount, 2, code) }
            SankeyInputs(
                cryptoValues = crypto.associate { (cur, ws) -> cur to valueOf(cur, ws) },
                // A bank balance is cash too (the core counts it in the tracked assets).
                cashEur = cash.eur + bankNow.balance,
                unratedCash = unratedCash,
                // Securities held as wallets, by fund name.
                stocks = securities.map { (isin, ws) ->
                    val name = Securities.nameFrom(ws.flatMap { w -> w.transactions.map { it.description } })
                    (name ?: isin) to valueOf(isin, ws)
                },
                otherAssets = sheet.sheetLines(NonFinancialAssetLine.KIND)
                    .mapNotNull { NonFinancialAssetLine.parse(it) }
                    .map { it.label to it.valueEur },
                liabilities = sheet.sheetLines(LiabilityLine.KIND)
                    .mapNotNull { LiabilityLine.parse(it) }
                    .map { it.label to (it.balanceEur ?: 0.0) },
            ) to UnpricedResidue.of(wallets, prices, unratedCash)
        }
        snapshot = lines.firstOrNull()?.let { NetWorthSnapshot.parse(it) }
        goalRows = GoalProgressRow.from(goals, lines.mapNotNull { GoalProgress.parse(it) })
        sankeyInputs = inputs
        residue = left
        bank = bankNow
        refreshFire()
    }

    /** The places with their positions at today's value: every wallet with its bank accounts, as Holdings lists them. */
    suspend fun places(): List<DepotRow> = withContext(io) {
        val holdings = parseDepotHoldings(untilCoreAnswers { core.depotLines() })
        depotRows(holdings, core.allWalletsFeed.value.orEmpty().map { walletRow(it) }, ::unitPriceEur)
    }

    /** Re-reads the FIRE lines (prices, spending or the series moved); the newest call replaces one still waiting. */
    fun refreshFire() {
        fireJob?.cancel()
        fireJob = viewModelScope.launch {
            val series = fireSeries
            fire = withContext(io) { untilCoreAnswers { FireOverview.parse(sheet.fire(series)) } }
        }
    }

    /** Stores the FIRE inputs; null resets them to the defaults. false = rejected, null = the core was busy. */
    suspend fun saveFire(settings: FireSettings?): Boolean? {
        val ok = withContext(io) {
            orBusy {
                if (settings == null) {
                    // Nothing stored is already the defaults: the core's "no such entry" is no failure here.
                    sheet.delete(FireSettings.KIND)
                    true
                } else {
                    sheet.upsert(settings.toLine())
                }
            }
        } ?: return null
        refreshFire()
        return ok
    }

    /**
     * Joins the process-wide deep-history pass for the held currencies (the
     * EUR buffer is fiat-skipped by the pass; daily granularity, no intraday).
     */
    private fun attachReturnsPass(series: ChartSeries) = viewModelScope.launch(Dispatchers.Default) {
        val walletDays = parseWalletSeries(series.wallet)
        val currencies = walletDays.keys.toList()
        if (currencies.isEmpty()) return@launch
        val startDay = walletDays.values.flatten().minOf { it.date }
        val rangeDays = ((LocalDate.now().toEpochDays() - startDay.toEpochDays()).coerceAtLeast(0) + 1).toInt()
        PriceHistoryPass.ensureAll(currencies, rangeDays, null)
    }

    /**
     * Rebuilds the returns block (see [buildReturns]); the priced lines
     * also feed the FIRE tracker. While the price pass runs ([loading]) it
     * rebuilds at most every [RebuildThrottle.intervalMs] once FIRE has
     * lines (each rebuild also re-runs the FIRE query on the core thread);
     * the pass's end rebuilds at once.
     */
    suspend fun rebuildReturns(
        series: ChartSeries?,
        history: Map<String, at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider.DailyPrices>,
        benchmark: String = "",
        loading: Boolean = false,
    ) {
        if (loading) originPreliminary = true
        val wait = throttle.waitMs(loading, fireSeries.isNotEmpty())
        if (wait > 0) delay(wait)
        val built = buildReturns(series, history, benchmark, sheet, io)
        throttle.built()
        returns = built.state
        if (built.pricedLines != fireSeries) {
            fireSeries = built.pricedLines
            refreshFire()
        }
        // A new post (a taught link moves the flows) or new prices.
        if (series !== bridgesFor?.first || built.pricedLines != bridgesFor?.second) {
            refreshBridges(series, built.priced)
            refreshOrigin(series, built.priced, history)
            // Marked only once built: a cancelled build is made up for on the next call.
            bridgesFor = series to built.pricedLines
        }
        originPreliminary = loading
    }

    /** The whole history's parts, from the same priced lines and post as the bridges. */
    private suspend fun refreshOrigin(series: ChartSeries?, portfolio: ReturnSeriesBuilder.PricedSeries?, history: Map<String, PriceHistoryProvider.DailyPrices>) {
        if (series == null) return
        origin = withContext(io) {
            val (bankLines, sheetLines) = series.netWorth
            val snapshot = sheetLines.firstNotNullOfOrNull { NetWorthSnapshot.parse(it) } ?: return@withContext null
            val totals = portfolio?.totals ?: ReturnSeriesBuilder.Totals()
            val closes = history.mapValues { it.value.points }
            val securities = ReturnSeriesBuilder.paidCurrencies(totals.values.keys.filter { Securities.isIsin(it) }, closes)
            val paid = if (securities.isEmpty()) {
                0.0
            } else {
                val spent = untilCoreAnswers { sheet.spentOf(securities) }
                ReturnSeriesBuilder.paidPerDay(spent, series.uncosted, securities, closes, HeldPrices.fromCache(securities)).values.sum()
            }
            val income = IncomeLines.parse(untilCoreAnswers { sheet.income() }).months.sumOf { it.netEur }
            val bankEur = BankSummary.parseSeries(bankLines).lastOrNull()?.second ?: 0.0
            NetWorthOrigin.build(
                NetWorthOrigin.Figures(
                    portfolioEur = snapshot.trackedAssetsEur - bankEur,
                    putIn = totals.putIn(paid),
                    rewards = totals.rewardSplit,
                    incomeEur = income,
                    unknownEur = portfolio?.liveOnlyEur ?: 0.0,
                    cryptoEur = totals.cryptoEur,
                    securitiesEur = totals.securitiesEur,
                    bankEur = bankEur,
                    assetsEur = snapshot.nonFinancialEur,
                    liabilitiesEur = snapshot.liabilitiesEur,
                    estimated = portfolio?.estimatedUntil != null,
                ),
            )
        }
    }

    /** Rebuilds every period's bridge off the main thread (the priced lines or the post moved). */
    private suspend fun refreshBridges(series: ChartSeries?, portfolio: ReturnSeriesBuilder.PricedSeries?) {
        val priced = portfolio?.lines.orEmpty()
        if (series == null) return
        val months = flowMonths?.takeIf { it.first === series }?.second
            ?: withContext(io) { untilCoreAnswers { FlowLines.parse(sheet.flows()).months } }
                .also { flowMonths = series to it }
        bridges = withContext(io) {
            val (bankLines, sheetLines) = series.netWorth
            val snapshot = sheetLines.firstNotNullOfOrNull { NetWorthSnapshot.parse(it) }
            val sheetEmpty = snapshot == null || (snapshot.nonFinancialEur == 0.0 && snapshot.liabilitiesEur == 0.0)
            val bankDays = BankSummary.parseSeries(bankLines)
            val today = LocalDate.now()
            val firstDay = listOfNotNull(
                priced.firstOrNull()?.split(';')?.getOrNull(1)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                bankDays.firstOrNull()?.first,
            ).minOrNull()
            NetWorthBridge.periods(firstDay, today).mapNotNull {
                NetWorthBridge.build(
                    it, today, priced, bankDays, sheetLines, sheetEmpty, months,
                    estimatedUntil = portfolio?.estimatedUntil,
                    liveOnlyEur = portfolio?.liveOnlyEur ?: 0.0,
                )
            }
        }
    }
}

/** The returns block's state + the priced value lines it was computed from. */
class ReturnsBuild(val state: NetWorthViewModel.ReturnsState?, val priced: ReturnSeriesBuilder.PricedSeries?) {
    val pricedLines: List<String> get() = priced?.lines.orEmpty()
}

/**
 * The returns block: the builder prices the core's unpriced per-wallet
 * series with the pass's published cache (no network), the core computes
 * the metric lines on the cpp-core thread. With a [benchmark] (the value
 * chart's pick) the lines carry its closes, and the core adds the same
 * money's returns in it. A busy core is asked again (the shown returns stay).
 */
suspend fun buildReturns(
    series: ChartSeries?,
    history: Map<String, at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider.DailyPrices>,
    benchmark: String,
    sheet: SheetSource,
    io: CoroutineDispatcher,
    memo: PricedMemo = PricedMemo(),
    benchmarkName: String = BenchmarkChoice.name,
): ReturnsBuild = withContext(io) {
    // All of it off the main thread: the price pass re-runs this every few
    // hundred ms, and a benchmark switch walks every day of the ledger.
    if (series == null) return@withContext ReturnsBuild(null, null)
    val priced = memo.of(series, history) {
        val payouts = memo.payouts(series) { untilCoreAnswers { sheet.payouts() } }
        val paidIn: suspend (List<String>) -> List<String> = { currencies -> untilCoreAnswers { sheet.paidInOf(currencies) } }
        pricedPortfolio(series, history, payouts, paidIn) { currencies -> untilCoreAnswers { sheet.spentOf(currencies) } }
    } ?: return@withContext ReturnsBuild(null, null)
    // The return is that of the investments, as in the value chart; FIRE and
    // the bridges keep the cash and the full value history.
    val invested = priced.invested ?: return@withContext ReturnsBuild(null, priced)
    // The metric starts where the prices back the value.
    val firstDay = invested.backedFrom
    val estimatedBefore = firstDay != null && firstDay != invested.firstDay
    val benchmarkDaily = if (benchmark.isEmpty() || firstDay == null) {
        null
    } else {
        val days = (LocalDate.now().toEpochDays() - firstDay.toEpochDays() + 1).toInt().coerceAtLeast(1)
        benchmarkPrices(benchmark, history, days, BenchmarkChoice.kind)
    }
    val backed = invested.backedLines
    val lines = benchmarkDaily?.let { ReturnSeriesBuilder.withBenchmark(backed, it) } ?: backed
    FileLog.d("NetWorthReturns", "Returns series: ${lines.size} lines")
    val metricLines = if (firstDay == null || lines.isEmpty()) {
        null
    } else {
        untilCoreAnswers { sheet.returnMetrics(lines) }
    }
    val metrics = metricLines?.let { ReturnsMetrics.fromLines(it) }
    // A benchmark younger than the window compares over the shared part (a second core run).
    val comparison = if (benchmarkDaily == null || metrics == null) {
        null
    } else {
        BenchmarkComparison.of(lines, metrics) { untilCoreAnswers { sheet.returnMetrics(it) } }
    }
    val state = firstDay?.let {
        metrics?.let {
            NetWorthViewModel.ReturnsState(it, firstDay, if (benchmarkDaily != null) benchmark else "", estimatedBefore, comparison, benchmarkName)
        }
    }
    ReturnsBuild(state, priced)
}

/**
 * The last priced series, kept while the posted series and the published
 * history are the same objects on the same day: a benchmark switch changes
 * neither, and pricing every day of every wallet is the slow part.
 */
class PricedMemo {
    private var payouts: Pair<Any, List<String>>? = null

    /** The payouts of the posted model: prices change nothing in them, so one read per post. */
    suspend fun payouts(series: Any, read: suspend () -> List<String>): List<String> {
        payouts?.takeIf { it.first === series }?.let { return it.second }
        return read().also { payouts = series to it }
    }

    private var key: Triple<Any, Any, LocalDate>? = null
    private var value: ReturnSeriesBuilder.PricedSeries? = null

    suspend fun of(series: Any, history: Any, build: suspend () -> ReturnSeriesBuilder.PricedSeries?): ReturnSeriesBuilder.PricedSeries? {
        val wanted = Triple(series, history, LocalDate.now())
        val held = key
        if (held == null || held.first !== series || held.second !== history || held.third != wanted.third) {
            value = build()
            key = wanted
        }
        return value
    }
}

/**
 * The Overview's Performance card: the returns block over the live chart
 * series, with the value chart's benchmark pick.
 */
class PerformanceViewModel(
    private val sheet: SheetSource = CoreSheet,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val throttle: RebuildThrottle = RebuildThrottle(),
) : ViewModel() {
    private val memo = PricedMemo()
    var returns by mutableStateOf<NetWorthViewModel.ReturnsState?>(null)
        private set
    var chartSeries by mutableStateOf<ChartSeries?>(null)
        private set
    val seriesCursor = CoreFeed.Cursor()

    fun onChartSeries(series: ChartSeries) {
        chartSeries = series
    }

    /**
     * While the price pass runs ([loading]) a shown card rebuilds at most
     * every [RebuildThrottle.intervalMs]: each publish restarts the caller's
     * effect, which then waits for the rest of the interval. The pass's end
     * rebuilds at once.
     */
    suspend fun rebuild(
        history: Map<String, at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider.DailyPrices>,
        benchmark: String,
        loading: Boolean,
    ) {
        val wait = throttle.waitMs(loading, returns != null)
        if (wait > 0) delay(wait)
        returns = buildReturns(chartSeries, history, benchmark, sheet, io, memo).state
        throttle.built()
    }
}

/**
 * The trailing-edge throttle of a rebuild that every price publish re-keys:
 * the wait before the next build while a pass runs. Pure (JVM-tested).
 */
class RebuildThrottle(
    val intervalMs: Long = 5_000,
    private val clock: () -> Long = monotonicMs(),
) {
    private var lastBuiltMs: Long? = null

    /** 0 = build now: nothing shown yet, the pass is over, or the interval has passed. */
    fun waitMs(loading: Boolean, hasValue: Boolean): Long {
        val last = lastBuiltMs
        if (!loading || !hasValue || last == null) return 0
        return (last + intervalMs - clock()).coerceAtLeast(0)
    }

    /** A build landed. */
    fun built() {
        lastBuiltMs = clock()
    }
}

@Composable
fun NetWorthDestination(
    onTrackedAssetsClick: () -> Unit,
    onFireClick: () -> Unit,
) {
    val viewModel: NetWorthViewModel = viewModel { NetWorthViewModel() }
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { }
    }
    FeedReturns(viewModel)
    // New stock quotes move the core's net worth and the stocks chart.
    val stockVersion by StockPriceStore.version.collectAsState()
    LaunchedEffect(stockVersion) { viewModel.refreshSnapshot() }
    NetWorthScreen(
        snapshot = viewModel.snapshot,
        goalRows = viewModel.goalRows,
        onTrackedAssetsClick = onTrackedAssetsClick,
        onGoalsChanged = viewModel::refreshSnapshot,
        sankeyInputs = viewModel.sankeyInputs,
        fire = viewModel.fire,
        onFireClick = onFireClick,
        bank = viewModel.bank,
        bridges = viewModel.bridges,
        origin = viewModel.origin,
        originPreliminary = viewModel.originPreliminary,
        residue = viewModel.residue,
        places = viewModel::places,
    )
}

/**
 * The priced value lines behind the FIRE tracker (the returns themselves live
 * on the Overview). Both screens feed them: Android can restore the app on
 * the FIRE screen, and leaving Net worth ends its effect.
 */
@Composable
private fun FeedReturns(viewModel: NetWorthViewModel) {
    CollectWhileStarted(Core.chartSeriesFeed, viewModel.seriesCursor, viewModel::onChartSeries)
    // Reading the shared pass state here re-runs the rebuild as the pass
    // publishes symbols - the same observation rhythm as the chart panel.
    val history = PriceHistoryPass.history.value
    val historyLoading = PriceHistoryPass.running.value
    val series = viewModel.chartSeries
    LaunchedEffect(series, history, historyLoading) {
        viewModel.rebuildReturns(series, history, loading = historyLoading)
    }
}

/** The FIRE screen over the Net worth screen's view model (its returns series feeds the tracker). */
@Composable
fun FireDestination(viewModel: NetWorthViewModel) {
    FeedReturns(viewModel)
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshFire()
        onPauseOrDispose { }
    }
    FireScreen(fire = viewModel.fire, onSave = viewModel::saveFire, residue = viewModel.residue)
}

/** A clock that only moves forward (ms since the call). */
private fun monotonicMs(): () -> Long {
    val start = TimeSource.Monotonic.markNow()
    return { start.elapsedNow().inWholeMilliseconds }
}
