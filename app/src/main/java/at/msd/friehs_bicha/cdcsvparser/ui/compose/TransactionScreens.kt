package at.msd.friehs_bicha.cdcsvparser.ui.compose

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.ui.display.ActivityFilter
import at.msd.friehs_bicha.cdcsvparser.ui.display.ChipOrder
import at.msd.friehs_bicha.cdcsvparser.ui.display.OTHER_KIND
import at.msd.friehs_bicha.cdcsvparser.ui.display.RowSource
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
            .padding(start = ROW_INSET, end = ROW_INSET, top = 14.dp, bottom = 8.dp),
    )
}

@Composable
private fun TransactionRowView(row: TransactionRow, onClick: () -> Unit) {
    val context = LocalContext.current
    // One a11y node per row: the type icon, texts and amounts merge into a
    // single clean description (description + date + native amount).
    // The kind leads (what happened); the export's description and the time follow.
    val description = row.description.ifEmpty { row.fallbackDescription(context) }
    val kind = row.kindLabel?.let { stringResource(it) }
    val title = kind ?: description
    val subtitle = if (kind != null && row.description.isNotEmpty()) "${row.description} · ${row.date}" else row.date
    val rowA11y = (kind?.let { "$it, " } ?: "") + stringResource(
        R.string.a11y_transaction_row,
        description,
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
                .padding(horizontal = ROW_INSET),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The asset's own colour (the same as in the wallet list); the title names the kind.
            AssetAvatar(symbol = row.currency)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 12.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // The moved amount leads (what changed hands); its EUR value
            // follows. A cash row's amount is its value: shown once.
            val mainSigned = if (row.isCash) row.nativeSigned else row.tokenSigned
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (row.isCash) row.nativeAmount else row.assetAmount,
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = when {
                        mainSigned > 0 ->
                            Color(ContextCompat.getColor(context, R.color.trend_positive))
                        mainSigned < 0 ->
                            Color(ContextCompat.getColor(context, R.color.trend_negative))
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
                if (!row.isCash) {
                    Text(
                        text = row.nativeAmount,
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(start = ROW_INSET + 52.dp, end = ROW_INSET, top = 10.dp),
        )
    }
}

/** The rows' side inset: the same as the Holdings list (its 16 dp list padding + 12 dp row padding). */
private val ROW_INSET = 28.dp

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

/** From this many assets the asset sheet gets a search field. */
private const val ASSET_SHEET_SEARCH_FROM = 10

/** Which filter sheet is open. */
private enum class FilterSheet { ASSET, TYPE, SOURCE }

@Composable
fun TransactionsScreen(
    /** The rows the filter lets through. */
    rows: List<TransactionRow>,
    /** Every row (the sheets list what occurs). */
    allRows: List<TransactionRow>,
    holdingValues: Map<String, Double>,
    filter: ActivityFilter,
    onRowClick: (id: Int) -> Unit,
    onSearchChanged: (String) -> Unit,
    onFilterChanged: (ActivityFilter) -> Unit,
    /** The figure another screen opened here (its rows only); null = none. */
    drillLabel: String? = null,
    onDrillCleared: () -> Unit = {},
) {
    var adding by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<FilterSheet?>(null) }
    val options = remember(allRows) { ActivityFilter.options(allRows) }
    // The most valuable holding first; the sheet lists every asset that occurs.
    val assets = remember(options, holdingValues) { ChipOrder.order(options.assets, holdingValues, Int.MAX_VALUE) }
    val kindLabels = options.kinds.associateWith { stringResource(if (it == OTHER_KIND) R.string.type_other else it) }
    val sourceLabels = options.sources.associateWith { stringResource(it.labelRes) }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.activity_add)) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            SearchField(filter.query, onSearchChanged)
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
            // One row of dropdown chips; each opens a multi-select sheet.
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DropdownChip(
                    label = chipLabel(stringResource(R.string.filter_asset), assets.filter { it in filter.assets }),
                    selected = filter.assets.isNotEmpty(),
                    onClick = { sheet = FilterSheet.ASSET },
                )
                DropdownChip(
                    label = chipLabel(
                        stringResource(R.string.filter_type),
                        options.kinds.filter { it in filter.kinds }.map { kindLabels.getValue(it) },
                    ),
                    selected = filter.kinds.isNotEmpty(),
                    onClick = { sheet = FilterSheet.TYPE },
                )
                if (options.sources.size > 1) {
                    DropdownChip(
                        label = chipLabel(
                            stringResource(R.string.filter_source),
                            options.sources.filter { it in filter.sources }.map { sourceLabels.getValue(it) },
                        ),
                        selected = filter.sources.isNotEmpty(),
                        onClick = { sheet = FilterSheet.SOURCE },
                    )
                }
                if (RowSource.MANUAL in options.sources) {
                    FilterChip(
                        selected = filter.manualOnly,
                        onClick = { onFilterChanged(filter.copy(manualOnly = !filter.manualOnly)) },
                        label = { Text(stringResource(R.string.filter_manual)) },
                        modifier = Modifier.a11yTarget(),
                    )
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

    when (sheet) {
        FilterSheet.ASSET -> FilterSheetContent(
            title = stringResource(R.string.filter_asset),
            options = assets.map { it to it },
            selected = filter.assets,
            searchable = assets.size >= ASSET_SHEET_SEARCH_FROM,
            onChange = { onFilterChanged(filter.copy(assets = it)) },
            onDismiss = { sheet = null },
        )
        FilterSheet.TYPE -> FilterSheetContent(
            title = stringResource(R.string.filter_type),
            options = options.kinds.map { it to kindLabels.getValue(it) },
            selected = filter.kinds,
            onChange = { onFilterChanged(filter.copy(kinds = it)) },
            onDismiss = { sheet = null },
        )
        FilterSheet.SOURCE -> FilterSheetContent(
            title = stringResource(R.string.filter_source),
            options = options.sources.map { it to sourceLabels.getValue(it) },
            selected = filter.sources,
            onChange = { onFilterChanged(filter.copy(sources = it)) },
            onDismiss = { sheet = null },
        )
        null -> Unit
    }
    if (adding) ManualAddDialog(onDone = { adding = false })
}

