package at.msd.friehs_bicha.cdcsvparser.ui.compose.spending

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_total
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_add_budget
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_all_months
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_budget_bank_only
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_budget_progress
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_budget_split
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_categories
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_category_set_by_you
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_empty_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_history
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_history_a11y
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_history_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_history_average
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_history_budget
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_history_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_merchants
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_merchants_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_merchants_help_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_newer_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_older_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_payments
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_per_days
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_per_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_per_week
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_per_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_reading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_recurring
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_recurring_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_recurring_next
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_recurring_overdue
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_recurring_total
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.TitledCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.Stepped
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.display.monthTitle
import at.msd.friehs_bicha.cdcsvparser.ui.platform.tapText
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MonthSelector(
    month: YearMonth,
    canGoOlder: Boolean,
    canGoNewer: Boolean,
    onOlder: () -> Unit,
    onNewer: () -> Unit,
    /** Every month at once is on show; the arrows rest then. */
    allMonths: Boolean = false,
    /** null = this screen shows single months only. */
    onAllMonths: ((Boolean) -> Unit)? = null,
) {
    val monthLabel = remember(month) { monthTitle(month) }
    val label = if (allMonths) stringResource(Res.string.spending_all_months) else monthLabel
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        HintIconButton(stringResource(Res.string.spending_older_month), onClick = onOlder, enabled = canGoOlder && !allMonths) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(Res.string.spending_older_month))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        HintIconButton(stringResource(Res.string.spending_newer_month), onClick = onNewer, enabled = canGoNewer && !allMonths) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(Res.string.spending_newer_month))
        }
        if (onAllMonths != null) {
            FilterChip(
                selected = allMonths,
                onClick = { onAllMonths(!allMonths) },
                label = { Text(stringResource(Res.string.spending_history_all)) },
                modifier = Modifier.a11yTarget(),
            )
        }
    }
}

@Composable
internal fun CategoriesCard(
    state: SpendingState,
    onCategoryClick: (String) -> Unit,
    onAddBudget: () -> Unit,
    /** A budget is per month: false = none is shown or set here. */
    budgets: Boolean = true,
) {
    val limits = state.budgets.associateBy { it.category }
    val spent = state.categories.associateBy { it.category }
    val shown = SpendingLines.listed(state.categories, limits.keys)
    TitledCard(stringResource(Res.string.spending_categories), spacing = 8.dp) {
        if (shown.isEmpty()) {
            Text(
                stringResource(Res.string.spending_empty_month),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        shown.forEach { category ->
            CategoryRow(category, spent[category]?.eur ?: 0.0, limits[category], onClick = if (budgets) ({ onCategoryClick(category) }) else null)
        }
        val total = state.categories.sumOf { it.eur }
        if (shown.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(Res.string.assets_total), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(StringHelper.formatAmountToString(total), style = MaterialTheme.typography.titleSmall, modifier = Modifier.rowValue())
            }
        }
        if (budgets) Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = onAddBudget, modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.spending_add_budget))
            }
        }
    }
}

