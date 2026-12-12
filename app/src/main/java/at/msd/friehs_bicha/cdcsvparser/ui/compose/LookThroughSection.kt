package at.msd.friehs_bicha.cdcsvparser.ui.compose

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.LookThroughLines
import at.msd.friehs_bicha.cdcsvparser.app.LookThroughLines.Dimension
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.price.FundHoldings
import at.msd.friehs_bicha.cdcsvparser.price.FundSources
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale

/** Everything the tab shows for one dimension. */
internal data class LookThroughState(
    val data: LookThroughLines.Data,
    val funds: Map<String, FundSources.Fund>,
    val splits: Map<Pair<String, Dimension>, List<Pair<String, Double>>>,
    val holdingNames: Map<String, String>,
    val fundNames: Map<String, String>,
)

/**
 * Holdings → Look-through: what the portfolio holds through its funds, by
 * region, country, sector or top holdings. The core spreads each position
 * over its fund's composition (from the issuer, or the user's own split);
 * the issuers' files are refreshed here when due.
 */
@Composable
fun LookThroughSection() {
    var dimension by rememberSaveable { mutableStateOf(Dimension.REGION) }
    var revision by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        refreshing = true
        val changed = withContext(Dispatchers.IO) {
            runCatching { FundHoldings.refresh(CoreService.openSecurities()) }.getOrDefault(false)
        }
        refreshing = false
        if (changed) revision++
    }
    val model = rememberModelPost()
    val state by produceState<LookThroughState?>(null, dimension, revision, model) {
        value = coreOrBusy { loadLookThrough(dimension) } ?: value
    }
    var editing by remember { mutableStateOf<String?>(null) }

    LookThroughContent(
        state = state,
        dimension = dimension,
        refreshing = refreshing,
        onDimension = { dimension = it },
        onEditSplit = { editing = it },
    )
    val snackbar = LocalSnackbarHost.current
    val saveFailed = stringResource(R.string.assets_save_failed)
    editing?.let { isin ->
        val s = state ?: return@let
        SplitDialog(
            fundName = s.fundNames[isin] ?: isin,
            existing = { dim -> s.splits[isin to dim] },
            onSave = { dim, weights ->
                scope.launch {
                    val ok = coreOrBusy { CoreService.sheetUpsert(LookThroughLines.splitLine(isin, dim, weights)) } ?: return@launch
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
                    coreOrBusy { CoreService.sheetDeleteEntry("FS" + LookThroughLines.splitId(isin, dim)) } ?: return@launch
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
internal fun LookThroughContent(
    state: LookThroughState?,
    dimension: Dimension,
    refreshing: Boolean,
    onDimension: (Dimension) -> Unit,
    onEditSplit: (isin: String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Dimension.entries.forEach { d ->
                FilterChip(
                    selected = d == dimension,
                    onClick = { onDimension(d) },
                    label = { Text(stringResource(dimensionLabel(d))) },
                    modifier = Modifier.a11yTarget(),
                )
            }
        }
        if (refreshing) {
            Text(stringResource(R.string.lookthrough_refreshing), style = MaterialTheme.typography.bodySmall)
        }
        val s = state
        if (s == null) {
            Text(stringResource(R.string.tax_loading), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        if (s.data.unpriced.isNotEmpty()) {
            Text(
                stringResource(R.string.lookthrough_unpriced, s.data.unpriced.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (s.data.totalEur <= 0.0) {
            SectionEmpty(stringResource(R.string.lookthrough_empty))
            return@Column
        }
        val shown = s.data.slices.take(MAX_SLICES)
        TaxCard(stringResource(dimensionLabel(dimension))) {
            shown.forEach { slice ->
                SliceRow(sliceLabel(slice.key, dimension, s), slice)
            }
            val rest = s.data.slices.size - shown.size
            if (rest > 0) {
                Text(
                    pluralStringResource(R.plurals.lookthrough_more, rest, rest),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val funds = s.data.positions.filter { it.source != LookThroughLines.Source.DIRECT }
        if (funds.isNotEmpty()) {
            TaxCard(stringResource(R.string.lookthrough_funds)) {
                funds.forEach { p -> FundRow(p, s, onEditSplit) }
            }
        }
        Text(
            stringResource(R.string.lookthrough_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val MAX_SLICES = 20

@Composable
private fun SliceRow(label: String, slice: LookThroughLines.Slice) {
    // A per-app locale switch recreates the activity: captured once is truthful.
    val locale = remember { Locale.getDefault() }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                String.format(locale, "%.1f %%", slice.percent) + "  " +
                    StringHelper.formatAmountToString(slice.eur),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { (slice.percent / 100.0).toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun FundRow(p: LookThroughLines.Position, s: LookThroughState, onEditSplit: (String) -> Unit) {
    val fund = s.funds[p.isin]
    val source = when (p.source) {
        LookThroughLines.Source.MANUAL -> stringResource(R.string.lookthrough_source_manual)
        LookThroughLines.Source.FETCHED -> {
            val day = DateFormats.day(LocalDate.ofEpochDay(fund?.fetchedDay ?: 0))
            val from = stringResource(R.string.lookthrough_source_issuer, issuerName(fund?.issuer), day)
            val stale = if ((fund?.failures ?: 0) > 0) from + " · " + stringResource(R.string.lookthrough_source_stale) else from
            s.data.scaled[p.isin]?.let { sum ->
                stale + " · " + stringResource(R.string.lookthrough_scaled, String.format(Locale.getDefault(), "%.1f %%", sum))
            } ?: stale
        }
        else -> when {
            fund?.swap == true -> stringResource(R.string.lookthrough_source_swap)
            (fund?.failures ?: 0) >= FundHoldings.BROKEN_AFTER -> stringResource(R.string.lookthrough_source_broken)
            else -> stringResource(R.string.lookthrough_source_none)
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
            Text(stringResource(R.string.lookthrough_set_split))
        }
    }
}

@Composable
private fun SplitDialog(
    fundName: String,
    existing: (Dimension) -> List<Pair<String, Double>>?,
    onSave: (Dimension, List<Pair<String, Double>>) -> Unit,
    onRemove: (Dimension) -> Unit,
    onDismiss: () -> Unit,
) {
    var dim by remember { mutableStateOf(Dimension.COUNTRY) }
    var text by remember(dim) { mutableStateOf(existing(dim)?.let(LookThroughLines::splitText).orEmpty()) }
    var invalid by remember(dim) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lookthrough_split_title, Securities.shortName(fundName, 32))) },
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
                        text = it
                        invalid = false
                    },
                    isError = invalid,
                    supportingText = if (invalid) {
                        { Text(stringResource(R.string.lookthrough_split_invalid)) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val weights = LookThroughLines.parseSplit(text, dim)
                if (weights == null) invalid = true else onSave(dim, weights)
            }) { Text(stringResource(R.string.tax_deemed_save)) }
        },
        dismissButton = {
            Row {
                if (existing(dim) != null) {
                    TextButton(onClick = { onRemove(dim) }) { Text(stringResource(R.string.tax_deemed_remove)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.tax_deemed_cancel)) }
            }
        },
    )
}

private fun dimensionLabel(d: Dimension): Int = when (d) {
    Dimension.REGION -> R.string.lookthrough_dim_region
    Dimension.COUNTRY -> R.string.lookthrough_dim_country
    Dimension.SECTOR -> R.string.lookthrough_dim_sector
    Dimension.HOLDING -> R.string.lookthrough_dim_holding
}

private fun splitHint(d: Dimension): Int = when (d) {
    Dimension.REGION -> R.string.lookthrough_split_hint_region
    Dimension.SECTOR -> R.string.lookthrough_split_hint_sector
    else -> R.string.lookthrough_split_hint_country
}

private fun issuerName(issuer: FundSources.Issuer?): String = when (issuer) {
    FundSources.Issuer.AMUNDI -> "Amundi"
    FundSources.Issuer.VANGUARD -> "Vanguard"
    FundSources.Issuer.XTRACKERS -> "Xtrackers"
    null -> "-"
}

/** A slice key as shown: the core's tokens and regions translated, countries and holdings named. */
@Composable
private fun sliceLabel(key: String, dimension: Dimension, s: LookThroughState): String = when (key) {
    "CASH" -> stringResource(R.string.lookthrough_cash)
    "CRYPTO" -> stringResource(R.string.lookthrough_crypto)
    "UNKNOWN" -> stringResource(R.string.lookthrough_unknown)
    "OTHER" -> stringResource(R.string.lookthrough_other)
    "NORTH_AMERICA" -> stringResource(R.string.lookthrough_region_north_america)
    "EUROPE" -> stringResource(R.string.lookthrough_region_europe)
    "JAPAN" -> stringResource(R.string.lookthrough_region_japan)
    "ASIA_PACIFIC" -> stringResource(R.string.lookthrough_region_asia_pacific)
    "LATIN_AMERICA" -> stringResource(R.string.lookthrough_region_latin_america)
    "MIDDLE_EAST_AFRICA" -> stringResource(R.string.lookthrough_region_middle_east_africa)
    else -> when (dimension) {
        Dimension.COUNTRY -> if (key.length == 2) {
            runCatching { Locale.Builder().setRegion(key).build().displayCountry }.getOrNull()?.ifEmpty { null } ?: key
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
    val fc = FundSources.fcLines(funds.values)
    val data = LookThroughLines.parse(CoreService.query("LOOKTHROUGH;${dimension.name};$fc"))
    return LookThroughState(
        data = data,
        funds = funds,
        splits = LookThroughLines.splits(CoreService.sheetLines("FS")),
        holdingNames = FundSources.holdingNames(funds.values),
        fundNames = Securities.fundNames(Core.walletsFeed.value.orEmpty()),
    )
}
