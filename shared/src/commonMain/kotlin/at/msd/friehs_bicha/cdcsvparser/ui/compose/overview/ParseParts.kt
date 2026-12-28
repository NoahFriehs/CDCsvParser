package at.msd.friehs_bicha.cdcsvparser.ui.compose.overview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_value_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.baseline_symbols_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.combined_view_badge
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fx_unconverted_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_receipt_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_rewards_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_savings_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_spending_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_trending_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.incomplete_history_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.invested_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.money_spent_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.parse_incomplete_aggregation
import at.msd.friehs_bicha.cdcsvparser.shared.resources.parse_incomplete_rows
import at.msd.friehs_bicha.cdcsvparser.shared.resources.parsing_text
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profit_loss
import at.msd.friehs_bicha.cdcsvparser.shared.resources.rewards_earned
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transfer_cost_estimated
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transfer_cost_show
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transfer_cost_unpriced
import at.msd.friehs_bicha.cdcsvparser.shared.resources.unpriced_symbols_note
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.PanelChip
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SpendCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SpendScope
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.hasRewardActivity
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.labelRes
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.AppSheet
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardValueStyle
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HeroValueStyle
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.Motion
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.WideOrNot
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.APPROX_PREFIX
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The running import's bar; it fades out when the parse settles. */
@Composable
internal fun ColumnScope.ParsingProgress(isParsing: Boolean) {
    AnimatedVisibility(
        visible = isParsing,
        enter = Motion.sectionEnter(),
        exit = Motion.sectionExit(),
    ) {
        // AnimatedVisibility stacks like a Box: the Column keeps
        // the rows (and the spacers) in sequence.
        Column {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(Res.string.parsing_text),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun ColumnScope.CombinedBadge(combinedFileCount: Int?, onClick: () -> Unit) {
    // The combined-view badge: the one live model is a union of N
    // persisted history files - explainable after EVERY restart
    // (the fast start rehydrates that model from the v3 save), and
    // tapping it re-opens the multi-select dialog pre-checked.
    AnimatedVisibility(
        visible = combinedFileCount != null,
        enter = Motion.sectionEnter(),
        exit = Motion.sectionExit(),
    ) {
        Column {
            val combinedCount = combinedFileCount ?: 0
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(Res.string.combined_view_badge, combinedCount),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onClick)
                    .heightIn(min = 48.dp)
                    .wrapContentHeight(Alignment.CenterVertically),
            )
        }
    }
}

/** The metric cards of the parsed files: the 2x2, or money spent alone without crypto. */
@Composable
internal fun MetricTiles(
    data: ParseData?,
    dailySeries: List<String>,
    profitLossColor: Color,
    spendScope: SpendScope?,
    onSpendScopeChanged: (SpendScope) -> Unit,
) {
    if (data != null && data.assets == null) {
        // Card / bank scope: only "money spent" exists - the single card
        // replaces the crypto 2x2 (the attribution footer is hidden by
        // attributionVisible), in the hero style.
        SpentTile(data, spendScope, onSpendScopeChanged, HeroValueStyle)
    } else {
        // A model without any reward drops its tile; P/L then spans the row.
        val showRewards = remember(dailySeries) { hasRewardActivity(dailySeries) }
        val tiles = listOfNotNull<@Composable RowScope.() -> Unit>(
            {
                // The hero card above carries the headline; the
                // portfolio total sits level with its neighbours.
                MetricCard(
                    modifier = Modifier.weight(1f),
                    iconRes = Res.drawable.ic_savings_24,
                    tint = MaterialTheme.colorScheme.primary,
                    label = stringResource(Res.string.assets_value_label),
                    value = displayValue(data?.assets),
                    subline = cashSubline(data),
                )
            },
            {
                // What went into the portfolio: the base of the P/L tile.
                MetricCard(
                    modifier = Modifier.weight(1f),
                    iconRes = Res.drawable.ic_spending_24,
                    tint = MaterialTheme.colorScheme.secondary,
                    label = stringResource(Res.string.invested_label),
                    value = displayValue(data?.moneySpent),
                )
            },
            {
                MetricCard(
                    modifier = Modifier.weight(1f),
                    iconRes = Res.drawable.ic_trending_24,
                    tint = MaterialTheme.colorScheme.tertiary,
                    label = stringResource(Res.string.profit_loss),
                    value = displayValue(data?.profitLoss),
                    valueColor = if (data?.profitLoss != null) profitLossColor else null,
                )
            },
            if (!showRewards) null else {
                {
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        iconRes = Res.drawable.ic_rewards_24,
                        tint = MaterialTheme.colorScheme.tertiary,
                        label = stringResource(Res.string.rewards_earned),
                        value = displayValue(data?.rewards),
                    )
                }
            },
        )
        WideOrNot { wide ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tiles.chunked(if (wide) tiles.size else 2).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { it() } }
                }
            }
        }
        if (data != null) SpentTile(data, spendScope, onSpendScopeChanged, CardValueStyle, Modifier.padding(top = 8.dp))
    }
}

