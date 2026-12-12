package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.FireOverview
import at.msd.friehs_bicha.cdcsvparser.app.GoalProgressRow
import at.msd.friehs_bicha.cdcsvparser.app.NetWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthSankey
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyInputs
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.goalMetricLabelRes
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import java.time.LocalDate

/**
 * Net-worth screen (Compose surface): the core-computed headline figure,
 * the four breakdown lines (tracked assets / non-financial assets /
 * liabilities / net worth) and the goals card (one row per goal: the
 * core's GP progress line joined with the goal's own label/date/metric).
 * ALL the math is core-side (the lines come from the core's snapshot
 * contract, the buffer-inclusion semantic pinned there); this screen
 * renders the remembered values only - no computation, no persistence.
 */
@Composable
fun NetWorthScreen(
    /** The remembered snapshot, null while the core is not ready. */
    snapshot: NetWorthSnapshot?,
    /** The goals card rows (goal line + core GP progress line). */
    goalRows: List<GoalProgressRow>,
    /** Tracked assets row tap: the existing per-wallet screen. */
    onTrackedAssetsClick: () -> Unit,
    /** A goal was added, edited or deleted (the progress card re-reads). */
    onGoalsChanged: () -> Unit = {},
    /** The composition Sankey's figures; null = no diagram yet. */
    sankeyInputs: SankeyInputs? = null,
    /** The FIRE tracker; null = no card yet. */
    fire: FireOverview? = null,
    /** The FIRE card tap: the FIRE screen. */
    onFireClick: () -> Unit = {},
) {
    val trackedLabel = stringResource(R.string.networth_row_tracked)
    val assetsLabel = stringResource(R.string.networth_row_assets)
    val liabilitiesLabel = stringResource(R.string.networth_row_liabilities)
    val netLabel = stringResource(R.string.networth_row_net)
    val stocksLabel = stringResource(R.string.networth_row_stocks)
    val emptyText = stringResource(R.string.networth_empty)
    val goalsTitle = stringResource(R.string.networth_goals_title)
    // The balance-sheet editors open in place under their row.
    var assetsOpen by rememberSaveable { mutableStateOf(false) }
    var liabilitiesOpen by rememberSaveable { mutableStateOf(false) }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // The app bar carries the screen title.
            Spacer(Modifier.height(16.dp))
            if (snapshot == null) {
                // The core has no live state yet (the not-ready window):
                // the screen itself is fine, there is just nothing to show.
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            // The breakdown ends in the net worth itself (bold): the overview's
            // hero already showed the number, it is not repeated above.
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
                    SnapshotRow(
                        label = trackedLabel,
                        amount = StringHelper.formatAmountToString(snapshot.trackedAssetsEur),
                        onClick = onTrackedAssetsClick,
                    )
                    SnapshotRow(
                        label = assetsLabel,
                        amount = StringHelper.formatAmountToString(snapshot.nonFinancialEur),
                        onClick = { assetsOpen = !assetsOpen },
                        expanded = assetsOpen,
                    )
                    ExpandSection(assetsOpen) {
                        AssetsSection(onChanged = onGoalsChanged)
                    }
                    SnapshotRow(
                        // Shown as a negative (a liability reduces the net
                        // worth); the row label says which side it sits on.
                        label = liabilitiesLabel,
                        // 0.0 - x, not -x: no liabilities must not render as "-0 €".
                        amount = StringHelper.formatAmountToString(0.0 - snapshot.liabilitiesEur),
                        onClick = { liabilitiesOpen = !liabilitiesOpen },
                        expanded = liabilitiesOpen,
                    )
                    ExpandSection(liabilitiesOpen) {
                        LiabilitiesSection(onChanged = onGoalsChanged)
                    }
                    SnapshotRow(
                        label = netLabel,
                        amount = StringHelper.formatAmountToString(snapshot.netWorthEur),
                        bold = true,
                        negative = snapshot.netWorthEur < 0,
                        onClick = null,
                    )
                }
            }
            // The composition: where the net worth comes from.
            val sankeyLabels = NetWorthSankey.Labels(
                crypto = stringResource(R.string.sankey_crypto),
                stocks = stocksLabel,
                cash = stringResource(R.string.sankey_cash),
                otherAssets = stringResource(R.string.sankey_other_assets),
                assets = stringResource(R.string.sankey_assets),
                netWorth = netLabel,
                shortfall = stringResource(R.string.sankey_shortfall),
                other = otherFormat(),
            )
            val sankey = sankeyInputs?.let {
                NetWorthSankey.build(
                    trackedAssetsEur = snapshot.trackedAssetsEur,
                    cashEur = it.cashEur,
                    cryptoValues = it.cryptoValues,
                    stocks = it.stocks,
                    otherAssets = it.otherAssets,
                    liabilities = it.liabilities,
                    labels = sankeyLabels,
                )
            }
            if (snapshot.netWorthEur < 0) {
                // Debt above the assets: two bars say it at a glance, where a
                // flow diagram needs a made-up "shortfall" node.
                Spacer(Modifier.height(24.dp))
                Text(
                    text = stringResource(R.string.networth_sankey_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
                AssetsVsDebtBars(
                    assetsEur = snapshot.trackedAssetsEur.coerceAtLeast(0.0) + snapshot.nonFinancialEur,
                    debtEur = snapshot.liabilitiesEur,
                    assetsLabel = stringResource(R.string.sankey_assets),
                    debtLabel = liabilitiesLabel,
                )
            } else if (sankey != null) {
                Spacer(Modifier.height(24.dp))
                Text(
                    text = stringResource(R.string.networth_sankey_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
                NetWorthSankeyChart(model = sankey, modifier = Modifier.fillMaxWidth())
                sankeyInputs?.unratedCash?.takeIf { it.isNotEmpty() }?.let { unrated ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.networth_sankey_unrated, unrated.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // The goals card: hidden until the user has a goal (no goals
            // = nothing to show, no empty-state noise on the headline
            // screen).
            if (fire != null) {
                Spacer(Modifier.height(24.dp))
                FireSummaryCard(fire, onFireClick)
            }
            if (goalRows.isNotEmpty()) {
                Spacer(Modifier.height(24.dp))
                Text(
                    text = goalsTitle,
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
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
                        goalRows.forEach { row ->
                            GoalRowEntry(row = row)
                        }
                    }
                }
            }
            // Goal editing sits under the progress it drives.
            Spacer(Modifier.height(24.dp))
            GoalsSection(onChanged = onGoalsChanged)
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** "Other (n)": hoisted, the Sankey builder runs outside composition. */
@Composable
private fun otherFormat(): (Int) -> String {
    val resources = LocalResources.current
    return { n -> resources.getString(R.string.sankey_other, n) }
}

/**
 * The Returns block card: the two core-computed metric lines (TWR,
 * MWR/IRR - absolute + annualized where the core numbers it), the
 * honesty hint whenever a metric is marked INSUFFICIENT, and the window
 * caption ("since first record (date, N days)", gaining the skipped-day
 * note when the core reports unvalued periods), and with a [benchmark]
 * the same money's TWR / IRR in it (the core's public-market
 * equivalent). Everything rendered is
 * core output - the block never computes a figure of its own.
 */
@Composable
internal fun ReturnsBlock(
    returns: ReturnsMetrics,
    firstDay: LocalDate,
    benchmark: String = "",
    estimatedBefore: Boolean = false,
    selectedBenchmark: String = "",
    onBenchmarkPick: (String) -> Unit = {},
) {
    var customBenchmark by remember { mutableStateOf(false) }
    val twrLabel = stringResource(R.string.networth_returns_twr)
    val irrLabel = stringResource(R.string.networth_returns_irr)
    val since = pluralStringResource(
        R.plurals.networth_returns_since, returns.spanDays, DateFormats.day(firstDay), returns.spanDays,
    )
    val noValuation = pluralStringResource(
        R.plurals.networth_returns_no_valuation, returns.twrSkipped, returns.twrSkipped,
    )
    val insuffHint = stringResource(
        if (returns.valuationGap) R.string.networth_returns_valuation_gap else R.string.networth_returns_insufficient,
    )
    val annSuffix = stringResource(R.string.networth_returns_annualized)

    // One metric line: the absolute figure + the annualized one when the
    // core numbered it (the "-" marker / INSUFFICIENT both parse to a
    // null annualized); a null ABSOLUTE = the metric is marked and the
    // hint below takes over.
    fun metricText(absolute: Double?, annualized: Double?): String? {
        val abs = absolute ?: return null
        if (annualized == null) return StringHelper.formatTrendPercent(abs)
        return StringHelper.formatTrendPercent(abs) + " (" + StringHelper.formatTrendPercent(annualized) + " " + annSuffix + ")"
    }

    val estimatedNote = stringResource(R.string.networth_returns_estimated_before)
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
                explanation = stringResource(R.string.networth_returns_twr_explain),
            )
            MetricRow(
                label = irrLabel,
                value = metricText(returns.mwrAbsolute, returns.mwrAnnualized),
                explanation = stringResource(R.string.networth_returns_irr_explain),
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
            val compared = returns.benchmark
            if (compared != null && benchmark.isNotEmpty()) {
                val name = if (benchmark == ChartBenchmark.MSCI_WORLD) stringResource(R.string.benchmark_msci_world) else benchmark
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                Text(
                    text = stringResource(R.string.networth_returns_benchmark_title, name),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                MetricRow(
                    label = twrLabel,
                    value = metricText(compared.twrAbsolute, compared.twrAnnualized),
                    explanation = stringResource(R.string.networth_returns_benchmark_twr_explain, name),
                )
                MetricRow(
                    label = irrLabel,
                    value = metricText(compared.mwrAbsolute, compared.mwrAnnualized),
                    explanation = stringResource(R.string.networth_returns_benchmark_irr_explain, name),
                )
                if (compared.twrAbsolute == null || compared.mwrAbsolute == null) {
                    Text(
                        text = stringResource(
                            if (compared.valuationGap) R.string.networth_returns_valuation_gap else R.string.networth_returns_insufficient,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp),
                    )
                }
            }
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            // The comparison is picked here; the value chart shares the choice.
            Column(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
                BenchmarkRow(
                    selected = selectedBenchmark,
                    onPick = onBenchmarkPick,
                    onCustom = { customBenchmark = true },
                )
            }
        }
    }
    if (customBenchmark) {
        BenchmarkDialog(
            initial = selectedBenchmark.takeIf { it !in ChartBenchmark.PRESETS }.orEmpty(),
            onDismiss = { customBenchmark = false },
            onApply = { symbol ->
                onBenchmarkPick(symbol)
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
                Text(text = value, style = MaterialTheme.typography.bodyLarge)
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

/**
 * ONE goals-card row: the label + the state line, the clamped progress
 * bar, and the metric + target-date caption. The state line renders the
 * CORE's GP line (the reached crossing / the remaining amount / the
 * insufficient marker for a degenerate target) - never an app-side
 * recomputation.
 */
@Composable
private fun GoalRowEntry(row: GoalProgressRow) {
    val toGoLabel = stringResource(R.string.networth_goal_to_go)
    val reachedLabel = stringResource(R.string.networth_goal_reached)
    val noTargetLabel = stringResource(R.string.networth_goal_no_target)
    val metricLabel = stringResource(goalMetricLabelRes(row.metric))
    val byDate = stringResource(R.string.goals_by_date)

    val stateText = when {
        row.reached -> reachedLabel
        row.progress != null ->
            String.format(toGoLabel, StringHelper.formatAmountToString(row.targetEur - row.currentEur))
        else -> noTargetLabel   // the core's insufficient marker (degenerate target)
    }
    // The bar is a DISPLAY clamp (0..1): the core's own value is
    // unclamped (it can sit below zero or above one), reached comes from
    // the core's crossing flag, not from the bar fraction.
    val fraction = (row.progress ?: 0.0).coerceIn(0.0, 1.0).toFloat()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = row.label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stateText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (row.reached) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = metricLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            row.targetDate?.let {
                Text(
                    text = String.format(byDate, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * One breakdown line: the label on the left, the amount on the right.
 * [onClick] = null makes the line inert (the net row: the headline above
 * is the figure, a second tap would go nowhere).
 */
@Composable
private fun SnapshotRow(
    label: String,
    amount: String,
    bold: Boolean = false,
    negative: Boolean = false,
    onClick: (() -> Unit)?,
    /** An editor row: null = no editor, else whether it is open (the chevron). */
    expanded: Boolean? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick).a11yTarget()
                else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = amount,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = if (negative) MaterialTheme.colorScheme.error else Color.Unspecified,
        )
        if (expanded != null) {
            Icon(
                imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/** A balance-sheet editor opened in place under its row. */
@Composable
private fun ExpandSection(open: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = open, enter = Motion.sectionEnter(), exit = Motion.sectionExit()) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { content() }
    }
}

/** Assets against debt as two bars on one scale (the net worth is negative). */
@Composable
private fun AssetsVsDebtBars(assetsEur: Double, debtEur: Double, assetsLabel: String, debtLabel: String) {
    val scale = maxOf(assetsEur, debtEur, 0.01)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple(assetsLabel, assetsEur, MaterialTheme.colorScheme.primary),
            Triple(debtLabel, debtEur, MaterialTheme.colorScheme.error),
        ).forEach { (label, amount, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(StringHelper.formatAmountToString(amount), style = MaterialTheme.typography.bodyMedium)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth((amount / scale).toFloat().coerceIn(0.01f, 1f))
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(color),
            )
        }
    }
}
