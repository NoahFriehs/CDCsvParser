package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportSource
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.display.monthTitle
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import kotlinx.coroutines.launch

/** Everything one month of the screen shows, read from the core in one go. */
private data class SpendingState(
    val categories: List<SpendingLines.CategorySpend> = emptyList(),
    val budgets: List<SpendingLines.BudgetStatus> = emptyList(),
    val merchants: List<SpendingLines.MerchantSpend> = emptyList(),
    val recurring: List<SpendingLines.Recurring> = emptyList(),
    val merges: List<SpendingLines.Merge> = emptyList(),
    /** Every merchant of the whole history (the merge partners). */
    val allMerchants: List<String> = emptyList(),
)

private sealed interface SpendingDialog {
    /** Set / change / remove the budget of [category] ([current] = none yet). */
    data class Budget(val category: String?, val current: SpendingLines.BudgetStatus?) : SpendingDialog

    /** Re-file [merchant] under another category, or undo one of its merges. */
    data class Merchant(val merchant: SpendingLines.MerchantSpend) : SpendingDialog

    /** Pick the merchant [merchant] joins. */
    data class Merge(val merchant: SpendingLines.MerchantSpend) : SpendingDialog
}

/**
 * Card spending by category, monthly budgets, the merchants behind the
 * figures (tap one to re-file it or merge it with another spelling) and the
 * recurring payments. Every figure is CORE-computed (`coreQuery`); the
 * overrides, merges and budgets are core sheet entries - this screen builds
 * lines and renders.
 */
@Composable
fun SpendingScreen(onImport: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var months by remember { mutableStateOf(listOf(YearMonth.now())) }
    var monthIndex by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf(SpendingState()) }
    var dialog by remember { mutableStateOf<SpendingDialog?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var historyCategory by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf(SpendingLines.SpendHistory(emptyList(), null)) }
    val month = months.getOrElse(monthIndex) { YearMonth.now() }
    /** null = not read yet; false = the model has no card payments at all. */
    var hasCardData by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(Unit) {
        val withData = (coreOrBusy { CoreService.query("MONTHS") } ?: return@LaunchedEffect)
            .mapNotNull { runCatching { YearMonth.parse(it) }.getOrNull() }
        val (all, open) = SpendingLines.months(withData, YearMonth.now())
        months = all
        monthIndex = open
        hasCardData = withData.isNotEmpty()
    }
    LaunchedEffect(month, reloadKey) {
        state = coreOrBusy {
            val ym = month.toString()
            SpendingState(
                categories = CoreService.query("SPEND;$ym").mapNotNull { SpendingLines.parseCategory(it) },
                budgets = CoreService.query("BUDGETS;$ym").mapNotNull { SpendingLines.parseBudget(it) },
                merchants = CoreService.query("MERCHANTS;$ym").mapNotNull { SpendingLines.parseMerchant(it) },
                recurring = CoreService.query("RECURRING").mapNotNull { SpendingLines.parseRecurring(it) },
                merges = CoreService.query("MERGES").mapNotNull { SpendingLines.parseMerge(it) },
                allMerchants = CoreService.query("MERCHANTS;ALL").mapNotNull { SpendingLines.parseMerchant(it)?.merchant },
            )
        } ?: state
    }

    LaunchedEffect(historyCategory, reloadKey) {
        history = coreOrBusy {
            SpendingLines.parseHistory(CoreService.query("HISTORY;" + (historyCategory ?: "ALL")))
        } ?: history
    }

    val snackbar = LocalSnackbarHost.current
    val saveFailed = stringResource(R.string.assets_save_failed)
    fun edit(line: String?, deleteId: String?) {
        scope.launch {
            val ok = coreOrBusy {
                (line == null || CoreService.sheetUpsert(line)) &&
                    (deleteId == null || CoreService.sheetDeleteEntry(deleteId))
            } ?: return@launch
            // A rejected entry keeps the dialog open: closing it would read as saved.
            if (!ok) {
                snackbar?.showSnackbar(saveFailed)
                return@launch
            }
            dialog = null
            reloadKey++
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Without any card file there is nothing to break down: say what to import.
        if (hasCardData == false) {
            var guide by remember { mutableStateOf(false) }
            if (guide) ExportGuideSheet(start = ExportSource.Curve, onDismiss = { guide = false })
            EmptyState(
                icon = R.drawable.ic_spending_24,
                title = stringResource(R.string.spending_empty_title),
                text = stringResource(R.string.spending_no_card_data),
                action = stringResource(R.string.empty_import_card),
                onAction = onImport,
                link = stringResource(R.string.empty_how_to_get),
                onLink = { guide = true },
            )
            return@Column
        }
        MonthSelector(
            month = month,
            canGoOlder = monthIndex < months.lastIndex,
            canGoNewer = monthIndex > 0,
            onOlder = { monthIndex++ },
            onNewer = { monthIndex-- },
        )
        CategoriesCard(state, onCategoryClick = { category ->
            dialog = SpendingDialog.Budget(category, state.budgets.firstOrNull { it.category == category })
        }, onAddBudget = { dialog = SpendingDialog.Budget(null, null) })
        HistoryCard(history, historyCategory, onSelect = { historyCategory = it })
        MerchantsCard(state.merchants, onMerchantClick = { dialog = SpendingDialog.Merchant(it) })
        RecurringCard(state.recurring)
    }

    when (val d = dialog) {
        is SpendingDialog.Budget -> BudgetDialog(
            initialCategory = d.category,
            current = d.current,
            onDismiss = { dialog = null },
            onSave = { line -> edit(line, null) },
            onRemove = d.current?.let { cur -> { edit(null, SpendingLines.KIND_BUDGET + cur.id) } },
        )
        is SpendingDialog.Merchant -> CategoryPickerDialog(
            merchant = d.merchant,
            merges = state.merges.filter { it.group == d.merchant.merchant },
            onDismiss = { dialog = null },
            onPick = { category ->
                edit(SpendingLines.overrideLine(UUID.randomUUID().toString(), d.merchant.merchant, category), null)
            },
            onMerge = { dialog = SpendingDialog.Merge(d.merchant) },
            onUndoMerge = { merge -> edit(null, SpendingLines.KIND_MERGE + merge.id) },
        )
        is SpendingDialog.Merge -> MergePickerDialog(
            merchant = d.merchant.merchant,
            all = state.allMerchants,
            onDismiss = { dialog = null },
            onPick = { other ->
                edit(SpendingLines.mergeLine(UUID.randomUUID().toString(), d.merchant.merchant, other), null)
            },
        )
        null -> Unit
    }
}

