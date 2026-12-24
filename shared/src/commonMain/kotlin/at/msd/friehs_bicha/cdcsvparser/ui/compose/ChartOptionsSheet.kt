package at.msd.friehs_bicha.cdcsvparser.ui.compose

import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_net_worth_start_range
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_net_worth_start
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_options
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_options_interval
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_options_series
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_options_wallets
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_custom
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The chart's controls: series, custom range, interval, benchmark and wallet scope. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChartOptionsSheet(
    state: ChartPanelState,
    model: ChartModel,
    /** ISIN -> fund name: a securities chip shows the (shortened) name. */
    walletNames: Map<String, String>,
    hasChartData: Boolean,
    onWalletScopeChanged: (String?) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = state::close,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            Text(stringResource(Res.string.chart_options), style = MaterialTheme.typography.titleMedium)
            SheetLabel(Res.string.chart_options_series)
            ChartSeriesRow(
                offered = model.offered,
                isAll = state.isAll,
                allVisible = model.visible,
                selectedSeries = model.selectedSeries,
                spentCumulative = state.spentCumulative,
                enabled = !model.inWalletMode,
                onAllClick = state::toggleAll,
                onSeriesClick = { state.clickSeries(it, model.offered) },
                onCumulativeClick = state::toggleCumulative,
            )
            SheetLabel(Res.string.range_custom)
            ChartCustomRangeChip(state.customRange) { state.open(ChartSheet.RANGE) }
            if (model.selectedSeries == ChartSeries.NET_WORTH && !state.isAll && !model.inWalletMode) {
                SheetLabel(Res.string.chart_net_worth_start)
                PanelChip(
                    selected = state.netWorthFrom != null,
                    onClick = { state.open(ChartSheet.NET_WORTH_START) },
                    label = state.netWorthFrom?.let { DateFormats.shortDay(it) } ?: stringResource(Res.string.chart_net_worth_start_range),
                )
            }
            SheetLabel(Res.string.chart_options_interval)
            ChartIntervalRow(
                timeFrame = state.savedFrame,
                showValuesButton = hasChartData,
                onFramePicked = state::pickFrame,
                onShowValues = { state.open(ChartSheet.VALUES) },
            )
            if (model.benchmarkAllowed) {
                SheetLabel(Res.string.benchmark_label)
                BenchmarkRow(
                    showLabel = false,
                    selected = BenchmarkChoice.symbol,
                    onPick = BenchmarkChoice::set,
                    onCustom = { state.open(ChartSheet.BENCHMARK) },
                )
            }
            // Hidden when the ledger has no wallets at all (nothing to pick).
            if (model.walletData.isNotEmpty()) {
                SheetLabel(Res.string.chart_options_wallets)
                ChartScopeRow(
                    partChoice = model.partChoice,
                    activePart = model.activePart,
                    activeScope = model.activeScope,
                    wallets = model.walletData.keys,
                    walletNames = walletNames,
                    onPartClick = { chipPart ->
                        onWalletScopeChanged(null)
                        state.pickPart(chipPart)
                    },
                    onWalletClick = { currency ->
                        onWalletScopeChanged(currency)
                        state.clearSelection()
                    },
                )
            }
        }
    }
}

@Composable
private fun SheetLabel(text: StringResource) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}
