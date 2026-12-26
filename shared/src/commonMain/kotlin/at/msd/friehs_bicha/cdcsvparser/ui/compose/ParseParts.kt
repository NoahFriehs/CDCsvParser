package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_value_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.baseline_symbols_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.combined_view_badge
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fx_unconverted_note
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
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transfer_cost_unpriced
import at.msd.friehs_bicha.cdcsvparser.shared.resources.unpriced_symbols_note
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
    // The money-spent card's scope chips (MIXED model only: both
    // scopes live in the model at once). The pure resolver maps
    // the posted scope texts to the chip's selection - including
    // the stale-selection fallback when the chip outlived a model
    // change. Single-scope models post one text each and render
    // no chips at all (nothing to disambiguate).
    val spend = remember(data, spendScope) {
        if (data == null) {
            SpendCard.resolve(null, null, null)
        } else if (data.assets == null) {
            // The card shape: card and / or bank account numbers.
            SpendCard.resolve(
                walletText = null,
                cardText = data.cardMoneySpent ?: data.moneySpent.takeIf { data.bankMoneySpent == null },
                requested = spendScope,
                bankText = data.bankMoneySpent,
            )
        } else {
            SpendCard.resolve(
                walletText = data.moneySpent,
                cardText = data.cardMoneySpent,
                requested = spendScope,
                bankText = data.bankMoneySpent,
            )
        }
    }

    if (spend.chipVisible) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            spend.scopes.forEach { scope ->
                PanelChip(
                    selected = spend.scope == scope,
                    onClick = { onSpendScopeChanged(scope) },
                    label = stringResource(scope.labelRes),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (data != null && data.assets == null) {
        // Card/fiat scope: only "money spent" exists - the single
        // card replaces the crypto 2x2 (the attribution footer is
        // hidden by attributionVisible). It is the only number on
        // the view, so it gets the hero style.
        MetricCard(
            modifier = Modifier.fillMaxWidth(),
            iconRes = Res.drawable.ic_spending_24,
            tint = MaterialTheme.colorScheme.secondary,
            label = stringResource(Res.string.money_spent_label),
            value = displayValue(spend.text),
            valueStyle = HeroValueStyle,
            subline = bankSubline(data, spend.scope),
        )
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
            // The scope chips (above) pick which ledger this
            // number covers - the resolver resolved it to the
            // posted text already (single-scope models: the plain
            // wallet-scope number, exactly as before).
            MetricCard(
                modifier = Modifier.weight(1f),
                iconRes = Res.drawable.ic_spending_24,
                tint = MaterialTheme.colorScheme.secondary,
                // The wallet scope is what went into the portfolio; card payments are spending.
                label = stringResource(
                    if (spend.scope == SpendScope.CARD || spend.scope == SpendScope.BANK) {
                        Res.string.money_spent_label
                    } else {
                        Res.string.invested_label
                    },
                ),
                value = displayValue(spend.text),
                subline = bankSubline(data, spend.scope),
            )
        }
        Spacer(Modifier.height(8.dp))
        // A model without any reward drops the tile; P/L then spans the row.
        val showRewards = remember(dailySeries) { hasRewardActivity(dailySeries) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricCard(
                modifier = Modifier.weight(1f),
                iconRes = Res.drawable.ic_trending_24,
                tint = MaterialTheme.colorScheme.tertiary,
                label = stringResource(Res.string.profit_loss),
                value = displayValue(data?.profitLoss),
                valueColor = if (data?.profitLoss != null) profitLossColor else null,
            )
            if (showRewards) {
                MetricCard(
                    modifier = Modifier.weight(1f),
                    iconRes = Res.drawable.ic_rewards_24,
                    tint = MaterialTheme.colorScheme.tertiary,
                    label = stringResource(Res.string.rewards_earned),
                    value = displayValue(data?.rewards),
                )
            }
        }
    }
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
        NoteLine(pluralStringResource(Res.plurals.transfer_cost_estimated, count, count))
    }

    data?.transferUnpriced?.takeIf { it > 0 }?.let { count ->
        NoteLine(pluralStringResource(Res.plurals.transfer_cost_unpriced, count, count))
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
private fun NoteLine(text: String) {
    Spacer(Modifier.height(8.dp))
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