/** A chip's text: its name when nothing is picked, else the pick ("ETH", "ETH +1"). */
@Composable
private fun chipLabel(name: String, picked: List<String>): String = when (picked.size) {
    0 -> name
    1 -> picked.first()
    else -> stringResource(R.string.filter_picked_more, picked.first(), picked.size - 1)
}

@Composable
private fun DropdownChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        trailingIcon = {
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
        },
        modifier = Modifier.a11yTarget(),
    )
}

/** A multi-select sheet: a checkbox per option, "Clear" at the top. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <K> FilterSheetContent(
    title: String,
    options: List<Pair<K, String>>,
    selected: Set<K>,
    onChange: (Set<K>) -> Unit,
    onDismiss: () -> Unit,
    searchable: Boolean = false,
) {
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { onChange(emptySet()) }, enabled = selected.isNotEmpty()) {
                Text(stringResource(R.string.filter_clear))
            }
        }
        if (searchable) SearchField(query, { query = it }, hint = R.string.filter_coin_list)
        val shown = options.filter { query.isBlank() || it.second.contains(query.trim(), ignoreCase = true) }
        LazyColumn(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            items(shown.size) { i ->
                val (key, label) = shown[i]
                val checked = key in selected
                ListItem(
                    headlineContent = { Text(label) },
                    leadingContent = { Checkbox(checked = checked, onCheckedChange = null) },
                    modifier = Modifier.toggleable(
                        value = checked,
                        role = Role.Checkbox,
                        onValueChange = { onChange(if (checked) selected - key else selected + key) },
                    ),
                )
            }
        }
    }
}

/** A rounded search field (the M3 search-bar look) with a clear button. */
@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, hint: Int = R.string.search_hint) {
    TextField(
        value = value,
        onValueChange = onChange,
        placeholder = { Text(stringResource(hint)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { onChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.search_clear))
                }
            }
        } else {
            null
        },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
}

private val RowSource.labelRes: Int
    get() = when (this) {
        RowSource.CDC -> R.string.source_cdc
        RowSource.BLOCKPIT -> R.string.source_blockpit
        RowSource.EXCHANGE -> R.string.source_exchange
        RowSource.CARD -> R.string.source_card
        RowSource.KRAKEN -> R.string.source_kraken
        RowSource.TRADE_REPUBLIC -> R.string.source_trade_republic
        RowSource.FLATEX -> R.string.source_flatex
        RowSource.MAPPED -> R.string.source_mapped
        RowSource.MANUAL -> R.string.filter_manual
    }

// endregion

// region detail screen

/**
 * One transaction: a header (avatar, kind, the signed amount) and the facts
 * as label / value lines. A fact that is not known is left out, never
 * shown as 0.
 */
@Composable
fun TransactionDetailScreen(
    type: String,
    date: String,
    description: String,
    amount: String,
    toAmount: String?,
    txHash: String?,
    /** The asset symbol (the avatar). */
    currency: String = "",
    /** The EUR value from the export; null = none. */
    valueEur: String? = null,
    /** A manual row: opens the manual transactions to edit it; null = not manual. */
    onEditManual: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val copied = stringResource(R.string.tx_hash_copied)
    // Overview -> drill-down: the header springs in with the spatial
    // reveal (static under reduce motion).
    SpatialReveal {
        // Explicit scheme roles: this screen has no Scaffold/Surface, and
        // M3's MaterialTheme does NOT provide LocalContentColor, so bare
        // Text defaults to the platform black (unreadable in dark mode).
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AssetAvatar(symbol = currency)
                Column(modifier = Modifier.padding(start = 16.dp)) {
                    Text(type, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(amount, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Spacer(Modifier.height(8.dp))
            DetailLine(stringResource(R.string.tx_value_eur), valueEur)
            DetailLine(stringResource(R.string.tx_date), date.ifEmpty { null })
            DetailLine(stringResource(R.string.tx_description), description.ifEmpty { null })
            DetailLine(stringResource(R.string.to_amount), toAmount)
            if (!txHash.isNullOrBlank()) {
                DetailLine(
                    label = stringResource(R.string.transaction_hash),
                    value = txHash,
                    trailing = {
                        IconButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("hash", txHash))
                                Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                            },
                        ) {
                            Icon(painterResource(R.drawable.ic_copy_24), contentDescription = stringResource(R.string.tx_hash_copy))
                        }
                    },
                )
            }
            if (onEditManual != null) {
                OutlinedButton(
                    onClick = onEditManual,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp).a11yTarget(),
                ) {
                    Text(stringResource(R.string.tx_edit_manual))
                }
            }
        }
    }
}

/** A label over its value; nothing for an unknown value. */
@Composable
private fun DetailLine(label: String, value: String?, trailing: (@Composable () -> Unit)? = null) {
    if (value == null) return
    ListItem(
        overlineContent = { Text(label) },
        headlineContent = { Text(value, maxLines = 4, overflow = TextOverflow.Ellipsis) },
        trailingContent = trailing,
    )
}

// endregion
