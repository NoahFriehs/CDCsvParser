package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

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
import at.msd.friehs_bicha.cdcsvparser.app.Instrument
import at.msd.friehs_bicha.cdcsvparser.app.InstrumentKind
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.CuratedCoinIds
import at.msd.friehs_bicha.cdcsvparser.price.IntradayHistory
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
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.InstrumentField
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.InstrumentInput
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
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

/** What the benchmark [symbol] is called: the preset's text, the [name] it was picked under, else the symbol. */
@Composable
internal fun benchmarkLabel(symbol: String, name: String): String =
    if (symbol == ChartBenchmark.MSCI_WORLD) stringResource(Res.string.benchmark_msci_world) else name.ifEmpty { symbol }

/** The comparison's result under the chart: the benchmark's change over the shown span. */
@Composable
internal fun BenchmarkResult(selected: String, change: Double?, loading: Boolean, pickedName: String = BenchmarkChoice.name) {
    if (selected.isEmpty()) return
    val name = benchmarkLabel(selected, pickedName)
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
internal fun BenchmarkDialog(initial: Instrument?, onDismiss: () -> Unit, onApply: (Instrument) -> Unit) {
    val input = remember { InstrumentInput(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.benchmark_custom_title)) },
        text = {
            InstrumentField(input, stringResource(Res.string.benchmark_custom_field), stringResource(Res.string.benchmark_custom_invalid))
        },
        confirmButton = {
            TextButton(onClick = { input.take()?.let(onApply) }) { Text(stringResource(Res.string.assets_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
        },
    )
}

/**
 * What a typed ticker means when the user picked none of the [hits]: a coin
 * the app knows, else the one hit of exactly these letters, else a guess.
 * null = it can be several things, the user has to pick.
 */
internal fun typedInstrument(
    symbol: String,
    hits: List<Instrument>,
    isCoin: (String) -> Boolean = { pricedAsCoin(it) },
): Instrument? {
    val exact = hits.filter { it.symbol == symbol }
    if (isCoin(symbol)) return exact.firstOrNull { it.kind == InstrumentKind.COIN } ?: Instrument(symbol, InstrumentKind.COIN)
    return if (exact.size > 1) null else exact.firstOrNull() ?: Instrument(symbol)
}

/** Whether [symbol] is asked from the coin sources. */
internal fun pricedAsCoin(symbol: String, tablePrice: (String) -> Double = CoreService::staticBaselinePrice): Boolean =
    !ChartBenchmark.looksLikeStock(symbol) && (CuratedCoinIds.of(symbol) != null || tablePrice(symbol) > 0.0)

/** The benchmark's own intraday prices in the pass; a security has none there. */
internal fun benchmarkIntraday(
    symbol: String,
    kind: InstrumentKind?,
    intraday: Map<String, IntradayHistory.IntradayData>,
): List<Pair<Long, Double>> =
    if (kind == InstrumentKind.STOCK || Securities.isIsin(symbol)) emptyList() else intraday[symbol]?.points.orEmpty()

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
    /** null = guessed from the ticker. */
    kind: InstrumentKind? = null,
): List<Pair<Long, Double>>? {
    // A security's closes in the pass are as quoted, for quantity x price: across a split they are no course.
    history[symbol]?.points?.takeIf { it.isNotEmpty() && kind != InstrumentKind.STOCK && !Securities.isIsin(symbol) }?.let { points ->
        // A pass that fetched a shorter range (another screen's request)
        // is extended; what it has shows until the longer one lands.
        val wantedFrom = PriceHistoryProvider.todayUtcDay() - days + 1
        if (points.first().first > wantedFrom + 3 && !ChartBenchmark.looksLikeStock(symbol)) {
            PriceHistoryPass.ensureAlso(symbol, days)
        }
        return points
    }
    if (kind == InstrumentKind.COIN || kind == null && pricedAsCoin(symbol)) {
        PriceHistoryPass.ensureAlso(symbol, days)
        return null
    }
    return withContext(Dispatchers.IO) {
        runCatching { StockPriceStore.refreshSync(listOf(symbol)) }
        StockPriceStore.comparableHistory(symbol)?.takeIf { it.isNotEmpty() }
    }
}
