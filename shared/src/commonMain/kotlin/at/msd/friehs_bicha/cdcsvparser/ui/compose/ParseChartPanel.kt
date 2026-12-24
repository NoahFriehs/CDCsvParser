package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.price.IntradayHistory
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_msci_world
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_cumulative_spent_cd
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_interval_auto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_no_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_options
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_salary_jump
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_series_summary
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_vs
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_tune_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.no_internet_connection
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_active
import at.msd.friehs_bicha.cdcsvparser.shared.resources.series_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_part_crypto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_part_securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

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
@Composable
internal fun ChartPanel(
    dailySeries: List<String>,
    walletSeries: List<String>,
    /** The core's zero-cost coin movements ([TransferCost]). */
    uncostedSeries: List<String> = emptyList(),
    /** The net-worth line's core inputs: bank balances + the snapshot lines. */
    netWorthSeries: Pair<List<String>, List<String>> = emptyList<String>() to emptyList(),
    /** The core's spending days (card + bank), see [parseSpendDays]. */
    spendingDays: List<String> = emptyList(),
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
    val state = rememberChartPanelState()
    val model = rememberChartModel(
        state = state,
        dailySeries = dailySeries,
        walletSeries = walletSeries,
        uncostedSeries = uncostedSeries,
        netWorthSeries = netWorthSeries,
        spendingDays = spendingDays,
        history = history,
        intraday = intraday,
        currentPrices = currentPrices,
        walletScope = walletScope,
        onWalletScopeChanged = onWalletScopeChanged,
        core = core,
    )
    val activeScope = model.activeScope
    val timeFrame = model.timeFrame
    val autoFrame = model.autoFrame
    val selectedSeries = model.selectedSeries
    val isAll = state.isAll
    val overlay = model.overlay
    val benchmark = BenchmarkChoice.symbol
    val benchmarkAllowed = model.benchmarkAllowed
    // Wallet mode draws the single wallet line; "All" mode draws the
    // overlay; everything else the single aggregate series.
    val inWalletMode = model.inWalletMode
    val useOverlay = !inWalletMode && isAll
    val (points, estimatedCount) = if (inWalletMode)
        model.walletLine ?: (emptyList<ChartPoint>() to 0)
        else model.frameSeries[selectedSeries] ?: (emptyList<ChartPoint>() to 0)
    // Salary jumps mark the net-worth line only: a salary says nothing about a coin's value.
    val jumpMarkers by rememberOffMain(points, model.salaryJumps, timeFrame, selectedSeries, useOverlay, inWalletMode) {
        if (useOverlay || inWalletMode || selectedSeries != ChartSeries.NET_WORTH) emptyList()
        else salaryJumpMarkers(points, model.salaryJumps, timeFrame)
    }
    // The change over the shown range (to the touched point while one is
    // touched); the single aggregate line only - a wallet line has no P/L
    // to tell its buys from its gains.
    // Read from the days, so every interval states the same change.
    val touchedKey = state.selectedPoint?.key
    val daily = model.dailySeries
    val changeStart = state.rangeStart ?: timeFrame.intradayFrame?.let { points.firstOrNull()?.let { p -> bucketEndDay(p.key) } }
    val rangeChange by rememberOffMain(
        points, daily, model.frameEur, changeStart, touchedKey, selectedSeries, useOverlay, inWalletMode, timeFrame,
        state.netWorthFrom,
    ) {
        val endKey = touchedKey ?: points.lastOrNull()?.key
        if (useOverlay || inWalletMode || endKey == null) {
            null
        } else {
            fun line(series: ChartSeries): Pair<List<ChartPoint>, Int>? = daily[series]?.let { days ->
                val slot = if (timeFrame.intradayFrame == null || series.isFlow) null
                else (if (series.changeInEur) model.frameEur else model.frameSeries)[series]?.first?.firstOrNull { it.key == endKey }
                changeLine(days, changeStart, endKey, zeroBefore = series != ChartSeries.NET_WORTH, slot = slot)
            }
            line(selectedSeries)?.let { (days, estimated) ->
                ChartRangeChange.of(
                    selectedSeries, days, estimated, line(ChartSeries.PL)?.first, spentCumulative = false,
                    value = line(ChartSeries.VALUE)?.first, netWorthFrom = state.netWorthFrom,
                )?.let { change ->
                    if (!selectedSeries.changeInEur) change
                    else change.copy(amount = listOf(ChartPoint(endKey, change.amount)).inDisplayCurrency().single().value)
                }
            }
        }
    }
    val spentComparison by rememberOffMain(rangeChange, touchedKey, points, selectedSeries, model.spending, model.flowMonths) {
        val since = rangeChange?.fromKey
        val until = touchedKey ?: points.lastOrNull()?.key
        if (selectedSeries != ChartSeries.SPENT || since == null || until == null || model.spending.isEmpty()) {
            null
        } else {
            SpentComparison.of(model.spending, model.flowMonths, model.spending.first().date, state.today, since, until)
        }
    }
    val visibleStock = when {
        inWalletMode -> true   // the wallet line is a valued (stock) line
        isAll -> model.visible.any { !it.isFlow }
        else -> !selectedSeries.isFlow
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
    val runningTotal = stringResource(Res.string.chart_cumulative_spent_cd)
    val labels = ChartSeries.entries.associateWith { series ->
        stringResource(series.labelRes).let { if (series.isFlow && state.spentCumulative) "$it ($runningTotal)" else it }
    }
    val benchmarkName = if (benchmark == ChartBenchmark.MSCI_WORLD) stringResource(Res.string.benchmark_msci_world) else benchmark
    // Offline, and no price history to value the stock series from: nothing to show, nor to read out
    // (a cached history is still drawable offline).
    val unvalued = noInternet && visibleStock && history.isEmpty()
    val a11ySeries: List<ChartValueSeries> = remember(
        inWalletMode, useOverlay, overlay, points, activeScope, selectedSeries, labels, walletNames, unvalued, model.benchmarkLine, benchmarkName,
    ) {
        when {
            unvalued -> emptyList()
            activeScope != null -> listOf(ChartValueSeries(Securities.label(activeScope, walletNames), points))
            useOverlay -> {
                val grid = overlay?.first.orEmpty()
                overlay?.second.orEmpty().filter { it.values.isNotEmpty() }.map { s ->
                    ChartValueSeries(
                        label = labels.getValue(s.series),
                        points = s.values.mapIndexed { i, v -> ChartPoint(grid.getOrNull(i) ?: "", v) },
                    )
                }
            }
            else -> listOf(ChartValueSeries(labels.getValue(selectedSeries), points)) +
                listOfNotNull(model.benchmarkLine?.takeIf { it.size == points.size }?.let { line ->
                    ChartValueSeries(benchmarkName, points.mapIndexedNotNull { i, p -> line[i]?.let { ChartPoint(p.key, it) } })
                })
        }
    }
    val hasChartData = a11ySeries.any { it.points.isNotEmpty() }
    val seriesStats = remember(a11ySeries) { chartSeriesStats(a11ySeries) }
    // Localized per-series lines (composable calls, so no lambda).
    val summaryParts = ArrayList<String>()
    for (stats in seriesStats) {
        summaryParts.add(
            stringResource(
                Res.string.chart_series_summary,
                stats.label,
                bucketLabel(stats.firstKey, timeFrame),
                bucketLabel(stats.lastKey, timeFrame),
                formatAmountToString(stats.min, 2, DisplayCurrency.symbol),
                formatAmountToString(stats.max, 2, DisplayCurrency.symbol),
                formatAmountToString(stats.latest, 2, DisplayCurrency.symbol),
            ),
        )
    }

    // The chart's colours come from the scheme, so they follow dark mode.
    val lineColor = MaterialTheme.colorScheme.primary
    val benchmarkColor = MaterialTheme.colorScheme.tertiary
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    // One clearly distinct color per series for the overlay
    // (brand primary/secondary/tertiary + a green for P/L, a blue for the money put in).
    val seriesColors: Map<ChartSeries, Color> = linkedMapOf(
        ChartSeries.VALUE to MaterialTheme.colorScheme.primary,
        ChartSeries.SPENT to MaterialTheme.colorScheme.secondary,
        ChartSeries.INVESTED to chartInvestedColor(),
        ChartSeries.PL to chartPlColor(),
        ChartSeries.BONUS to MaterialTheme.colorScheme.tertiary,
        ChartSeries.NET_WORTH to chartSliceColors()[5],   // mauve: 3:1 on both grounds
    )


    // What the chart shows, in one line under the title: the series, the
    // interval and the comparison - the controls themselves sit in the sheet.
    val seriesLabel = if (isAll) stringResource(Res.string.series_all) else labels.getValue(selectedSeries)
    val partLabel = when (model.activePart) {
        ChartPart.ALL -> null
        ChartPart.CRYPTO -> stringResource(Res.string.wallets_part_crypto)
        ChartPart.SECURITIES -> stringResource(Res.string.wallets_part_securities)
    }
    val summary = listOfNotNull(
        // A part's figures must not pass for the whole's: the choice outlives the screen.
        activeScope?.let { Securities.label(it, walletNames) } ?: partLabel,
        if (inWalletMode) null else seriesLabel,
        if (autoFrame != null) {
            stringResource(Res.string.chart_interval_auto, stringResource(autoFrame.labelRes))
        } else {
            stringResource(timeFrame.labelRes)
        },
        benchmark.takeIf { benchmarkAllowed && it.isNotEmpty() }?.let {
            stringResource(Res.string.chart_vs, if (it == ChartBenchmark.MSCI_WORLD) stringResource(Res.string.benchmark_msci_world) else it)
        },
        state.customRange?.let { stringResource(Res.string.range_active, shortDate(it.first), shortDate(it.second)) },
    ).joinToString(" · ")
    val jumpTexts = jumpMarkers.map { (_, pct) -> stringResource(Res.string.chart_salary_jump, (if (pct >= 0) "+" else "") + pct) }
    val chartSummary = (listOfNotNull(partLabel.takeIf { activeScope == null }) + summaryParts + jumpTexts).joinToString("; ")

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // What the chart shows; the touched point's value + date below it.
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.titleSmall,
                )
                if (useOverlay) {
                    // The amount of the drawn point: a price publish moves it while it stays touched.
                    val touched = state.overlaySelection?.let { (series, point) ->
                        val values = overlay?.second?.firstOrNull { it.series == series }?.values
                        val at = overlay?.first?.indexOf(point.key) ?: -1
                        point.copy(value = values?.getOrNull(at) ?: point.value)
                    }
                    ChartSelectionCaption(state.overlaySelection?.first?.let(labels::getValue), touched, timeFrame)
                } else {
                    // Its height stays while a touched point has no change to state, or the chart would jump.
                    if (!inWalletMode) {
                        ChartRangeChangeCaption(
                            selectedSeries, rangeChange.takeUnless { unvalued }, spentComparison,
                            comparesSpending = selectedSeries == ChartSeries.SPENT,
                        )
                    }
                    ChartSelectionCaption(null, state.selectedPoint?.let { touched -> points.firstOrNull { it.key == touched.key } ?: touched }, timeFrame)
                }
            }
            IconButton(onClick = { state.open(ChartSheet.OPTIONS) }) {
                Icon(painterResource(Res.drawable.ic_tune_24), contentDescription = stringResource(Res.string.chart_options))
            }
        }
        ChartNotes(
            historyLoading = if (historyIncomplete) historyProgress else null,
            intradayFrame = timeFrame.intradayFrame,
            window = model.window,
            lastTxDate = model.lastTxDate,
            nowTsSec = model.nowTsSec,
        )
        Spacer(Modifier.height(8.dp))
        when {
            unvalued ->
                ChartEmptyState(stringResource(Res.string.no_internet_connection))

            (if (useOverlay) overlay?.first.isNullOrEmpty() else points.isEmpty()) ->
                ChartEmptyState(stringResource(Res.string.chart_no_data))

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
                    onPointSelected = { state.overlaySelection = it },
                )
                // Net worth is dashed before the balance sheet's first record, the others where a price is missing.
                val dashed = overlayAligned.filter { it.estimated > 0 }.map { it.series }
                val netWorth = model.netWorthLine.takeIf { ChartSeries.NET_WORTH in dashed }
                if (netWorth != null && netWorth.withoutSheetCount > 0) ChartEstimatedNote(ChartSeries.NET_WORTH)
                if (dashed.any { it != ChartSeries.NET_WORTH } || (netWorth?.estimatedCount ?: 0) > 0) ChartEstimatedNote()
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
                    onPointSelected = { state.selectedPoint = it },
                    benchmark = model.benchmarkLine,
                    benchmarkColor = benchmarkColor,
                    markers = jumpMarkers.mapIndexed { n, (i, _) -> i to jumpTexts[n] },
                    markerColor = MaterialTheme.colorScheme.tertiary,
                )
                if (benchmarkAllowed && benchmark.isNotEmpty()) {
                    BenchmarkResult(selected = benchmark, change = model.benchmarkChange, loading = model.benchmarkLoading)
                }
                if (estimatedCount > 0) {
                    // Net worth is dashed for two reasons, each with its own note. Both are
                    // prefixes: a range that starts later cuts the same buckets off both.
                    val netWorth = model.netWorthLine.takeIf { !inWalletMode && selectedSeries == ChartSeries.NET_WORTH }
                    val cut = (netWorth?.dashedCount ?: 0) - estimatedCount
                    if (netWorth == null) {
                        ChartEstimatedNote(if (inWalletMode) null else selectedSeries)
                    } else {
                        if (netWorth.withoutSheetCount > cut) ChartEstimatedNote(selectedSeries)
                        if (netWorth.estimatedCount > cut) ChartEstimatedNote(null)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        ChartRangeRow(
            range = state.range,
            customRange = state.customRange,
            onPresetClick = state::pickPreset,
        )
    }

    when (state.sheet) {
        ChartSheet.OPTIONS -> ChartOptionsSheet(
            state = state,
            model = model,
            walletNames = walletNames,
            hasChartData = hasChartData,
            onWalletScopeChanged = onWalletScopeChanged,
        )
        ChartSheet.BENCHMARK -> BenchmarkDialog(
            initial = benchmark.takeIf { it !in ChartBenchmark.PRESETS }.orEmpty(),
            onDismiss = state::close,
            onApply = { symbol ->
                BenchmarkChoice.set(symbol)
                state.close()
            },
        )
        ChartSheet.RANGE -> ChartRangeDialog(
            today = state.today,
            minDate = model.firstDay,
            initial = state.customRange,
            onDismiss = state::close,
            onApply = state::applyCustomRange,
        )
        ChartSheet.NET_WORTH_START -> ChartStartDialog(
            today = state.today,
            // The net worth can start with a bank account, before the first coin.
            minDate = minOf(model.firstDay, model.netWorthLine?.points?.firstOrNull()?.let { bucketEndDay(it.key) } ?: model.firstDay),
            initial = state.netWorthFrom,
            onDismiss = state::close,
            onApply = state::applyNetWorthFrom,
        )
        ChartSheet.VALUES -> ChartValuesDialog(
            series = a11ySeries,
            timeFrame = timeFrame,
            onDismiss = state::close,
        )
        null -> Unit
    }
}
