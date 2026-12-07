package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * The Austrian tax overview per year: the core computes every figure from
 * the parsed rows; this screen only supplies the FX rates and coin prices
 * the core asks for (`TAXNEEDS`) and renders. Informational, not tax advice.
 */
@Composable
fun TaxScreen(
    /** Opens Activity with the rows behind a figure ([label] names them). */
    onOpenRows: (label: String, ids: List<Int>) -> Unit = { _, _ -> },
) {
    // Re-run when the shared price pass publishes the coins it was asked for,
    // or an entered deemed distribution changed.
    val history = PriceHistoryPass.history.value
    var revision by remember { mutableIntStateOf(0) }
    val overview by produceState<TaxLines.Overview?>(null, history, revision) {
        value = withContext(Dispatchers.IO) { computeOverview(history.mapValues { it.value.points }) }
    }
    var selected by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<TaxLines.DeemedFund?>(null) }
    val fundNames = remember(overview) { Securities.fundNames(Core.walletsFeed.value.orEmpty()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            shape = CardCorners,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(R.string.tax_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(12.dp),
            )
        }
        val o = overview
        if (o == null) {
            Text(stringResource(R.string.tax_loading), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        // A tapped figure opens its rows; a figure without rows is not tappable.
        fun open(ref: String, label: String): (() -> Unit)? =
            o.rows[ref]?.takeIf { it.isNotEmpty() }?.let { ids -> { onOpenRows(label, ids) } }

        val years = o.allYears
        if (years.isEmpty()) {
            Text(
                stringResource(R.string.tax_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val shown = selected?.takeIf { it in years } ?: years.first()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                years.forEach { y ->
                    FilterChip(
                        selected = y == shown,
                        onClick = { selected = y },
                        label = { Text(y.toString()) },
                        modifier = Modifier.a11yTarget(),
                    )
                }
            }
            val missingInYear = o.incomplete[shown]
            if (missingInYear != null) {
                TaxNote(
                    pluralStringResource(R.plurals.tax_incomplete, missingInYear, missingInYear),
                    onClick = open("NOPRICE", stringResource(R.string.tax_check)),
                )
            }
            o.years.firstOrNull { it.year == shown }?.let { year ->
                val sells = "SELL:$shown"
                val salesLabel = stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_crypto))
                TaxCard(stringResource(R.string.tax_crypto_year, shown)) {
                    TaxRow(stringResource(R.string.tax_gains), eur(year.gainsEur), onClick = open(sells, salesLabel))
                    TaxRow(stringResource(R.string.tax_losses), eur(0.0 - year.lossesEur), onClick = open(sells, salesLabel))
                    TaxRow(stringResource(R.string.tax_net), eur(year.netEur), warn = year.netEur < 0.0)
                    TaxRow(stringResource(R.string.tax_estimate), estimate(year.estimateEur, missingInYear), muted = missingInYear != null)
                    TaxRow(stringResource(R.string.tax_free), eur(year.taxFreeAltEur), onClick = open(sells, salesLabel))
                    TaxRow(stringResource(R.string.tax_disposals), year.disposals.toString(), onClick = open(sells, salesLabel))
                    TaxRow(
                        stringResource(R.string.tax_rewards),
                        year.rewards.toString(),
                        onClick = open(
                            "REWARD:$shown",
                            stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_rewards)),
                        ),
                    )
                }
                val sales = o.disposals.filter { it.date.year == shown }
                if (sales.isNotEmpty()) {
                    TaxCard(stringResource(R.string.tax_sales)) {
                        sales.forEach { d ->
                            TaxRow(
                                stringResource(
                                    R.string.tax_sale_label,
                                    d.date.toString(),
                                    StringHelper.formatAmountToString(d.qty, 8, d.coin),
                                    stringResource(if (d.alt) R.string.tax_alt else R.string.tax_neu),
                                ),
                                eur(d.gainEur),
                                warn = d.gainEur < 0.0,
                                onClick = open(sells, salesLabel),
                            )
                        }
                    }
                }
            }
            o.secYears.firstOrNull { it.year == shown }?.let { year ->
                val sells = "SSELL:$shown"
                val salesLabel = stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_securities))
                TaxCard(stringResource(R.string.tax_securities_year, shown)) {
                    TaxRow(stringResource(R.string.tax_sec_gains), eur(year.gainsEur), onClick = open(sells, salesLabel))
                    TaxRow(stringResource(R.string.tax_sec_losses), eur(0.0 - year.lossesEur), onClick = open(sells, salesLabel))
                    TaxRow(
                        stringResource(R.string.tax_dividends),
                        eur(year.dividendsEur),
                        onClick = open(
                            "DIV:$shown",
                            stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_dividends)),
                        ),
                    )
                    TaxRow(
                        stringResource(R.string.tax_interest),
                        eur(year.interestEur),
                        onClick = open(
                            "INT:$shown",
                            stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_interest)),
                        ),
                    )
                    if (year.deemedEur != 0.0) TaxRow(stringResource(R.string.tax_deemed_row), eur(year.deemedEur))
                    TaxRow(stringResource(R.string.tax_net), eur(year.netEur), warn = year.netEur < 0.0)
                    TaxRow(stringResource(R.string.tax_sec_estimate), estimate(year.kestEur, missingInYear), muted = missingInYear != null)
                    TaxRow(
                        stringResource(R.string.tax_withheld),
                        eur(year.withheldEur),
                        onClick = open(
                            "TAXPAID:$shown",
                            stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_withheld)),
                        ),
                    )
                    TaxRow(stringResource(R.string.tax_disposals), year.disposals.toString(), onClick = open(sells, salesLabel))
                    TaxNote(stringResource(if (year.withheld) R.string.tax_status_withheld else R.string.tax_status_owed))
                }
                val sales = o.secDisposals.filter { it.date.year == shown }
                if (sales.isNotEmpty()) {
                    TaxCard(stringResource(R.string.tax_sec_sales)) {
                        sales.forEach { d ->
                            TaxRow(
                                stringResource(
                                    R.string.tax_sec_sale_label,
                                    d.date.toString(),
                                    StringHelper.formatAmountToString(d.qty, 4, d.isin),
                                ),
                                eur(d.gainEur),
                                warn = d.gainEur < 0.0,
                                onClick = open(sells, salesLabel),
                            )
                        }
                    }
                }
            }
            val funds = o.deemedFunds.filter { it.year == shown }
            if (funds.isNotEmpty()) {
                TaxCard(stringResource(R.string.tax_deemed_title, shown)) {
                    TaxNote(stringResource(R.string.tax_deemed_hint))
                    funds.forEach { f ->
                        TaxRow(
                            fundNames[f.isin]?.let { "${Securities.shortName(it, 28)} (${f.isin})" } ?: f.isin,
                            f.eur?.let(::eur) ?: stringResource(R.string.tax_deemed_enter),
                            warn = f.eur == null,
                            onClick = { editing = f },
                        )
                    }
                }
            }
        }
        if (o.uncovered.isNotEmpty() || o.missingPrices.isNotEmpty() || o.skipped.isNotEmpty() ||
            o.deemedYears.isNotEmpty() || o.netSales.isNotEmpty()
        ) {
            TaxCard(stringResource(R.string.tax_check)) {
                val checkLabel = stringResource(R.string.tax_check)
                o.deemedYears.forEach { year ->
                    TaxNote(stringResource(R.string.tax_deemed, year))
                }
                o.netSales.forEach { (year, count) ->
                    TaxNote(pluralStringResource(R.plurals.tax_netsale, count, year, count))
                }
                o.uncovered.forEach { (coin, qty) ->
                    TaxNote(
                        stringResource(R.string.tax_uncovered, StringHelper.formatAmountToString(qty, 8, coin)),
                        onClick = open("UNCOVERED:$coin", "$checkLabel · $coin"),
                    )
                }
                if (o.missingPrices.isNotEmpty()) {
                    TaxNote(
                        pluralStringResource(R.plurals.tax_missing, o.missingPrices.size, o.missingPrices.size),
                        onClick = open("NOPRICE", checkLabel),
                    )
                }
                o.skipped.forEach { (kind, count) ->
                    TaxNote(
                        pluralStringResource(R.plurals.tax_skipped, count, count, kind),
                        onClick = open("SKIPPED:$kind", "$checkLabel · $kind"),
                    )
                }
            }
        }
    }
    editing?.let { fund ->
        DeemedDialog(
            fund = fund,
            label = fundNames[fund.isin]?.let { Securities.shortName(it, 28) } ?: fund.isin,
            onDismiss = { editing = null },
            onChanged = {
                editing = null
                revision++
            },
        )
    }
}

