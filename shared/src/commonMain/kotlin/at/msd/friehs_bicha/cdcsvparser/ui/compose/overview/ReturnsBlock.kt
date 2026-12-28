package at.msd.friehs_bicha.cdcsvparser.ui.compose.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.Instrument
import at.msd.friehs_bicha.cdcsvparser.app.networth.BenchmarkComparison
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_msci_world
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_annualized
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_benchmark_irr_explain
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_benchmark_late
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_benchmark_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_benchmark_twr_explain
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_estimated_before
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_in_irr
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_in_twr
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_insufficient
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_irr
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_irr_explain
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_loading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_no_flows
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_no_valuation
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_since
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_twr
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_twr_explain
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_valuation_gap
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_you_irr
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_you_twr
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.BenchmarkChoice
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.BenchmarkDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.BenchmarkRow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartBenchmark
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.benchmarkLabel
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The Returns block card: the two core-computed metric lines (TWR,
 * MWR/IRR - absolute + annualized where the core numbers it), the
 * honesty hint whenever a metric is marked INSUFFICIENT, and the window
 * caption ("since first record (date, N days)", gaining the skipped-day
 * note when the core reports unvalued periods), and with a [benchmark]
 * the same money's TWR / IRR in it (the core's public-market
 * equivalent; a benchmark younger than the window adds the portfolio's
 * own TWR / IRR over the shared window). Everything rendered is
 * core output - the block never computes a figure of its own.
 */
/** Below it the core gives no return figure. */
private const val MIN_RETURN_DAYS = 30

/**
 * A return over its whole span, with the yearly rate ([suffix]) when the
 * core numbered it; null = the core gave no figure.
 */
internal fun returnText(absolute: Double?, annualized: Double?, suffix: String): String? {
    val total = StringHelper.formatTrendPercent(absolute ?: return null)
    return if (annualized == null) total else "$total (${StringHelper.formatTrendPercent(annualized)} $suffix)"
}

