package at.msd.friehs_bicha.cdcsvparser.ui.compose.spending

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.saveable.rememberSaveable
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider.DailyPrices
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_hidden_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_loading
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.joinPassFrom
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.portfolioWindowMetrics
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.priceHistoryCodes
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.AppSheet
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardColumns
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.EmptyState
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.TitledCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.followHistory
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.markedText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcScrollBar
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import at.msd.friehs_bicha.cdcsvparser.ui.platform.tapText
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_hidden
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.LlmClient
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.app.MonthRead
import at.msd.friehs_bicha.cdcsvparser.app.WrapUpLines
import at.msd.friehs_bicha.cdcsvparser.app.of
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_file_open_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ok
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_newer_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_older_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.upload_file
import at.msd.friehs_bicha.cdcsvparser.shared.resources.value_unknown
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_budget
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_budget_value
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_empty_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_filter_off
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_filter_on
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_hide_small
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_invested
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_losers
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_min_percent
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_movers_none_above
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_pnl
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_portfolio
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_rewards
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_skipped
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_spending
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_spent
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_summary
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_summary_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_summary_refused
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_summary_sent_to
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_summary_write
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_summary_writing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_vs_previous
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_winners
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.display.monthTitle
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.minusDays
import at.msd.friehs_bicha.cdcsvparser.util.minusMonths
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.yearMonth
import kotlinx.datetime.YearMonth
import kotlinx.datetime.onDay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** How many moves of each direction the card shows; the sheet lists all. */
private const val CARD_MOVERS = 3

/** How many months back the wrap-up reaches. */
private const val WRAP_UP_MONTHS = 24L

/**
 * The monthly wrap-up: one month's spending (vs the month before, its top
 * categories and budgets), the portfolio's profit in that month, the money
 * put in and the rewards, and the coins that won and lost most. The month figures
 * are core-computed (`WRAPUP` query, the return metric's PNL); this screen
 * only prices the movers and renders.
 */
