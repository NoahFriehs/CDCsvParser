package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.display.monthTitle
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.datetime.YearMonth

@Composable
internal fun MonthSelector(
    month: YearMonth,
    canGoOlder: Boolean,
    canGoNewer: Boolean,
    onOlder: () -> Unit,
    onNewer: () -> Unit,
) {
    val label = remember(month) {
        monthTitle(month)
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onOlder, enabled = canGoOlder) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.spending_older_month))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onNewer, enabled = canGoNewer) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.spending_newer_month))
        }
    }
}

@Composable
internal fun CategoriesCard(state: SpendingState, onCategoryClick: (String) -> Unit, onAddBudget: () -> Unit) {
    val budgets = state.budgets.associateBy { it.category }
    val spent = state.categories.associateBy { it.category }
    // Categories with spending or a budget, in the core's vocabulary order.
    val shown = SpendingLines.CATEGORIES.filter { it in spent || it in budgets }
    TitledCard(stringResource(R.string.spending_categories), spacing = 8.dp) {
        if (shown.isEmpty()) {
            Text(
                stringResource(R.string.spending_empty_month),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        shown.forEach { category ->
            CategoryRow(category, spent[category]?.eur ?: 0.0, budgets[category]) { onCategoryClick(category) }
        }
        val total = state.categories.sumOf { it.eur }
        if (shown.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.assets_total), style = MaterialTheme.typography.titleSmall)
                Text(StringHelper.formatAmountToString(total), style = MaterialTheme.typography.titleSmall)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = onAddBudget, modifier = Modifier.a11yTarget()) {
                Text(stringResource(R.string.spending_add_budget))
            }
        }
    }
}

@Composable
private fun CategoryRow(category: String, eur: Double, budget: SpendingLines.BudgetStatus?, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(categoryLabelRes(category)), style = MaterialTheme.typography.bodyLarge)
            Text(StringHelper.formatAmountToString(eur), style = MaterialTheme.typography.bodyLarge)
        }
        if (budget != null) {
            val over = budget.percent >= 100.0
            LinearProgressIndicator(
                progress = { (budget.percent / 100.0).coerceIn(0.0, 1.0).toFloat() },
                color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
            Text(
                text = stringResource(
                    R.string.spending_budget_progress,
                    StringHelper.formatAmountToString(budget.spentEur),
                    StringHelper.formatAmountToString(budget.limitEur),
                    budget.percent.toInt(),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            budget.splitParts()?.let { (card, bank) ->
                Text(
                    text = if (card == null) {
                        stringResource(R.string.spending_budget_bank_only, StringHelper.formatAmountToString(bank))
                    } else {
                        stringResource(
                            R.string.spending_budget_split,
                            StringHelper.formatAmountToString(card),
                            StringHelper.formatAmountToString(bank),
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun HistoryCard(history: SpendingLines.SpendHistory, category: String?, onSelect: (String?) -> Unit) {
    TitledCard(stringResource(R.string.spending_history), spacing = 8.dp) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = category == null,
                onClick = { onSelect(null) },
                label = { Text(stringResource(R.string.spending_history_all)) },
            )
            SpendingLines.CATEGORIES.forEach { c ->
                FilterChip(
                    selected = c == category,
                    onClick = { onSelect(c) },
                    label = { Text(stringResource(categoryLabelRes(c))) },
                )
            }
        }
        if (history.months.isEmpty()) {
            Text(
                stringResource(R.string.spending_history_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@TitledCard
        }
        val average = history.months.sumOf { it.second } / history.months.size
        val averageText = stringResource(R.string.spending_history_average, StringHelper.formatAmountToString(average))
        val limitLabel = history.limitEur?.let {
            stringResource(R.string.spending_history_budget, StringHelper.formatAmountToString(it))
        } ?: ""
        SpendingHistoryChart(
            months = history.months,
            limitEur = history.limitEur,
            barColor = toArgbInt(MaterialTheme.colorScheme.primary),
            overColor = toArgbInt(MaterialTheme.colorScheme.error),
            limitColor = toArgbInt(MaterialTheme.colorScheme.tertiary),
            labelColor = toArgbInt(MaterialTheme.colorScheme.onSurfaceVariant),
            gridColor = toArgbInt(MaterialTheme.colorScheme.outlineVariant),
            a11yDescription = pluralStringResource(R.plurals.spending_history_a11y, history.months.size, history.months.size) +
                ", " + averageText,
        )
        Text(
            text = if (limitLabel.isEmpty()) averageText else "$averageText · $limitLabel",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun MerchantsCard(merchants: List<SpendingLines.MerchantSpend>, onMerchantClick: (SpendingLines.MerchantSpend) -> Unit) {
    if (merchants.isEmpty()) return
    TitledCard(stringResource(R.string.spending_merchants), spacing = 8.dp) {
        Text(
            stringResource(R.string.spending_merchants_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        merchants.forEach { m ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onMerchantClick(m) }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(m.merchant, style = MaterialTheme.typography.bodyLarge)
                    val category = stringResource(categoryLabelRes(m.category))
                    Text(
                        text = if (m.overridden) stringResource(R.string.spending_category_set_by_you, category) else category,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(StringHelper.formatAmountToString(m.eur), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
internal fun RecurringCard(recurring: List<SpendingLines.Recurring>) {
    TitledCard(stringResource(R.string.spending_recurring), spacing = 8.dp) {
        if (recurring.isEmpty()) {
            Text(
                stringResource(R.string.spending_recurring_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@TitledCard
        }
        Text(
            stringResource(
                R.string.spending_recurring_total,
                StringHelper.formatAmountToString(recurring.sumOf { it.monthlyEur }),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        recurring.forEach { r ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(r.merchant, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = stringResource(R.string.spending_recurring_next, DateFormats.day(r.next)) + " · " +
                            pluralStringResource(R.plurals.spending_payments, r.payments, r.payments),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val per = when (r.cadence) {
                    SpendingLines.Cadence.WEEKLY -> stringResource(R.string.spending_per_week)
                    SpendingLines.Cadence.MONTHLY -> stringResource(R.string.spending_per_month)
                    SpendingLines.Cadence.YEARLY -> stringResource(R.string.spending_per_year)
                    SpendingLines.Cadence.DAYS -> pluralStringResource(R.plurals.spending_per_days, r.intervalDays, r.intervalDays)
                }
                Text(
                    text = (if (r.variable) "~" else "") + StringHelper.formatAmountToString(r.typicalEur) + " " + per,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

@Composable
internal fun CategoryChips(selected: String?, onSelect: (String) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SpendingLines.CATEGORIES.forEach { c ->
            FilterChip(
                selected = c == selected,
                onClick = { onSelect(c) },
                label = { Text(stringResource(categoryLabelRes(c))) },
            )
        }
    }
}