/** The money spent by card or from the bank accounts, all months; nothing without such payments. */
@Composable
private fun SpentTile(
    data: ParseData,
    spendScope: SpendScope?,
    onSpendScopeChanged: (SpendScope) -> Unit,
    valueStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    val spend = remember(data, spendScope) {
        SpendCard.resolve(
            cardText = data.cardMoneySpent ?: data.moneySpent.takeIf { data.assets == null && data.bankMoneySpent == null },
            bankText = data.bankMoneySpent,
            requested = spendScope,
        )
    }
    if (spend.text == null) return
    val chips: (@Composable () -> Unit)? = if (!spend.chipVisible) null else {
        {
            Row(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                spend.scopes.forEach { scope ->
                    PanelChip(
                        selected = spend.scope == scope,
                        onClick = { onSpendScopeChanged(scope) },
                        label = stringResource(scope.labelRes),
                    )
                }
            }
        }
    }
    MetricCard(
        modifier = modifier.fillMaxWidth(),
        iconRes = Res.drawable.ic_receipt_24,
        tint = MaterialTheme.colorScheme.secondary,
        label = stringResource(Res.string.money_spent_label),
        value = displayValue(spend.text),
        valueStyle = valueStyle,
        subline = bankSubline(data, spend.scope),
        controls = chips,
    )
}

/** What the figures above rest on, one line per fact. */
@Composable
internal fun ParseNotes(data: ParseData?, fxUnconverted: Map<String, Int>) {
    // Offline valuation note (two stages): last cached prices
    // (with the age of the oldest entry) and/or the static
    // baseline table - null when online or fresh-only (the core
    // posts it alongside the cards).
    data?.offlinePriceNote?.let { note ->
        Spacer(Modifier.height(8.dp))
        OfflinePriceNoteText(note)
    }

    data?.unpricedSymbols?.takeIf { it.isNotEmpty() }?.let { symbols ->
        NoteLine(stringResource(Res.string.unpriced_symbols_note, symbols.joinToString(", ")))
    }

    data?.baselineSymbols?.takeIf { it.isNotEmpty() }?.let { symbols ->
        NoteLine(stringResource(Res.string.baseline_symbols_note, symbols.joinToString(", ")))
    }

    data?.transferEstimated?.takeIf { it > 0 }?.let { count ->
        MovementsNote(pluralStringResource(Res.plurals.transfer_cost_estimated, count, count), data.transferOpen.filter { it.eur != null })
    }

    data?.transferUnpriced?.takeIf { it > 0 }?.let { count ->
        MovementsNote(pluralStringResource(Res.plurals.transfer_cost_unpriced, count, count), data.transferOpen.filter { it.eur == null })
    }

    if (fxUnconverted.isNotEmpty()) {
        val rows = fxUnconverted.values.sum()
        NoteLine(pluralStringResource(Res.plurals.fx_unconverted_note, rows, rows, fxUnconverted.keys.sorted().joinToString(", ")))
    }

    // Partial-import note: the hard parse budget cut the last
    // import short. A parser cut names the unprocessed row count;
    // a wallet-build cut (every row was read, the aggregation
    // stopped) gets the distinct wording - the tell is
    // unprocessedRows > 0. Stacks with the offline note and the
    // skip-note, each a different fact.
    data?.parseBudgetNote?.let { note ->
        val noteText =
            if (note.unprocessedRows > 0) {
                stringResource(
                    Res.string.parse_incomplete_rows,
                    note.budgetSeconds,
                    note.unprocessedRows,
                )
            } else {
                stringResource(Res.string.parse_incomplete_aggregation, note.budgetSeconds)
            }
        NoteLine(noteText)
    }

    // Incomplete-history note: token wallets whose FINAL balance
    // is negative - their export is missing the early rows (e.g.
    // the first purchase), so the ledger reads negative. The
    // names + balances ride the SAME ParseData post as the other
    // notes; the row only exists for a non-empty set, so a
    // complete export changes nothing here.
    data?.incompleteHistory?.takeIf { it.isNotEmpty() }?.let { notes ->
        NoteLine(stringResource(Res.string.incomplete_history_note, notes.joinToString(", ") { "${it.name} (${it.balanceText})" }))
    }
}

@Composable
private fun NoteLine(text: String, modifier: Modifier = Modifier) {
    Spacer(Modifier.height(8.dp))
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** A note about coin movements; a tap lists them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MovementsNote(text: String, movements: List<TransferCost.Movement>) {
    var open by rememberSaveable { mutableStateOf(false) }
    val show = stringResource(Res.string.transfer_cost_show)
    NoteLine("$text $show", Modifier.clickable(onClickLabel = show, role = Role.Button) { open = true }.a11yTarget())
    if (open) AppSheet({ open = false }) { MovementsList(text, movements) }
}

/** Coin, day, amount and - where there is an estimate - the value of each movement, the newest first. */
@Composable
fun MovementsList(text: String, movements: List<TransferCost.Movement>) {
    val rows = remember(movements) { movements.sortedWith(compareByDescending<TransferCost.Movement> { it.day }.thenBy { it.currency }) }
    LazyColumn(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        item { Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp)) }
        items(rows) { m ->
            TaxRow(
                "${m.currency} · ${DateFormats.day(m.day)}",
                listOfNotNull(
                    StringHelper.formatAmountToString(m.qty, 6, "", true).trim(),
                    m.eur?.let { APPROX_PREFIX + StringHelper.formatAmountToString(it) },
                ).joinToString(" · "),
            )
        }
    }
}
