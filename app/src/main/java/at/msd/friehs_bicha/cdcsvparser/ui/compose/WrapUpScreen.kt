package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.WrapUpLines
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How many months back the wrap-up reaches. */
private const val WRAP_UP_MONTHS = 24L

/**
 * The monthly wrap-up: one month's spending (vs the month before, its top
 * categories and budgets), the portfolio's profit in that month, the money
 * put in and the rewards, and the coins that moved most. The month figures
 * are core-computed (`WRAPUP` query, the return metric's PNL); this screen
 * only prices the movers and renders.
 */
@Composable
fun WrapUpScreen() {
    val now = remember { YearMonth.now() }
    var back by remember { mutableIntStateOf(0) }
    val month = now.minusMonths(back.toLong())
    val history = PriceHistoryPass.history.value

    val wrap by produceState<WrapUpLines.Month?>(null, month) {
        value = withContext(Dispatchers.IO) { WrapUpLines.parse(CoreService.query("WRAPUP;$month")) }
    }
    val portfolio by produceState<ReturnsMetrics?>(null, month, history) {
        value = withContext(Dispatchers.IO) {
            portfolioWindowMetrics(month.atDay(1).minusDays(1), month.atEndOfMonth(), history)
        }
    }
    val movers = remember(month, wrap, history) {
        val held = Core.chartSeriesFeed.value?.let { parseWalletSeries(it.wallet).keys }.orEmpty()
        val coins = (held + wrap?.moved?.keys.orEmpty()).filter { it != "EUR" }.toSet()
        WrapUpLines.movers(month, coins, history.mapValues { it.value.points }, LocalDate.now()).take(3)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val label = remember(month) { month.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault())) }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { back++ }, enabled = back < WRAP_UP_MONTHS) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.spending_older_month))
            }
            Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { back-- }, enabled = back > 0) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.spending_newer_month))
            }
        }
        val w = wrap
        if (w == null) {
            Text(
                stringResource(R.string.wrapup_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        WrapCard(stringResource(R.string.wrapup_spending)) {
            Text(
                pluralStringResource(R.plurals.wrapup_spent, w.payments, StringHelper.formatAmountToString(w.spentEur), w.payments),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (w.previousSpentEur > 0.0) {
                Text(
                    stringResource(R.string.wrapup_vs_previous, percent(w.spentEur / w.previousSpentEur - 1.0)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            w.categories.take(3).forEach { c ->
                ValueRow(stringResource(categoryLabelRes(c.category)), StringHelper.formatAmountToString(c.eur))
            }
            w.budgets.forEach { b ->
                ValueRow(
                    stringResource(R.string.wrapup_budget, stringResource(categoryLabelRes(b.category))),
                    stringResource(
                        R.string.wrapup_budget_value,
                        StringHelper.formatAmountToString(b.spentEur),
                        StringHelper.formatAmountToString(b.limitEur),
                    ),
                    warn = b.percent >= 100.0,
                )
            }
        }
        WrapCard(stringResource(R.string.wrapup_portfolio)) {
            portfolio?.pnlEur?.let {
                ValueRow(stringResource(R.string.wrapup_pnl), StringHelper.formatAmountToString(it, 2, "€", true), warn = it < 0.0)
            }
            ValueRow(stringResource(R.string.wrapup_invested), StringHelper.formatAmountToString(w.investedEur))
            ValueRow(
                pluralStringResource(R.plurals.wrapup_rewards, w.rewards, w.rewards),
                StringHelper.formatAmountToString(w.rewardsEur),
            )
        }
        if (movers.isNotEmpty()) {
            WrapCard(stringResource(R.string.wrapup_movers)) {
                movers.forEach { m -> ValueRow(m.currency, percent(m.change), warn = m.change < 0.0) }
            }
        }
    }
}

@Composable
private fun WrapCard(title: String, content: @Composable () -> Unit) {
    Card(shape = CardCorners, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun ValueRow(label: String, value: String, warn: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Fraction -> "+21.00 %" (the house's trend format). */
private fun percent(v: Double): String = StringHelper.formatAmountToString(v * 100.0, 2, "%", true)
