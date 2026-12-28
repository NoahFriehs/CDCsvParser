package at.msd.friehs_bicha.cdcsvparser.ui.compose.spending

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_delete
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_budget_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_budget_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_budget_limit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_budget_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_category_automatic
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_merge_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_merge_includes
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_merge_none
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_merge_search
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_merge_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_merge_undo
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_merge_with
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_pick_category
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_show_payments
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import at.msd.friehs_bicha.cdcsvparser.util.randomId
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun BudgetDialog(
    initialCategory: String?,
    current: SpendingLines.BudgetStatus?,
    /** The month's budgets: a category that has one changes that one. */
    budgets: List<SpendingLines.BudgetStatus>,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (category: String, line: String) -> Unit,
    onRemove: (() -> Unit)?,
) {
    val newId = remember { randomId() }
    var category by remember { mutableStateOf(initialCategory) }
    var limit by remember { mutableStateOf(current?.limitEur?.let { TypedNumber.editText(it) } ?: "") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(Res.string.spending_budget_title)) },
        text = {
            Column(modifier = Modifier.pcVerticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (initialCategory == null) {
                    CategoryChips(category) { category = it; invalid = false }
                } else {
                    Text(stringResource(categoryLabelRes(initialCategory)), style = MaterialTheme.typography.titleSmall)
                }
                TextField(
                    value = limit,
                    onValueChange = { limit = it; invalid = false },
                    label = { Text(stringResource(Res.string.spending_budget_limit)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(Res.string.spending_budget_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (invalid) {
                    Text(
                        stringResource(Res.string.spending_budget_invalid),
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
                    val line = c?.let { SpendingLines.budgetLine(SpendingLines.budgetIdFor(it, budgets) ?: newId, it, limit) }
                    if (line == null) invalid = true else onSave(c, line)
                },
                enabled = !saving,
                modifier = Modifier.a11yTarget(),
            ) { Text(stringResource(Res.string.assets_save)) }
        },
        dismissButton = {
            Row {
                if (onRemove != null) {
                    TextButton(onClick = onRemove, enabled = !saving, modifier = Modifier.a11yTarget()) {
                        Text(stringResource(Res.string.assets_delete))
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        },
    )
}

@Composable
internal fun CategoryPickerDialog(
    merchant: SpendingLines.MerchantSpend,
    merges: List<SpendingLines.Merge>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    /** Drops the user's own category; null = there is none to drop. */
    onAutomatic: (() -> Unit)?,
    onMerge: () -> Unit,
    /** Shows the merchant's payments, all months. */
    onPayments: () -> Unit,
    onUndoMerge: (SpendingLines.Merge) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(merchant.merchant) },
        text = {
            Column(
                modifier = Modifier.pcVerticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = onPayments, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.spending_show_payments))
                }
                Text(stringResource(Res.string.spending_pick_category), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                if (onAutomatic != null) {
                    Text(
                        text = stringResource(Res.string.spending_category_automatic),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onAutomatic).padding(vertical = 8.dp),
                    )
                }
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
                            stringResource(Res.string.spending_merge_includes, merge.from),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onUndoMerge(merge) }, modifier = Modifier.a11yTarget()) {
                            Text(stringResource(Res.string.spending_merge_undo))
                        }
                    }
                }
                TextButton(onClick = onMerge, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.spending_merge_with))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}

@Composable
internal fun MergePickerDialog(
    merchant: String,
    all: List<String>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var search by remember { mutableStateOf("") }
    val candidates = remember(merchant, all, search) { SpendingLines.mergeCandidates(merchant, all, search) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.spending_merge_title, merchant)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(Res.string.spending_merge_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text(stringResource(Res.string.spending_merge_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (candidates.isEmpty()) {
                    Text(
                        stringResource(Res.string.spending_merge_none),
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
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}
