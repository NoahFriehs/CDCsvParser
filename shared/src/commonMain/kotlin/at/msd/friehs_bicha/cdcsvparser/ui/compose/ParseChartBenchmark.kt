package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_caption
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_custom
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_custom_field
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_custom_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_custom_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_loading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_msci_world
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_no_prices
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_off
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** The benchmark picker in the chart options (off / BTC / ETH / MSCI World / a custom symbol). */
@Composable
internal fun BenchmarkRow(
    selected: String,
    onPick: (String) -> Unit,
    onCustom: () -> Unit,
    /** The "Compare with" label; off where the caller labels the row itself. */
    showLabel: Boolean = true,
) {
    if (showLabel) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(Res.string.benchmark_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Row(
        modifier = Modifier.selectableGroup().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PanelChip(selected = selected.isEmpty(), onClick = { onPick("") }, label = stringResource(Res.string.benchmark_off))
        ChartBenchmark.PRESETS.forEach { symbol ->
            PanelChip(
                selected = selected == symbol,
                onClick = { onPick(symbol) },
                label = if (symbol == ChartBenchmark.MSCI_WORLD) stringResource(Res.string.benchmark_msci_world) else symbol,
            )
        }
        val custom = selected.takeIf { it.isNotEmpty() && it !in ChartBenchmark.PRESETS }
        PanelChip(
            selected = custom != null,
            onClick = onCustom,
            label = custom ?: stringResource(Res.string.benchmark_custom),
        )
    }
}

/** The comparison's result under the chart: the benchmark's change over the shown span. */
@Composable
internal fun BenchmarkResult(selected: String, line: List<Double?>?, loading: Boolean) {
    if (selected.isEmpty()) return
    val change = line?.let { ChartBenchmark.change(it) }
    val name = if (selected == ChartBenchmark.MSCI_WORLD) stringResource(Res.string.benchmark_msci_world) else selected
    Text(
        text = when {
            loading -> stringResource(Res.string.benchmark_loading, name)
            change == null -> stringResource(Res.string.benchmark_no_prices, name)
            else -> stringResource(
                Res.string.benchmark_caption,
                name,
                formatAmountToString(change * 100.0, 1, "%", true),
            )
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun BenchmarkDialog(initial: String, onDismiss: () -> Unit, onApply: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.benchmark_custom_title)) },
        text = {
            Column {
                TextField(
                    value = text,
                    onValueChange = { text = it; invalid = false },
                    label = { Text(stringResource(Res.string.benchmark_custom_field)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (invalid) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(Res.string.benchmark_custom_invalid),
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
            }) { Text(stringResource(Res.string.assets_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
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