@Composable
internal fun ReturnsBlock(
    returns: ReturnsMetrics,
    firstDay: LocalDate,
    benchmark: String = "",
    /** The name [benchmark] was picked under when these figures were computed. */
    benchmarkName: String = "",
    comparison: BenchmarkComparison? = null,
    estimatedBefore: Boolean = false,
    selectedBenchmark: String = "",
    onBenchmarkPick: (Instrument) -> Unit = {},
    /** The price history still loads: a missing figure may yet come, and the window is not final. */
    loading: Boolean = false,
) {
    var customBenchmark by remember { mutableStateOf(false) }
    val twrLabel = stringResource(Res.string.networth_returns_twr)
    val irrLabel = stringResource(Res.string.networth_returns_irr)
    val since = pluralStringResource(
        Res.plurals.networth_returns_since, returns.spanDays, DateFormats.day(firstDay), returns.spanDays,
    )
    val noValuation = pluralStringResource(
        Res.plurals.networth_returns_no_valuation, returns.twrSkipped, returns.twrSkipped,
    )
    // A long window without a single payment has a TWR and no IRR: nothing about its length is missing.
    fun missingHint(m: ReturnsMetrics): StringResource = when {
        m.valuationGap -> Res.string.networth_returns_valuation_gap
        m.twrAbsolute != null && m.spanDays >= MIN_RETURN_DAYS -> Res.string.networth_returns_no_flows
        else -> Res.string.networth_returns_insufficient
    }
    val waiting = loading && (returns.twrAbsolute == null || returns.mwrAbsolute == null)
    val insuffHint = stringResource(if (waiting) Res.string.networth_returns_loading else missingHint(returns))
    val annSuffix = stringResource(Res.string.networth_returns_annualized)

    fun metricText(absolute: Double?, annualized: Double?): String? = returnText(absolute, annualized, annSuffix)

    val estimatedNote = stringResource(Res.string.networth_returns_estimated_before)
    val caption = since + (if (returns.twrSkipped > 0) " · $noValuation" else "") +
        (if (estimatedBefore) "\n" + estimatedNote else "")

    Card(
        shape = CardCorners,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        ) {
            MetricRow(
                label = twrLabel,
                value = metricText(returns.twrAbsolute, returns.twrAnnualized),
                explanation = stringResource(Res.string.networth_returns_twr_explain),
            )
            MetricRow(
                label = irrLabel,
                value = metricText(returns.mwrAbsolute, returns.mwrAnnualized),
                explanation = stringResource(Res.string.networth_returns_irr_explain),
            )
            // The honesty rule's display side: a marked metric (span < 30
            // days / no computable period / IRR without a root / a
            // valuation gap) gets the hint instead of a number - the core
            // never numbered it.
            if (returns.twrAbsolute == null || returns.mwrAbsolute == null) {
                Text(
                    text = insuffHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 4.dp),
                )
            }
            if (comparison != null && benchmark.isNotEmpty()) {
                val compared = comparison.benchmark
                val you = comparison.you
                val from = comparison.from
                val name = benchmarkLabel(benchmark, benchmarkName)
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                Text(
                    text = stringResource(Res.string.networth_returns_benchmark_title, name),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                // A younger benchmark: both sides over the shared window, so
                // the portfolio's own figures for it sit next to the benchmark's.
                if (from != null) {
                    Text(
                        text = stringResource(Res.string.networth_returns_benchmark_late, name, DateFormats.day(from)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                if (you != null) {
                    MetricRow(
                        label = stringResource(Res.string.networth_returns_you_twr),
                        value = metricText(you.twrAbsolute, you.twrAnnualized),
                        explanation = stringResource(Res.string.networth_returns_twr_explain),
                    )
                }
                MetricRow(
                    label = if (you != null) stringResource(Res.string.networth_returns_in_twr, name) else twrLabel,
                    value = metricText(compared.twrAbsolute, compared.twrAnnualized),
                    explanation = stringResource(Res.string.networth_returns_benchmark_twr_explain, name),
                )
                if (you != null) {
                    MetricRow(
                        label = stringResource(Res.string.networth_returns_you_irr),
                        value = metricText(you.mwrAbsolute, you.mwrAnnualized),
                        explanation = stringResource(Res.string.networth_returns_irr_explain),
                    )
                }
                MetricRow(
                    label = if (you != null) stringResource(Res.string.networth_returns_in_irr, name) else irrLabel,
                    value = metricText(compared.mwrAbsolute, compared.mwrAnnualized),
                    explanation = stringResource(Res.string.networth_returns_benchmark_irr_explain, name),
                )
                val marked = listOfNotNull(compared, you).filter { it.twrAbsolute == null || it.mwrAbsolute == null }
                if (marked.isNotEmpty()) {
                    Text(
                        text = stringResource(missingHint(marked.firstOrNull { it.valuationGap } ?: marked.first())),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp),
                    )
                }
            }
            if (!waiting) Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            // The comparison is picked here; the value chart shares the choice.
            Column(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
                BenchmarkRow(
                    selected = selectedBenchmark,
                    onPick = { onBenchmarkPick(Instrument(it)) },
                    onCustom = { customBenchmark = true },
                )
            }
        }
    }
    if (customBenchmark) {
        BenchmarkDialog(
            initial = selectedBenchmark.takeIf { it.isNotEmpty() && it !in ChartBenchmark.PRESETS }
                ?.let { Instrument(it, BenchmarkChoice.kind, BenchmarkChoice.name) },
            onDismiss = { customBenchmark = false },
            onApply = { instrument ->
                onBenchmarkPick(instrument)
                customBenchmark = false
            },
        )
    }
}

/** One metric line: label left, value right. A null value (a marked
 * metric) leaves the side empty - the hint above the caption explains. */
@Composable
private fun MetricRow(label: String, value: String?, explanation: String) {
    // Tap: what the metric means, under the row (tap again to hide).
    var open by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { open = !open }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (value != null) {
                Text(text = value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.rowValue())
            }
        }
        if (open) {
            Text(
                text = explanation,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}
