package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.price.IntradayHistory
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The chart panel (point-in-time historical pricing): series picker +
 * time-frame picker + range picker (presets and a custom date range, all
 * M3) and a selection tooltip above the chart. The spent series buckets the
 * core's daily flow; the stock series (value / P/L / rewards) value every
 * bucket with the prices valid at its end date (see
 * [historicalStockSeries]), using the fetched daily price history plus the
 * live prices for today's bucket. Selection state is local UI state;
 * switching is network-free.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChartPanel(
    dailySeries: List<String>,
    walletSeries: List<String>,
    /** The core's zero-cost coin movements ([TransferCost]). */
    uncostedSeries: List<String> = emptyList(),
    /** ISIN -> fund name: a securities chip shows the (shortened) name. */
    walletNames: Map<String, String> = emptyMap(),
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    /** Refined intraday points per symbol (pass phase 3). */
    intraday: Map<String, IntradayHistory.IntradayData>,
    historyProgress: Pair<Int, Int>?,
    currentPrices: Map<String, Double>,
    noInternet: Boolean,
    /** The wallet scope (currency); null = the aggregate view. Owned by the
     *  overview's view-model (survives recreation), see [ParseScreen]. */
    walletScope: String?,
    onWalletScopeChanged: (String?) -> Unit,
    core: CoreSource = Core,
) {
    // Every price re-post brings thousands of rows: parsed off the main
    // thread (the first frame in place), the previous parse stays shown.
    val seriesData by produceState(remember { parseDailySeries(dailySeries) }, dailySeries) {
        value = withContext(Dispatchers.Default) { parseDailySeries(dailySeries) }
    }
    val walletData by produceState(remember { parseWalletSeries(walletSeries) }, walletSeries) {
        value = withContext(Dispatchers.Default) { parseWalletSeries(walletSeries) }
    }
    // The aggregate (all-wallets) chart keeps the legacy crypto-only
    // scope: the EUR cash buffer is now a first-class per-wallet scope
    // entry (face value) and shows up in the scope row, but it must not
    // leak into the aggregate value line - that line stays byte-
    // identical to the pinned card / 4-line total, which excludes the
    // buffer. The explicit filter is the app-side scope decision (the
    // core emits the buffer in the per-wallet family now).
    val walletDataCryptoOnly = remember(walletData) { walletData.filterKeys { it != "EUR" } }
    val appContext = LocalContext.current.applicationContext
    // The part the aggregate sums (crypto, securities or both), remembered
    // per device; with only one kind held there is nothing to choose.
    var part by remember {
        mutableStateOf(
            runCatching { ChartPart.valueOf(PreferenceHelper.getChartPart(appContext)) }.getOrDefault(ChartPart.ALL),
        )
    }
    val partChoice = remember(walletDataCryptoOnly) { hasBothChartParts(walletDataCryptoOnly.keys) }
    val activePart = if (partChoice) part else ChartPart.ALL
    val aggregateWallets = remember(walletDataCryptoOnly, activePart) {
        chartPartWallets(walletDataCryptoOnly, activePart)
    }
    // A part's own money spent (the core's total covers every wallet), so
    // its P/L is value minus what went into that part only.
    // Carries the wallets it was built for: right after a part switch the
    // previous part's answer is still held, and its spent must not be
    // drawn against the new part's value (P/L would mix the two).
    val partSpentDaily by produceState<Pair<Set<String>, List<DailyPoint>>?>(null, activePart, aggregateWallets.keys, dailySeries) {
        val keys = aggregateWallets.keys
        value = if (activePart == ChartPart.ALL) null else keys to parsePartSpent(core.spentOf(keys, 0))
    }
    val partSpent = partSpentDaily?.takeIf { it.first == aggregateWallets.keys }?.second
    val spentKnown = activePart == ChartPart.ALL || partSpent != null
    val aggregateSpent = if (activePart == ChartPart.ALL) seriesData[ChartSeries.SPENT].orEmpty() else partSpent.orEmpty()
    // A re-parse replaces the ledger: a stored scope the new file does not
    // contain falls back to the aggregate view (and clears the stored
    // selection so a later file does not silently re-activate it).
    val activeScope = walletScope?.takeIf { currency -> walletData[currency] != null }
    LaunchedEffect(walletData) {
        if (activeScope == null && walletScope != null) onWalletScopeChanged(null)
    }
    var selectedSeries by remember { mutableStateOf(ChartSeries.VALUE) }
    // The Σ toggle (series row): the SPENT series as the running total
    // from the export's start, instead of the per-bucket flow. Local UI
    // state like the selection (resets on rotation); it only ever affects
    // how the spent series is computed.
    var spentCumulative by remember { mutableStateOf(false) }
    // "All" draws the series overlaid; in that mode the four
    // single-series chips become visibility toggles (allVisible).
    var isAll by remember { mutableStateOf(false) }
    var allVisible by remember { mutableStateOf<Set<ChartSeries>>(ChartSeries.entries.toHashSet()) }
    var range by remember { mutableStateOf(ChartRange.ALL) }
    var customRange by remember { mutableStateOf<Pair<LocalDate, LocalDate>?>(null) }
    /** The interval: the user's last pick, persisted (default DAY). */
    var savedFrame by remember { mutableStateOf(timeFrameFromStored(PreferenceHelper.getChartInterval(appContext))) }
    /** 1W / 1M draw intraday by themselves; what the chart draws. */
    val autoFrame = autoIntradayFrame(savedFrame, range, customRange != null)
    val timeFrame = autoFrame ?: savedFrame
    var frameMenuOpen by remember { mutableStateOf(false) }
    /** The touched bucket (tooltip); null = nothing selected. */
    var selectedPoint by remember { mutableStateOf<ChartPoint?>(null) }
    /** The touched bucket in "All" mode (which series + which bucket). */
    var overlaySelection by remember { mutableStateOf<Pair<ChartSeries, ChartPoint>?>(null) }
    var showRangeDialog by remember { mutableStateOf(false) }
    /** The benchmark symbol ("" = off), shared with the Performance card. */
    val benchmark = BenchmarkChoice.symbol
    var showBenchmarkDialog by remember { mutableStateOf(false) }
    fun pickBenchmark(symbol: String) = BenchmarkChoice.set(symbol)
    var showValuesDialog by remember { mutableStateOf(false) }
    var optionsOpen by remember { mutableStateOf(false) }
    val today = remember { LocalDate.now() }
    // These walk every wallet day or every price point, and the price pass
    // changes their inputs every few hundred ms: the first value is built in
    // place, later ones off the main thread (the previous one stays shown).
    // The custom range never goes before the first activity day.
    fun firstActivityOf() = (walletData.values.flatten().map { it.date } +
        seriesData.values.flatten().map { it.date }).minOrNull() ?: today
    val firstActivity by produceState(remember { firstActivityOf() }, seriesData, walletData) {
        value = withContext(Dispatchers.Default) { firstActivityOf() }
    }
    fun priceSeriesOf() = history.mapValues { PriceSeries(it.value.points) }
    val priceSeriesMap by produceState(remember { priceSeriesOf() }, history) {
        value = withContext(Dispatchers.Default) { priceSeriesOf() }
    }
    // The last ledger transaction date - label-only now (the intraday
    // frames no longer anchor to it; see the note's "data until").
    val lastTxDate by produceState(remember { walletData.values.flatten().maxOfOrNull { it.date } }, walletData) {
        value = withContext(Dispatchers.Default) { walletData.values.flatten().maxOfOrNull { it.date } }
    }
    // Coins moved without a cost count at their day's close, as on the P/L card.
    fun transferFlowOf(): List<DailyPoint> {
        val legs = TransferCost.parse(uncostedSeries).filter { it.currency in aggregateWallets.keys }
        return TransferCost.dailyFlows(legs, history.mapValues { it.value.points }, currentPrices).map { DailyPoint(it.first, it.second) }
    }
    val transferFlow by produceState(remember { transferFlowOf() }, uncostedSeries, history, aggregateWallets.keys, currentPrices) {
        value = withContext(Dispatchers.Default) { transferFlowOf() }
    }
    fun computeHistorical() = historicalStockSeries(
        walletSeries = aggregateWallets,
        prices = priceSeriesMap,
        spentPoints = aggregateSpent + transferFlow,
        frame = timeFrame,
        today = today,
        currentPrices = currentPrices,
    )
    // Off the main thread: the price pass changes the inputs every few
    // hundred ms and the walk over every wallet day made scrolling stutter.
    // The first frame is computed in place; later ones keep the previous
    // series on screen until the new one is ready.
    val historical by produceState(
        remember { computeHistorical() },
        aggregateWallets, priceSeriesMap, aggregateSpent, transferFlow, timeFrame, currentPrices,
    ) {
        value = withContext(Dispatchers.Default) { computeHistorical() }
    }
    // The visible span. The custom range (when active) wins
    // over the preset row; presets are start-only limits.
    val rangeStart: LocalDate?
    val rangeEnd: LocalDate?
    // Delegated state: no smart cast - copy to a local first.
    val custom = customRange
    if (custom != null) {
        rangeStart = custom.first
        rangeEnd = custom.second
    } else {
        rangeStart = range.startDate(today)
        rangeEnd = null
    }
    // The INTRADAY frames (6 h / 15 m) are a TIME SPAN that ends at NOW
    // for every export - fresh or stale. An export can be older than the
    // frame window: the core's opening line for the carried position +
    // the flat-carry re-pricing cover that gap - the price axis is
    // independent of ledger activity. A range start narrows this span, or
    // widens it back to the cached intraday depth ([intradayWindow]); the
    // note below explains the window.
    // The core sub-daily rows are fetched lazily here - the core replay is
    // in-memory and fast - keyed on the frame and a re-parse.
    // [nowTsSec] is re-keyed on the data flowing into the chart (a
    // re-parse, the price pass publishing), not on a clock tick: day
    // rollover resolves on the next such recomposition (the same day-keyed
    // semantics as the price pass's cache).
    val nowTsSec = remember(walletData, history, intraday) {
        System.currentTimeMillis() / 1000L
    }
    val intradayFrame = timeFrame.intradayFrame
    // An intraday frame shows candles up to now: a pass from hours ago is
    // re-run (cheap - the daily caches answer, only the candles refetch).
    LaunchedEffect(intradayFrame) {
        if (intradayFrame != null) PriceHistoryPass.refreshIntradayIfStale()
    }
    // The visible intraday window: the frame's default span narrowed by
    // the active range. Null on the daily frames, OR when the narrowing
    // leaves no slot - the panel then shows the empty state and no note.
    // The oldest cached intraday point of the held symbols: how far a
    // range may widen the window back.
    val cachedDepthStart = remember(intraday, aggregateWallets) {
        aggregateWallets.keys
            .mapNotNull { intraday[it]?.points?.firstOrNull()?.first }
            .minOrNull()
    }
    val window = remember(nowTsSec, intradayFrame, rangeStart, rangeEnd, cachedDepthStart) {
        intradayFrame?.let { intradayWindow(nowTsSec, it, rangeStart, rangeEnd, cachedDepthStart) }
    }
    val fromEpoch = window?.first
    var subDaily by remember { mutableStateOf<Pair<List<String>, List<String>>?>(null) }
    LaunchedEffect(intradayFrame, walletSeries, fromEpoch, activePart) {
        val frame = intradayFrame ?: return@LaunchedEffect
        val cut = fromEpoch ?: return@LaunchedEffect
        // The spent flow is fetched for the FULL LEDGER (`fromEpoch = 0` -
        // the core emits only non-zero-flow slots, so the transfer stays
        // sparse): the P/L series must be inception-referenced in every
        // frame (one statistic, any view), and the Σ view carries the
        // pre-window total into the window's first slot. The visible
        // SPENT flow line is windowed in Kotlin ([windowedSpentFlow]). The
        // stock rows stay windowed (the frame window ends at now by
        // design).
        val spent = if (activePart == ChartPart.ALL) {
            core.subDailySpentSeries(frame.windowSeconds, 0L)
        } else {
            core.spentOf(aggregateWallets.keys, frame.windowSeconds)
        }
        subDaily = spent to core.subDailyWalletSeries(frame.windowSeconds, cut)
    }
    // The ledger's sub-daily cost plus the uncosted transfer legs, as on the daily frames.
    val subSpent = remember(subDaily, transferFlow) { subDaily?.first?.let { withTransferFlow(it, transferFlow) } }
    // The STOCK series of an intraday frame, computed for ALL
    // series at once (independent of the single-series selection).
    val intradayStock: HistoricalSeries? = remember(
        subDaily, subSpent, timeFrame, history, intraday, currentPrices, nowTsSec, aggregateWallets,
    ) {
        val frame = timeFrame.intradayFrame ?: return@remember null
        val sub = subDaily ?: return@remember null
        val spentRows = subSpent ?: return@remember null
        val win = window ?: return@remember null // narrowed window empty
        intradaySeries(
            subSpentRows = spentRows,
            // The daily twin's wallets: the chosen part, never the EUR
            // buffer line.
            subWalletRows = sub.second.filter { it.substringBefore(';') in aggregateWallets },
            intraday = intraday.mapValues { it.value.points },
            daily = history.mapValues { it.value.points },
            livePrices = currentPrices,
            nowTsSec = nowTsSec,
            frame = frame,
            windowStart = win.first,
            windowEnd = win.last,
        )
    }
    // ALL FOUR series of the current frame (see [aggregateFrameSeries]).
    val frameSeriesEur: Map<ChartSeries, Pair<List<ChartPoint>, Int>> = remember(
        aggregateSpent, historical, intradayStock, subSpent, timeFrame, rangeStart, rangeEnd,
        spentCumulative, spentKnown,
    ) {
        aggregateFrameSeries(
            timeFrame = timeFrame,
            aggregateSpent = aggregateSpent,
            historical = historical,
            intradayStock = intradayStock,
            subSpentRows = subSpent,
            window = window,
            nowTsSec = nowTsSec,
            rangeStart = rangeStart,
            rangeEnd = rangeEnd,
            spentCumulative = spentCumulative,
            spentKnown = spentKnown,
        )
    }
    // Every series in the display currency, each bucket at its own day's rate.
    val display by DisplayCurrency.state.collectAsState()
    val frameSeries = remember(frameSeriesEur, display) {
        frameSeriesEur.mapValues { (_, v) -> v.first.inDisplayCurrency() to v.second }
    }
    // "All" mode - the overlay grid + the visible series
    // projected onto it (null outside All mode).
    val overlay: Pair<List<String>, List<AlignedSeries>>? = remember(frameSeries, allVisible, isAll) {
        if (!isAll) return@remember null
        alignOverlay(
            allVisible.map { s ->
                val (pts, est) = frameSeries[s] ?: (emptyList<ChartPoint>() to 0)
                OverlaySeries(s, pts, est)
            },
        )
    }
    // The selected wallet's ONE valued-balance line (null = no scope, or
    // the intraday frame's rows not loaded yet).
    val walletLineEur: Pair<List<ChartPoint>, Int>? = remember(
        walletData, priceSeriesMap, subDaily, history, intraday, currentPrices,
        nowTsSec, window, timeFrame, rangeStart, rangeEnd, activeScope,
    ) {
        val scope = activeScope ?: return@remember null
        walletFrameLine(
            scope = scope,
            timeFrame = timeFrame,
            walletData = walletData,
            prices = priceSeriesMap,
            subWalletRows = subDaily?.second,
            intraday = intraday.mapValues { it.value.points },
            daily = history.mapValues { it.value.points },
            currentPrices = currentPrices,
            nowTsSec = nowTsSec,
            window = window,
            today = today,
            rangeStart = rangeStart,
            rangeEnd = rangeEnd,
        )
    }
    val walletLine = remember(walletLineEur, display) {
        walletLineEur?.let { it.first.inDisplayCurrency() to it.second }
    }
    // Wallet mode draws the single wallet line; "All" mode draws the
    // overlay; everything else the single aggregate series. In-wallet-mode
    // keys off the SCOPE (the selection), not off the line's presence:
    // while the intraday frame's rows are still loading, walletLine is
    // null and the panel shows its empty state with the wallet chip kept
    // selected, instead of flickering back to the aggregate view.
    val inWalletMode = activeScope != null
    val useOverlay = !inWalletMode && isAll
    val (points, estimatedCount) = if (inWalletMode)
        walletLine ?: (emptyList<ChartPoint>() to 0)
        else frameSeries[selectedSeries] ?: (emptyList<ChartPoint>() to 0)
    val visibleStock = when {
        inWalletMode -> true   // the wallet line is a valued (stock) line
        isAll -> allVisible.any { !it.isFlow }
        else -> !selectedSeries.isFlow
    }
    // ---- Benchmark (the VALUE line on the daily frames only) ----
    val benchmarkAllowed = !inWalletMode && !isAll && selectedSeries == ChartSeries.VALUE && intradayFrame == null
    val benchmarkDays = (today.toEpochDay() - firstActivity.toEpochDay() + 1).toInt().coerceAtLeast(1)
    // Keyed on the benchmark's own series, not the whole map: every pass
    // publish replaces the map, and a stock ticker (never in the pass)
    // would be re-resolved on each one.
    val benchmarkDaily by produceState<List<Pair<Long, Double>>?>(null, benchmark, history[benchmark], benchmarkAllowed) {
        value = if (benchmark.isEmpty() || !benchmarkAllowed) {
            null
        } else {
            // Each close in that day's display currency, like the portfolio line it is drawn against.
            benchmarkPrices(benchmark, history, benchmarkDays)?.let { closes ->
                withContext(Dispatchers.Default) { closes.map { (day, close) -> day to DisplayCurrency.fromEurOn(close, day) } }
            }
        }
    }
    val benchmarkLine: List<Double?>? = remember(points, benchmarkDaily, timeFrame, benchmarkAllowed) {
        val daily = benchmarkDaily
        if (!benchmarkAllowed || daily == null) null else ChartBenchmark.line(points, daily, timeFrame)
    }
    val historyIncomplete = visibleStock &&
        historyProgress != null &&
        historyProgress.first < historyProgress.second
    // ---- Non-graphical data path (accessibility) ----
    // The series the panel currently DRAWS - the summary (announced on the
    // chart node) and the "show values" list both read this, so the screen
    // reader and the data table describe exactly what the pixels show. Same
    // data source as the chart render below. Function-level so the dialog
    // (outside the panel column) sees it.
    val a11ySeries: List<ChartValueSeries> = when {
        inWalletMode -> listOf(ChartValueSeries(activeScope, points))
        useOverlay -> {
            val grid = overlay?.first.orEmpty()
            val visible = overlay?.second.orEmpty().filter { it.values.isNotEmpty() }
            val list = ArrayList<ChartValueSeries>(visible.size)
            for (s in visible) {
                list.add(
                    ChartValueSeries(
                        label = stringResource(s.series.labelRes),
                        points = s.values.mapIndexed { i, v ->
                            ChartPoint(grid.getOrNull(i) ?: "", v)
                        },
                    ),
                )
            }
            list
        }
        else -> listOf(ChartValueSeries(stringResource(selectedSeries.labelRes), points))
    }
    val hasChartData = a11ySeries.any { it.points.isNotEmpty() }
    // Localized per-series lines (composable calls, so no lambda).
    val summaryParts = ArrayList<String>()
    for (stats in chartSeriesStats(a11ySeries)) {
        summaryParts.add(
            stringResource(
                R.string.chart_series_summary,
                stats.label,
                bucketLabel(stats.firstKey, timeFrame),
                bucketLabel(stats.lastKey, timeFrame),
                formatAmountToString(stats.min, 2, DisplayCurrency.symbol),
                formatAmountToString(stats.max, 2, DisplayCurrency.symbol),
                formatAmountToString(stats.latest, 2, DisplayCurrency.symbol),
            ),
        )
    }
    val chartSummary = summaryParts.joinToString("; ")

    // Theme the chart explicitly - MPAndroidChart's renderers
    // hard-code light-mode colors (black axis labels), unreadable on the
    // dark surface.
    val lineColor = toArgbInt(MaterialTheme.colorScheme.primary)
    val benchmarkColor = toArgbInt(MaterialTheme.colorScheme.tertiary)
    val labelColor = toArgbInt(MaterialTheme.colorScheme.onSurfaceVariant)
    val gridColor = toArgbInt(MaterialTheme.colorScheme.outlineVariant)
    // One clearly distinct color per series for the overlay
    // (brand primary/secondary/tertiary + a green for P/L).
    val seriesColors: Map<ChartSeries, Int> = linkedMapOf(
        ChartSeries.VALUE to toArgbInt(MaterialTheme.colorScheme.primary),
        ChartSeries.SPENT to toArgbInt(MaterialTheme.colorScheme.secondary),
        ChartSeries.PL to toArgbInt(chartPlColor()),
        ChartSeries.BONUS to toArgbInt(MaterialTheme.colorScheme.tertiary),
    )


    fun clearSelection() {
        selectedPoint = null
        overlaySelection = null
    }

    // What the chart shows, in one line under the title: the series, the
    // interval and the comparison - the controls themselves sit in the sheet.
    val seriesLabel = if (isAll) stringResource(R.string.series_all) else stringResource(selectedSeries.labelRes)
    val summary = listOfNotNull(
        activeScope?.let { Securities.label(it, walletNames) },
        if (inWalletMode) null else seriesLabel,
        if (autoFrame != null) {
            stringResource(R.string.chart_interval_auto, stringResource(autoFrame.labelRes))
        } else {
            stringResource(timeFrame.labelRes)
        },
        benchmark.takeIf { benchmarkAllowed && it.isNotEmpty() }?.let {
            stringResource(R.string.chart_vs, if (it == ChartBenchmark.MSCI_WORLD) stringResource(R.string.benchmark_msci_world) else it)
        },
        customRange?.let { stringResource(R.string.range_active, shortDate(it.first), shortDate(it.second)) },
    ).joinToString(" · ")

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // What the chart shows; the touched point's value + date below it.
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.titleSmall,
                )
                if (useOverlay) {
                    ChartSelectionCaption(overlaySelection?.first, overlaySelection?.second, timeFrame)
                } else {
                    ChartSelectionCaption(null, selectedPoint, timeFrame)
                }
            }
            IconButton(onClick = { optionsOpen = true }) {
                Icon(painterResource(R.drawable.ic_tune_24), contentDescription = stringResource(R.string.chart_options))
            }
        }
        ChartNotes(
            historyLoading = if (historyIncomplete) historyProgress else null,
            intradayFrame = intradayFrame,
            window = window,
            lastTxDate = lastTxDate,
            nowTsSec = nowTsSec,
        )
        Spacer(Modifier.height(8.dp))
        when {
            // Offline, and no price history to value the stock series from:
            // nothing to show (a cached history is still drawable offline).
            noInternet && visibleStock && history.isEmpty() ->
                ChartEmptyState(stringResource(R.string.no_internet_connection))

            (if (useOverlay) overlay?.first.isNullOrEmpty() else points.isEmpty()) ->
                ChartEmptyState(stringResource(R.string.chart_no_data))

            useOverlay -> {
                val (overlayGrid, overlayAligned) =
                    overlay ?: (emptyList<String>() to emptyList<AlignedSeries>())
                ChartMultiLine(
                    grid = overlayGrid,
                    series = overlayAligned,
                    colors = overlayAligned.map { seriesColors.getValue(it.series) },
                    timeFrame = timeFrame,
                    labelColor = labelColor,
                    gridColor = gridColor,
                    a11yDescription = chartSummary,
                    onPointSelected = { overlaySelection = it },
                )
                if (overlayAligned.any { it.estimated > 0 }) ChartEstimatedNote()
            }

            else -> {
                ChartLine(
                    points = points,
                    timeFrame = timeFrame,
                    estimatedCount = estimatedCount,
                    lineColor = lineColor,
                    labelColor = labelColor,
                    gridColor = gridColor,
                    a11yDescription = chartSummary,
                    onPointSelected = { selectedPoint = it },
                    benchmark = benchmarkLine,
                    benchmarkColor = benchmarkColor,
                )
                if (benchmarkAllowed && benchmark.isNotEmpty()) {
                    BenchmarkResult(selected = benchmark, line = benchmarkLine, loading = benchmarkDaily == null)
                }
                if (estimatedCount > 0) ChartEstimatedNote()
            }
        }
        Spacer(Modifier.height(8.dp))
        ChartRangeRow(
            range = range,
            customRange = customRange,
            onPresetClick = { r ->
                range = r
                customRange = null
                clearSelection()
            },
        )
    }

    if (optionsOpen) {
        ModalBottomSheet(
            onDismissRequest = { optionsOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            ) {
                Text(stringResource(R.string.chart_options), style = MaterialTheme.typography.titleMedium)
                SheetLabel(R.string.chart_options_series)
                ChartSeriesRow(
                    isAll = isAll,
                    allVisible = allVisible,
                    selectedSeries = selectedSeries,
                    spentCumulative = spentCumulative,
                    enabled = !inWalletMode,
                    onAllClick = {
                        isAll = !isAll
                        allVisible = ChartSeries.entries.toHashSet()
                        clearSelection()
                    },
                    onSeriesClick = { series ->
                        // In All mode the last visible series can not be turned off.
                        if (isAll) {
                            if (series in allVisible) {
                                if (allVisible.size > 1) allVisible = allVisible - series
                            } else {
                                allVisible = allVisible + series
                            }
                        } else {
                            selectedSeries = series
                        }
                        clearSelection()
                    },
                    onCumulativeClick = {
                        spentCumulative = !spentCumulative
                        clearSelection()
                    },
                )
                SheetLabel(R.string.range_custom)
                ChartCustomRangeChip(customRange) {
                    optionsOpen = false
                    showRangeDialog = true
                }
                SheetLabel(R.string.chart_options_interval)
                ChartIntervalRow(
                    timeFrame = savedFrame,
                    showValuesButton = hasChartData,
                    onFramePicked = { frame ->
                        savedFrame = frame
                        PreferenceHelper.setChartInterval(appContext, frame.name)
                        clearSelection()
                    },
                    onShowValues = {
                        optionsOpen = false
                        showValuesDialog = true
                    },
                )
                if (benchmarkAllowed) {
                    SheetLabel(R.string.benchmark_label)
                    BenchmarkRow(
                        showLabel = false,
                        selected = benchmark,
                        onPick = ::pickBenchmark,
                        onCustom = {
                            optionsOpen = false
                            showBenchmarkDialog = true
                        },
                    )
                }
                // Hidden when the ledger has no wallets at all (nothing to pick).
                if (walletData.isNotEmpty()) {
                    SheetLabel(R.string.chart_options_wallets)
                    ChartScopeRow(
                        partChoice = partChoice,
                        activePart = activePart,
                        activeScope = activeScope,
                        wallets = walletData.keys,
                        walletNames = walletNames,
                        onPartClick = { chipPart ->
                            onWalletScopeChanged(null)
                            part = chipPart
                            PreferenceHelper.setChartPart(appContext, chipPart.name)
                            clearSelection()
                        },
                        onWalletClick = { currency ->
                            onWalletScopeChanged(currency)
                            clearSelection()
                        },
                    )
                }
            }
        }
    }

    if (showBenchmarkDialog) {
        BenchmarkDialog(
            initial = benchmark.takeIf { it !in ChartBenchmark.PRESETS }.orEmpty(),
            onDismiss = { showBenchmarkDialog = false },
            onApply = { symbol ->
                pickBenchmark(symbol)
                showBenchmarkDialog = false
            },
        )
    }

    if (showRangeDialog) {
        ChartRangeDialog(
            today = today,
            minDate = firstActivity,
            initial = customRange,
            onDismiss = { showRangeDialog = false },
            onApply = { applied ->
                customRange = applied
                selectedPoint = null
                showRangeDialog = false
            },
        )
    }

    if (showValuesDialog) {
        ChartValuesDialog(
            series = a11ySeries,
            timeFrame = timeFrame,
            onDismiss = { showValuesDialog = false },
        )
    }
}

@Composable
private fun SheetLabel(@StringRes text: Int) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}
