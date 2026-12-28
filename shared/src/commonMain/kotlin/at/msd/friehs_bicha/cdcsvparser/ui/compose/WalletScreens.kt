package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.allocation_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.allocation_without_negative
import at.msd.friehs_bicha.cdcsvparser.shared.resources.filter_clear
import at.msd.friehs_bicha.cdcsvparser.shared.resources.filter_coin_list
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sort_amount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sort_amount_asset
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sort_asc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sort_desc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sort_percent
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sort_transactions
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_baseline_price
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_estimated_price
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_no_match
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_only_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_open_spending
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_show_outside
import at.msd.friehs_bicha.cdcsvparser.ui.display.APPROX_PREFIX
import at.msd.friehs_bicha.cdcsvparser.ui.display.PartSummary
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScrollToTopOnReselect
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TopTab
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import org.jetbrains.compose.resources.stringResource

/** From this many positions in a part the search field stands open. */
private const val SEARCH_FIELD_MIN_ROWS = 8

@Composable
fun WalletViewScreen(
    rows: List<WalletRow>,
    allRows: List<WalletRow>,
    summaries: List<PartSummary>,
    part: WalletPart,
    onPartChanged: (WalletPart) -> Unit,
    hasOutside: Boolean,
    outsideShown: Boolean,
    onOutsideShown: (Boolean) -> Unit,
    sortKey: Int,
    sortDirection: Int,
    onWalletClick: (walletId: Int) -> Unit,
    /** The search field's text; the caller keeps it with the filtered [rows]. */
    search: String,
    onSearchChanged: (String) -> Unit,
    onSortKeySelected: (Int) -> Unit,
    onSortDirectionSelected: (Int) -> Unit,
    onOpenSpending: () -> Unit = {},
    /** Above everything else in the list (the choice between assets and depots). */
    header: @Composable () -> Unit = {},
) {
    // A short list needs no standing search field: an icon opens it.
    var searchOpen by remember { mutableStateOf(false) }
    val showSearch = searchOpen || search.isNotEmpty() ||
        allRows.count { it.part == part && !it.isOutside } >= SEARCH_FIELD_MIN_ROWS
    var sortKeyExpanded by remember { mutableStateOf(false) }
    var allocationOpen by remember { mutableStateOf(UiPrefs.allocationExpanded) }
    fun toggleAllocation() {
        allocationOpen = !allocationOpen
        UiPrefs.allocationExpanded = allocationOpen
    }
    val holdings = part == WalletPart.CRYPTO || part == WalletPart.SECURITIES

    val sortValues = listOf(
        stringResource(Res.string.sort_amount),
        stringResource(Res.string.sort_amount_asset),
        stringResource(Res.string.sort_percent),
        stringResource(Res.string.sort_transactions),
    )
    val directions = listOf(
        stringResource(Res.string.sort_desc),
        stringResource(Res.string.sort_asc),
    )

    val listState = rememberLazyListState()
    // Held above the list: an item scrolled away forgets it and would spring in again.
    val revealed = remember { mutableStateOf(false) }
    ScrollToTopOnReselect(TopTab.HOLDINGS, listState)
    Scaffold { padding ->
        // Card payments alone: nothing is held, and they are listed on the Spending screen.
        if (summaries.isEmpty() && allRows.isNotEmpty() && allRows.none { it.isOutside }) {
            Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                SectionEmpty(stringResource(Res.string.wallets_only_card))
                TextButton(onClick = onOpenSpending, modifier = Modifier.a11yTarget()) { Text(stringResource(Res.string.wallets_open_spending)) }
            }
            return@Scaffold
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .pcScrollBar(listState)
                .padding(horizontal = 16.dp),
        ) {
            item {
                // Part of the first item: one of its own, empty until the depots are read, would grow above the visible part.
                header()
                // Overview -> drill-down: the header block springs in with the
                // spatial reveal; the list below stays put (static under
                // reduce motion).
                SpatialReveal(revealed) {
                    if (summaries.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            summaries.forEach { s ->
                                FilterChip(
                                    selected = s.part == part,
                                    onClick = { onPartChanged(s.part) },
                                    label = { Text(stringResource(partLabel(s.part)) + " · " + (if (s.valueEstimated) APPROX_PREFIX else "") + s.valueText) },
                                    modifier = Modifier.a11yTarget(),
                                )
                            }
                        }
                    }
                    summaries.firstOrNull { it.part == part }?.let { PartSummaryCard(it) }
                    // Filter, sort key and direction share one row, so the
                    // list starts high on the screen.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showSearch) {
                            TextField(
                                value = search,
                                onValueChange = onSearchChanged,
                                placeholder = { Text(stringResource(Res.string.filter_coin_list)) },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                shape = RoundedCornerShape(28.dp),
                                colors = TextFieldDefaults.colors(
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            HintIconButton(stringResource(Res.string.filter_coin_list), onClick = { searchOpen = true }) {
                                Icon(Icons.Filled.Search, contentDescription = stringResource(Res.string.filter_coin_list))
                            }
                            Spacer(Modifier.weight(1f))
                        }
                        // One chip says how the list is sorted and opens every list option.
                        Box {
                            FilterChip(
                                selected = sortKeyExpanded,
                                onClick = { sortKeyExpanded = true },
                                label = { Text(sortValues[sortKey] + if (sortDirection == 0) " ↓" else " ↑") },
                                modifier = Modifier.a11yTarget(),
                            )
                            DropdownMenu(
                                expanded = sortKeyExpanded,
                                onDismissRequest = { sortKeyExpanded = false },
                            ) {
                                sortValues.forEachIndexed { index, label ->
                                    DropdownMenuItem(
                                        modifier = Modifier.semantics { selected = index == sortKey },
                                        text = { Text(label) },
                                        leadingIcon = if (index == sortKey) {
                                            { Icon(Icons.Filled.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            if (index != sortKey) onSortKeySelected(index)
                                            sortKeyExpanded = false
                                        },
                                    )
                                }
                                HorizontalDivider()
                                // 0 = descending, 1 = ascending (the view model's index).
                                directions.forEachIndexed { index, label ->
                                    DropdownMenuItem(
                                        modifier = Modifier.semantics { selected = index == sortDirection },
                                        text = { Text(label) },
                                        leadingIcon = if (index == sortDirection) {
                                            { Icon(Icons.Filled.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            if (index != sortDirection) onSortDirectionSelected(index)
                                            sortKeyExpanded = false
                                        },
                                    )
                                }
                                if (hasOutside) {
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        modifier = Modifier.semantics {
                                            role = Role.Checkbox
                                            toggleableState = ToggleableState(outsideShown)
                                        },
                                        text = { Text(stringResource(Res.string.wallets_show_outside)) },
                                        leadingIcon = { Checkbox(checked = outsideShown, onCheckedChange = null) },
                                        onClick = {
                                            onOutsideShown(!outsideShown)
                                            sortKeyExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // The donut folds away (remembered): the list is the point
                    // here. Holdings only: card and cash have no allocation.
                    if (holdings) Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .semantics {
                                if (allocationOpen) collapse { toggleAllocation(); true } else expand { toggleAllocation(); true }
                            }
                            .clickable(role = Role.Button) {
                                toggleAllocation()
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (allocationOpen) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                        )
                        Text(
                            text = stringResource(Res.string.allocation_title),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    if (allocationOpen && holdings) {
                        val inPart = allRows.filter { it.part == part && !it.isOutside }
                        AllocationDonut(rows = inPart)
                        if (inPart.any { it.assetValue < 0.0 }) SectionEmpty(stringResource(Res.string.allocation_without_negative))
                    }
                }
            }
            if (rows.isEmpty() && search.isNotEmpty()) item {
                SectionEmpty(stringResource(Res.string.wallets_no_match, search))
                TextButton(onClick = { onSearchChanged("") }, modifier = Modifier.a11yTarget()) { Text(stringResource(Res.string.filter_clear)) }
            }
            items(rows, key = { it.walletId }) { row ->
                WalletRowView(row) { onWalletClick(row.walletId) }
            }
        }
    }
}

/** Under a security valued at onvista's fallback quote: Yahoo was unavailable, the price is an estimate. */
@Composable
internal fun EstimatedPriceLabel() {
    Text(
        text = stringResource(Res.string.wallet_estimated_price),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Under a value priced from the app's baseline table: the coin gets no live price (a namesake ticker). */
@Composable
internal fun BaselinePriceLabel() {
    Text(
        text = stringResource(Res.string.wallet_baseline_price),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
