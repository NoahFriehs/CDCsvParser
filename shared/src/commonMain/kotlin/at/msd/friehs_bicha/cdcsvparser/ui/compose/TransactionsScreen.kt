package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.activity_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.activity_range_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.activity_range_last_12_months
import at.msd.friehs_bicha.cdcsvparser.shared.resources.activity_range_last_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.activity_range_last_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.activity_range_this_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.activity_range_this_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.activity_sort
import at.msd.friehs_bicha.cdcsvparser.shared.resources.activity_sort_largest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.activity_sort_newest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.activity_sort_oldest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.activity_sort_smallest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.filter_asset
import at.msd.friehs_bicha.cdcsvparser.shared.resources.filter_clear
import at.msd.friehs_bicha.cdcsvparser.shared.resources.filter_coin_list
import at.msd.friehs_bicha.cdcsvparser.shared.resources.filter_manual
import at.msd.friehs_bicha.cdcsvparser.shared.resources.filter_picked_more
import at.msd.friehs_bicha.cdcsvparser.shared.resources.filter_source
import at.msd.friehs_bicha.cdcsvparser.shared.resources.filter_time
import at.msd.friehs_bicha.cdcsvparser.shared.resources.filter_type
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_custom
import at.msd.friehs_bicha.cdcsvparser.shared.resources.search_clear
import at.msd.friehs_bicha.cdcsvparser.shared.resources.search_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_bitpanda
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_blockpit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_cdc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_exchange
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_flatex
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_kraken
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_mapped
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_other
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_trade_republic
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transactions_no_match
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_transactions
import at.msd.friehs_bicha.cdcsvparser.ui.display.ActivityFilter
import at.msd.friehs_bicha.cdcsvparser.ui.display.ActivityOrder
import at.msd.friehs_bicha.cdcsvparser.ui.display.ActivityRange
import at.msd.friehs_bicha.cdcsvparser.ui.display.ChipOrder
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.RangePreset
import at.msd.friehs_bicha.cdcsvparser.ui.display.RowSource
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScrollToTopOnReselect
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TopTab
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** From this many assets the asset sheet gets a search field. */
private const val ASSET_SHEET_SEARCH_FROM = 10