@Composable
fun WrapUpScreen(onImport: () -> Unit = {}) {
    val now = remember { YearMonth.now() }
    var back by rememberSaveable { mutableIntStateOf(0) }
    val month = now.minusMonths(back.toLong())

    val model = rememberModelPost()
    if (model.isNullOrEmpty()) {
        // No model at all: an empty state, not a month of zeros.
        EmptyState(
            modifier = Modifier.pcVerticalScroll(rememberScrollState()),
            icon = Res.drawable.ic_file_open_24,
            title = stringResource(Res.string.wrapup_empty_title),
            text = stringResource(Res.string.wrapup_empty),
            action = stringResource(Res.string.upload_file),
            onAction = onImport,
        )
        return
    }
    val recaps = rememberRecaps()
    val wrapRead by produceState<MonthRead<WrapUpLines.Month>?>(null, month, model) {
        value = coreAnswer { MonthRead(month, WrapUpLines.parse(CoreService.query("WRAPUP;$month"))) }
    }
    val wrap = wrapRead.of(month)
    val portfolioRead by produceState<MonthRead<ReturnsMetrics>?>(null, month, model) {
        followHistory { history ->
            value = coreAnswer {
                val from = month.onDay(1).minusDays(1)
                // The month's prices come from the shared pass: ask it to reach back that far.
                joinPassFrom(from, history)
                MonthRead(month, portfolioWindowMetrics(from, month.lastDay, history, requireFull = true))
            }
        }
    }
    val portfolio = portfolioRead.of(month)
    var hideSmall by remember { mutableStateOf(UiPrefs.wrapUpHideSmall) }
    var moversOptions by remember { mutableStateOf(false) }
    var minPercentText by remember { mutableStateOf(UiPrefs.wrapUpMinPercent) }
    // While the field holds no percentage the last valid one filters, and the link names it.
    val typedShare = WrapUpLines.parsePercent(minPercentText)
    val minShare = typedShare ?: WrapUpLines.parsePercent(UiPrefs.wrapUpMinPercent)
    val minShareText = if (typedShare != null) minPercentText else UiPrefs.wrapUpMinPercent
    // Parsed off the main thread: every price publish re-runs it.
    val allMovers by produceState(MonthMovers(), month, wrap, model) {
        followHistory { history ->
            val walletSeries = Core.chartSeriesFeed.value?.wallet
            value = withContext(Dispatchers.Default) {
                readMovers(month, walletSeries, wrap?.moved?.keys.orEmpty(), history)
            }
        }
    }
    // Searches the trades' texts for the fund's name: off the main thread, once per model.
    val fundNames by produceState(emptyMap<String, String>(), model) {
        value = withContext(Dispatchers.Default) { Securities.fundNames(Core.walletsFeed.value.orEmpty()) }
    }
    var openSide by remember { mutableStateOf<MoverSide?>(null) }
    val sides = remember(allMovers, hideSmall, minShare) {
        val list = allMovers.list
        WrapUpLines.split(if (hideSmall && minShare != null) WrapUpLines.aboveShare(list, allMovers.shares, minShare, allMovers.unpriced) else list)
    }

    CardColumns(
        modifier = Modifier
            .fillMaxSize()
            .pcVerticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        val label = remember(month) { monthTitle(month) }
        MonthHeader(label, back) { back = it }
        val w = wrap
        if (w == null) {
            // There is a model: the month is still being read.
            Text(
                stringResource(Res.string.tax_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@CardColumns
        }
        MonthSpendingCard(w, running = month == now)
        MonthPortfolioCard(w, portfolio?.pnlEur)
        if (allMovers.list.isNotEmpty()) {
            MoversCards(sides, fundNames, onOpen = { openSide = it }) {
                MoversFilterLink(hideSmall, minShareText) { moversOptions = true }
            }
            openSide?.let { side ->
                MoversSheet(side, sides, fundNames, onDismiss = { openSide = null }) {
                    MoversFilterLink(hideSmall, minShareText) { moversOptions = true }
                }
            }
        }
        if (moversOptions) {
            MoversOptionsDialog(
                hideSmall = hideSmall,
                onHideSmall = {
                    hideSmall = it
                    UiPrefs.wrapUpHideSmall = it
                },
                minPercentText = minPercentText,
                onMinPercent = {
                    minPercentText = it
                    if (WrapUpLines.parsePercent(it) != null) UiPrefs.wrapUpMinPercent = it
                },
                invalid = typedShare == null,
                onDismiss = { moversOptions = false },
            )
        }
        val endpoint = remember { LlmClient.configured() }
        if (endpoint != null) {
            val facts = LlmSummary.Facts(
                month = label,
                spentEur = w.spentEur,
                payments = w.payments,
                previousSpentEur = w.previousSpentEur,
                categories = w.categories.map { stringResource(categoryLabelRes(it.category)) to it.eur },
                budgets = w.budgets.map { Triple(stringResource(categoryLabelRes(it.category)), it.spentEur, it.limitEur) },
                pnlEur = portfolio?.pnlEur,
                investedEur = w.investedEur,
                rewards = w.rewards,
                rewardsEur = w.rewardsEur,
                movers = (sides.winners.take(CARD_MOVERS) + sides.losers.take(CARD_MOVERS)).map { moverLabel(it.currency, fundNames) to it.change },
                runningUntil = LocalDate.now().takeIf { it.yearMonth == month }?.toString(),
                leftOut = w.skipped,
            )
            SummaryCard(recaps, month, endpoint, facts)
        }
    }
}

/** The month's moves, the holdings' shares of the total and the coins without a price: what the movers filter needs. */
private data class MonthMovers(
    val list: List<WrapUpLines.Mover> = emptyList(),
    val shares: Map<String, Double> = emptyMap(),
    val unpriced: Set<String> = emptySet(),
)

/** The movers of [month] among the wallets of [walletSeries] and the coins that [moved] in it. */
private fun readMovers(month: YearMonth, walletSeries: List<String>?, moved: Set<String>, history: Map<String, DailyPrices>): MonthMovers {
    val wallets = walletSeries?.let { parseWalletSeries(it) }.orEmpty()
    // Held at the month's start or end, or moved in it: a coin sold a year ago neither won nor lost.
    val startDay = month.onDay(1).toEpochDays() - 1
    val lastDay = minOf(month.lastDay, LocalDate.now()).toEpochDays()
    val held = wallets.filterValues { days ->
        listOf(startDay, lastDay).any { at -> (days.lastOrNull { it.date.toEpochDays() <= at }?.balance ?: 0.0) != 0.0 }
    }.keys
    val coins = priceHistoryCodes(held + moved).toSet()
    val closes = history.mapValues { it.value.points }
    val endDay = minOf(month.lastDay, LocalDate.now()).toEpochDays()
    val balances = wallets.mapValues { (_, days) -> days.map { it.date.toEpochDays() to it.balance } }
    val movers = WrapUpLines.movers(month, coins, closes, LocalDate.now(), balances)
    return MonthMovers(movers, WrapUpLines.sharesOn(endDay, balances, closes), WrapUpLines.unpricedOn(endDay, balances, closes))
}

/** The month's name between the steps to the one before and the one after. */
@Composable
private fun MonthHeader(label: String, back: Int, onBack: (Int) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        HintIconButton(stringResource(Res.string.spending_older_month), onClick = { onBack(back + 1) }, enabled = back < WRAP_UP_MONTHS) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(Res.string.spending_older_month))
        }
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        HintIconButton(stringResource(Res.string.spending_newer_month), onClick = { onBack(back - 1) }, enabled = back > 0) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(Res.string.spending_newer_month))
        }
    }
}

