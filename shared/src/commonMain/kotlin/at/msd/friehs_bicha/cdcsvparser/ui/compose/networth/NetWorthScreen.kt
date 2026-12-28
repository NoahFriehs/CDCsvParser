package at.msd.friehs_bicha.cdcsvparser.ui.compose.networth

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.BankSummary
import at.msd.friehs_bicha.cdcsvparser.app.ClassFlow
import at.msd.friehs_bicha.cdcsvparser.app.FireOverview
import at.msd.friehs_bicha.cdcsvparser.app.GoalProgressRow
import at.msd.friehs_bicha.cdcsvparser.app.NetWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthBridge
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthOrigin
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthSankey
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyInputs
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyKind
import at.msd.friehs_bicha.cdcsvparser.app.networth.UnpricedResidue
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.class_flow_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.class_flow_hint_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_by_date
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_goal_no_target
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_goal_reached
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_goal_to_go
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_goals_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_assets
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_bank_broker
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_liabilities
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_net
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_stocks
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_tracked
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_unrated
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_unpriced_residue
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_unpriced_residue_free
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_unrated_cash_residue
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sankey_assets
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sankey_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sankey_crypto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sankey_other
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sankey_other_assets
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sankey_shortfall
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.NetWorthSankeyChart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardColumns
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.Motion
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pageCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxNote
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.goalMetricLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.platform.tapText
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.fillArgs
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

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
    /** The bank accounts (inside the tracked assets); empty = no row. */
    bank: BankSummary = BankSummary.EMPTY,
    /** The "What changed" bridges per period; null or empty = no card. */
    bridges: List<NetWorthBridge.Bridge>? = null,
    /** Where the net worth came from; null = no diagram. */
    origin: NetWorthOrigin.Origin? = null,
    /** The price history still loads: the figures of [origin] will move. */
    originPreliminary: Boolean = false,
    /** What the tracked total leaves out (no price / no rate). */
    residue: UnpricedResidue.Residue = UnpricedResidue.EMPTY,
    /** What lies at which place: read when a class of the diagram is opened. */
    places: suspend () -> List<DepotRow> = { emptyList() },
) {
    // The balance-sheet editors open in place under their row.
    val assetsOpen = rememberSaveable { mutableStateOf(false) }
    val liabilitiesOpen = rememberSaveable { mutableStateOf(false) }
    val bankOpen = rememberSaveable { mutableStateOf(false) }
    val open = remember { OpenEditors(assets = assetsOpen, liabilities = liabilitiesOpen, bank = bankOpen) }
    // The class of the diagram opened under it, by name; "" = none.
    var classOpen by rememberSaveable { mutableStateOf("") }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .pcVerticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // The app bar carries the screen title.
            Spacer(Modifier.height(16.dp))
            if (snapshot == null) {
                // The core has no live state yet (the not-ready window):
                // the screen itself is fine, there is just nothing to show.
                Text(
                    text = stringResource(Res.string.networth_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            // The breakdown ends in the net worth itself (bold): the overview's
            // hero already showed the number, it is not repeated above.
            BreakdownCard(snapshot, bank, open, onTrackedAssetsClick, onChanged = onGoalsChanged)
            if (!residue.isEmpty) {
                Spacer(Modifier.height(4.dp))
                UnpricedResidueNote(residue)
            }
            CompositionPart(snapshot, sankeyInputs, bank, places, classOpen) { classOpen = it }
            if (origin != null) {
                Spacer(Modifier.height(24.dp))
                NetWorthOriginCard(origin, originPreliminary)
            }
            // Each part brings its own space above.
            CardColumns(spacing = 0.dp, between = 24.dp) {
                // The goals card: hidden until the user has a goal (no goals
                // = nothing to show, no empty-state noise on the headline
                // screen).
                if (!bridges.isNullOrEmpty()) {
                    Column(Modifier.pageCard()) {
                        Spacer(Modifier.height(24.dp))
                        NetWorthBridgeCard(bridges)
                    }
                }
                if (fire != null) {
                    Column(Modifier.pageCard()) {
                        Spacer(Modifier.height(24.dp))
                        FireSummaryCard(fire, onFireClick)
                    }
                }
                if (goalRows.isNotEmpty()) {
                    Column(Modifier.pageCard()) {
                        Spacer(Modifier.height(24.dp))
                        GoalsProgress(goalRows)
                    }
                }
                // Goal editing sits under the progress it drives.
                Column(Modifier.pageCard()) {
                    Spacer(Modifier.height(24.dp))
                    GoalsSection(onChanged = onGoalsChanged)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Which rows of the breakdown show their editor. */
@Stable
private class OpenEditors(assets: MutableState<Boolean>, liabilities: MutableState<Boolean>, bank: MutableState<Boolean>) {
    var assets by assets
    var liabilities by liabilities
    var bank by bank
}

/** What the net worth is made of, row by row; the balance-sheet rows open their editor in place. */
@Composable
private fun BreakdownCard(
    snapshot: NetWorthSnapshot,
    bank: BankSummary,
    open: OpenEditors,
    onTrackedAssetsClick: () -> Unit,
    onChanged: () -> Unit,
) {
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
                label = stringResource(Res.string.networth_row_tracked),
                amount = StringHelper.formatAmountToString(snapshot.trackedAssetsEur),
                onClick = onTrackedAssetsClick,
            )
            if (bank.accounts.isNotEmpty()) {
                // Part of the tracked assets above, each account editable.
                SnapshotRow(
                    label = stringResource(if (bank.accounts.size > bank.banks.size) Res.string.networth_row_bank_broker else Res.string.networth_row_bank),
                    amount = StringHelper.formatAmountToString(bank.balance),
                    onClick = { open.bank = !open.bank },
                    expanded = open.bank,
                )
                ExpandSection(open.bank) {
                    BankAccountsSection(accounts = bank.accounts, onChanged = onChanged)
                }
            }
            SnapshotRow(
                label = stringResource(Res.string.networth_row_assets),
                amount = StringHelper.formatAmountToString(snapshot.nonFinancialEur),
                onClick = { open.assets = !open.assets },
                expanded = open.assets,
            )
            ExpandSection(open.assets) {
                AssetsSection(onChanged = onChanged)
            }
            SnapshotRow(
                // Shown as a negative (a liability reduces the net
                // worth); the row label says which side it sits on.
                label = stringResource(Res.string.networth_row_liabilities),
                // 0.0 - x, not -x: no liabilities must not render as "-0 €".
                amount = StringHelper.formatAmountToString(0.0 - snapshot.liabilitiesEur),
                onClick = { open.liabilities = !open.liabilities },
                expanded = open.liabilities,
            )
            ExpandSection(open.liabilities) {
                LiabilitiesSection(onChanged = onChanged)
            }
            SnapshotRow(
                label = stringResource(Res.string.networth_row_net),
                amount = StringHelper.formatAmountToString(snapshot.netWorthEur),
                bold = true,
                negative = snapshot.netWorthEur < 0,
                onClick = null,
            )
        }
    }
}

/** The composition: where the net worth comes from, and the class of it that is opened ([classOpen], "" = none). */
@Composable
private fun CompositionPart(
    snapshot: NetWorthSnapshot,
    sankeyInputs: SankeyInputs?,
    bank: BankSummary,
    places: suspend () -> List<DepotRow>,
    classOpen: String,
    onClassOpen: (String) -> Unit,
) {
    val sankeyLabels = NetWorthSankey.Labels(
        crypto = stringResource(Res.string.sankey_crypto),
        stocks = stringResource(Res.string.networth_row_stocks),
        cash = stringResource(Res.string.sankey_cash),
        otherAssets = stringResource(Res.string.sankey_other_assets),
        assets = stringResource(Res.string.sankey_assets),
        netWorth = stringResource(Res.string.networth_row_net),
        shortfall = stringResource(Res.string.sankey_shortfall),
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
            text = stringResource(Res.string.networth_sankey_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
        val bars = assetsAgainstDebt(snapshot, bank.balance)
        AssetsVsDebtBars(
            assetsEur = bars.assetsEur,
            debtEur = bars.debtEur,
            assetsLabel = stringResource(Res.string.sankey_assets),
            debtLabel = stringResource(Res.string.networth_row_liabilities),
        )
    } else if (sankey != null) {
        Spacer(Modifier.height(24.dp))
        Text(
            text = stringResource(Res.string.networth_sankey_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
        NetWorthSankeyChart(model = sankey, modifier = Modifier.fillMaxWidth()) { ids ->
            // A second tap on the same class closes it.
            onClassOpen(ClassFlow.kindOf(ids)?.name?.takeIf { it != classOpen }.orEmpty())
        }
        sankeyInputs.unratedCash?.takeIf { it.isNotEmpty() }?.let { unrated ->
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(Res.string.networth_sankey_unrated, unrated.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val opened = SankeyKind.entries.firstOrNull { it.name == classOpen }
        if (opened != null) {
            ClassFlowCard(opened, sankeyInputs, places)
        } else if (sankey.nodes.any { ClassFlow.kindOf(listOf(it.id)) != null }) {
            TaxNote(stringResource(tapText(Res.string.class_flow_hint, Res.string.class_flow_hint_pc)))
        }
    }
}

/** The progress of every goal. */
@Composable
private fun GoalsProgress(goalRows: List<GoalProgressRow>) {
    Text(
        text = stringResource(Res.string.networth_goals_title),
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

/** "Other (n)": hoisted, the Sankey builder runs outside composition. */
@Composable
private fun otherFormat(): (Int) -> String {
    val template = stringResource(Res.string.sankey_other)
    return { n -> template.fillArgs(n) }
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
    val reachedLabel = stringResource(Res.string.networth_goal_reached)
    val noTargetLabel = stringResource(Res.string.networth_goal_no_target)
    val metricLabel = stringResource(goalMetricLabelRes(row.metric))

    val stateText = when {
        row.reached -> reachedLabel
        row.progress != null ->
            stringResource(Res.string.networth_goal_to_go, StringHelper.formatAmountToString(row.targetEur - row.currentEur))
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
                modifier = Modifier.rowValue(),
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
                    text = stringResource(Res.string.goals_by_date, DateFormats.day(it)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rowValue(),
                )
            }
        }
    }
}

/**
 * One breakdown line: the label on the left, the amount on the right.
 * [onClick] = null makes the line inert.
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
            modifier = Modifier.rowValue(),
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
                Text(StringHelper.formatAmountToString(amount), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.rowValue())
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

/**
 * The line under a total that leaves positions out: the count, symbols and
 * cost (when they cost anything) of the held positions without a price, and the cash without a rate.
 * Nothing when the total is complete.
 */
@Composable
fun UnpricedResidueNote(residue: UnpricedResidue.Residue) {
    if (residue.isEmpty) return
    val lines = buildList {
        val count = residue.symbols.size
        val symbols = residue.symbols.joinToString(", ")
        // Airdrops and fee credits cost nothing: no "cost 0,00 €" that reads like a made-up figure.
        if (count > 0 && residue.costEur >= 0.005) {
            add(
                pluralStringResource(
                    Res.plurals.networth_unpriced_residue,
                    count,
                    count,
                    symbols,
                    StringHelper.formatAmountToString(residue.costEur),
                ),
            )
        } else if (count > 0) {
            add(pluralStringResource(Res.plurals.networth_unpriced_residue_free, count, count, symbols))
        }
        if (residue.unratedCash.isNotEmpty()) {
            add(stringResource(Res.string.networth_unrated_cash_residue, residue.unratedCash.joinToString(", ")))
        }
    }
    Text(
        text = lines.joinToString("\n"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
