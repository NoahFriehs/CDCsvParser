package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.ui.display.ActivityFilter
import at.msd.friehs_bicha.cdcsvparser.ui.display.ChipOrder
import at.msd.friehs_bicha.cdcsvparser.ui.display.OTHER_KIND
import at.msd.friehs_bicha.cdcsvparser.ui.display.RowSource
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScrollToTopOnReselect
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TopTab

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

internal val RowSource.labelRes: Int
    get() = when (this) {
        RowSource.CDC -> R.string.source_cdc
        RowSource.BLOCKPIT -> R.string.source_blockpit
        RowSource.EXCHANGE -> R.string.source_exchange
        RowSource.CARD -> R.string.source_card
        RowSource.BANK -> R.string.source_bank
        RowSource.KRAKEN -> R.string.source_kraken
        RowSource.TRADE_REPUBLIC -> R.string.source_trade_republic
        RowSource.FLATEX -> R.string.source_flatex
        RowSource.MAPPED -> R.string.source_mapped
        RowSource.MANUAL -> R.string.filter_manual
        RowSource.OTHER -> R.string.source_other
    }