/** What was spent, on what, and against which budgets. */
@Composable
private fun MonthSpendingCard(w: WrapUpLines.Month, running: Boolean) {
    TitledCard(stringResource(Res.string.wrapup_spending)) {
        Text(
            pluralStringResource(Res.plurals.wrapup_spent, w.payments, StringHelper.formatAmountToString(w.spentEur), w.payments),
            style = MaterialTheme.typography.bodyLarge,
        )
        // A month that still runs is no match for a full one.
        if (w.previousSpentEur > 0.0 && !running) {
            Text(
                stringResource(Res.string.wrapup_vs_previous, StringHelper.formatTrendPercent(w.spentEur / w.previousSpentEur - 1.0)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        w.categories.take(3).forEach { c ->
            ValueRow(stringResource(categoryLabelRes(c.category)), StringHelper.formatAmountToString(c.eur))
        }
        w.budgets.forEach { b ->
            ValueRow(
                stringResource(Res.string.wrapup_budget, stringResource(categoryLabelRes(b.category))),
                stringResource(
                    Res.string.wrapup_budget_value,
                    StringHelper.formatAmountToString(b.spentEur),
                    StringHelper.formatAmountToString(b.limitEur),
                ),
                warn = b.percent >= 100.0,
            )
        }
    }
}

/** The portfolio's month; [pnl] null = the prices do not cover the month yet: unknown, not a partial month. */
@Composable
private fun MonthPortfolioCard(w: WrapUpLines.Month, pnl: Double?) {
    TitledCard(stringResource(Res.string.wrapup_portfolio)) {
        if (pnl != null) {
            ValueRow(stringResource(Res.string.wrapup_pnl), StringHelper.formatAmountToString(pnl, 2, "€", true), warn = pnl < 0.0)
        } else {
            ValueRow(stringResource(Res.string.wrapup_pnl), stringResource(Res.string.value_unknown))
        }
        ValueRow(stringResource(Res.string.wrapup_invested), StringHelper.formatAmountToString(w.investedEur))
        ValueRow(
            pluralStringResource(Res.plurals.wrapup_rewards, w.rewards, w.rewards),
            StringHelper.formatAmountToString(w.rewardsEur),
        )
        if (w.skipped.isNotEmpty()) {
            Text(
                pluralStringResource(Res.plurals.wrapup_skipped, w.skipped.size, w.skipped.size, w.skipped.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** The first winners and losers; a tap opens all of that side. */
@Composable
private fun MoversCards(
    sides: WrapUpLines.Sides,
    fundNames: Map<String, String>,
    onOpen: (MoverSide) -> Unit,
    filter: @Composable () -> Unit,
) {
    val shown = MoverSide.entries.filter { it.of(sides).isNotEmpty() }
    // Columns of their own: the winners stand left of the losers.
    CardColumns {
        shown.forEach { side ->
            TitledCard(stringResource(side.title)) {
                Column(
                    modifier = Modifier.fillMaxWidth().clickable { onOpen(side) },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    side.of(sides).take(CARD_MOVERS).forEach { MoverRow(it, fundNames) }
                }
                if (side == shown.last()) filter()
            }
        }
    }
    if (shown.isEmpty()) {
        TitledCard(stringResource(Res.string.wrapup_winners)) {
            Text(
                stringResource(Res.string.wrapup_movers_none_above),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            filter()
        }
    }
}

/** Hide the moves of small holdings, and what counts as small. */
@Composable
private fun MoversOptionsDialog(
    hideSmall: Boolean,
    onHideSmall: (Boolean) -> Unit,
    minPercentText: String,
    onMinPercent: (String) -> Unit,
    invalid: Boolean,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.wrapup_hide_small)) },
        text = {
            Column {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(Res.string.wrapup_hide_small),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = hideSmall,
                        onCheckedChange = onHideSmall,
                    )
                }
                if (hideSmall) {
                    OutlinedTextField(
                        value = minPercentText,
                        onValueChange = onMinPercent,
                        label = { Text(stringResource(Res.string.wrapup_min_percent)) },
                        isError = invalid,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.ok)) }
        },
    )
}

private enum class MoverSide(val title: StringResource, val of: (WrapUpLines.Sides) -> List<WrapUpLines.Mover>) {
    Winners(Res.string.wrapup_winners, { it.winners }),
    Losers(Res.string.wrapup_losers, { it.losers }),
}

/** Every move of [side] in the month; a PC window has room for both directions beside each other. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoversSheet(
    side: MoverSide,
    sides: WrapUpLines.Sides,
    fundNames: Map<String, String>,
    onDismiss: () -> Unit,
    filter: @Composable () -> Unit,
) {
    AppSheet(onDismiss, pcWidth = 960.dp) {
        if (pcSettings == null) {
            MoversList(side, side.of(sides), fundNames, Modifier.fillMaxWidth().padding(horizontal = 16.dp), filter)
        } else {
            MoversBeside(sides, fundNames, filter)
        }
    }
}

/** Both directions, and the [filter] below them however long they are. */
@Composable
internal fun ColumnScope.MoversBeside(sides: WrapUpLines.Sides, fundNames: Map<String, String>, filter: @Composable () -> Unit) {
    Row(Modifier.weight(1f, fill = false).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        MoverSide.entries.forEach { MoversList(it, it.of(sides), fundNames, Modifier.weight(1f)) }
    }
    Box(Modifier.padding(horizontal = 12.dp)) { filter() }
}

@Composable
private fun MoversList(
    side: MoverSide,
    movers: List<WrapUpLines.Mover>,
    fundNames: Map<String, String>,
    modifier: Modifier,
    filter: (@Composable () -> Unit)? = null,
) {
    val state = rememberLazyListState()
    LazyColumn(modifier.pcScrollBar(state), state, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(stringResource(side.title), style = MaterialTheme.typography.titleMedium) }
        if (filter != null) item { filter() }
        if (movers.isEmpty()) {
            item {
                Text(
                    stringResource(Res.string.wrapup_movers_none_above),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(movers, key = { it.currency }) { MoverRow(it, fundNames, Modifier.padding(end = if (pcSettings == null) 0.dp else 16.dp)) }
    }
}

/** The movers filter is a setting, not part of the report: a link opens it. */
@Composable
private fun MoversFilterLink(hideSmall: Boolean, minPercent: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.a11yTarget()) {
        Text(
            if (hideSmall) stringResource(Res.string.wrapup_filter_on, minPercent)
            else stringResource(Res.string.wrapup_filter_off),
        )
    }
}

@Composable
private fun MoverRow(mover: WrapUpLines.Mover, fundNames: Map<String, String>, modifier: Modifier = Modifier) {
    val percent = StringHelper.formatTrendPercent(mover.change)
    ValueRow(
        Securities.label(mover.currency, fundNames),
        mover.eur?.let { "$percent · ${StringHelper.formatAmountToString(it, 2, "€", true)}" } ?: percent,
        warn = mover.change < 0.0,
        modifier = modifier,
    )
}

/**
 * The written recaps per month and the ones being written. Held by the
 * screen: the card leaves it while a month is read, and a step to another
 * month and back must not ask (and pay) again.
 */
private class Recaps(val scope: CoroutineScope) {
    val replies = mutableStateMapOf<YearMonth, LlmSummary.Reply>()
    val writing = mutableStateMapOf<YearMonth, Boolean>()
}

@Composable
private fun rememberRecaps(): Recaps {
    val scope = rememberCoroutineScope()
    return remember { Recaps(scope) }
}

/** The optional model-written recap; written only on request, kept per month. */
@Composable
private fun SummaryCard(recaps: Recaps, month: YearMonth, endpoint: LlmSummary.Endpoint, facts: LlmSummary.Facts) {
    val reply = recaps.replies[month]
    val writing = recaps.writing[month] == true
    // The text holds real amounts: in privacy mode it shows on a tap, as in the Assistant.
    var revealed by remember(reply, Privacy.hidden) { mutableStateOf(!Privacy.hidden) }
    val language = remember { Fmt.displayLanguageEnglish() }
    val target = remember(endpoint) {
        LlmSummary.request(endpoint, "", "").getOrNull()?.let { LlmSummary.hostOf(it.url) } ?: endpoint.baseUrl
    }
    TitledCard(stringResource(Res.string.wrapup_summary)) {
        when (val r = reply) {
            is LlmSummary.Reply.Text -> if (revealed) {
                Text(remember(r.text) { markedText(r.text) }, style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(
                    stringResource(tapText(Res.string.assistant_hidden, Res.string.assistant_hidden_pc)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { revealed = true }.a11yTarget(),
                )
            }
            LlmSummary.Reply.Refused -> Text(
                stringResource(Res.string.wrapup_summary_refused),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            is LlmSummary.Reply.Failed -> Text(
                stringResource(Res.string.wrapup_summary_failed, r.message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            null -> Text(
                stringResource(Res.string.wrapup_summary_sent_to, target),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = {
                recaps.writing[month] = true
                recaps.scope.launch {
                    recaps.replies[month] = withContext(Dispatchers.IO) {
                        LlmClient.send(endpoint, LlmSummary.systemPrompt(language), LlmSummary.userPrompt(facts))
                    }
                    recaps.writing.remove(month)
                }
            },
            enabled = !writing,
            modifier = Modifier.a11yTarget(),
        ) {
            Text(stringResource(if (writing) Res.string.wrapup_summary_writing else Res.string.wrapup_summary_write))
        }
    }
}

@Composable
private fun ValueRow(label: String, value: String, warn: Boolean = false, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.rowValue(),
        )
    }
}


/** What a mover is, for the summary: a fund by its name, a coin as crypto. */
private fun moverLabel(currency: String, fundNames: Map<String, String>): String =
    if (Securities.isIsin(currency)) "${fundNames[currency] ?: currency} (ETF or stock)" else "$currency (crypto)"
