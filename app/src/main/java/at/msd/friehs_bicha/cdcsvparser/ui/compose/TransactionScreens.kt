package at.msd.friehs_bicha.cdcsvparser.ui.compose

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.ui.display.ChipOrder
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionIcon
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScrollToTopOnReselect
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TopTab

/**
 * Transactions screens (Compose): the all-transactions list with the
 * search field, the currency chips (single-select) and the type chips
 * (multi-select), plus the transaction detail. All filtering logic stays in
 * TransactionsViewModel; this file only renders and forwards input.
 */

// region list

/** Grouped item model, same semantics as the old adapter (month headers + rows). */
sealed interface TransactionListItem {
    data class MonthHeader(val month: String) : TransactionListItem
    data class RowItem(val row: TransactionRow) : TransactionListItem
}

/** Groups the flat (date-descending) rows under their month headers. */
fun groupTransactionItems(rows: List<TransactionRow>): List<TransactionListItem> {
    val grouped = ArrayList<TransactionListItem>(rows.size)
    var lastMonth: String? = null
    for (row in rows) {
        if (row.monthKey != lastMonth) {
            grouped.add(TransactionListItem.MonthHeader(row.monthKey))
            lastMonth = row.monthKey
        }
        grouped.add(TransactionListItem.RowItem(row))
    }
    return grouped
}

