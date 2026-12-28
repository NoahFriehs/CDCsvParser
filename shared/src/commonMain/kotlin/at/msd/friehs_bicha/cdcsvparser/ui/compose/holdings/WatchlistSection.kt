package at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.Backtest
import at.msd.friehs_bicha.cdcsvparser.app.Instrument
import at.msd.friehs_bicha.cdcsvparser.app.WatchItemLine
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.core.sheetDeleteEntry
import at.msd.friehs_bicha.cdcsvparser.core.sheetLines
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.backtest_amount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.backtest_bought_at
import at.msd.friehs_bicha.cdcsvparser.shared.resources.backtest_date
import at.msd.friehs_bicha.cdcsvparser.shared.resources.backtest_no_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.backtest_open
import at.msd.friehs_bicha.cdcsvparser.shared.resources.backtest_portfolio
import at.msd.friehs_bicha.cdcsvparser.shared.resources.backtest_portfolio_none
import at.msd.friehs_bicha.cdcsvparser.shared.resources.backtest_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.backtest_value
import at.msd.friehs_bicha.cdcsvparser.shared.resources.benchmark_loading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ok
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_loading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.watchlist_add_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.watchlist_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.watchlist_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.watchlist_help_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.watchlist_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.watchlist_no_price
import at.msd.friehs_bicha.cdcsvparser.shared.resources.watchlist_remove
import at.msd.friehs_bicha.cdcsvparser.shared.resources.watchlist_since
import at.msd.friehs_bicha.cdcsvparser.shared.resources.watchlist_symbol
import at.msd.friehs_bicha.cdcsvparser.shared.resources.watchlist_title
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.benchmarkPrices
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.portfolioWindowMetrics
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.utcDateMillis
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.utcDateOf
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.ConfirmDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.LocalSnackbarHost
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.SectionEmpty
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.SectionHeader
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.follow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.followHistory
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberSaveOnce
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.sectionCardColors
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.showNow
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.ui.platform.tapText
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import at.msd.friehs_bicha.cdcsvparser.util.minusYears
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.util.randomId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/**
 * The Holdings "Watchlist" tab: coins and tickers the user follows (core
 * sheet kind `W`), each with its latest close and the change since it was
 * added; tapping one - or the backtest button - opens the "what if I had
 * bought" calculator.
 */
@Composable
fun WatchlistSection() {
    val scope = rememberCoroutineScope()
    // null = not read yet: neither "nothing here" nor "not on the list" can be said.
    var loaded by remember { mutableStateOf<List<WatchItemLine>?>(null) }
    val items = loaded.orEmpty()
    var reloadKey by remember { mutableIntStateOf(0) }
    val save = rememberSaveOnce()
    val snackbar = LocalSnackbarHost.current
    val notSaved = stringResource(Res.string.assets_save_failed)
    var adding by remember { mutableStateOf(false) }
    var backtest by remember { mutableStateOf<Instrument?>(null) }
    var backtesting by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<WatchItemLine?>(null) }

    LaunchedEffect(reloadKey, rememberModelPost()) {
        loaded = coreAnswer { CoreService.sheetLines(WatchItemLine.KIND) }
            .mapNotNull { WatchItemLine.parse(it) }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(Res.string.watchlist_title),
            help = stringResource(tapText(Res.string.watchlist_help, Res.string.watchlist_help_pc)),
            addLabel = stringResource(Res.string.assets_add),
            onAdd = { adding = true },
            // Before the list was read nobody can say whether it is on it already.
            addEnabled = loaded != null,
        )
        if (items.isEmpty()) SectionEmpty(stringResource(if (loaded == null) Res.string.tax_loading else Res.string.watchlist_empty))
        items.forEach { item ->
            // The row keeps its closes: after a removal the next one must not take them over.
            key(item.id) {
                WatchRow(
                    item = item,
                    onClick = {
                        backtest = item.instrument
                        backtesting = true
                    },
                    onDelete = { removing = item },
                )
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = {
            backtest = null
            backtesting = true
        }, modifier = Modifier.a11yTarget()) {
            Text(stringResource(Res.string.backtest_open))
        }
    }

    // The day it was added goes with it: asked first.
    removing?.let { item ->
        ConfirmDialog(
            title = null,
            text = stringResource(Res.string.watchlist_remove, item.symbol) + "?",
            confirmLabel = stringResource(Res.string.ok),
            destructive = true,
            onConfirm = {
                scope.launch {
                    val ok = coreOrBusy { CoreService.sheetDeleteEntry(WatchItemLine.KIND + item.id) } ?: return@launch
                    reloadKey++
                    if (!ok) snackbar?.showNow(notSaved)
                }
            },
            onDismiss = { removing = null },
        )
    }
    if (adding) {
        val newId = remember { randomId() }
        WatchAddDialog(
            saving = save.saving,
            onDismiss = { adding = false },
            onAdd = { instrument, onRejected ->
                // Already followed: a second row would only start its change at today.
                if (items.any { it.symbol == instrument.symbol && it.kind == instrument.kind }) adding = false else save {
                    val ok = coreOrBusy {
                        CoreService.sheetUpsert(WatchItemLine.buildLine(newId, instrument, LocalDate.now()))
                    } ?: return@save
                    if (ok) {
                        adding = false
                        reloadKey++
                    } else {
                        onRejected()
                    }
                }
            },
        )
    }
    if (backtesting) BacktestDialog(initial = backtest, onDismiss = { backtesting = false })
}

