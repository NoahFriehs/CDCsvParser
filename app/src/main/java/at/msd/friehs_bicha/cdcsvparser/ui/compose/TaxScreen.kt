package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * The Austrian tax overview per year: the core computes every figure from
 * the parsed rows; this screen only supplies the FX rates and coin prices
 * the core asks for (`TAXNEEDS`) and renders. Informational, not tax advice.
 */
@Composable
fun TaxScreen() {
    // Re-run when the shared price pass publishes the coins it was asked for.
    val history = PriceHistoryPass.history.value
    val overview by produceState<TaxLines.Overview?>(null, history) {
        value = withContext(Dispatchers.IO) { computeOverview(history.mapValues { it.value.points }) }
    }
    var selected by remember { mutableStateOf<Int?>(null) }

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
        if (o.years.isEmpty()) {
            Text(
                stringResource(R.string.tax_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val year = o.years.firstOrNull { it.year == selected } ?: o.years.first()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                o.years.forEach { y ->
                    FilterChip(
                        selected = y.year == year.year,
                        onClick = { selected = y.year },
                        label = { Text(y.year.toString()) },
                        modifier = Modifier.a11yTarget(),
                    )
                }
            }
            TaxCard(year.year.toString()) {
                TaxRow(stringResource(R.string.tax_gains), eur(year.gainsEur))
                TaxRow(stringResource(R.string.tax_losses), eur(-year.lossesEur))
                TaxRow(stringResource(R.string.tax_net), eur(year.netEur), warn = year.netEur < 0.0)
                TaxRow(stringResource(R.string.tax_estimate), eur(year.estimateEur))
                TaxRow(stringResource(R.string.tax_free), eur(year.taxFreeAltEur))
                TaxRow(stringResource(R.string.tax_disposals), year.disposals.toString())
                TaxRow(stringResource(R.string.tax_rewards), year.rewards.toString())
            }
            val sales = o.disposals.filter { it.date.year == year.year }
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
                        )
                    }
                }
            }
        }
        if (o.uncovered.isNotEmpty() || o.missingPrices.isNotEmpty() || o.skipped.isNotEmpty()) {
            TaxCard(stringResource(R.string.tax_check)) {
                o.uncovered.forEach { (coin, qty) ->
                    TaxNote(stringResource(R.string.tax_uncovered, StringHelper.formatAmountToString(qty, 8, coin)))
                }
                if (o.missingPrices.isNotEmpty()) {
                    TaxNote(pluralStringResource(R.plurals.tax_missing, o.missingPrices.size, o.missingPrices.size))
                }
                o.skipped.forEach { (kind, count) ->
                    TaxNote(pluralStringResource(R.plurals.tax_skipped, count, count, kind))
                }
            }
        }
    }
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
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun TaxRow(label: String, value: String, warn: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun TaxNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// Always EUR: the figures are for an Austrian return, not the display currency.
private fun eur(v: Double): String = StringHelper.formatAmountToString(v, 2, "EUR", false)