@Composable
fun TransactionList(
    rows: List<TransactionRow>,
    onRowClick: (id: Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Items above the rows that scroll away with them (a screen's summary). */
    header: (LazyListScope.() -> Unit)? = null,
    state: LazyListState = rememberLazyListState(),
) {
    val items = remember(rows) { groupTransactionItems(rows) }
    // MOD 2.6: rows stagger in during the initial settle only.
    val settleStartedAt = rememberListSettleStart()
    LazyColumn(
        modifier = modifier,
        state = state,
    ) {
        header?.invoke(this)
        // Month headers stick to the top while their rows scroll under them.
        items.forEachIndexed { index, item ->
            when (item) {
                is TransactionListItem.MonthHeader -> stickyHeader(key = "m:$index", contentType = "month") {
                    MonthHeaderRow(item.month)
                }
                is TransactionListItem.RowItem -> item(key = item.row.id, contentType = "row") {
                    StaggeredListAppear(index, settleStartedAt) {
                        TransactionRowView(item.row) { onRowClick(item.row.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthHeaderRow(month: String) {
    // Opaque: rows scroll under the stuck header.
    Text(
        text = month,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
    )
}

@Composable
private fun TransactionRowView(row: TransactionRow, onClick: () -> Unit) {
    val context = LocalContext.current
    // One a11y node per row: the type icon, texts and amounts merge into a
    // single clean description (description + date + native amount).
    val rowA11y = stringResource(
        R.string.a11y_transaction_row,
        row.description.ifEmpty { row.fallbackDescription(context) },
        row.date,
        row.nativeAmount,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = rowA11y },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The asset's symbol, tinted by the transaction kind.
            AssetAvatar(
                symbol = row.currency,
                tint = when (row.icon) {
                    TransactionIcon.CREDIT -> MaterialTheme.colorScheme.primary
                    TransactionIcon.DEBIT -> MaterialTheme.colorScheme.error
                    TransactionIcon.PURCHASE -> MaterialTheme.colorScheme.secondary
                    TransactionIcon.OTHER -> MaterialTheme.colorScheme.tertiary
                },
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 12.dp),
            ) {
                Text(
                    text = row.description.ifEmpty { row.fallbackDescription(context) },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = row.date,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = row.nativeAmount,
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = when {
                        row.nativeSigned > 0 ->
                            Color(ContextCompat.getColor(context, R.color.trend_positive))
                        row.nativeSigned < 0 ->
                            Color(ContextCompat.getColor(context, R.color.trend_negative))
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
                Text(
                    text = row.assetAmount,
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(start = 64.dp, top = 10.dp),
        )
    }
}

// the visible fallback labels used to be hardcoded
// English literals (a de device showed "Credit"/"Debit"/...).
private fun TransactionRow.fallbackDescription(context: Context): String = when (icon) {
    TransactionIcon.CREDIT -> context.getString(R.string.transaction_type_credit)
    TransactionIcon.DEBIT -> context.getString(R.string.transaction_type_debit)
    TransactionIcon.PURCHASE -> context.getString(R.string.transaction_type_purchase)
    TransactionIcon.OTHER -> context.getString(R.string.transaction_type_generic)
}

// endregion

// region all-transactions screen

private const val TRANSACTIONS_MAX_CHIPS = 12

@Composable
fun TransactionsScreen(
    rows: List<TransactionRow>,
    holdingValues: Map<String, Double>,
    onRowClick: (id: Int) -> Unit,
    onSearchChanged: (String) -> Unit,
    onAssetFilterChanged: (String?) -> Unit,
    onTypeFilterChanged: (Set<TransactionIcon>) -> Unit,
    /** The figure another screen opened here (its rows only); null = none. */
    drillLabel: String? = null,
    onDrillCleared: () -> Unit = {},
) {
    var search by remember { mutableStateOf("") }
    var selectedAsset by remember { mutableStateOf<String?>(null) }
    var selectedTypes by remember { mutableStateOf<Set<TransactionIcon>>(emptySet()) }
    var adding by remember { mutableStateOf(false) }

    // The chip options come from whatever is currently visible, most
    // valuable holding first; anything beyond the top N is still
    // reachable via search.
    val currencies = remember(rows, holdingValues) {
        ChipOrder.order(rows.map { it.currency }, holdingValues, TRANSACTIONS_MAX_CHIPS)
    }

    TransactionScreen(
        search = search,
        onSearch = { search = it; onSearchChanged(it) },
        assetOptions = currencies,
        selectedAsset = selectedAsset,
        onAssetSelected = { currency ->
            // Re-tapping the active chip clears the filter (old ChipGroup behavior).
            val next = if (currency == selectedAsset) null else currency
            selectedAsset = next
            onAssetFilterChanged(next)
        },
        typeOptions = listOf(
            TransactionIcon.CREDIT to stringResource(R.string.type_income),
            TransactionIcon.DEBIT to stringResource(R.string.type_debit),
            TransactionIcon.PURCHASE to stringResource(R.string.type_purchase),
            TransactionIcon.OTHER to stringResource(R.string.type_other),
        ),
        selectedTypes = selectedTypes,
        onTypeToggled = { type ->
            selectedTypes =
                if (type in selectedTypes) selectedTypes - type else selectedTypes + type
            onTypeFilterChanged(selectedTypes)
        },
        rows = rows,
        onRowClick = onRowClick,
        drillLabel = drillLabel,
        onDrillCleared = onDrillCleared,
        onAddClick = { adding = true },
    )
    if (adding) ManualAddDialog(onDone = { adding = false })
}

/**
 * The transactions UI body. Search/chip state is owned by the caller so it
 * can be pushed into (or read from) a ViewModel, e.g. the wallet detail
 * screen which filters the same rows differently.
 */
@Composable
fun TransactionScreen(
    search: String,
    onSearch: (String) -> Unit,
    assetOptions: List<String>,
    selectedAsset: String?,
    onAssetSelected: (String?) -> Unit,
    typeOptions: List<Pair<TransactionIcon, String>>,
    selectedTypes: Set<TransactionIcon>,
    onTypeToggled: (TransactionIcon) -> Unit,
    rows: List<TransactionRow>,
    onRowClick: (id: Int) -> Unit,
    showSearch: Boolean = true,
    drillLabel: String? = null,
    onDrillCleared: () -> Unit = {},
    /** Adds a manual transaction; null = no add button. */
    onAddClick: (() -> Unit)? = null,
) {
    Scaffold(
        floatingActionButton = {
            if (onAddClick != null) {
                ExtendedFloatingActionButton(
                    onClick = onAddClick,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.activity_add)) },
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (showSearch) {
                TextField(
                    value = search,
                    onValueChange = onSearch,
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp),
                )
            }

            if (drillLabel != null) {
                InputChip(
                    selected = true,
                    onClick = onDrillCleared,
                    label = { Text(drillLabel) },
                    trailingIcon = {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.drill_clear),
                            modifier = Modifier.size(InputChipDefaults.IconSize),
                        )
                    },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).a11yTarget(),
                )
            }

            // Asset chips: single-select, the explicit "All" clears the filter.
            if (assetOptions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = selectedAsset == null,
                        onClick = { onAssetSelected(null) },
                        label = { Text(stringResource(R.string.filter_all)) },
                        modifier = Modifier.a11yTarget(),
                    )
                    assetOptions.forEach { currency ->
                        FilterChip(
                            selected = selectedAsset == currency,
                            onClick = { onAssetSelected(currency) },
                            label = { Text(currency) },
                            modifier = Modifier.a11yTarget(),
                        )
                    }
                }
            }

            // Type chips: multi-select.
            if (typeOptions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    typeOptions.forEach { (type, label) ->
                        FilterChip(
                            selected = type in selectedTypes,
                            onClick = { onTypeToggled(type) },
                            label = { Text(label) },
                            modifier = Modifier.a11yTarget(),
                        )
                    }
                }
            }

            val listState = rememberLazyListState()
            ScrollToTopOnReselect(TopTab.ACTIVITY, listState)
            TransactionList(
                rows = rows,
                onRowClick = onRowClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                state = listState,
            )
        }
    }
}

// endregion

// region detail screen

/**
 * Transaction detail (argument: transactionID, resolved by the destination).
 * All the "show only if present" rules mirror the old screen.
 */
@Composable
fun TransactionDetailScreen(
    type: String,
    date: String,
    description: String,
    amount: String,
    toAmount: String?,
    txHash: String?,
) {
    // Overview -> drill-down: the header springs in with the spatial
    // reveal (static under reduce motion).
    SpatialReveal {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Explicit scheme roles: this screen has no Scaffold/Surface,
            // and M3's MaterialTheme does NOT provide LocalContentColor, so
            // bare Text defaults to the platform black (unreadable in dark
            // mode).
            Text(text = type, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(text = date, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            if (description.isNotEmpty()) {
                Text(text = description, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.amount), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(amount, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            if (toAmount != null) {
                Text(
                    stringResource(R.string.to_amount),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(toAmount, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            }
            if (!txHash.isNullOrBlank()) {
                Text(
                    stringResource(R.string.transaction_hash),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    txHash,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// endregion