/** One fund's deemed distribution for a year: save, or remove an entered one. */
@Composable
private fun DeemedDialog(
    fund: TaxLines.DeemedFund,
    label: String,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var text by remember(fund) { mutableStateOf(fund.eur?.let { LiabilityLine.formatDecimal(it) }.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    fun write(block: () -> Boolean) {
        scope.launch {
            if (withContext(Dispatchers.IO) { block() }) onChanged() else failed = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$label · ${fund.year}") },
        text = {
            Column {
                TextField(
                    value = text,
                    onValueChange = {
                        text = it
                        invalid = false
                        failed = false
                    },
                    label = { Text(stringResource(R.string.tax_deemed_amount)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (invalid || failed) {
                    Text(
                        stringResource(if (invalid) R.string.tax_deemed_invalid else R.string.tax_deemed_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val eur = TaxLines.parseAmount(text)
                    if (eur == null) {
                        invalid = true
                    } else {
                        write { CoreService.sheetUpsert(TaxLines.deemedLine(fund.year, fund.isin, eur)) }
                    }
                },
            ) { Text(stringResource(R.string.tax_deemed_save)) }
        },
        dismissButton = {
            Row {
                if (fund.eur != null) {
                    TextButton(onClick = { write { CoreService.sheetDeleteEntry(TaxLines.deemedKey(fund.year, fund.isin)) } }) {
                        Text(stringResource(R.string.tax_deemed_remove))
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.tax_deemed_cancel)) }
            }
        },
    )
}

/** Asks the core what it needs, answers from the FX and coin histories, runs the overview. */
private fun computeOverview(coins: Map<String, List<Pair<Long, Double>>>): TaxLines.Overview {
    val needs = CoreService.query("TAXNEEDS")
    val fxCurrencies = needs.filter { it.startsWith("FX;") }.map { it.split(';')[1] }.distinct()
    fxCurrencies.forEach { StockPriceStore.refreshFxSync(it) }
    val fx = fxCurrencies.associateWith { StockPriceStore.fxRate(it)?.second.orEmpty() }
    // Coins whose history does not reach back far enough join the shared
    // pass; its publish re-runs this screen.
    val today = LocalDate.now().toEpochDay()
    needs.filter { it.startsWith("PX;") }
        .mapNotNull { n -> n.split(';').takeIf { it.size == 3 }?.let { it[1] to runCatching { LocalDate.parse(it[2]).toEpochDay() }.getOrNull() } }
        .filter { it.second != null }
        .groupBy({ it.first }, { it.second!! })
        .forEach { (coin, days) ->
            val oldest = days.min()
            val first = coins[coin]?.firstOrNull()?.first
            if (first == null || first > oldest) PriceHistoryPass.ensureAlso(coin, (today - oldest + 1).toInt())
        }
    return TaxLines.parse(CoreService.query("TAX;" + TaxLines.priceSpec(needs, fx, coins)))
}

@Composable
private fun TaxCard(title: String, content: @Composable () -> Unit) {
    Card(shape = CardCorners, modifier = Modifier.fillMaxWidth()) {
        // The rows carry the touch-target height themselves: no extra gap.
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            content()
        }
    }
}

/**
 * A figure; [onClick] (its rows in Activity) adds a chevron and makes the
 * row tappable. Every row has the touch-target height, tappable or not,
 * so a card keeps one rhythm.
 */
@Composable
private fun TaxRow(
    label: String,
    value: String,
    warn: Boolean = false,
    muted: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .a11yTarget(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                warn -> MaterialTheme.colorScheme.error
                muted -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
        if (onClick != null) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun TaxNote(text: String, onClick: (() -> Unit)? = null) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (onClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick).a11yTarget() else Modifier,
    )
}

// Always EUR: the figures are for an Austrian return, not the display currency.
private fun eur(v: Double): String = StringHelper.formatAmountToString(v, 2, "EUR", false)

// A year with missing prices: the estimate is only approximate.
private fun estimate(v: Double, missing: Int?): String = if (missing != null) "~" + eur(v) else eur(v)