/** Which filter sheet is open. */
private enum class FilterSheet { ASSET, TYPE, SOURCE, RANGE, CUSTOM_RANGE, ORDER }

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
) {
    var adding by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<FilterSheet?>(null) }
    val options = remember(allRows) { ActivityFilter.options(allRows) }
    // The most valuable holding first; the sheet lists every asset that occurs.
    val assets = remember(options, holdingValues) { ChipOrder.order(options.assets, holdingValues, Int.MAX_VALUE) }
    val fundNames by produceState(emptyMap<String, String>(), allRows) {
        value = withContext(Dispatchers.Default) { Securities.fundNames(Core.walletsFeed.value.orEmpty()) }
    }
    val listState = rememberLazyListState()
    // A new search or filter starts at its newest match. The matching rows arrive later (and may
    // follow a price publish), so the list is held at the top until the user drags it.
    var holdTop by remember { mutableStateOf(false) }
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) holdTop = false }
    LaunchedEffect(rows, holdTop) { if (holdTop) listState.scrollToItem(0) }
    fun search(text: String) {
        holdTop = true
        onSearchChanged(text)
    }
    fun applyFilter(next: ActivityFilter) {
        holdTop = true
        onFilterChanged(next)
    }
    val kindLabels = options.kinds.associateWith { stringResource(it) }
    val sourceLabels = options.sources.associateWith { stringResource(it.labelRes) }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(Res.string.activity_add)) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            SearchField(filter.query, ::search)
            // One row of dropdown chips; each opens a multi-select sheet.
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DropdownChip(
                    label = filter.range?.let { rangeLabel(it) } ?: stringResource(Res.string.filter_time),
                    selected = filter.range != null,
                    onClick = { sheet = FilterSheet.RANGE },
                )
                DropdownChip(
                    label = chipLabel(stringResource(Res.string.filter_asset), assets.filter { it in filter.assets }.map { Securities.label(it, fundNames) }),
                    selected = filter.assets.isNotEmpty(),
                    onClick = { sheet = FilterSheet.ASSET },
                )
                DropdownChip(
                    label = chipLabel(
                        stringResource(Res.string.filter_type),
                        options.kinds.filter { it in filter.kinds }.map { kindLabels.getValue(it) },
                    ),
                    selected = filter.kinds.isNotEmpty(),
                    onClick = { sheet = FilterSheet.TYPE },
                )
                if (options.sources.size > 1) {
                    DropdownChip(
                        label = chipLabel(
                            stringResource(Res.string.filter_source),
                            options.sources.filter { it in filter.sources }.map { sourceLabels.getValue(it) },
                        ),
                        selected = filter.sources.isNotEmpty(),
                        onClick = { sheet = FilterSheet.SOURCE },
                    )
                }
                if (RowSource.MANUAL in options.sources) {
                    FilterChip(
                        selected = filter.manualOnly,
                        onClick = { applyFilter(filter.copy(manualOnly = !filter.manualOnly)) },
                        label = { Text(stringResource(Res.string.filter_manual)) },
                        modifier = Modifier.a11yTarget(),
                    )
                }
                DropdownChip(
                    label = stringResource(filter.order.labelRes),
                    selected = filter.order != ActivityOrder.NEWEST,
                    onClick = { sheet = FilterSheet.ORDER },
                )
            }
            if (filter.active || filter.query.isNotBlank()) {
                Text(
                    pluralStringResource(Res.plurals.wallet_transactions, rows.size, rows.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            ScrollToTopOnReselect(TopTab.ACTIVITY, listState)
            // A filter scrolled out of the chip row must not look like missing data.
            if (rows.isEmpty() && allRows.isNotEmpty()) {
                Box(Modifier.padding(horizontal = 16.dp)) { SectionEmpty(stringResource(Res.string.transactions_no_match)) }
                TextButton(
                    onClick = {
                        search("")
                        applyFilter(ActivityFilter(order = filter.order))
                    },
                    modifier = Modifier.padding(horizontal = 4.dp).a11yTarget(),
                ) { Text(stringResource(Res.string.filter_clear)) }
            }
            TransactionList(
                rows = rows,
                onRowClick = onRowClick,
                bottomRoom = 88.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                state = listState,
                byMonth = filter.order.byDate,
            )
        }
    }

    when (sheet) {
        FilterSheet.ASSET -> FilterSheetContent(
            title = stringResource(Res.string.filter_asset),
            options = assets.map { it to Securities.listLabel(it, fundNames) },
            selected = filter.assets,
            searchable = assets.size >= ASSET_SHEET_SEARCH_FROM,
            onChange = { applyFilter(filter.copy(assets = it)) },
            onDismiss = { sheet = null },
        )
        FilterSheet.TYPE -> FilterSheetContent(
            title = stringResource(Res.string.filter_type),
            options = options.kinds.map { it to kindLabels.getValue(it) },
            selected = filter.kinds,
            onChange = { applyFilter(filter.copy(kinds = it)) },
            onDismiss = { sheet = null },
        )
        FilterSheet.SOURCE -> FilterSheetContent(
            title = stringResource(Res.string.filter_source),
            options = options.sources.map { it to sourceLabels.getValue(it) },
            selected = filter.sources,
            onChange = { applyFilter(filter.copy(sources = it)) },
            onDismiss = { sheet = null },
        )
        FilterSheet.RANGE -> ChoiceSheet(
            title = stringResource(Res.string.filter_time),
            options = listOf<RangePreset?>(null).plus(RangePreset.entries).map { it to stringResource(it.labelRes) },
            selected = filter.range?.preset,
            onPick = { preset ->
                if (preset == RangePreset.CUSTOM) {
                    sheet = FilterSheet.CUSTOM_RANGE
                } else {
                    applyFilter(filter.copy(range = preset?.let { ActivityRange.of(it, LocalDate.now()) }))
                    sheet = null
                }
            },
            onDismiss = { sheet = null },
        )
        FilterSheet.CUSTOM_RANGE -> {
            val today = remember { LocalDate.now() }
            ChartRangeDialog(
                today = today,
                minDate = remember(allRows) { allRows.mapNotNull { it.day }.minOrNull()?.coerceAtMost(today) ?: today },
                initial = filter.range?.takeIf { it.preset == RangePreset.CUSTOM }?.let { it.from to it.to },
                onDismiss = { sheet = null },
                onApply = { (from, to) ->
                    applyFilter(filter.copy(range = ActivityRange.custom(from, to)))
                    sheet = null
                },
            )
        }
        FilterSheet.ORDER -> ChoiceSheet(
            title = stringResource(Res.string.activity_sort),
            options = ActivityOrder.entries.map { it to stringResource(it.labelRes) },
            selected = filter.order,
            onPick = {
                applyFilter(filter.copy(order = it))
                sheet = null
            },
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
    else -> stringResource(Res.string.filter_picked_more, picked.first(), picked.size - 1)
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
                Text(stringResource(Res.string.filter_clear))
            }
        }
        if (searchable) SearchField(query, { query = it }, hint = Res.string.filter_coin_list)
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

/** A single-choice sheet: a pick applies at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <K> ChoiceSheet(
    title: String,
    options: List<Pair<K, String>>,
    selected: K,
    onPick: (K) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
        LazyColumn(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            items(options.size) { i ->
                val (key, label) = options[i]
                ListItem(
                    headlineContent = { Text(label) },
                    leadingContent = { RadioButton(selected = key == selected, onClick = null) },
                    modifier = Modifier.selectable(selected = key == selected, role = Role.RadioButton, onClick = { onPick(key) }),
                )
            }
        }
    }
}

@Composable
private fun rangeLabel(range: ActivityRange): String =
    if (range.preset == RangePreset.CUSTOM) "${DateFormats.shortDay(range.from)} – ${DateFormats.shortDay(range.to)}"
    else stringResource(range.preset.labelRes)

private val RangePreset?.labelRes: StringResource
    get() = when (this) {
        null -> Res.string.activity_range_all
        RangePreset.THIS_MONTH -> Res.string.activity_range_this_month
        RangePreset.LAST_MONTH -> Res.string.activity_range_last_month
        RangePreset.THIS_YEAR -> Res.string.activity_range_this_year
        RangePreset.LAST_YEAR -> Res.string.activity_range_last_year
        RangePreset.LAST_12_MONTHS -> Res.string.activity_range_last_12_months
        RangePreset.CUSTOM -> Res.string.range_custom
    }

private val ActivityOrder.labelRes: StringResource
    get() = when (this) {
        ActivityOrder.NEWEST -> Res.string.activity_sort_newest
        ActivityOrder.OLDEST -> Res.string.activity_sort_oldest
        ActivityOrder.LARGEST -> Res.string.activity_sort_largest
        ActivityOrder.SMALLEST -> Res.string.activity_sort_smallest
    }

/** A rounded search field (the M3 search-bar look) with a clear button. */
@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, hint: StringResource = Res.string.search_hint) {
    TextField(
        value = value,
        onValueChange = onChange,
        placeholder = { Text(stringResource(hint)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { onChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.search_clear))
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

internal val RowSource.labelRes: StringResource
    get() = when (this) {
        RowSource.CDC -> Res.string.source_cdc
        RowSource.BLOCKPIT -> Res.string.source_blockpit
        RowSource.EXCHANGE -> Res.string.source_exchange
        RowSource.CARD -> Res.string.source_card
        RowSource.BANK -> Res.string.source_bank
        RowSource.KRAKEN -> Res.string.source_kraken
        RowSource.BITPANDA -> Res.string.source_bitpanda
        RowSource.TRADE_REPUBLIC -> Res.string.source_trade_republic
        RowSource.FLATEX -> Res.string.source_flatex
        RowSource.MAPPED -> Res.string.source_mapped
        RowSource.MANUAL -> Res.string.filter_manual
        RowSource.OTHER -> Res.string.source_other
    }