@Composable
private fun MonthSelector(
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
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(shape = CardCorners, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun CategoriesCard(state: SpendingState, onCategoryClick: (String) -> Unit, onAddBudget: () -> Unit) {
    val budgets = state.budgets.associateBy { it.category }
    val spent = state.categories.associateBy { it.category }
    // Categories with spending or a budget, in the core's vocabulary order.
    val shown = SpendingLines.CATEGORIES.filter { it in spent || it in budgets }
    SectionCard(stringResource(R.string.spending_categories)) {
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
        }
    }
}

@Composable
private fun HistoryCard(history: SpendingLines.SpendHistory, category: String?, onSelect: (String?) -> Unit) {
    SectionCard(stringResource(R.string.spending_history)) {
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
            return@SectionCard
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
private fun MerchantsCard(merchants: List<SpendingLines.MerchantSpend>, onMerchantClick: (SpendingLines.MerchantSpend) -> Unit) {
    if (merchants.isEmpty()) return
    SectionCard(stringResource(R.string.spending_merchants)) {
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
private fun RecurringCard(recurring: List<SpendingLines.Recurring>) {
    SectionCard(stringResource(R.string.spending_recurring)) {
        if (recurring.isEmpty()) {
            Text(
                stringResource(R.string.spending_recurring_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        Text(
            stringResource(
                R.string.spending_recurring_total,
                StringHelper.formatAmountToString(recurring.sumOf { it.monthlyEur }),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
        recurring.forEach { r ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(r.merchant, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = stringResource(R.string.spending_recurring_next, r.next.format(dateFormat)) + " · " +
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
private fun CategoryChips(selected: String?, onSelect: (String) -> Unit) {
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

@Composable
private fun BudgetDialog(
    initialCategory: String?,
    current: SpendingLines.BudgetStatus?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onRemove: (() -> Unit)?,
) {
    var category by remember { mutableStateOf(initialCategory) }
    var limit by remember { mutableStateOf(current?.limitEur?.let { TypedNumber.editText(it) } ?: "") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.spending_budget_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (initialCategory == null) {
                    CategoryChips(category) { category = it; invalid = false }
                } else {
                    Text(stringResource(categoryLabelRes(initialCategory)), style = MaterialTheme.typography.titleSmall)
                }
                TextField(
                    value = limit,
                    onValueChange = { limit = it; invalid = false },
                    label = { Text(stringResource(R.string.spending_budget_limit)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.spending_budget_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (invalid) {
                    Text(
                        stringResource(R.string.spending_budget_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val c = category
                    val line = c?.let { SpendingLines.budgetLine(current?.id ?: UUID.randomUUID().toString(), it, limit) }
                    if (line == null) invalid = true else onSave(line)
                },
                modifier = Modifier.a11yTarget(),
            ) { Text(stringResource(R.string.assets_save)) }
        },
        dismissButton = {
            Row {
                if (onRemove != null) {
                    TextButton(onClick = onRemove, modifier = Modifier.a11yTarget()) {
                        Text(stringResource(R.string.assets_delete))
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(R.string.assets_cancel))
                }
            }
        },
    )
}

@Composable
private fun CategoryPickerDialog(
    merchant: SpendingLines.MerchantSpend,
    merges: List<SpendingLines.Merge>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    onMerge: () -> Unit,
    onUndoMerge: (SpendingLines.Merge) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(merchant.merchant) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.spending_pick_category), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                SpendingLines.CATEGORIES.forEach { c ->
                    Text(
                        text = stringResource(categoryLabelRes(c)),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (c == merchant.category) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(c) }
                            .padding(vertical = 8.dp),
                    )
                }
                HorizontalDivider()
                merges.forEach { merge ->
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.spending_merge_includes, merge.from),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onUndoMerge(merge) }, modifier = Modifier.a11yTarget()) {
                            Text(stringResource(R.string.spending_merge_undo))
                        }
                    }
                }
                TextButton(onClick = onMerge, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(R.string.spending_merge_with))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) {
                Text(stringResource(R.string.assets_cancel))
            }
        },
    )
}

@Composable
private fun MergePickerDialog(
    merchant: String,
    all: List<String>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var search by remember { mutableStateOf("") }
    val candidates = remember(merchant, all, search) { SpendingLines.mergeCandidates(merchant, all, search) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.spending_merge_title, merchant)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.spending_merge_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text(stringResource(R.string.spending_merge_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (candidates.isEmpty()) {
                    Text(
                        stringResource(R.string.spending_merge_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(candidates) { other ->
                        Text(
                            text = other,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(other) }
                                .padding(vertical = 10.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) {
                Text(stringResource(R.string.assets_cancel))
            }
        },
    )
}