@Composable
private fun WatchRow(
    item: WatchItemLine,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val days = (LocalDate.now().toEpochDays() - item.added.toEpochDays() + 8).toInt().coerceAtLeast(8)
    val closes by produceState<List<Pair<Long, Double>>?>(null, item.symbol) {
        // On this symbol's own series: every other coin of a pass would ask for an unknown ticker again.
        follow({ PriceHistoryPass.history.value[item.symbol] }) {
            value = benchmarkPrices(item.symbol, PriceHistoryPass.history.value, days, item.kind)
        }
    }
    val last = closes?.lastOrNull { it.second > 0.0 }?.second
    val change = closes?.let { Backtest.changeSince(item.added, it) }
    // A series that starts after the item was added is measured from its first close: say so.
    val since = closes?.let { Backtest.changeFrom(item.added, it) } ?: item.added
    Card(shape = CardCorners, colors = sectionCardColors(), modifier = Modifier.fillMaxWidth().clip(CardCorners).clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name.ifEmpty { item.symbol }, style = MaterialTheme.typography.bodyLarge)
                if (item.name.isNotEmpty()) {
                    Text(item.symbol, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = change?.let {
                        stringResource(Res.string.watchlist_since, StringHelper.formatTrendPercent(it), DateFormats.day(since))
                    } ?: stringResource(Res.string.watchlist_no_price),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (last != null) {
                Text(StringHelper.formatPrice(last), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.rowValue())
            }
            HintIconButton(stringResource(Res.string.watchlist_remove, item.symbol), onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(Res.string.watchlist_remove, item.symbol))
            }
        }
    }
}

@Composable
private fun WatchAddDialog(saving: Boolean, onDismiss: () -> Unit, onAdd: (Instrument, () -> Unit) -> Unit) {
    val input = remember { InstrumentInput(null) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(Res.string.watchlist_add_title)) },
        text = {
            InstrumentField(input, stringResource(Res.string.watchlist_symbol), stringResource(Res.string.watchlist_invalid))
        },
        confirmButton = {
            TextButton(onClick = {
                input.take()?.let { onAdd(it, input::refuse) }
            }, enabled = !saving) { Text(stringResource(Res.string.assets_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** The portfolio's return over the backtest's time once it was calculated; null [metrics] = its history is too short. */
private class PortfolioRead(val metrics: ReturnsMetrics?)

/**
 * The backtest calculator: an amount bought into [initial] (editable)
 * on a chosen day, valued at the latest close, next to the portfolio's own
 * time-weighted return over the same window (core-computed).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BacktestDialog(
    initial: Instrument?,
    onDismiss: () -> Unit,
) {
    val input = remember { InstrumentInput(initial) }
    var amountText by remember { mutableStateOf("1000") }
    var day by remember { mutableStateOf(LocalDate.now().minusYears(1)) }
    var picking by remember { mutableStateOf(false) }
    val instrument = input.current()
    val symbol = instrument?.symbol
    val amount = TypedNumber.parse(amountText)?.takeIf { it > 0.0 }

    val closes by produceState<List<Pair<Long, Double>>?>(null, symbol, instrument?.kind, day) {
        value = null
        if (symbol != null) {
            // Every letter is a symbol of its own: only the one the typing stops at is fetched.
            delay(600)
            val days = (LocalDate.now().toEpochDays() - day.toEpochDays() + 8).toInt().coerceAtLeast(8)
            follow({ PriceHistoryPass.history.value[symbol] }) { value = benchmarkPrices(symbol, PriceHistoryPass.history.value, days, instrument.kind) }
        }
    }
    val portfolio by produceState<PortfolioRead?>(null, day) {
        value = null
        // Null metrics when its prices start later: another stretch of time is no comparison.
        followHistory { history ->
            value = PortfolioRead(coreAnswer { portfolioWindowMetrics(day, null, history, requireFull = true) })
        }
    }
    val result = closes?.let { c -> amount?.let { Backtest.run(it, day, c) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.backtest_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InstrumentField(input, stringResource(Res.string.watchlist_symbol), stringResource(Res.string.watchlist_invalid))
                TextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(stringResource(Res.string.backtest_amount)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.backtest_date, DateFormats.day(day)))
                }
                when {
                    symbol == null || amount == null -> Unit
                    // A shorter series shows until the pass brings the longer one.
                    closes == null || result == null && PriceHistoryPass.running.value -> Text(
                        stringResource(Res.string.benchmark_loading, symbol),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    result == null -> Text(
                        stringResource(Res.string.backtest_no_data, symbol),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    else -> {
                        Text(
                            stringResource(
                                Res.string.backtest_value,
                                StringHelper.formatAmountToString(result.valueEur),
                                StringHelper.formatAmountToString(result.profitEur, 2, "€", true),
                                StringHelper.formatTrendPercent(result.change),
                            ),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            stringResource(
                                Res.string.backtest_bought_at,
                                StringHelper.formatPrice(result.buyPrice),
                                DateFormats.day(result.buyDay),
                                StringHelper.formatPrice(result.lastPrice),
                                DateFormats.day(result.lastDay),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val read = portfolio
                val twr = read?.metrics?.twrAbsolute
                Text(
                    text = when {
                        twr != null -> stringResource(Res.string.backtest_portfolio, StringHelper.formatTrendPercent(twr))
                        read == null -> stringResource(Res.string.tax_loading)
                        else -> stringResource(Res.string.backtest_portfolio_none)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.ok)) } },
    )

    if (picking) {
        val today = LocalDate.now()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = utcDateMillis(day),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcDateOf(utcTimeMillis) < today
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { day = utcDateOf(it) }
                    picking = false
                }) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(Res.string.cancel)) } },
        ) { DatePicker(state = state) }
    }
}

