package at.msd.friehs_bicha.cdcsvparser.ui.compose.spending

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.MonthRead
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.app.of
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.core.sheetDeleteEntry
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.empty_how_to_get
import at.msd.friehs_bicha.cdcsvparser.shared.resources.empty_import_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_spending_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_categories
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_empty_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_no_card_data
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardColumns
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.EmptyState
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.LocalSnackbarHost
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.TitledCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberSaveOnce
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.ExportGuideSheet
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportSource
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.ui.platform.homeWidgets
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.util.randomId
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth
import org.jetbrains.compose.resources.stringResource

/** Everything one month (or all of them) of the screen shows, read from the core in one go. */
internal data class SpendingState(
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
 * Spending (card payments and the bank's classified spend) by category, monthly budgets, the merchants behind the
 * figures (tap one to re-file it or merge it with another spelling) and the
 * recurring payments. Every figure is CORE-computed (`coreQuery`); the
 * overrides, merges and budgets are core sheet entries - this screen builds
 * lines and renders.
 */
@Composable
fun SpendingScreen(
    onImport: () -> Unit = {},
    /** Opens a merchant's payments of all months: its name and their ids. */
    onOpenRows: (String, List<Int>) -> Unit = { _, _ -> },
) {
    val save = rememberSaveOnce()
    val scope = rememberCoroutineScope()
    val model = rememberModelPost()
    // As text, and saved: opening a merchant's payments takes this page off the screen.
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    fun pickedMonth() = picked?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
    var months by remember { mutableStateOf(listOf(pickedMonth() ?: YearMonth.now())) }
    var monthIndex by remember { mutableIntStateOf(0) }
    // Each read carries what it was read for: a new title never stands over old figures.
    var read by remember { mutableStateOf<MonthRead<SpendingState>?>(null) }
    // Every month at once; the picked month waits behind it.
    var allMonths by rememberSaveable { mutableStateOf(false) }
    var readAll by remember { mutableStateOf<SpendingState?>(null) }
    var dialog by remember { mutableStateOf<SpendingDialog?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var historyCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var historyRead by remember { mutableStateOf<Pair<String?, SpendingLines.SpendHistory>?>(null) }
    val month = months.getOrElse(monthIndex) { YearMonth.now() }
    val state = if (allMonths) readAll else read.of(month)
    fun show(all: List<YearMonth>, index: Int) {
        months = all
        monthIndex = index
        picked = all.getOrNull(index)?.toString()
    }

    /** null = not read yet; false = the model has no spending at all. */
    var hasCardData by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(model) {
        val withData = coreAnswer { CoreService.query("MONTHS") }
            .mapNotNull { runCatching { YearMonth.parse(it) }.getOrNull() }
        // A later post keeps the month in view.
        val (all, open) = SpendingLines.openMonth(withData, YearMonth.now(), pickedMonth() ?: month.takeIf { hasCardData == true })
        months = all
        monthIndex = open
        hasCardData = withData.isNotEmpty()
    }
    LaunchedEffect(month, allMonths, reloadKey, model) {
        val all = allMonths
        val fresh = coreAnswer {
            readSpending(month.takeUnless { all })
        }
        if (all) readAll = fresh else read = MonthRead(month, fresh)
    }

    LaunchedEffect(historyCategory, reloadKey, model) {
        val category = historyCategory
        historyRead = category to coreAnswer { SpendingLines.parseHistory(CoreService.query("HISTORY;" + (category ?: "ALL"))) }
    }

    val snackbar = LocalSnackbarHost.current
    val saveFailed = stringResource(Res.string.assets_save_failed)
    fun edit(line: String?, deleteIds: List<String> = emptyList()) {
        save {
            val ok = coreOrBusy {
                (line == null || CoreService.sheetUpsert(line)) &&
                    deleteIds.map { CoreService.sheetDeleteEntry(it) }.all { it }
            } ?: return@save
            // A rejected entry keeps the dialog open: closing it would read as saved.
            if (!ok) {
                snackbar?.showSnackbar(saveFailed)
                return@save
            }
            dialog = null
            reloadKey++
            // A budget or a category change moves the month widget's figures.
            homeWidgets?.monthChanged()
        }
    }

    CardColumns(
        modifier = Modifier
            .fillMaxSize()
            .pcVerticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        // Without any card file there is nothing to break down: say what to import.
        if (hasCardData == false) {
            NoSpendingYet(onImport)
            return@CardColumns
        }
        MonthSelector(
            month = month,
            canGoOlder = monthIndex < months.lastIndex,
            canGoNewer = monthIndex > 0,
            onOlder = { show(months, monthIndex + 1) },
            onNewer = { show(months, monthIndex - 1) },
            allMonths = allMonths,
            onAllMonths = { allMonths = it },
        )
        if (state == null) {
            TitledCard(stringResource(Res.string.spending_categories), spacing = 8.dp) { ReadingNote() }
        } else {
            CategoriesCard(
                state,
                onCategoryClick = { category ->
                    dialog = SpendingDialog.Budget(category, state.budgets.lastOrNull { it.category == category })
                },
                onAddBudget = { dialog = SpendingDialog.Budget(null, null) },
                budgets = !allMonths,
            )
        }
        HistoryCard(
            historyRead?.takeIf { it.first == historyCategory }?.second,
            historyCategory,
            onSelect = { historyCategory = it },
            month = month.takeUnless { allMonths },
            onMonth = { tapped ->
                val (all, index) = SpendingLines.showMonth(months, tapped)
                show(all, index)
                allMonths = false
            },
        )
        if (state != null) {
            MerchantsCard(state.merchants, listKey = if (allMonths) null else month, onMerchantClick = { dialog = SpendingDialog.Merchant(it) })
            RecurringCard(state.recurring)
        }
    }

    SpendingDialogs(
        dialog = dialog,
        onDialog = { dialog = it },
        state = state,
        saving = save.saving,
        onEdit = ::edit,
        onPayments = { merchant ->
            scope.launch {
                val ids = coreOrBusy {
                    SpendingLines.parseMerchantRows(CoreService.query(SpendingLines.merchantRowsQuery(merchant)))
                } ?: return@launch
                dialog = null
                onOpenRows(merchant, ids)
            }
        },
    )
}

/** The figures of [month], null = of all months. A core read. */
private fun readSpending(month: YearMonth?): SpendingState {
    val ym = month?.toString() ?: SpendingLines.ALL_MONTHS
    return SpendingState(
        categories = CoreService.query("SPEND;$ym").mapNotNull { SpendingLines.parseCategory(it) },
        // A budget is a limit per month: it says nothing about all of them.
        budgets = if (month == null) emptyList() else CoreService.query("BUDGETS;$ym").mapNotNull { SpendingLines.parseBudget(it) },
        merchants = CoreService.query("MERCHANTS;$ym").mapNotNull { SpendingLines.parseMerchant(it) },
        recurring = CoreService.query("RECURRING").mapNotNull { SpendingLines.parseRecurring(it) },
        merges = CoreService.query("MERGES").mapNotNull { SpendingLines.parseMerge(it) },
        allMerchants = CoreService.query("MERCHANTS;ALL").mapNotNull { SpendingLines.parseMerchant(it)?.merchant },
    )
}

/** Nothing to break down yet: what to import, and how to get it. */
@Composable
private fun NoSpendingYet(onImport: () -> Unit) {
    var guide by remember { mutableStateOf(false) }
    if (guide) ExportGuideSheet(start = ExportSource.Curve, onDismiss = { guide = false })
    EmptyState(
        icon = Res.drawable.ic_spending_24,
        title = stringResource(Res.string.spending_empty_title),
        text = stringResource(Res.string.spending_no_card_data),
        action = stringResource(Res.string.empty_import_card),
        onAction = onImport,
        link = stringResource(Res.string.empty_how_to_get),
        onLink = { guide = true },
    )
}

/** The open [dialog]; its writes go through [onEdit] (a line to store, the entries to delete). */
@Composable
private fun SpendingDialogs(
    dialog: SpendingDialog?,
    onDialog: (SpendingDialog?) -> Unit,
    state: SpendingState?,
    saving: Boolean,
    onEdit: (String?, List<String>) -> Unit,
    onPayments: (merchant: String) -> Unit,
) {
    val budgets = state?.budgets.orEmpty()
    when (val d = dialog) {
        is SpendingDialog.Budget -> BudgetDialog(
            initialCategory = d.category,
            current = d.current,
            onDismiss = { onDialog(null) },
            budgets = budgets,
            saving = saving,
            // A second budget of the category (older versions stored one) goes with the edit.
            onSave = { category, line ->
                val kept = SpendingLines.budgetIdFor(category, budgets)
                onEdit(line, budgets.filter { it.category == category && it.id != kept }.map { SpendingLines.KIND_BUDGET + it.id })
            },
            onRemove = d.current?.let { cur ->
                { onEdit(null, budgets.filter { it.category == cur.category }.map { SpendingLines.KIND_BUDGET + it.id }) }
            },
        )
        is SpendingDialog.Merchant -> CategoryPickerDialog(
            merchant = d.merchant,
            onAutomatic = overrideIds(d.merchant).takeIf { it.isNotEmpty() }?.let { ids ->
                { onEdit(null, ids.map { SpendingLines.KIND_OVERRIDE + it }) }
            },
            merges = state?.merges.orEmpty().filter { it.group == d.merchant.merchant },
            onDismiss = { onDialog(null) },
            onPick = { category ->
                onEdit(SpendingLines.overrideLine(randomId(), d.merchant.merchant, category), emptyList())
            },
            onMerge = { onDialog(SpendingDialog.Merge(d.merchant)) },
            onPayments = { onPayments(d.merchant.merchant) },
            onUndoMerge = { merge -> onEdit(null, listOf(SpendingLines.KIND_MERGE + merge.id)) },
        )
        is SpendingDialog.Merge -> MergePickerDialog(
            merchant = d.merchant.merchant,
            all = state?.allMerchants.orEmpty(),
            onDismiss = { onDialog(null) },
            onPick = { other ->
                onEdit(SpendingLines.mergeLine(randomId(), d.merchant.merchant, other), emptyList())
            },
        )
        null -> Unit
    }
}

/** The sheet entries that file [merchant] under a category of the user's choice. */
@Composable
private fun overrideIds(merchant: SpendingLines.MerchantSpend): List<String> {
    val ids by produceState(emptyList<String>(), merchant) {
        if (merchant.overridden) {
            value = coreAnswer { SpendingLines.parseOverrideIds(CoreService.query(SpendingLines.overridesQuery(merchant.merchant))) }
        }
    }
    return ids
}
