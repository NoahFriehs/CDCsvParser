package at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_incomplete
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_positions
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_rename_action
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_unpriced
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depots_closed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depots_closed_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depots_excess
import at.msd.friehs_bicha.cdcsvparser.shared.resources.holdings_by_asset
import at.msd.friehs_bicha.cdcsvparser.shared.resources.holdings_by_depot
import at.msd.friehs_bicha.cdcsvparser.shared.resources.position_all_depots
import at.msd.friehs_bicha.cdcsvparser.shared.resources.position_depot_moved
import at.msd.friehs_bicha.cdcsvparser.shared.resources.position_where
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.stocks_no_price
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CutText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.openRow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcScrollBar
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxNote
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotHolding
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotPosition
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.depotExcessEur
import at.msd.friehs_bicha.cdcsvparser.ui.display.sourceText
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScrollToTopOnReselect
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TopTab
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The two ways to list what is held: by asset, or by the place it lies at. */
@Composable
internal fun HoldingsOrder(byDepot: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(false to Res.string.holdings_by_asset, true to Res.string.holdings_by_depot).forEach { (value, label) ->
            FilterChip(
                selected = byDepot == value,
                onClick = { onChange(value) },
                label = { Text(stringResource(label)) },
                modifier = Modifier.a11yTarget(),
            )
        }
    }
}

/**
 * The places with what each holds: a tap on one unfolds its positions, a tap
 * on a position opens its page for that place. The places that hold nothing any more are
 * folded away at the end.
 */
@Composable
fun DepotList(depots: List<DepotRow>, onPositionClick: (walletId: Int, depot: String) -> Unit, header: @Composable () -> Unit = {}, initiallyOpen: Set<String> = emptySet()) {
    // As one text: a set is nothing a saved state can hold everywhere.
    var open by rememberSaveable { mutableStateOf(initiallyOpen.joinToString("\n")) }
    var closedOpen by rememberSaveable { mutableStateOf(false) }
    val opened = open.split('\n').toSet()
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    fun toggle(key: String) {
        open = (if (key in opened) opened - key else opened + key).joinToString("\n")
    }
    val (closed, active) = depots.partition { it.closed }
    val listState = rememberLazyListState()
    ScrollToTopOnReselect(TopTab.HOLDINGS, listState)
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().pcScrollBar(listState).padding(horizontal = 16.dp)) {
        item { header() }
        items(active, key = DepotRow::listKey) { d ->
            DepotEntry(d, d.listKey in opened, { toggle(d.listKey) }, onPositionClick) { renaming = d.depot }
        }
        val excess = depotExcessEur(depots)
        if (excess >= 1.0) item { TaxNote(stringResource(Res.string.depots_excess, formatAmountToString(excess))) }
        if (closed.isNotEmpty()) {
            item {
                Foldable(closedOpen, { closedOpen = !closedOpen }) {
                    Text(stringResource(Res.string.depots_closed, closed.size), style = MaterialTheme.typography.titleMedium)
                }
                if (closedOpen) {
                    Text(
                        stringResource(Res.string.depots_closed_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (closedOpen) {
                items(closed, key = DepotRow::listKey) { d ->
                    DepotEntry(d, d.listKey in opened, { toggle(d.listKey) }, onPositionClick) { renaming = d.depot }
                }
            }
        }
    }
    renaming?.let { shown ->
        val others = depots.filter { !it.isBank && it.depot != shown }.associate { d -> depotName(d) to d.depot }
        DepotNameDialog(shown, others, onDismiss = { renaming = null })
    }
}

// A bank account can bear the name of an exchange.
private val DepotRow.listKey: String get() = (if (isBank) "bank|" else "") + depot

@Composable
private fun Foldable(open: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { if (open) collapse { onToggle(); true } else expand { onToggle(); true } }
            .clickable(role = Role.Button, onClick = onToggle)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (open) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        content()
    }
}

@Composable
private fun DepotEntry(depot: DepotRow, open: Boolean, onToggle: () -> Unit, onPositionClick: (Int, String) -> Unit, onRename: () -> Unit) {
    Column {
        Foldable(open, onToggle) {
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                CutText(depotName(depot), style = MaterialTheme.typography.titleMedium)
                val parts = listOfNotNull(
                    if (depot.isBank) stringResource(Res.string.source_bank)
                    else pluralStringResource(Res.plurals.depot_positions, depot.positions.size, depot.positions.size),
                    depot.unpriced.takeIf { it > 0 }?.let { stringResource(Res.string.depot_unpriced, it) },
                )
                Text(
                    parts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!depot.closed) Text(formatAmountToString(depot.valueEur), style = MaterialTheme.typography.titleMedium, modifier = Modifier.rowValue())
        }
        if (open) {
            depot.positions.forEach { p -> PositionLine(p, if (depot.isBank) "" else depot.depot, depot.isBank) { onPositionClick(p.walletId, if (depot.isBank) "" else depot.depot) } }
            if (!depot.isBank) {
                TextButton(onClick = onRename, modifier = Modifier.padding(start = 16.dp).a11yTarget()) {
                    Text(stringResource(Res.string.depot_rename_action))
                }
            }
        }
    }
}

@Composable
private fun depotName(depot: DepotRow): String = if (depot.isBank) depot.depot else sourceText(depot.depot) { stringResource(it) }

@Composable
private fun PositionLine(p: DepotPosition, depot: String, isBank: Boolean, onClick: () -> Unit) {
    val missing = p.incomplete && !isBank
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .openRow(p.walletId, depot)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(start = 28.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            CutText(p.name, style = MaterialTheme.typography.bodyLarge)
            if (!isBank) {
                Text(
                    amountOf(p.currency, p.name, p.amount) + if (missing) " · " + stringResource(Res.string.depot_incomplete) else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!missing) {
            Text(
                p.valueEur?.let { formatAmountToString(it) } ?: stringResource(Res.string.stocks_no_price),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.rowValue(),
            )
        }
    }
}

/** A coin's amount with its symbol; a fund's name stands beside it, its ISIN would only repeat it. */
private fun amountOf(currency: String, name: String, amount: Double): String =
    formatAmountToString(amount, 6, if (name == currency) currency else "").trim()

/** On a position's page: the places its amount lies at. */
@Composable
internal fun PlacesCard(places: List<DepotHolding>, isSecurity: Boolean) {
    if (places.isEmpty()) return
    TaxCard(stringResource(Res.string.position_where)) {
        places.forEach { h ->
            TaxRow(
                sourceText(h.depot) { stringResource(it) } +
                    if (h.amount < 0.0) "\n" + stringResource(Res.string.depot_incomplete) else "",
                formatAmountToString(h.amount, 6, if (isSecurity) "" else h.currency).trim(),
            )
        }
    }
}

/** The depot a position's page was opened from: [only] = the page shows what lies there, else the whole position. */
data class DepotScope(
    val depot: String,
    val only: Boolean,
    /** Coins came or went without a trade: what lies there has no cost of its own. */
    val costUnknown: Boolean,
    val onChange: (Boolean) -> Unit,
)

@Composable
fun DepotScopeChips(scope: DepotScope, holding: Boolean) {
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(true to sourceText(scope.depot) { stringResource(it) }, false to stringResource(Res.string.position_all_depots)).forEach { (only, label) ->
                FilterChip(
                    selected = scope.only == only,
                    onClick = { scope.onChange(only) },
                    label = { CutText(label) },
                    modifier = Modifier.weight(1f, fill = false).a11yTarget(),
                )
            }
        }
        if (scope.only && scope.costUnknown && holding) TaxNote(stringResource(Res.string.position_depot_moved))
    }
}
