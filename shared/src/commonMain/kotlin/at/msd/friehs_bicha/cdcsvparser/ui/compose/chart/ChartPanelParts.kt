package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import at.msd.friehs_bicha.cdcsvparser.app.Instrument
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.chartInvestedColor
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.chartPlColor
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.chartSliceColors
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import kotlinx.datetime.LocalDate

/**
 * The change over the shown range (to the touched point while one is
 * touched), read from the days, so every interval states the same change.
 */
internal fun rangeChangeOf(
    selectedSeries: ChartSeries,
    points: List<ChartPoint>,
    model: ChartModel,
    changeStart: LocalDate?,
    touchedKey: String?,
    timeFrame: TimeFrame,
    netWorthFrom: LocalDate?,
): ChartRangeChange? {
    val endKey = touchedKey ?: points.lastOrNull()?.key ?: return null
    fun line(series: ChartSeries): Pair<List<ChartPoint>, Int>? = model.dailySeries[series]?.let { days ->
        val slot = if (timeFrame.intradayFrame == null || series.isFlow) null
        else (if (series.changeInEur) model.frameEur else model.frameSeries)[series]?.first?.firstOrNull { it.key == endKey }
        changeLine(days, changeStart, endKey, zeroBefore = series != ChartSeries.NET_WORTH, slot = slot)
    }
    return line(selectedSeries)?.let { (days, estimated) ->
        ChartRangeChange.of(
            selectedSeries, days, estimated, line(ChartSeries.PL)?.first, spentCumulative = false,
            value = line(ChartSeries.VALUE)?.first, netWorthFrom = netWorthFrom,
        )?.let { change ->
            if (!selectedSeries.changeInEur) change
            else change.copy(amount = listOf(ChartPoint(endKey, change.amount)).inDisplayCurrency().single().value)
        }
    }
}

/**
 * The series the panel draws, for the summary on the chart node and the
 * "show values" list: a screen reader and the table describe the pixels.
 */
internal fun drawnSeries(
    points: List<ChartPoint>,
    overlay: Pair<List<String>, List<AlignedSeries>>?,
    activeScope: String?,
    useOverlay: Boolean,
    selectedSeries: ChartSeries,
    labels: Map<ChartSeries, String>,
    walletNames: Map<String, String>,
    benchmarkLine: List<Double?>?,
    benchmarkName: String,
): List<ChartValueSeries> {
    return when {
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
            listOfNotNull(benchmarkLine?.takeIf { it.size == points.size }?.let { line ->
                ChartValueSeries(benchmarkName, points.mapIndexedNotNull { i, p -> line[i]?.let { ChartPoint(p.key, it) } })
            })
    }
}

/**
 * One clearly distinct color per series for the overlay (brand primary /
 * secondary / tertiary, a green for P/L, a blue for the money put in).
 */
@Composable
internal fun seriesColors(): Map<ChartSeries, Color> {
    return linkedMapOf(
        ChartSeries.VALUE to MaterialTheme.colorScheme.primary,
        ChartSeries.SPENT to MaterialTheme.colorScheme.secondary,
        ChartSeries.INVESTED to chartInvestedColor(),
        ChartSeries.PL to chartPlColor(),
        ChartSeries.BONUS to MaterialTheme.colorScheme.tertiary,
        ChartSeries.NET_WORTH to chartSliceColors()[5],   // mauve: 3:1 on both grounds
    )
}

/** The panel's open sheet or dialog. */
@Composable
internal fun ChartSheets(
    state: ChartPanelState,
    model: ChartModel,
    walletNames: Map<String, String>,
    benchmark: String,
    values: List<ChartValueSeries>,
    hasChartData: Boolean,
    onWalletScopeChanged: (String?) -> Unit,
) {
    when (state.sheet) {
        ChartSheet.OPTIONS -> ChartOptionsSheet(
            state = state,
            model = model,
            walletNames = walletNames,
            hasChartData = hasChartData,
            onWalletScopeChanged = onWalletScopeChanged,
        )
        ChartSheet.BENCHMARK -> BenchmarkDialog(
            initial = benchmark.takeIf { it.isNotEmpty() && it !in ChartBenchmark.PRESETS }
                ?.let { Instrument(it, BenchmarkChoice.kind, BenchmarkChoice.name) },
            onDismiss = state::close,
            onApply = { instrument ->
                BenchmarkChoice.set(instrument)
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
            series = values,
            timeFrame = model.timeFrame,
            onDismiss = state::close,
        )
        null -> Unit
    }
}