@Composable
private fun CategoryRow(category: String, eur: Double, budget: SpendingLines.BudgetStatus?, onClick: (() -> Unit)?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(categoryLabelRes(category)), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(StringHelper.formatAmountToString(eur), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.rowValue())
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
                    Res.string.spending_budget_progress,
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
                        stringResource(Res.string.spending_budget_bank_only, StringHelper.formatAmountToString(bank))
                    } else {
                        stringResource(
                            Res.string.spending_budget_split,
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
fun HistoryCard(
    history: SpendingLines.SpendHistory?,
    category: String?,
    onSelect: (String?) -> Unit,
    /** The month the page shows, null = all of them; its bar is shaded and named. */
    month: YearMonth? = null,
    onMonth: (YearMonth) -> Unit = {},
) {
    TitledCard(stringResource(Res.string.spending_history), spacing = 8.dp) {
        // One row: wrapped, the many categories push the chart off the screen.
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = category == null,
                onClick = { onSelect(null) },
                label = { Text(stringResource(Res.string.spending_history_all)) },
            )
            SpendingLines.CATEGORIES.forEach { c ->
                FilterChip(
                    selected = c == category,
                    onClick = { onSelect(c) },
                    label = { Text(stringResource(categoryLabelRes(c))) },
                )
            }
        }
        if (history == null) {
            ReadingNote()
            return@TitledCard
        }
        if (history.months.isEmpty()) {
            Text(
                stringResource(Res.string.spending_history_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@TitledCard
        }
        val averageText = history.average(YearMonth.now())
            ?.let { stringResource(Res.string.spending_history_average, StringHelper.formatAmountToString(it)) }.orEmpty()
        val limitLabel = history.limitEur?.let {
            stringResource(Res.string.spending_history_budget, StringHelper.formatAmountToString(it))
        } ?: ""
        val shown = history.months.indexOfFirst { it.first == month }
        SpendingHistoryChart(
            months = history.months,
            limitEur = history.limitEur,
            barColor = MaterialTheme.colorScheme.primary,
            overColor = MaterialTheme.colorScheme.error,
            limitColor = MaterialTheme.colorScheme.tertiary,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            gridColor = MaterialTheme.colorScheme.outlineVariant,
            a11yDescription = pluralStringResource(Res.plurals.spending_history_a11y, history.months.size, history.months.size) +
                averageText.let { if (it.isEmpty()) "" else ", $it" },
            selected = shown.takeIf { it >= 0 },
            onSelect = { i -> history.months.getOrNull(i)?.let { onMonth(it.first) } },
        )
        history.months.getOrNull(shown)?.let { (m, eur) ->
            Text(
                text = DateFormats.month(m) + " · " + StringHelper.formatAmountToString(eur),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(
            text = listOf(averageText, limitLabel).filter { it.isNotEmpty() }.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun MerchantsCard(
    merchants: List<SpendingLines.MerchantSpend>,
    /** What the list stands for: another one starts at its top again. */
    listKey: Any?,
    onMerchantClick: (SpendingLines.MerchantSpend) -> Unit,
) {
    if (merchants.isEmpty()) return
    TitledCard(stringResource(Res.string.spending_merchants), spacing = 8.dp) {
        Text(
            stringResource(tapText(Res.string.spending_merchants_help, Res.string.spending_merchants_help_pc)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Stepped(merchants, listKey) { m ->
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
                        text = if (m.overridden) stringResource(Res.string.spending_category_set_by_you, category) else category,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(StringHelper.formatAmountToString(m.eur), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.rowValue())
            }
        }
    }
}

@Composable
internal fun RecurringCard(recurring: List<SpendingLines.Recurring>) {
    TitledCard(stringResource(Res.string.spending_recurring), spacing = 8.dp) {
        if (recurring.isEmpty()) {
            Text(
                stringResource(Res.string.spending_recurring_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@TitledCard
        }
        Text(
            stringResource(
                Res.string.spending_recurring_total,
                StringHelper.formatAmountToString(recurring.sumOf { it.monthlyEur }),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        recurring.forEach { r ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(r.merchant, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = stringResource(
                            if (r.next < LocalDate.now()) Res.string.spending_recurring_overdue else Res.string.spending_recurring_next,
                            DateFormats.day(r.next),
                        ) + " · " +
                            pluralStringResource(Res.plurals.spending_payments, r.payments, r.payments),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val per = when (r.cadence) {
                    SpendingLines.Cadence.WEEKLY -> stringResource(Res.string.spending_per_week)
                    SpendingLines.Cadence.MONTHLY -> stringResource(Res.string.spending_per_month)
                    SpendingLines.Cadence.YEARLY -> stringResource(Res.string.spending_per_year)
                    SpendingLines.Cadence.DAYS -> pluralStringResource(Res.plurals.spending_per_days, r.intervalDays, r.intervalDays)
                }
                Text(
                    text = (if (r.variable) "~" else "") + StringHelper.formatAmountToString(r.typicalEur) + " " + per,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.rowValue(),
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

/** The core has not answered for the picked month or category yet: no old figures, and no "nothing there". */
@Composable
internal fun ReadingNote() = Text(
    stringResource(Res.string.spending_reading),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)
