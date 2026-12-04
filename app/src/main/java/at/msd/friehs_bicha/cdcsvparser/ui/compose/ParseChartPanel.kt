package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.IntradayHistory
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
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
    /** ISIN -> fund name: a securities chip shows the (shortened) name. */
    walletNames: Map<String, String> = emptyMap(),
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    /** Refined intraday points per symbol (pass phase 3). */
    intraday: Map<String, IntradayHistory.IntradayData>,
    historyProgress: Pair<Int, Int>?,
    currentPrices: Map<String, Double>,
    noInternet: Boolean,
    /** The wallet scope (currency); null = the aggregate view. Owned by the
     *  fragment (survives view recreation), see [ParseScreen]. */
    walletScope: String?,
    onWalletScopeChanged: (String?) -> Unit,
    core: CoreSource = Core,
) {
    val seriesData = remember(dailySeries) { parseDailySeries(dailySeries) }
    val walletData = remember(walletSeries) { parseWalletSeries(walletSeries) }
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
    val partSpentDaily by produceState<List<DailyPoint>?>(null, activePart, aggregateWallets.keys, dailySeries) {
        value = if (activePart == ChartPart.ALL) null else parsePartSpent(core.spentOf(aggregateWallets.keys, 0))
    }
    val aggregateSpent = if (activePart == ChartPart.ALL) seriesData[ChartSeries.SPENT].orEmpty() else partSpentDaily.orEmpty()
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
    /** The interval picked from the menu; null = the span's default. */
    var frameOverride by remember { mutableStateOf<TimeFrame?>(null) }
    var frameMenuOpen by remember { mutableStateOf(false) }
    /** The touched bucket (tooltip); null = nothing selected. */
    var selectedPoint by remember { mutableStateOf<ChartPoint?>(null) }
    /** The touched bucket in "All" mode (which series + which bucket). */
    var overlaySelection by remember { mutableStateOf<Pair<ChartSeries, ChartPoint>?>(null) }
    var showRangeDialog by remember { mutableStateOf(false) }
    /** The benchmark symbol ("" = off), persisted across launches. */
    var benchmark by remember { mutableStateOf(PreferenceHelper.getChartBenchmark(appContext)) }
    var showBenchmarkDialog by remember { mutableStateOf(false) }
    fun pickBenchmark(symbol: String) {
        benchmark = symbol
        PreferenceHelper.setChartBenchmark(appContext, symbol)
    }
    var showValuesDialog by remember { mutableStateOf(false) }
    val today = remember { LocalDate.now() }
    // The custom range never goes before the first activity day.
    val firstActivity = remember(seriesData, walletData) {
        (walletData.values.flatten().map { it.date } +
            seriesData.values.flatten().map { it.date }).minOrNull() ?: today
    }
    val lastActivity = remember(seriesData, walletData) {
        (walletData.values.flatten().map { it.date } +
            seriesData.values.flatten().map { it.date }).maxOrNull() ?: today
    }
    // The visible span picks the interval unless the menu overrode it.
    // "All" spans the ledger itself (a stale export would otherwise get
    // a coarse interval for the empty years since its last row); a
    // preset spans up to today, where the value line still runs.
    val timeFrame = frameOverride ?: run {
        val custom = customRange
        val spanStart = custom?.first
            ?: maxOf(range.startDate(today) ?: firstActivity, firstActivity)
        val spanEnd = custom?.second
            ?: if (range == ChartRange.ALL) lastActivity else today
        defaultFrameForSpan(spanEnd.toEpochDay() - spanStart.toEpochDay())
    }
    val priceSeriesMap = remember(history) {
        history.mapValues { PriceSeries(it.value.points) }
    }
    // The last ledger transaction date - label-only now (the intraday
    // frames no longer anchor to it; see the note's "data until").
    val lastTxDate = walletData.values.flatten().maxOfOrNull { it.date }
    val historical = remember(aggregateWallets, priceSeriesMap, aggregateSpent, timeFrame, currentPrices) {
        historicalStockSeries(
            walletSeries = aggregateWallets,
            prices = priceSeriesMap,
            spentPoints = aggregateSpent,
            frame = timeFrame,
            today = today,
            currentPrices = currentPrices,
        )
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
    // The STOCK series of an intraday frame, computed for ALL
    // series at once (independent of the single-series selection).
    val intradayStock: HistoricalSeries? = remember(
        subDaily, timeFrame, history, intraday, currentPrices, nowTsSec, aggregateWallets,
    ) {
        val frame = timeFrame.intradayFrame ?: return@remember null
        val sub = subDaily ?: return@remember null
        val win = window ?: return@remember null // narrowed window empty
        intradaySeries(
            subSpentRows = sub.first,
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
    // ALL FOUR series of the current frame as (points, estimated prefix)
    // (single mode just picks its own entry; "All" aligns and
    // overlays the visible ones). The spent flow comes from the daily
    // core rows on the daily frames (bucketed + ranged) and from the
    // windowed sub-daily rows on the intraday frames.
    val frameSeriesEur: Map<ChartSeries, Pair<List<ChartPoint>, Int>> = remember(
        aggregateSpent, historical, intradayStock, subDaily, timeFrame, rangeStart, rangeEnd,
        spentCumulative,
    ) {
        val m = LinkedHashMap<ChartSeries, Pair<List<ChartPoint>, Int>>()
        val frame = intradayFrame
        if (frame != null) {
            val win = window ?: return@remember m // narrowed window empty
            val sub = subDaily ?: return@remember m // core rows not in yet
            // sub.first is the FULL-LEDGER flow (see the fetch above): Σ
            // ON re-shapes it into the running total on the window grid
            // (the pre-window slots carry in); Σ OFF windows it to the
            // visible span so the flow line keeps showing only the window.
            m[ChartSeries.SPENT] = if (spentCumulative) {
                intradaySpentCumulative(
                    parseSubDailySpent(sub.first), nowTsSec, frame, win.first, win.last,
                ) to 0
            } else {
                windowedSpentFlow(
                    parseSubDailySpent(sub.first), win.first, win.last, frame.windowSeconds.toLong(),
                ) to 0
            }
            val rs = intradayStock
            if (rs != null) {
                m[ChartSeries.VALUE] = rs.value to rs.estimatedCount
                m[ChartSeries.PL] = rs.pl to rs.estimatedCount
                m[ChartSeries.BONUS] = rs.bonus to rs.estimatedCount
            }
        } else {
            val est = historical.estimatedCount
            // Σ ON: prefix sum over the FULL-HISTORY buckets first, limit
            // afterwards - the first visible bucket carries all pre-window
            // spend (inception reference).
            m[ChartSeries.SPENT] = limitRange(
                if (spentCumulative) {
                    cumulative(bucketize(aggregateSpent, timeFrame, isFlow = true))
                } else {
                    bucketize(aggregateSpent, timeFrame, isFlow = true)
                },
                0,
                timeFrame,
                rangeStart,
                rangeEnd,
            )
            m[ChartSeries.VALUE] = limitRange(historical.value, est, timeFrame, rangeStart, rangeEnd)
            m[ChartSeries.PL] = limitRange(historical.pl, est, timeFrame, rangeStart, rangeEnd)
            m[ChartSeries.BONUS] = limitRange(historical.bonus, est, timeFrame, rangeStart, rangeEnd)
        }
        m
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
    // Same range semantics as the aggregate: the daily frames go through
    // the shared [limitRange], the intraday frame already carries the
    // narrowed window in its rows.
    val walletLineEur: Pair<List<ChartPoint>, Int>? = remember(
        walletData, priceSeriesMap, subDaily, history, intraday, currentPrices,
        nowTsSec, window, timeFrame, rangeStart, rangeEnd, activeScope,
    ) {
        val scope = activeScope ?: return@remember null
        if (intradayFrame != null) {
            val sub = subDaily ?: return@remember null
            val win = window ?: return@remember null // narrowed window empty
            walletIntradayValueSeries(
                subWalletRows = sub.second,
                intraday = intraday.mapValues { it.value.points },
                daily = history.mapValues { it.value.points },
                cur = scope,
                livePrices = currentPrices,
                nowTsSec = nowTsSec,
                frame = intradayFrame,
                windowStart = win.first,
                windowEnd = win.last,
            )?.let { it.value to it.estimatedCount }
        } else {
            walletValueSeries(
                walletSeries = walletData,
                prices = priceSeriesMap,
                cur = scope,
                frame = timeFrame,
                today = today,
                currentPrices = currentPrices,
            )?.let { limitRange(it.value, it.estimatedCount, timeFrame, rangeStart, rangeEnd) }
        }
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
    val benchmarkDaily by produceState<List<Pair<Long, Double>>?>(null, benchmark, history, benchmarkAllowed) {
        value = if (benchmark.isEmpty() || !benchmarkAllowed) null else benchmarkPrices(benchmark, history, benchmarkDays)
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
        inWalletMode -> listOf(ChartValueSeries(activeScope ?: "", points))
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


    Column {
        Text(
            text = stringResource(R.string.overview_charts),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
        // The series row scrolls horizontally: six chips do not fit a
        // phone width, and a scroll keeps each at its natural width.
        Row(
            modifier = Modifier
                .selectableGroup()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // The "All" chip + the four series; in All mode
            // the four act as visibility toggles (the last visible one
            // can not be turned off), tapping "All" again exits. The Σ
            // toggle (spent as the running total) rides the same row -
            // disabled whenever the SPENT series is not visible.
            // Wallet mode draws ONE line (the selected wallet's valued
            // balance): the aggregate series selection is meaningless there,
            // so the whole row is disabled - the selection state itself is
            // untouched and comes back when the wallet scope is cleared.
            val seriesRowEnabled = !inWalletMode
            PanelChip(
                selected = if (seriesRowEnabled) isAll else false,
                enabled = seriesRowEnabled,
                onClick = {
                    isAll = !isAll
                    allVisible = ChartSeries.entries.toHashSet()
                    selectedPoint = null
                    overlaySelection = null
                },
                label = stringResource(R.string.series_all),
            )
            ChartSeries.chipOrder.forEach { series ->
                PanelChip(
                    selected = if (seriesRowEnabled)
                        if (isAll) series in allVisible else selectedSeries == series
                    else false,
                    enabled = seriesRowEnabled,
                    onClick = {
                        if (isAll) {
                            if (series in allVisible) {
                                if (allVisible.size > 1) allVisible = allVisible - series
                            } else {
                                allVisible = allVisible + series
                            }
                        } else {
                            selectedSeries = series
                        }
                        selectedPoint = null
                        overlaySelection = null
                    },
                    label = stringResource(series.labelRes),
                )
            }
            val spentVisible = if (isAll) ChartSeries.SPENT in allVisible
                else selectedSeries == ChartSeries.SPENT
            PanelChip(
                selected = spentCumulative,
                enabled = spentVisible && seriesRowEnabled,
                onClick = {
                    spentCumulative = !spentCumulative
                    selectedPoint = null
                    overlaySelection = null
                },
                // The glyph is language-neutral; the localised name is the
                // accessibility label.
                label = "Σ",
                a11yLabel = stringResource(R.string.chart_cumulative_spent_cd),
            )
        }
        // The range row: the presets + the custom range, which shows its
        // dates once set (tap again to change them).
        Row(
            modifier = Modifier
                .selectableGroup()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChartRange.entries.forEach { r ->
                PanelChip(
                    selected = customRange == null && range == r,
                    onClick = {
                        range = r
                        customRange = null
                        frameOverride = null
                        selectedPoint = null
                        overlaySelection = null
                    },
                    label = stringResource(r.labelRes),
                )
            }
            PanelChip(
                selected = customRange != null,
                onClick = { showRangeDialog = true },
                label = customRange?.let {
                    stringResource(R.string.range_active, shortDate(it.first), shortDate(it.second))
                } ?: stringResource(R.string.range_custom),
            )
        }
        // The interval follows the visible span (defaultFrameForSpan); the
        // menu overrides it until the next range pick.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                AssistChip(
                    onClick = { frameMenuOpen = true },
                    label = {
                        Text(stringResource(R.string.chart_interval, stringResource(timeFrame.labelRes)))
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize),
                        )
                    },
                    modifier = Modifier.a11yTarget(),
                )
                DropdownMenu(
                    expanded = frameMenuOpen,
                    onDismissRequest = { frameMenuOpen = false },
                ) {
                    TimeFrame.menuOrder.forEach { frame ->
                        DropdownMenuItem(
                            text = { Text(stringResource(frame.labelRes)) },
                            onClick = {
                                frameOverride = frame
                                frameMenuOpen = false
                                selectedPoint = null
                                overlaySelection = null
                            },
                            leadingIcon = if (frame == timeFrame) {
                                { Icon(Icons.Filled.Check, contentDescription = null) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (hasChartData) {
                TextButton(
                    onClick = { showValuesDialog = true },
                    modifier = Modifier.a11yTarget(),
                ) {
                    Text(stringResource(R.string.chart_show_values))
                }
            }
        }
        if (historyIncomplete) {
            val done = historyProgress!!.first
            val total = historyProgress!!.second
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.chart_history_loading, done, total),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // The intraday frames only ever show their data window (the range
        // presets never restrict it further; the CUSTOM range narrows it,
        // and the note then names the actual span). The note also names
        // where the LEDGER data ends (last tx); the price half is live by
        // construction. No ledger at all -> no note, same when the
        // narrowed window is empty (the empty chart state below explains
        // itself).
        intradayFrame?.let { frame ->
            val win = window
            if (win != null) {
                lastTxDate?.let { date ->
                    val narrowed = win.first != intradayGridStart(nowTsSec, frame) ||
                        win.last != nowTsSec
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (narrowed) {
                            // Window dates are the first window day and the
                            // last slot's day (the end bound is exclusive -
                            // a day boundary or now, both day-safe).
                            stringResource(
                                R.string.chart_intraday_note_window,
                                shortDate(LocalDate.ofEpochDay(win.first / 86_400L)),
                                shortDate(LocalDate.ofEpochDay((win.last - 1) / 86_400L)),
                                shortDate(date),
                            )
                        } else {
                            pluralStringResource(
                                R.plurals.chart_intraday_note,
                                frame.windowDays,
                                frame.windowDays,
                                shortDate(date),
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            // Offline, and no price history to value the stock series from:
            // nothing to show (a cached history is still drawable offline).
            noInternet && visibleStock && history.isEmpty() -> Text(
                text = stringResource(R.string.no_internet_connection),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp)
                    .padding(vertical = 48.dp),
            )

            (if (useOverlay) overlay?.first.isNullOrEmpty() else points.isEmpty()) -> Text(
                text = stringResource(R.string.chart_no_data),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp)
                    .padding(vertical = 48.dp),
            )

            else -> {
                val (overlayGrid, overlayAligned) =
                    overlay ?: (emptyList<String>() to emptyList<AlignedSeries>())
                // The tooltip is a caption row ABOVE the chart
                // (fixed height, so the chart never jumps while it shows).
                Box(modifier = Modifier.fillMaxWidth().heightIn(min = 20.dp)) {
                    if (useOverlay) {
                        // The overlay says WHICH series was hit.
                        overlaySelection?.let { (series, point) ->
                            Text(
                                text = "${stringResource(series.labelRes)}  ·  " +
                                    "${bucketLabel(point.key, timeFrame)}  ·  " +
                                    formatAmountToString(point.value, 2, DisplayCurrency.symbol),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.CenterStart),
                            )
                        }
                    } else {
                        selectedPoint?.let { point ->
                            Text(
                                text = "${bucketLabel(point.key, timeFrame)}  ·  ${formatAmountToString(point.value, 2, DisplayCurrency.symbol)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.CenterStart),
                            )
                        }
                    }
                }
                if (useOverlay) {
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
                    if (overlayAligned.any { it.estimated > 0 }) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.chart_history_estimated_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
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
                    if (benchmarkAllowed) {
                        BenchmarkRow(
                            selected = benchmark,
                            line = benchmarkLine,
                            loading = benchmark.isNotEmpty() && benchmarkDaily == null,
                            onPick = ::pickBenchmark,
                            onCustom = { showBenchmarkDialog = true },
                        )
                    }
                    if (estimatedCount > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.chart_history_estimated_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // The wallet scope row (under the panel, the M3 segment-row
        // precedent): the first chip restores the aggregate view, the rest
        // are the ledger's currencies (one per line of the wallet series).
        // Hidden when the ledger has no wallets at all (nothing to pick).
        if (walletData.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .selectableGroup()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // The aggregate: one chip, or one per part when both are held.
                val partChips = if (partChoice) {
                    listOf(
                        ChartPart.ALL to R.string.chart_wallet_total,
                        ChartPart.CRYPTO to R.string.wallets_part_crypto,
                        ChartPart.SECURITIES to R.string.wallets_part_securities,
                    )
                } else {
                    listOf(ChartPart.ALL to R.string.chart_wallet_total)
                }
                partChips.forEach { (chipPart, label) ->
                    PanelChip(
                        selected = activeScope == null && activePart == chipPart,
                        onClick = {
                            onWalletScopeChanged(null)
                            part = chipPart
                            PreferenceHelper.setChartPart(appContext, chipPart.name)
                            selectedPoint = null
                            overlaySelection = null
                        },
                        label = stringResource(label),
                    )
                }
                walletData.keys.forEach { currency ->
                    val name = walletNames[currency]
                    PanelChip(
                        selected = activeScope == currency,
                        onClick = {
                            onWalletScopeChanged(currency)
                            selectedPoint = null
                            overlaySelection = null
                        },
                        label = name?.let(Securities::shortName) ?: currency,
                        a11yLabel = name?.let { "$it, $currency" },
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
                frameOverride = null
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

/** String resource for a series button (P/L reuses the card label). */
internal val ChartSeries.labelRes: Int
    get() = when (this) {
        ChartSeries.SPENT -> R.string.series_spent
        ChartSeries.VALUE -> R.string.series_portfolio_value
        ChartSeries.PL -> R.string.profit_loss
        ChartSeries.BONUS -> R.string.series_bonus
    }

/** String resource for a money-spent scope chip (mixed model). */
internal val SpendScope.labelRes: Int
    get() = when (this) {
        SpendScope.WALLET -> R.string.spend_scope_wallet
        SpendScope.CARD -> R.string.spend_scope_card
        SpendScope.BLENDED -> R.string.spend_scope_both
    }

/** String resource for an interval (the menu item and the chip label). */
internal val TimeFrame.labelRes: Int
    get() = when (this) {
        TimeFrame.WEEK -> R.string.timeframe_week
        TimeFrame.MONTH -> R.string.timeframe_month
        TimeFrame.QUARTER -> R.string.timeframe_quarter
        TimeFrame.YEAR -> R.string.timeframe_year
        TimeFrame.DAY -> R.string.timeframe_day
        TimeFrame.HOURS_6 -> R.string.timeframe_6h
        TimeFrame.MINUTES_15 -> R.string.timeframe_15m
    }

internal val ChartRange.labelRes: Int
    get() = when (this) {
        ChartRange.ALL -> R.string.range_all
        ChartRange.THREE_MONTHS -> R.string.range_three_months
        ChartRange.SIX_MONTHS -> R.string.range_six_months
        ChartRange.ONE_YEAR -> R.string.range_one_year
        ChartRange.TWO_YEARS -> R.string.range_two_years
        ChartRange.FIVE_YEARS -> R.string.range_five_years
    }

/** Device-locale short date (range button + active-range label). */
internal fun shortDate(date: LocalDate): String =
    date.format(
        java.time.format.DateTimeFormatter.ofLocalizedDate(
            java.time.format.FormatStyle.SHORT,
        ),
    )

/**
 * The benchmark picker under the value chart (off / BTC / ETH / MSCI World /
 * a custom symbol) and the caption with the benchmark's change over the
 * drawn span.
 */
@Composable
private fun BenchmarkRow(
    selected: String,
    line: List<Double?>?,
    loading: Boolean,
    onPick: (String) -> Unit,
    onCustom: () -> Unit,
) {
    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.benchmark_label),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        modifier = Modifier.selectableGroup().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PanelChip(selected = selected.isEmpty(), onClick = { onPick("") }, label = stringResource(R.string.benchmark_off))
        ChartBenchmark.PRESETS.forEach { symbol ->
            PanelChip(
                selected = selected == symbol,
                onClick = { onPick(symbol) },
                label = if (symbol == ChartBenchmark.MSCI_WORLD) stringResource(R.string.benchmark_msci_world) else symbol,
            )
        }
        val custom = selected.takeIf { it.isNotEmpty() && it !in ChartBenchmark.PRESETS }
        PanelChip(
            selected = custom != null,
            onClick = onCustom,
            label = custom ?: stringResource(R.string.benchmark_custom),
        )
    }
    if (selected.isEmpty()) return
    val change = line?.let { ChartBenchmark.change(it) }
    val name = if (selected == ChartBenchmark.MSCI_WORLD) stringResource(R.string.benchmark_msci_world) else selected
    Text(
        text = when {
            loading -> stringResource(R.string.benchmark_loading, name)
            change == null -> stringResource(R.string.benchmark_no_prices, name)
            else -> stringResource(
                R.string.benchmark_caption,
                name,
                formatAmountToString(change * 100.0, 1, "%", true),
            )
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun BenchmarkDialog(initial: String, onDismiss: () -> Unit, onApply: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.benchmark_custom_title)) },
        text = {
            Column {
                TextField(
                    value = text,
                    onValueChange = { text = it; invalid = false },
                    label = { Text(stringResource(R.string.benchmark_custom_field)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (invalid) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.benchmark_custom_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val symbol = ChartBenchmark.normalize(text)
                if (symbol == null) invalid = true else onApply(symbol)
            }) { Text(stringResource(R.string.assets_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.assets_cancel)) }
        },
    )
}

/**
 * The benchmark's daily EUR closes: from the shared history pass when it
 * has them; a crypto symbol joins that pass (the closes then arrive with the
 * next [history] update - null until then); a Yahoo ticker comes from the
 * stock store. null = nothing (yet).
 */
internal suspend fun benchmarkPrices(
    symbol: String,
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    days: Int,
): List<Pair<Long, Double>>? {
    history[symbol]?.points?.takeIf { it.isNotEmpty() }?.let { points ->
        // A pass that fetched a shorter range (another screen's request)
        // is extended; what it has shows until the longer one lands.
        val wantedFrom = PriceHistoryProvider.todayUtcDay() - days + 1
        if (points.first().first > wantedFrom + 3 && !ChartBenchmark.looksLikeStock(symbol)) {
            PriceHistoryPass.ensureAlso(symbol, days)
        }
        return points
    }
    if (!ChartBenchmark.looksLikeStock(symbol) && CoreService.staticBaselinePrice(symbol) > 0.0) {
        PriceHistoryPass.ensureAlso(symbol, days)
        return null
    }
    return withContext(Dispatchers.IO) {
        runCatching { StockPriceStore.refreshSync(listOf(symbol)) }
        StockPriceStore.history()[symbol]?.takeIf { it.isNotEmpty() }
    }
}
