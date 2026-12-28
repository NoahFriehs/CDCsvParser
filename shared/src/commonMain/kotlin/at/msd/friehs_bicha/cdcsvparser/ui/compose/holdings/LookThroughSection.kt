package at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.app.LookThroughLines
import at.msd.friehs_bicha.cdcsvparser.app.LookThroughLines.Dimension
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.core.openSecurities
import at.msd.friehs_bicha.cdcsvparser.core.sheetDeleteEntry
import at.msd.friehs_bicha.cdcsvparser.core.sheetLines
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.price.FundHoldings
import at.msd.friehs_bicha.cdcsvparser.price.FundSources
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.holdings_tab_wallets
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_crypto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_dim_country
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_dim_holding
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_dim_region
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_dim_sector
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_funds
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_more
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_other
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_refreshing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_region_asia_pacific
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_region_europe
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_region_japan
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_region_latin_america
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_region_middle_east_africa
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_region_north_america
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_scaled
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_set_split
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_source_broken
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_source_issuer
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_source_manual
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_source_none
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_source_stale
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_source_swap
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_split_hint_country
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_split_hint_region
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_split_hint_sector
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_split_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_split_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_unknown
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_unpriced
import at.msd.friehs_bicha.cdcsvparser.shared.resources.no_allocation_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_remove
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_loading
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardColumns
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.LocalSnackbarHost
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.SectionEmpty
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.Stepped
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxNote
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.positionShares
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.WalletsViewModel
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Everything the tab shows for one dimension. */
data class LookThroughState(
    /** What [data] is split by: the chips can be a step ahead. */
    val dimension: Dimension,
    val data: LookThroughLines.Data,
    val funds: Map<String, FundSources.Fund>,
    val splits: Map<Pair<String, Dimension>, List<Pair<String, Double>>>,
    val holdingNames: Map<String, String>,
    val fundNames: Map<String, String>,
)

/**
 * Holdings → Allocation: the positions by their share, and what the portfolio
 * holds through its funds, by region, country, sector or single holding. The core spreads each position
 * over its fund's composition (from the issuer, or the user's own split);
 * the issuers' files are refreshed here when due.
 */
@Composable
fun LookThroughSection() {
    // null = by position: the one split that says something without any fund.
    var dimension by rememberSaveable { mutableStateOf<Dimension?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Again once a model is there: restored after a background kill the tab opens before the save is loaded.
    LaunchedEffect(rememberModelPost() != null) {
        refreshing = true
        val changed = withContext(Dispatchers.IO) {
            runCatching { FundHoldings.refresh(CoreService.openSecurities()) }.getOrDefault(false)
        }
        refreshing = false
        if (changed) revision++
    }
    val model = rememberModelPost()
    val state by produceState<LookThroughState?>(null, dimension, revision, model) {
        val picked = dimension
        value = if (picked == null) null else coreAnswer { loadLookThrough(picked) }
    }
    val rows by viewModel { WalletsViewModel() }.allRows.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<String?>(null) }

    LookThroughContent(
        // The old split must not stand under the new title.
        state = state?.takeIf { it.dimension == dimension },
        dimension = dimension,
        refreshing = refreshing,
        onDimension = { dimension = it },
        onEditSplit = { editing = it },
        rows = rows,
    )
    val snackbar = LocalSnackbarHost.current
    val saveFailed = stringResource(Res.string.assets_save_failed)
    editing?.let { isin ->
        val s = state ?: return@let
        SplitDialog(
            fundName = s.fundNames[isin] ?: isin,
            existing = { dim -> s.splits[isin to dim] },
            onSave = { splits ->
                scope.launch {
                    val ok = coreOrBusy {
                        splits.map { (dim, weights) -> CoreService.sheetUpsert(LookThroughLines.splitLine(isin, dim, weights)) }.all { it }
                    } ?: return@launch
                    // A rejected split keeps the dialog open: closing it would read as saved.
                    if (!ok) {
                        snackbar?.showSnackbar(saveFailed)
                        return@launch
                    }
                    editing = null
                    revision++
                }
            },
            onRemove = { dim ->
                scope.launch {
                    val ok = coreOrBusy { CoreService.sheetDeleteEntry("FS" + LookThroughLines.splitId(isin, dim)) } ?: return@launch
                    if (!ok) {
                        snackbar?.showSnackbar(saveFailed)
                        return@launch
                    }
                    editing = null
                    revision++
                }
            },
            onDismiss = { editing = null },
        )
    }
}

