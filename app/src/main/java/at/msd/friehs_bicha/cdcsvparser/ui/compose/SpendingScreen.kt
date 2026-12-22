package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.empty_how_to_get
import at.msd.friehs_bicha.cdcsvparser.shared.resources.empty_import_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_empty_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_no_card_data
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportSource
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.widget.MonthWidgetStore
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth
import org.jetbrains.compose.resources.stringResource

/** Everything one month of the screen shows, read from the core in one go. */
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
    /** null = not read yet; false = the model has no spending at all. */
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
    val saveFailed = stringResource(Res.string.assets_save_failed)
    val appContext = LocalContext.current.applicationContext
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
            // A budget or a category change moves the month widget's figures.
            MonthWidgetStore.refreshSoon(appContext)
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
                title = stringResource(Res.string.spending_empty_title),
                text = stringResource(Res.string.spending_no_card_data),
                action = stringResource(Res.string.empty_import_card),
                onAction = onImport,
                link = stringResource(Res.string.empty_how_to_get),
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
