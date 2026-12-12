package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.LlmClient
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.app.WrapUpLines
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.display.monthTitle
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
fun WrapUpScreen(onImport: () -> Unit = {}) {
    val now = remember { YearMonth.now() }
    var back by remember { mutableIntStateOf(0) }
    val month = now.minusMonths(back.toLong())
    val history = PriceHistoryPass.history.value
    val context = LocalContext.current
    val resources = LocalResources.current

    val model = rememberModelPost()
    if (model.isNullOrEmpty()) {
        // No model at all: an empty state, not a month of zeros.
        EmptyState(
            icon = R.drawable.ic_file_open_24,
            title = stringResource(R.string.wrapup_empty_title),
            text = stringResource(R.string.wrapup_empty),
            action = stringResource(R.string.upload_file),
            onAction = onImport,
        )
        return
    }
    val wrap by produceState<WrapUpLines.Month?>(null, month, model) {
        value = coreOrBusy { WrapUpLines.parse(CoreService.query("WRAPUP;$month")) } ?: value
    }
    val portfolio by produceState<ReturnsMetrics?>(null, month, history) {
        value = coreOrBusy {
            val from = month.atDay(1).minusDays(1)
            // The month's prices come from the shared pass: ask it to reach back that far.
            joinPassFrom(from, history)
            portfolioWindowMetrics(from, month.atEndOfMonth(), history, requireFull = true)
        } ?: value
    }
    var hideSmall by remember { mutableStateOf(PreferenceHelper.getWrapUpHideSmall(context)) }
    var moversOptions by remember { mutableStateOf(false) }
    var minPercentText by remember { mutableStateOf(PreferenceHelper.getWrapUpMinPercent(context)) }
    val minShare = WrapUpLines.parsePercent(minPercentText)
    // Parsed off the main thread: every price publish re-runs it.
    val allMovers by produceState(Triple(emptyList<WrapUpLines.Mover>(), emptyMap<String, Double>(), emptySet<String>()), month, wrap, history) {
        val walletSeries = Core.chartSeriesFeed.value?.wallet
        value = withContext(Dispatchers.Default) {
            val wallets = walletSeries?.let { parseWalletSeries(it) }.orEmpty()
            val coins = (wallets.keys + wrap?.moved?.keys.orEmpty()).filter { it != "EUR" }.toSet()
            val closes = history.mapValues { it.value.points }
            val movers = WrapUpLines.movers(month, coins, closes, LocalDate.now())
            val endDay = minOf(month.atEndOfMonth(), LocalDate.now()).toEpochDay()
            val balances = wallets.mapValues { (_, days) -> days.map { it.date.toEpochDay() to it.balance } }
            Triple(movers, WrapUpLines.sharesOn(endDay, balances, closes), WrapUpLines.unpricedOn(endDay, balances, closes))
        }
    }
    val movers = remember(allMovers, hideSmall, minShare) {
        val (list, shares, unpriced) = allMovers
        (if (hideSmall && minShare != null) WrapUpLines.aboveShare(list, shares, minShare, unpriced) else list).take(3)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val label = remember(month) { monthTitle(month) }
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
                    stringResource(R.string.wrapup_vs_previous, StringHelper.formatTrendPercent(w.spentEur / w.previousSpentEur - 1.0)),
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
            // No figure for a month the prices do not cover yet: unknown, not a partial month.
            val pnl = portfolio?.pnlEur
            if (pnl != null) {
                ValueRow(stringResource(R.string.wrapup_pnl), StringHelper.formatAmountToString(pnl, 2, "€", true), warn = pnl < 0.0)
            } else {
                ValueRow(stringResource(R.string.wrapup_pnl), stringResource(R.string.value_unknown))
            }
            ValueRow(stringResource(R.string.wrapup_invested), StringHelper.formatAmountToString(w.investedEur))
            ValueRow(
                pluralStringResource(R.plurals.wrapup_rewards, w.rewards, w.rewards),
                StringHelper.formatAmountToString(w.rewardsEur),
            )
            if (w.skipped.isNotEmpty()) {
                Text(
                    pluralStringResource(R.plurals.wrapup_skipped, w.skipped.size, w.skipped.size, w.skipped.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        if (allMovers.first.isNotEmpty()) {
            WrapCard(stringResource(R.string.wrapup_movers)) {
                val fundNames = remember(movers) { Securities.fundNames(Core.walletsFeed.value.orEmpty()) }
                movers.forEach { m -> ValueRow(Securities.label(m.currency, fundNames), StringHelper.formatTrendPercent(m.change), warn = m.change < 0.0) }
                if (movers.isEmpty()) {
                    Text(
                        stringResource(R.string.wrapup_movers_none_above),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // The movers filter is a setting, not part of the report: a link opens it.
                TextButton(onClick = { moversOptions = true }, modifier = Modifier.a11yTarget()) {
                    Text(
                        if (hideSmall) {
                            stringResource(R.string.wrapup_filter_on, minPercentText)
                        } else {
                            stringResource(R.string.wrapup_filter_off)
                        },
                    )
                }
            }
        }
        if (moversOptions) {
            AlertDialog(
                onDismissRequest = { moversOptions = false },
                title = { Text(stringResource(R.string.wrapup_hide_small)) },
                text = {
                    Column {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.wrapup_hide_small),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = hideSmall,
                                onCheckedChange = {
                                    hideSmall = it
                                    PreferenceHelper.setWrapUpHideSmall(context, it)
                                },
                            )
                        }
                        if (hideSmall) {
                            OutlinedTextField(
                                value = minPercentText,
                                onValueChange = {
                                    minPercentText = it
                                    if (WrapUpLines.parsePercent(it) != null) PreferenceHelper.setWrapUpMinPercent(context, it)
                                },
                                label = { Text(stringResource(R.string.wrapup_min_percent)) },
                                isError = minShare == null,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { moversOptions = false }) { Text(stringResource(android.R.string.ok)) }
                },
            )
        }
        val endpoint = remember { LlmClient.configured(context) }
        if (endpoint != null) {
            val fundNames = Securities.fundNames(Core.walletsFeed.value.orEmpty())
            val facts = LlmSummary.Facts(
                month = label,
                spentEur = w.spentEur,
                payments = w.payments,
                previousSpentEur = w.previousSpentEur,
                categories = w.categories.map { resources.getString(categoryLabelRes(it.category)) to it.eur },
                budgets = w.budgets.map { Triple(resources.getString(categoryLabelRes(it.category)), it.spentEur, it.limitEur) },
                pnlEur = portfolio?.pnlEur,
                investedEur = w.investedEur,
                rewards = w.rewards,
                rewardsEur = w.rewardsEur,
                movers = movers.map { moverLabel(it.currency, fundNames) to it.change },
            )
            SummaryCard(month, endpoint, facts)
        }
    }
}

/** The optional model-written recap; written only on request, kept per month. */
@Composable
private fun SummaryCard(month: YearMonth, endpoint: LlmSummary.Endpoint, facts: LlmSummary.Facts) {
    val scope = rememberCoroutineScope()
    var reply by remember(month) { mutableStateOf<LlmSummary.Reply?>(null) }
    var writing by remember(month) { mutableStateOf(false) }
    val language = remember { Locale.getDefault().getDisplayLanguage(Locale.ENGLISH) }
    val target = remember(endpoint) {
        LlmSummary.request(endpoint, "", "").getOrNull()?.let { LlmSummary.hostOf(it.url) } ?: endpoint.baseUrl
    }
    WrapCard(stringResource(R.string.wrapup_summary)) {
        when (val r = reply) {
            is LlmSummary.Reply.Text -> Text(r.text, style = MaterialTheme.typography.bodyMedium)
            LlmSummary.Reply.Refused -> Text(
                stringResource(R.string.wrapup_summary_refused),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            is LlmSummary.Reply.Failed -> Text(
                stringResource(R.string.wrapup_summary_failed, r.message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            null -> Text(
                stringResource(R.string.wrapup_summary_sent_to, target),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = {
                writing = true
                scope.launch {
                    reply = withContext(Dispatchers.IO) {
                        LlmClient.send(endpoint, LlmSummary.systemPrompt(language), LlmSummary.userPrompt(facts))
                    }
                    writing = false
                }
            },
            enabled = !writing,
            modifier = Modifier.a11yTarget(),
        ) {
            Text(stringResource(if (writing) R.string.wrapup_summary_writing else R.string.wrapup_summary_write))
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


/** What a mover is, for the summary: a fund by its name, a coin as crypto. */
private fun moverLabel(currency: String, fundNames: Map<String, String>): String =
    if (Securities.isIsin(currency)) "${fundNames[currency] ?: currency} (ETF or stock)" else "$currency (crypto)"