/** The tab's content (stateless: the screenshot test renders it). */
@Composable
fun LookThroughContent(
    state: LookThroughState?,
    /** null = by position ([rows]). */
    dimension: Dimension?,
    refreshing: Boolean,
    onDimension: (Dimension?) -> Unit,
    onEditSplit: (isin: String) -> Unit,
    rows: List<WalletRow> = emptyList(),
) {
    CardColumns {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = dimension == null,
                onClick = { onDimension(null) },
                label = { Text(stringResource(Res.string.holdings_tab_wallets)) },
                modifier = Modifier.a11yTarget(),
            )
            Dimension.entries.forEach { d ->
                FilterChip(
                    selected = d == dimension,
                    onClick = { onDimension(d) },
                    label = { Text(stringResource(dimensionLabel(d))) },
                    modifier = Modifier.a11yTarget(),
                )
            }
        }
        if (dimension == null) {
            PositionShares(rows)
            return@CardColumns
        }
        if (refreshing) {
            Text(stringResource(Res.string.lookthrough_refreshing), style = MaterialTheme.typography.bodySmall)
        }
        val s = state
        if (s == null) {
            Text(stringResource(Res.string.tax_loading), style = MaterialTheme.typography.bodyMedium)
            return@CardColumns
        }
        if (s.data.unpriced.isNotEmpty()) {
            UnpricedNote(s.data.unpriced)
        }
        if (s.data.totalEur <= 0.0) {
            SectionEmpty(stringResource(Res.string.lookthrough_empty))
            return@CardColumns
        }
        TaxCard(stringResource(dimensionLabel(dimension))) {
            var shown by rememberSaveable(dimension) { mutableIntStateOf(MAX_SLICES) }
            s.data.slices.take(shown).forEach { slice ->
                ShareRow(sliceLabel(slice.key, dimension, s), slice.percent, slice.eur)
            }
            // A world fund's thousands of small companies: what they add up to stands with their number.
            val rest = s.data.slices.drop(shown)
            if (rest.isNotEmpty()) {
                val percent = Fmt.fixed(rest.sumOf { it.percent }, 1, Fmt.languageTag()) + " %"
                val eur = StringHelper.formatAmountToString(rest.sumOf { it.eur })
                TaxNote(pluralStringResource(Res.plurals.lookthrough_more, rest.size, rest.size, percent, eur)) { shown += SLICE_STEP }
            }
        }
        val funds = s.data.positions.filter { it.source != LookThroughLines.Source.DIRECT }
        if (funds.isNotEmpty()) {
            TaxCard(stringResource(Res.string.lookthrough_funds)) {
                funds.forEach { p -> FundRow(p, s, onEditSplit) }
            }
        }
        Text(
            stringResource(Res.string.lookthrough_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val MAX_SLICES = 20
private const val SLICE_STEP = 50

/** Every held position by its share of the whole, like the Overview's donut. */
@Composable
private fun PositionShares(rows: List<WalletRow>) {
    val shares = remember(rows) { positionShares(rows) }
    val unpriced = remember(rows) { rows.filter { it.unpriced && !it.isOutside }.map { it.title?.let(Securities::shortName) ?: it.name } }
    if (unpriced.isNotEmpty()) UnpricedNote(unpriced)
    if (shares.isEmpty()) {
        SectionEmpty(stringResource(Res.string.no_allocation_data))
        return
    }
    TaxCard(stringResource(Res.string.holdings_tab_wallets)) {
        Stepped(shares, Unit) { ShareRow(it.name, it.percent, it.eur) }
    }
}

/** What the split leaves out; a price that is still missing is no error. */
@Composable
private fun UnpricedNote(names: List<String>) = Text(
    stringResource(Res.string.lookthrough_unpriced, names.joinToString(", ")),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun ShareRow(label: String, percent: Double, eur: Double) {
    // A per-app locale switch recreates the activity: captured once is truthful.
    val localeTag = remember { Fmt.languageTag() }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                Fmt.fixed(percent, 1, localeTag) + " %" + "  " +
                    StringHelper.formatAmountToString(eur),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.rowValue(),
            )
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { (percent / 100.0).toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun FundRow(p: LookThroughLines.Position, s: LookThroughState, onEditSplit: (String) -> Unit) {
    val fund = s.funds[p.isin]
    val source = when (p.source) {
        LookThroughLines.Source.MANUAL -> stringResource(Res.string.lookthrough_source_manual)
        LookThroughLines.Source.FETCHED -> {
            val day = DateFormats.day(LocalDate.fromEpochDays(fund?.fetchedDay ?: 0))
            val from = stringResource(Res.string.lookthrough_source_issuer, issuerName(fund?.issuer), day)
            val stale = if ((fund?.failures ?: 0) > 0) from + " · " + stringResource(Res.string.lookthrough_source_stale) else from
            s.data.scaled[p.isin]?.let { sum ->
                stale + " · " + stringResource(Res.string.lookthrough_scaled, Fmt.fixed(sum, 1, null) + " %")
            } ?: stale
        }
        else -> when {
            fund?.swap == true -> stringResource(Res.string.lookthrough_source_swap)
            (fund?.failures ?: 0) >= FundHoldings.BROKEN_AFTER -> stringResource(Res.string.lookthrough_source_broken)
            else -> stringResource(Res.string.lookthrough_source_none)
        }
    }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                Securities.shortName(s.fundNames[p.isin] ?: p.isin, 32),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                StringHelper.formatAmountToString(p.eur) + " · " + source,
                style = MaterialTheme.typography.bodySmall,
                color = if (p.source == LookThroughLines.Source.NONE) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        TextButton(onClick = { onEditSplit(p.isin) }, modifier = Modifier.a11yTarget()) {
            Text(stringResource(Res.string.lookthrough_set_split))
        }
    }
}

@Composable
private fun SplitDialog(
    fundName: String,
    existing: (Dimension) -> List<Pair<String, Double>>?,
    onSave: (List<Pair<Dimension, List<Pair<String, Double>>>>) -> Unit,
    onRemove: (Dimension) -> Unit,
    onDismiss: () -> Unit,
) {
    var dim by remember { mutableStateOf(Dimension.COUNTRY) }
    // One text per dimension: looking at another one keeps what was typed.
    val typed = remember { mutableStateMapOf<Dimension, String>() }
    val text = typed[dim] ?: existing(dim)?.let(LookThroughLines::splitText).orEmpty()
    var invalid by remember { mutableStateOf<Dimension?>(null) }
    val regionNames = LookThroughLines.REGIONS.associateBy { regionLabel(it) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.lookthrough_split_title, Securities.shortName(fundName, 32))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LookThroughLines.SPLIT_DIMENSIONS.forEach { d ->
                        FilterChip(selected = d == dim, onClick = { dim = d }, label = { Text(stringResource(dimensionLabel(d))) })
                    }
                }
                Text(stringResource(splitHint(dim)), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        typed[dim] = it
                        invalid = null
                    },
                    isError = invalid == dim,
                    supportingText = if (invalid == dim) {
                        { Text(stringResource(Res.string.lookthrough_split_invalid)) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val stored = LookThroughLines.SPLIT_DIMENSIONS.filterTo(HashSet()) { existing(it) != null }
                val out = LookThroughLines.splitsToSave(typed, dim, text, stored, regionNames)
                invalid = out.invalid
                // The one that cannot be read comes into view.
                out.invalid?.let { dim = it } ?: onSave(out.splits)
            }) { Text(stringResource(Res.string.tax_deemed_save)) }
        },
        dismissButton = {
            Row {
                if (existing(dim) != null) {
                    TextButton(onClick = { onRemove(dim) }) { Text(stringResource(Res.string.tax_deemed_remove)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
            }
        },
    )
}

private fun dimensionLabel(d: Dimension): StringResource = when (d) {
    Dimension.REGION -> Res.string.lookthrough_dim_region
    Dimension.COUNTRY -> Res.string.lookthrough_dim_country
    Dimension.SECTOR -> Res.string.lookthrough_dim_sector
    Dimension.HOLDING -> Res.string.lookthrough_dim_holding
}

private fun splitHint(d: Dimension): StringResource = when (d) {
    Dimension.REGION -> Res.string.lookthrough_split_hint_region
    Dimension.SECTOR -> Res.string.lookthrough_split_hint_sector
    else -> Res.string.lookthrough_split_hint_country
}

private fun issuerName(issuer: FundSources.Issuer?): String = when (issuer) {
    FundSources.Issuer.AMUNDI -> "Amundi"
    FundSources.Issuer.VANGUARD -> "Vanguard"
    FundSources.Issuer.XTRACKERS -> "Xtrackers"
    null -> "-"
}

@Composable
private fun regionLabel(key: String): String = stringResource(
    when (key) {
        "NORTH_AMERICA" -> Res.string.lookthrough_region_north_america
        "EUROPE" -> Res.string.lookthrough_region_europe
        "JAPAN" -> Res.string.lookthrough_region_japan
        "ASIA_PACIFIC" -> Res.string.lookthrough_region_asia_pacific
        "LATIN_AMERICA" -> Res.string.lookthrough_region_latin_america
        else -> Res.string.lookthrough_region_middle_east_africa
    },
)

/** A slice key as shown: the core's tokens and regions translated, countries and holdings named. */
@Composable
private fun sliceLabel(key: String, dimension: Dimension, s: LookThroughState): String = when (key) {
    "CASH" -> stringResource(Res.string.lookthrough_cash)
    "CRYPTO" -> stringResource(Res.string.lookthrough_crypto)
    "UNKNOWN" -> stringResource(Res.string.lookthrough_unknown)
    "OTHER" -> stringResource(Res.string.lookthrough_other)
    in LookThroughLines.REGIONS -> regionLabel(key)
    else -> when (dimension) {
        Dimension.COUNTRY -> if (key.length == 2) {
            Fmt.countryName(key) ?: key
        } else {
            key
        }
        Dimension.HOLDING -> Securities.shortName(s.holdingNames[key] ?: s.fundNames[key] ?: key, 36)
        else -> key
    }
}

/** Loads the cached compositions, the manual splits and the core's look-through of [dimension]. */
private fun loadLookThrough(dimension: Dimension): LookThroughState {
    val funds = FundHoldings.cached()
    val fc = FundSources.fcLines(funds.values, holdings = dimension == Dimension.HOLDING)
    val data = LookThroughLines.parse(CoreService.query("LOOKTHROUGH;${dimension.name};$fc"))
    return LookThroughState(
        dimension = dimension,
        data = data,
        funds = funds,
        splits = LookThroughLines.splits(CoreService.sheetLines("FS")),
        holdingNames = FundSources.holdingNames(funds.values),
        fundNames = Securities.fundNames(Core.walletsFeed.value.orEmpty()),
    )
}
